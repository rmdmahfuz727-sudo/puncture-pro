-- ============================================================================
-- PUNCTURE PRO — 0004 audit, notifications, immutability, realtime
-- ============================================================================

-- ---------------------------------------------------------------------------
-- Financial rows are append-only. Corrections are voids with a reason.
-- ---------------------------------------------------------------------------
create or replace function public.block_financial_delete() returns trigger
language plpgsql as $$
begin
  raise exception 'financial records cannot be deleted (use void)' using errcode = '42501';
end $$;

do $$
declare t text;
begin
  foreach t in array array['sales', 'payments', 'expenses', 'inventory_movements', 'audit_logs', 'sale_items', 'notification_reads']
  loop
    execute format('drop trigger if exists trg_%s_no_delete on %I', t, t);
    execute format('create trigger trg_%s_no_delete before delete on %I for each row execute function block_financial_delete()', t, t);
  end loop;
end $$;

-- ---------------------------------------------------------------------------
-- Audit trail
-- ---------------------------------------------------------------------------
create or replace function public.audit_row_change() returns trigger
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_business uuid;
  v_summary text;
  v_entity_id text;
  v_actor uuid := auth.uid();
  v_actor_name text;
begin
  if tg_op = 'DELETE' then
    v_business := old.business_id;
    v_entity_id := old.id::text;
  else
    v_business := new.business_id;
    v_entity_id := new.id::text;
  end if;

  select full_name into v_actor_name from profiles where id = v_actor;

  if tg_table_name = 'sales' then
    v_summary := coalesce((case when tg_op = 'DELETE' then old.receipt_no else new.receipt_no end), 'sale')
                 || ' · total ' || (case when tg_op = 'DELETE' then old.total else new.total end)
                 || ' · ' || lower(tg_op)
                 || coalesce(' · ' || (case when tg_op = 'DELETE' then old.void_reason else new.void_reason end), '');
  elsif tg_table_name = 'payments' then
    v_summary := 'Payment ' || (case when tg_op = 'DELETE' then old.amount else new.amount end)
                 || ' · ' || lower(tg_op)
                 || case when (case when tg_op = 'DELETE' then old.voided else new.voided end) then ' · voided' else '' end;
  elsif tg_table_name = 'expenses' then
    v_summary := 'Expense ' || (case when tg_op = 'DELETE' then old.amount else new.amount end)
                 || ' · ' || lower(tg_op);
  elsif tg_table_name = 'products' then
    v_summary := 'Product ' || (case when tg_op = 'DELETE' then old.name else new.name end)
                 || ' · stock ' || (case when tg_op = 'DELETE' then old.stock_qty else new.stock_qty end)
                 || case when tg_op = 'UPDATE' then ' (was ' || old.stock_qty || ')' else '' end;
  elsif tg_table_name = 'profiles' then
    v_summary := 'Team member ' || (case when tg_op = 'DELETE' then old.full_name else new.full_name end)
                 || ' · role ' || (case when tg_op = 'DELETE' then old.role else new.role end)::text
                 || case when tg_op = 'UPDATE' and new.active is distinct from old.active
                         then case when new.active then ' · activated' else ' · deactivated' end
                         else '' end;
  elsif tg_table_name = 'inventory_movements' then
    v_summary := 'Stock ' || (case when tg_op = 'DELETE' then old.kind else new.kind end)::text
                 || ' ' || (case when tg_op = 'DELETE' then old.qty_delta else new.qty_delta end);
  else
    v_summary := tg_table_name || ' ' || lower(tg_op);
  end if;

  insert into audit_logs (business_id, actor_id, actor_name, action, entity, entity_id, summary,
                          before_data, after_data)
  values (v_business, v_actor, coalesce(v_actor_name, 'system'),
          tg_op, tg_table_name, v_entity_id, v_summary,
          case when tg_op in ('UPDATE', 'DELETE') then to_jsonb(old)::text else null end,
          case when tg_op in ('INSERT', 'UPDATE') then to_jsonb(new)::text else null end);

  return coalesce(new, old);
end $$;

do $$
declare t text;
begin
  foreach t in array array['sales', 'payments', 'expenses', 'products', 'profiles', 'inventory_movements', 'customers', 'services']
  loop
    execute format('drop trigger if exists trg_%s_audit on %I', t, t);
    execute format(
      'create trigger trg_%s_audit after insert or update or delete on %I for each row execute function audit_row_change()',
      t, t);
  end loop;
end $$;

-- ---------------------------------------------------------------------------
-- Notification helper (respects the owner's preferences)
-- ---------------------------------------------------------------------------
create or replace function public.notify_owner(
  p_business_id uuid,
  p_type text,
  p_title text,
  p_body text,
  p_entity_type text default null,
  p_entity_id uuid default null,
  p_amount bigint default null
) returns void
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_enabled boolean := true;
  v_currency text;
  v_has_owner boolean := false;
begin
  select exists(select 1 from profiles where business_id = p_business_id and role = 'owner' and active)
    into v_has_owner;
  if not v_has_owner then
    return;
  end if;

  select case p_type
           when 'sale' then p.notify_new_sale
           when 'payment' then p.notify_payment
           when 'expense' then p.notify_expense
           when 'low_stock' then p.notify_low_stock
           when 'sync_error' then p.notify_sync_errors
           else true
         end
    into v_enabled
    from profiles p
   where p.business_id = p_business_id and p.role = 'owner'
   order by p.created_at limit 1;
  if not coalesce(v_enabled, true) then
    return;
  end if;

  select currency into v_currency from businesses where id = p_business_id;

  insert into notifications (business_id, audience, type, title, body, entity_type, entity_id, amount)
  values (p_business_id, 'owner', p_type, p_title,
          case when p_amount is not null
               then p_body || ' · ' || v_currency || ' ' || to_char(p_amount / 100.0, 'FM999999990.00')
               else p_body end,
          p_entity_type, p_entity_id, p_amount);
end $$;

create or replace function public.on_payment_created() returns trigger
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_sale sales;
  v_employee text;
begin
  if new.voided then return new; end if;
  select * into v_sale from sales where id = new.sale_id;
  if not found then return new; end if;
  -- The initial payment is part of the sale notification.
  if new.created_at <= v_sale.created_at + interval '60 seconds' then
    return new;
  end if;
  select full_name into v_employee from profiles where id = new.employee_id;
  perform notify_owner(
    new.business_id, 'payment', 'Payment received',
    coalesce(v_employee, 'Team') || ' · ' || coalesce(v_sale.receipt_no, 'sale'),
    'payment', new.id, new.amount);
  return new;
end $$;

create or replace function public.on_expense_created() returns trigger
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_employee text;
begin
  if new.voided or new.capitalized then return new; end if;
  select full_name into v_employee from profiles where id = new.employee_id;
  perform notify_owner(
    new.business_id, 'expense', 'Expense recorded',
    initcap(replace(new.category::text, '_', ' ')) || coalesce(' · ' || v_employee, '') ||
      case when new.description <> '' then ' · ' || new.description else '' end,
    'expense', new.id, new.amount);
  return new;
end $$;

create or replace function public.on_stock_changed() returns trigger
language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  if new.stock_qty <= new.low_stock_threshold
     and (tg_op = 'INSERT' or old.stock_qty > old.low_stock_threshold or new.stock_qty < old.stock_qty)
     and not exists (
       select 1 from notifications n
        where n.business_id = new.business_id
          and n.type = 'low_stock'
          and n.entity_id = new.id
          and n.created_at > now() - interval '12 hours'
     )
  then
    perform notify_owner(
      new.business_id, 'low_stock', 'Low stock: ' || new.name,
      'Only ' || new.stock_qty || ' ' || new.unit || ' left (threshold ' || new.low_stock_threshold || ')',
      'product', new.id, null);
  end if;
  return new;
end $$;

drop trigger if exists trg_payments_notify on payments;
create trigger trg_payments_notify after insert on payments
for each row execute function on_payment_created();

drop trigger if exists trg_expenses_notify on expenses;
create trigger trg_expenses_notify after insert on expenses
for each row execute function on_expense_created();

drop trigger if exists trg_products_low_stock on products;
create trigger trg_products_low_stock after update of stock_qty on products
for each row execute function on_stock_changed();

-- Devices can report a sync failure so the owner sees it even on another phone.
create or replace function public.report_sync_error(p_message text)
returns void
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_profile profiles;
begin
  select * into v_profile from profiles where id = auth.uid() and active;
  if not found then
    raise exception 'not_allowed' using errcode = '42501';
  end if;
  perform notify_owner(
    v_profile.business_id, 'sync_error', 'Cloud sync needs attention',
    left(coalesce(p_message, 'Unknown synchronization error'), 300),
    'device', null, null);
end $$;

grant execute on function public.report_sync_error(text) to authenticated;

-- ---------------------------------------------------------------------------
-- Realtime publication (owner dashboards update without polling)
-- ---------------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['sales', 'sale_items', 'payments', 'expenses', 'products', 'customers', 'services', 'notifications']
  loop
    begin
      execute format('alter publication supabase_realtime add table %I', t);
    exception when duplicate_object then null;
    end;
  end loop;
end $$;
