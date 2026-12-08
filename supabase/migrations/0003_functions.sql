-- ============================================================================
-- PUNCTURE PRO — 0003 business functions
--
-- Every financial write is a SECURITY DEFINER function so that:
--   * totals are recomputed from the catalog on the server,
--   * stock and ledger changes happen in one transaction,
--   * retries are idempotent (client-generated UUID primary keys),
--   * permissions are checked in one place.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- Default service catalogue for a new business (prices in minor units).
-- ---------------------------------------------------------------------------
create or replace function public.insert_default_services(p_business_id uuid)
returns void
language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  insert into services (business_id, name, category, price, sort_order)
  values
    (p_business_id, 'Car puncture repair',      'puncture', 1500, 10),
    (p_business_id, 'Motorcycle puncture repair','puncture', 1000, 20),
    (p_business_id, 'Tube repair',               'tube',     1000, 30),
    (p_business_id, 'Tube replacement',          'tube',     3500, 40),
    (p_business_id, 'Tyre replacement',          'tyre',     2500, 50),
    (p_business_id, 'Air filling',               'air',       200, 60),
    (p_business_id, 'Valve replacement',         'valve',     500, 70),
    (p_business_id, 'Other service',             'other',       0, 80);
end $$;

-- ---------------------------------------------------------------------------
-- First-run: create the tenant and the owner profile.
-- ---------------------------------------------------------------------------
create or replace function public.bootstrap_business(
  p_business_name text,
  p_full_name text,
  p_currency text default 'QAR',
  p_timezone text default 'Asia/Qatar',
  p_phone text default null,
  p_address text default null
) returns businesses
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_uid uuid := auth.uid();
  v_biz businesses;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  if exists (select 1 from profiles where id = v_uid) then
    -- Signing in again must return the existing shop, never create a duplicate.
    select b.* into v_biz
      from businesses b join profiles p on p.business_id = b.id
     where p.id = v_uid;
    return v_biz;
  end if;
  if p_business_name is null or char_length(btrim(p_business_name)) = 0 then
    raise exception 'business_name_required' using errcode = '22023';
  end if;

  -- An invited employee must join their shop, not accidentally create another.
  if exists (
    select 1
      from employee_invitations i
      join auth.users u on lower(u.email) = lower(i.email)
     where u.id = v_uid
       and i.status = 'pending'
       and i.expires_at > now()
  ) then
    raise exception 'invitation_pending' using errcode = '42501';
  end if;

  insert into businesses (name, currency, timezone, phone, address, owner_id)
  values (btrim(p_business_name), upper(p_currency), p_timezone, p_phone, p_address, v_uid)
  returning * into v_biz;

  insert into profiles (id, business_id, full_name, role)
  values (v_uid, v_biz.id, btrim(p_full_name), 'owner');

  perform insert_default_services(v_biz.id);
  return v_biz;
end $$;

grant execute on function public.bootstrap_business(text, text, text, text, text, text) to authenticated;

-- ---------------------------------------------------------------------------
-- create_sale
-- p_items: [{ "kind":"service"|"product", "item_id":uuid, "qty":int,
--             "unit_price":bigint|null, "discount":bigint|null }]
-- ---------------------------------------------------------------------------
create or replace function public.create_sale(
  p_id uuid,
  p_items jsonb,
  p_customer_id uuid default null,
  p_customer_name text default null,
  p_vehicle_type text default null,
  p_discount bigint default 0,
  p_payment_method payment_method default 'cash',
  p_amount_paid bigint default 0,
  p_payment_id uuid default null,
  p_note text default null,
  p_created_at timestamptz default now()
) returns sales
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_existing sales;
  v_sale sales;
  v_item jsonb;
  v_kind text;
  v_item_id uuid;
  v_qty integer;
  v_unit_price bigint;
  v_catalog_price bigint;
  v_name text;
  v_cost bigint;
  v_line_discount bigint;
  v_line_total bigint;
  v_subtotal bigint := 0;
  v_total_discount bigint := coalesce(p_discount, 0);
  v_cost_total bigint := 0;
  v_total bigint;
  v_paid bigint;
  v_balance bigint;
  v_status sale_status;
  v_can_discount boolean;
  v_max_pct integer;
  v_seq bigint;
  v_prefix text;
  v_receipt text;
  v_created timestamptz;
  v_customer_name text := p_customer_name;
  v_stock integer;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  -- Idempotent retry: the device may send the same sale again.
  select * into v_existing from sales where id = p_id;
  if found then
    if v_existing.business_id <> v_profile.business_id then
      raise exception 'not_allowed' using errcode = '42501';
    end if;
    return v_existing;
  end if;

  if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
    raise exception 'sale_needs_items' using errcode = '22023';
  end if;
  if jsonb_array_length(p_items) > 100 then
    raise exception 'too_many_items' using errcode = '22023';
  end if;

  v_can_discount := v_profile.role = 'owner' or v_profile.can_apply_discount;
  v_max_pct := case when v_profile.role = 'owner' then 100 else v_profile.max_discount_percent end;
  if not v_can_discount and coalesce(p_discount, 0) > 0 then
    raise exception 'discount_not_allowed' using errcode = '42501';
  end if;
  if coalesce(p_discount, 0) < 0 then
    raise exception 'invalid_discount' using errcode = '22023';
  end if;

  v_created := coalesce(p_created_at, now());
  if v_created > now() + interval '5 minutes' then
    v_created := now();
  end if;
  if v_created < now() - interval '2 years' then
    raise exception 'sale_date_too_old' using errcode = '22023';
  end if;

  if p_customer_id is not null then
    if not exists (select 1 from customers where id = p_customer_id and business_id = v_profile.business_id) then
      raise exception 'customer_not_found' using errcode = '22023';
    end if;
    if v_customer_name is null then
      select name into v_customer_name from customers where id = p_customer_id;
    end if;
  end if;

  -- Reserve the receipt number (locks the business row).
  update businesses
     set receipt_seq = receipt_seq + 1
   where id = v_profile.business_id
  returning receipt_seq, receipt_prefix into v_seq, v_prefix;
  v_receipt := v_prefix || lpad(v_seq::text, 6, '0');

  insert into sales (id, business_id, receipt_no, customer_id, customer_name, vehicle_type,
                     subtotal, discount, total, cost_total, amount_paid, balance, status,
                     payment_method, employee_id, note, created_at, updated_at)
  values (p_id, v_profile.business_id, v_receipt, p_customer_id, nullif(btrim(coalesce(v_customer_name, '')), ''),
          p_vehicle_type, 0, 0, 0, 0, 0, 0, 'unpaid', p_payment_method, auth.uid(),
          nullif(btrim(coalesce(p_note, '')), ''), v_created, now())
  returning * into v_sale;

  for v_item in select * from jsonb_array_elements(p_items)
  loop
    v_kind := v_item->>'kind';
    v_item_id := (v_item->>'item_id')::uuid;
    v_qty := coalesce((v_item->>'qty')::integer, 0);
    if v_qty <= 0 or v_qty > 999 then
      raise exception 'invalid_quantity' using errcode = '22023';
    end if;

    if v_kind = 'service' then
      select name, price into v_name, v_catalog_price
        from services
       where id = v_item_id and business_id = v_profile.business_id and active;
      if not found then
        raise exception 'service_not_found' using errcode = '22023';
      end if;
      v_cost := 0;
    elsif v_kind = 'product' then
      select name, sell_price, cost_price, stock_qty into v_name, v_catalog_price, v_cost, v_stock
        from products
       where id = v_item_id and business_id = v_profile.business_id and active
       for update;
      if not found then
        raise exception 'product_not_found' using errcode = '22023';
      end if;
      if v_stock < v_qty then
        raise exception 'insufficient_stock:%', v_name using errcode = 'P0001';
      end if;
    else
      raise exception 'invalid_item_kind' using errcode = '22023';
    end if;

    if v_item ? 'unit_price' and v_item->>'unit_price' is not null then
      v_unit_price := (v_item->>'unit_price')::bigint;
    else
      v_unit_price := v_catalog_price;
    end if;
    if v_unit_price < 0 then
      raise exception 'invalid_price' using errcode = '22023';
    end if;
    if not v_can_discount and v_unit_price <> v_catalog_price then
      raise exception 'price_override_not_allowed' using errcode = '42501';
    end if;
    if v_unit_price > v_catalog_price and not v_can_discount then
      raise exception 'price_override_not_allowed' using errcode = '42501';
    end if;

    v_line_discount := coalesce((v_item->>'discount')::bigint, 0);
    if v_line_discount < 0 or v_line_discount > v_unit_price * v_qty then
      raise exception 'invalid_discount' using errcode = '22023';
    end if;
    if not v_can_discount and v_line_discount > 0 then
      raise exception 'discount_not_allowed' using errcode = '42501';
    end if;
    v_line_total := v_unit_price * v_qty - v_line_discount;

    insert into sale_items (sale_id, business_id, kind, item_id, name, qty, unit_price, unit_cost, discount, line_total)
    values (v_sale.id, v_profile.business_id, v_kind, v_item_id, v_name, v_qty, v_unit_price, v_cost, v_line_discount, v_line_total);

    v_subtotal := v_subtotal + v_unit_price * v_qty;
    v_total_discount := v_total_discount + v_line_discount;
    v_cost_total := v_cost_total + v_cost * v_qty;

    if v_kind = 'product' then
      update products set stock_qty = stock_qty - v_qty where id = v_item_id;
      insert into inventory_movements (business_id, product_id, kind, qty_delta, unit_cost, reference_id, note, employee_id, created_at)
      values (v_profile.business_id, v_item_id, 'sale', -v_qty, v_cost, v_sale.id, v_name, auth.uid(), v_created);
    end if;
  end loop;

  if v_total_discount > v_subtotal then
    raise exception 'invalid_discount' using errcode = '22023';
  end if;
  if v_subtotal > 0 and v_total_discount * 100 > v_subtotal * v_max_pct then
    raise exception 'discount_exceeds_limit' using errcode = '42501';
  end if;

  v_total := v_subtotal - v_total_discount;
  v_paid := coalesce(p_amount_paid, 0);
  if v_paid < 0 or v_paid > v_total then
    raise exception 'invalid_amount_paid' using errcode = '22023';
  end if;
  v_balance := v_total - v_paid;
  v_status := case when v_balance = 0 then 'paid' when v_paid > 0 then 'partial' else 'unpaid' end;

  update sales
     set subtotal = v_subtotal,
         discount = v_total_discount,
         total = v_total,
         cost_total = v_cost_total,
         amount_paid = v_paid,
         balance = v_balance,
         status = v_status,
         updated_at = now()
   where id = v_sale.id
  returning * into v_sale;

  if v_paid > 0 then
    insert into payments (id, business_id, sale_id, customer_id, amount, method, employee_id, created_at, updated_at)
    values (coalesce(p_payment_id, gen_random_uuid()), v_profile.business_id, v_sale.id,
            v_sale.customer_id, v_paid, coalesce(p_payment_method, 'cash'), auth.uid(), v_created, now());
  end if;

  -- Notify with the final totals (the sale row is inserted before its items).
  perform notify_owner(
    v_profile.business_id, 'sale',
    'New sale ' || v_receipt,
    'Recorded by ' || v_profile.full_name ||
      case when v_status = 'paid' then '' else ' · ' || v_status::text end,
    'sale', v_sale.id, v_total);

  return v_sale;
end $$;

grant execute on function public.create_sale(uuid, jsonb, uuid, text, text, bigint, payment_method, bigint, uuid, text, timestamptz) to authenticated;

-- ---------------------------------------------------------------------------
-- record_payment — append-only. Never edits an existing payment.
-- ---------------------------------------------------------------------------
create or replace function public.record_payment(
  p_id uuid,
  p_sale_id uuid,
  p_amount bigint,
  p_method payment_method default 'cash',
  p_reference text default null,
  p_note text default null,
  p_created_at timestamptz default now()
) returns payments
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_sale sales;
  v_payment payments;
  v_paid bigint;
  v_balance bigint;
  v_created timestamptz;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_payment from payments where id = p_id;
  if found then
    if v_payment.business_id <> v_profile.business_id then
      raise exception 'not_allowed' using errcode = '42501';
    end if;
    return v_payment;
  end if;

  select * into v_sale from sales
   where id = p_sale_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'sale_not_found' using errcode = '22023';
  end if;
  if v_sale.voided_at is not null then
    raise exception 'sale_is_void' using errcode = '22023';
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'invalid_amount' using errcode = '22023';
  end if;
  if p_amount > v_sale.balance then
    raise exception 'amount_exceeds_balance:%', v_sale.balance using errcode = '22023';
  end if;

  v_created := coalesce(p_created_at, now());
  if v_created > now() + interval '5 minutes' then v_created := now(); end if;

  insert into payments (id, business_id, sale_id, customer_id, amount, method, reference, note, employee_id, created_at, updated_at)
  values (p_id, v_profile.business_id, v_sale.id, v_sale.customer_id, p_amount,
          coalesce(p_method, 'cash'), nullif(btrim(coalesce(p_reference, '')), ''),
          nullif(btrim(coalesce(p_note, '')), ''), auth.uid(), v_created, now())
  returning * into v_payment;

  select coalesce(sum(amount), 0) into v_paid
    from payments where sale_id = v_sale.id and not voided;
  v_balance := greatest(v_sale.total - v_paid, 0);

  update sales
     set amount_paid = v_paid,
         balance = v_balance,
         status = case when v_balance = 0 then 'paid'::sale_status
                       when v_paid > 0 then 'partial'::sale_status
                       else 'unpaid'::sale_status end,
         updated_at = now()
   where id = v_sale.id;

  return v_payment;
end $$;

grant execute on function public.record_payment(uuid, uuid, bigint, payment_method, text, text, timestamptz) to authenticated;

-- ---------------------------------------------------------------------------
-- void_payment — correction keeps the row and the audit trail.
-- ---------------------------------------------------------------------------
create or replace function public.void_payment(p_payment_id uuid, p_reason text)
returns payments
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_payment payments;
  v_paid bigint;
  v_balance bigint;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if not (v_profile.role = 'owner' or v_profile.can_void_payment) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_payment from payments
   where id = p_payment_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'payment_not_found' using errcode = '22023';
  end if;
  if v_payment.voided then
    return v_payment;
  end if;

  update payments
     set voided = true, voided_by = auth.uid(), voided_at = now(),
         void_reason = nullif(btrim(coalesce(p_reason, '')), ''), updated_at = now()
   where id = p_payment_id
  returning * into v_payment;

  select coalesce(sum(amount), 0) into v_paid
    from payments where sale_id = v_payment.sale_id and not voided;
  select greatest(total - v_paid, 0) into v_balance from sales where id = v_payment.sale_id;

  update sales
     set amount_paid = v_paid,
         balance = v_balance,
         status = case when v_balance = 0 then 'paid'::sale_status
                       when v_paid > 0 then 'partial'::sale_status
                       else 'unpaid'::sale_status end,
         updated_at = now()
   where id = v_payment.sale_id;

  return v_payment;
end $$;

grant execute on function public.void_payment(uuid, text) to authenticated;

-- ---------------------------------------------------------------------------
-- void_sale — owner only; requires payments to be voided first.
-- ---------------------------------------------------------------------------
create or replace function public.void_sale(p_sale_id uuid, p_reason text)
returns sales
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_sale sales;
  v_item sale_items;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if v_profile.role <> 'owner' then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_sale from sales
   where id = p_sale_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'sale_not_found' using errcode = '22023';
  end if;
  if v_sale.voided_at is not null then
    return v_sale;
  end if;
  if exists (select 1 from payments where sale_id = v_sale.id and not voided) then
    raise exception 'void_payments_first' using errcode = '22023';
  end if;

  for v_item in select * from sale_items where sale_id = v_sale.id and kind = 'product'
  loop
    update products set stock_qty = stock_qty + v_item.qty where id = v_item.item_id;
    insert into inventory_movements (business_id, product_id, kind, qty_delta, unit_cost, reference_id, note, employee_id)
    values (v_profile.business_id, v_item.item_id, 'void', v_item.qty, v_item.unit_cost, v_sale.id, 'Sale voided', auth.uid());
  end loop;

  update sales
     set status = 'void', voided_at = now(), voided_by = auth.uid(),
         void_reason = nullif(btrim(coalesce(p_reason, '')), ''),
         balance = 0, updated_at = now()
   where id = v_sale.id
  returning * into v_sale;

  return v_sale;
end $$;

grant execute on function public.void_sale(uuid, text) to authenticated;

-- ---------------------------------------------------------------------------
-- Expenses
-- ---------------------------------------------------------------------------
create or replace function public.create_expense(
  p_id uuid,
  p_category expense_category,
  p_amount bigint,
  p_description text default '',
  p_method payment_method default 'cash',
  p_expense_date date default current_date,
  p_created_at timestamptz default now()
) returns expenses
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_expense expenses;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if not (v_profile.role = 'owner' or v_profile.can_record_expense) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if p_category = 'inventory_purchase' then
    raise exception 'use_purchase_stock' using errcode = '22023';
  end if;
  if p_amount is null or p_amount <= 0 then
    raise exception 'invalid_amount' using errcode = '22023';
  end if;

  select * into v_expense from expenses where id = p_id;
  if found then
    if v_expense.business_id <> v_profile.business_id then
      raise exception 'not_allowed' using errcode = '42501';
    end if;
    return v_expense;
  end if;

  insert into expenses (id, business_id, category, amount, description, method, expense_date,
                        capitalized, employee_id, created_at, updated_at)
  values (p_id, v_profile.business_id, p_category, p_amount,
          btrim(coalesce(p_description, '')), coalesce(p_method, 'cash'),
          coalesce(p_expense_date, current_date), false, auth.uid(),
          coalesce(p_created_at, now()), now())
  returning * into v_expense;

  return v_expense;
end $$;

grant execute on function public.create_expense(uuid, expense_category, bigint, text, payment_method, date, timestamptz) to authenticated;

create or replace function public.void_expense(p_expense_id uuid, p_reason text)
returns expenses
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_expense expenses;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if v_profile.role <> 'owner' then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_expense from expenses
   where id = p_expense_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'expense_not_found' using errcode = '22023';
  end if;
  if v_expense.voided then
    return v_expense;
  end if;
  if v_expense.capitalized then
    raise exception 'cannot_void_stock_purchase' using errcode = '22023';
  end if;

  update expenses
     set voided = true, voided_by = auth.uid(), voided_at = now(),
         void_reason = nullif(btrim(coalesce(p_reason, '')), ''), updated_at = now()
   where id = p_expense_id
  returning * into v_expense;
  return v_expense;
end $$;

grant execute on function public.void_expense(uuid, text) to authenticated;

-- ---------------------------------------------------------------------------
-- Stock purchase: increases stock at weighted-average cost and records a
-- CAPITALIZED expense (excluded from net profit, included in cash out).
-- ---------------------------------------------------------------------------
create or replace function public.purchase_stock(
  p_id uuid,
  p_product_id uuid,
  p_qty integer,
  p_unit_cost bigint,
  p_supplier text default null,
  p_note text default null,
  p_created_at timestamptz default now()
) returns products
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_product products;
  v_new_stock integer;
  v_new_cost bigint;
  v_total bigint;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if not (v_profile.role = 'owner' or v_profile.can_manage_inventory) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_product from products
   where id = p_product_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'product_not_found' using errcode = '22023';
  end if;

  -- Idempotent: this purchase already applied.
  if exists (select 1 from expenses where id = p_id) then
    return v_product;
  end if;

  if p_qty is null or p_qty <= 0 or p_qty > 100000 then
    raise exception 'invalid_quantity' using errcode = '22023';
  end if;
  if p_unit_cost is null or p_unit_cost < 0 then
    raise exception 'invalid_cost' using errcode = '22023';
  end if;

  v_new_stock := v_product.stock_qty + p_qty;
  v_new_cost := round(
    (v_product.stock_qty::numeric * v_product.cost_price + p_qty::numeric * p_unit_cost)
    / v_new_stock
  )::bigint;
  v_total := p_qty::bigint * p_unit_cost;

  update products
     set stock_qty = v_new_stock,
         cost_price = v_new_cost,
         supplier = coalesce(nullif(btrim(coalesce(p_supplier, '')), ''), supplier)
   where id = p_product_id
  returning * into v_product;

  insert into inventory_movements (business_id, product_id, kind, qty_delta, unit_cost, reference_id, note, employee_id, created_at)
  values (v_profile.business_id, p_product_id, 'purchase', p_qty, p_unit_cost, p_id,
          nullif(btrim(coalesce(p_note, '')), ''), auth.uid(), coalesce(p_created_at, now()));

  insert into expenses (id, business_id, category, amount, description, method, expense_date,
                        capitalized, employee_id, created_at, updated_at)
  values (p_id, v_profile.business_id, 'inventory_purchase', v_total,
          'Stock purchase: ' || v_product.name || ' x' || p_qty, 'cash',
          (coalesce(p_created_at, now()) at time zone (select timezone from businesses where id = v_profile.business_id))::date,
          true, auth.uid(), coalesce(p_created_at, now()), now());

  return v_product;
end $$;

grant execute on function public.purchase_stock(uuid, uuid, integer, bigint, text, text, timestamptz) to authenticated;

-- ---------------------------------------------------------------------------
-- Stock adjustment (stock count, damage, ...)
-- ---------------------------------------------------------------------------
create or replace function public.adjust_stock(
  p_id uuid,
  p_product_id uuid,
  p_qty_delta integer,
  p_reason text default null
) returns products
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
  v_product products;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if not (v_profile.role = 'owner' or v_profile.can_manage_inventory) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_product from products
   where id = p_product_id and business_id = v_profile.business_id
   for update;
  if not found then
    raise exception 'product_not_found' using errcode = '22023';
  end if;

  if exists (select 1 from inventory_movements where reference_id = p_id) then
    return v_product;
  end if;
  if p_qty_delta = 0 then
    raise exception 'invalid_quantity' using errcode = '22023';
  end if;
  if v_product.stock_qty + p_qty_delta < 0 then
    raise exception 'stock_cannot_be_negative' using errcode = '22023';
  end if;

  update products set stock_qty = stock_qty + p_qty_delta where id = p_product_id
  returning * into v_product;

  insert into inventory_movements (business_id, product_id, kind, qty_delta, unit_cost, reference_id, note, employee_id)
  values (v_profile.business_id, p_product_id, 'adjustment', p_qty_delta, v_product.cost_price,
          p_id, nullif(btrim(coalesce(p_reason, '')), ''), auth.uid());

  return v_product;
end $$;

grant execute on function public.adjust_stock(uuid, uuid, integer, text) to authenticated;

-- ---------------------------------------------------------------------------
-- Owner-only employee administration (permissions live on the server).
-- ---------------------------------------------------------------------------
create or replace function public.admin_update_employee(
  p_profile_id uuid,
  p_full_name text default null,
  p_active boolean default null,
  p_phone text default null,
  p_job_title text default null,
  p_can_view_reports boolean default null,
  p_can_view_all_sales boolean default null,
  p_can_void_payment boolean default null,
  p_can_record_expense boolean default null,
  p_can_manage_inventory boolean default null,
  p_can_manage_customers boolean default null,
  p_can_apply_discount boolean default null,
  p_max_discount_percent integer default null,
  p_can_view_costs boolean default null
) returns profiles
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_owner profiles;
  v_profile profiles;
begin
  select * into v_owner from profiles where id = auth.uid() and active;
  if not found or v_owner.role <> 'owner' then
    raise exception 'not_allowed' using errcode = '42501';
  end if;

  select * into v_profile from profiles
   where id = p_profile_id and business_id = v_owner.business_id
   for update;
  if not found then
    raise exception 'employee_not_found' using errcode = '22023';
  end if;
  if v_profile.role = 'owner' then
    raise exception 'cannot_edit_owner' using errcode = '42501';
  end if;
  if p_max_discount_percent is not null and (p_max_discount_percent < 0 or p_max_discount_percent > 100) then
    raise exception 'invalid_discount_limit' using errcode = '22023';
  end if;

  update profiles
     set full_name = coalesce(nullif(btrim(coalesce(p_full_name, '')), ''), full_name),
         active = coalesce(p_active, active),
         phone = coalesce(p_phone, phone),
         job_title = coalesce(p_job_title, job_title),
         can_view_reports = coalesce(p_can_view_reports, can_view_reports),
         can_view_all_sales = coalesce(p_can_view_all_sales, can_view_all_sales),
         can_void_payment = coalesce(p_can_void_payment, can_void_payment),
         can_record_expense = coalesce(p_can_record_expense, can_record_expense),
         can_manage_inventory = coalesce(p_can_manage_inventory, can_manage_inventory),
         can_manage_customers = coalesce(p_can_manage_customers, can_manage_customers),
         can_apply_discount = coalesce(p_can_apply_discount, can_apply_discount),
         max_discount_percent = coalesce(p_max_discount_percent, max_discount_percent),
         can_view_costs = coalesce(p_can_view_costs, can_view_costs)
   where id = p_profile_id
  returning * into v_profile;

  return v_profile;
end $$;

grant execute on function public.admin_update_employee(uuid, text, boolean, text, text, boolean, boolean, boolean, boolean, boolean, boolean, boolean, integer, boolean) to authenticated;

-- ---------------------------------------------------------------------------
-- Dashboard summary (server-side authority; the web dashboard uses this).
-- ---------------------------------------------------------------------------
create or replace function public.dashboard_summary(p_from timestamptz, p_to timestamptz)
returns jsonb
language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare
  v_biz businesses;
  v_role text;
  v_sales_total bigint := 0;
  v_discount_total bigint := 0;
  v_tx_count bigint := 0;
  v_cogs bigint := 0;
  v_services_qty bigint := 0;
  v_products_qty bigint := 0;
  v_cash bigint := 0;
  v_card bigint := 0;
  v_digital bigint := 0;
  v_bank bigint := 0;
  v_other bigint := 0;
  v_collected bigint := 0;
  v_expenses bigint := 0;
  v_outstanding bigint := 0;
  v_customers bigint := 0;
  v_walkins bigint := 0;
  v_series jsonb;
  v_employees jsonb;
  v_top_products jsonb;
begin
  select * into v_biz from businesses where id = auth_business_id();
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if not (is_owner() or has_perm('view_reports')) then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  if p_from is null or p_to is null or p_to <= p_from then
    raise exception 'invalid_range' using errcode = '22023';
  end if;
  if p_to - p_from > interval '400 days' then
    raise exception 'range_too_large' using errcode = '22023';
  end if;

  select coalesce(sum(s.total), 0), coalesce(sum(s.discount), 0), count(*),
         count(distinct s.customer_id),
         count(*) filter (where s.customer_id is null)
    into v_sales_total, v_discount_total, v_tx_count, v_customers, v_walkins
    from sales s
   where s.business_id = v_biz.id and s.voided_at is null
     and s.created_at >= p_from and s.created_at < p_to;

  select coalesce(sum(si.unit_cost * si.qty), 0),
         coalesce(sum(si.qty) filter (where si.kind = 'service'), 0),
         coalesce(sum(si.qty) filter (where si.kind = 'product'), 0)
    into v_cogs, v_services_qty, v_products_qty
    from sale_items si
    join sales s on s.id = si.sale_id
   where s.business_id = v_biz.id and s.voided_at is null
     and s.created_at >= p_from and s.created_at < p_to;

  select
    coalesce(sum(p.amount) filter (where p.method = 'cash'), 0),
    coalesce(sum(p.amount) filter (where p.method = 'card'), 0),
    coalesce(sum(p.amount) filter (where p.method = 'digital'), 0),
    coalesce(sum(p.amount) filter (where p.method = 'bank_transfer'), 0),
    coalesce(sum(p.amount) filter (where p.method = 'other'), 0),
    coalesce(sum(p.amount), 0)
    into v_cash, v_card, v_digital, v_bank, v_other, v_collected
    from payments p
    join sales s on s.id = p.sale_id
   where p.business_id = v_biz.id and not p.voided and s.voided_at is null
     and p.created_at >= p_from and p.created_at < p_to;

  select coalesce(sum(e.amount), 0) into v_expenses
    from expenses e
   where e.business_id = v_biz.id and not e.voided and not e.capitalized
     and e.expense_date >= (p_from at time zone v_biz.timezone)::date
     and e.expense_date < (p_to at time zone v_biz.timezone)::date;

  select coalesce(sum(balance), 0) into v_outstanding
    from sales
   where business_id = v_biz.id and voided_at is null and balance > 0;

  select coalesce(jsonb_agg(row_to_json(x) order by x.day), '[]'::jsonb) into v_series
  from (
    select d::date as day,
           coalesce(rev.v, 0) as revenue,
           coalesce(col.v, 0) as collected,
           coalesce(exp.v, 0) as expenses,
           coalesce(rev.v, 0) - coalesce(cogs.v, 0) - coalesce(exp.v, 0) as profit
      from generate_series(
             (p_from at time zone v_biz.timezone)::date,
             ((p_to - interval '1 microsecond') at time zone v_biz.timezone)::date,
             interval '1 day') d
      left join lateral (
        select sum(s.total) as v from sales s
         where s.business_id = v_biz.id and s.voided_at is null
           and (s.created_at at time zone v_biz.timezone)::date = d::date
      ) rev on true
      left join lateral (
        select sum(p.amount) as v from payments p join sales s on s.id = p.sale_id
         where p.business_id = v_biz.id and not p.voided and s.voided_at is null
           and (p.created_at at time zone v_biz.timezone)::date = d::date
      ) col on true
      left join lateral (
        select sum(si.unit_cost * si.qty) as v from sale_items si join sales s on s.id = si.sale_id
         where s.business_id = v_biz.id and s.voided_at is null
           and (s.created_at at time zone v_biz.timezone)::date = d::date
      ) cogs on true
      left join lateral (
        select sum(e.amount) as v from expenses e
         where e.business_id = v_biz.id and not e.voided and not e.capitalized
           and e.expense_date = d::date
      ) exp on true
  ) x;

  select coalesce(jsonb_agg(row_to_json(y) order by y.total desc), '[]'::jsonb) into v_employees
  from (
    select pr.full_name as name, count(s.id) as sales, coalesce(sum(s.total), 0) as total
      from sales s join profiles pr on pr.id = s.employee_id
     where s.business_id = v_biz.id and s.voided_at is null
       and s.created_at >= p_from and s.created_at < p_to
     group by pr.full_name
  ) y;

  select coalesce(jsonb_agg(row_to_json(z) order by z.qty desc), '[]'::jsonb) into v_top_products
  from (
    select si.name, sum(si.qty) as qty, sum(si.line_total) as revenue
      from sale_items si join sales s on s.id = si.sale_id
     where s.business_id = v_biz.id and s.voided_at is null
       and s.created_at >= p_from and s.created_at < p_to
       and si.kind = 'product'
     group by si.name
     order by sum(si.qty) desc
     limit 10
  ) z;

  return jsonb_build_object(
    'from', p_from,
    'to', p_to,
    'currency', v_biz.currency,
    'timezone', v_biz.timezone,
    'totals', jsonb_build_object(
      'sales', v_sales_total,
      'transactions', v_tx_count,
      'discount', v_discount_total,
      'collected', v_collected,
      'cash', v_cash,
      'card', v_card,
      'digital', v_digital,
      'bank_transfer', v_bank,
      'other', v_other,
      'outstanding', v_outstanding,
      'expenses', v_expenses,
      'cogs', v_cogs,
      'gross_profit', v_sales_total - v_cogs,
      'net_profit', v_sales_total - v_cogs - v_expenses,
      'customers', v_customers,
      'walkins', v_walkins,
      'services_qty', v_services_qty,
      'products_qty', v_products_qty
    ),
    'series', v_series,
    'employees', v_employees,
    'top_products', v_top_products
  );
end $$;

grant execute on function public.dashboard_summary(timestamptz, timestamptz) to authenticated;
