-- ============================================================================
-- PUNCTURE PRO — 0002 authorization: helpers, RLS, column privileges
-- ============================================================================

-- ---------------------------------------------------------------------------
-- Tenant helpers. SECURITY DEFINER so policy checks do not recurse into RLS.
-- ---------------------------------------------------------------------------
create or replace function public.auth_business_id()
returns uuid
language sql stable security definer set search_path = public, pg_temp
as $$
  select business_id from profiles where id = auth.uid() and active
$$;

create or replace function public.auth_role_name()
returns text
language sql stable security definer set search_path = public, pg_temp
as $$
  select role::text from profiles where id = auth.uid() and active
$$;

create or replace function public.is_owner()
returns boolean
language sql stable security definer set search_path = public, pg_temp
as $$
  select coalesce((select role = 'owner' from profiles where id = auth.uid() and active), false)
$$;

create or replace function public.is_active_member()
returns boolean
language sql stable security definer set search_path = public, pg_temp
as $$
  select exists (select 1 from profiles where id = auth.uid() and active)
$$;

-- Permission names are fixed so policies/RPCs cannot be tricked by free text.
create or replace function public.has_perm(p_perm text)
returns boolean
language sql stable security definer set search_path = public, pg_temp
as $$
  select coalesce((
    select case
      when p.role = 'owner' then true
      when p_perm = 'view_reports'      then p.can_view_reports
      when p_perm = 'view_all_sales'    then p.can_view_all_sales
      when p_perm = 'void_payment'      then p.can_void_payment
      when p_perm = 'record_expense'    then p.can_record_expense
      when p_perm = 'manage_inventory'  then p.can_manage_inventory
      when p_perm = 'manage_customers'  then p.can_manage_customers
      when p_perm = 'apply_discount'    then p.can_apply_discount
      when p_perm = 'view_costs'        then p.can_view_costs
      else false
    end
    from profiles p where p.id = auth.uid() and p.active
  ), false)
$$;

grant execute on function public.auth_business_id() to authenticated;
grant execute on function public.auth_role_name() to authenticated;
grant execute on function public.is_owner() to authenticated;
grant execute on function public.is_active_member() to authenticated;
grant execute on function public.has_perm(text) to authenticated;

-- ---------------------------------------------------------------------------
-- Defense in depth: tenant id can never be moved by a client update.
-- ---------------------------------------------------------------------------
create or replace function public.guard_business_id() returns trigger
language plpgsql as $$
begin
  if new.business_id is distinct from old.business_id then
    raise exception 'business_id is immutable' using errcode = '42501';
  end if;
  return new;
end $$;

do $$
declare t text;
begin
  foreach t in array array['profiles','services','products','customers','sales','payments','expenses','inventory_movements','devices']
  loop
    execute format('drop trigger if exists trg_%s_tenant on %I', t, t);
    execute format('create trigger trg_%s_tenant before update on %I for each row execute function guard_business_id()', t, t);
  end loop;
end $$;

-- Employees may edit their own contact details, never their own power.
create or replace function public.guard_profile_privileges() returns trigger
language plpgsql as $$
begin
  if current_user not in ('postgres', 'supabase_admin', 'service_role') then
    if new.role is distinct from old.role
       or new.active is distinct from old.active
       or new.can_view_reports is distinct from old.can_view_reports
       or new.can_view_all_sales is distinct from old.can_view_all_sales
       or new.can_void_payment is distinct from old.can_void_payment
       or new.can_record_expense is distinct from old.can_record_expense
       or new.can_manage_inventory is distinct from old.can_manage_inventory
       or new.can_manage_customers is distinct from old.can_manage_customers
       or new.can_apply_discount is distinct from old.can_apply_discount
       or new.max_discount_percent is distinct from old.max_discount_percent
       or new.can_view_costs is distinct from old.can_view_costs
    then
      raise exception 'permission changes require an owner action' using errcode = '42501';
    end if;
  end if;
  return new;
end $$;

drop trigger if exists trg_profiles_privileges on profiles;
create trigger trg_profiles_privileges before update on profiles
for each row execute function guard_profile_privileges();

-- ---------------------------------------------------------------------------
-- RLS
-- ---------------------------------------------------------------------------
alter table businesses            enable row level security;
alter table profiles              enable row level security;
alter table services              enable row level security;
alter table products              enable row level security;
alter table customers             enable row level security;
alter table sales                 enable row level security;
alter table sale_items            enable row level security;
alter table payments              enable row level security;
alter table expenses              enable row level security;
alter table inventory_movements   enable row level security;
alter table audit_logs            enable row level security;
alter table notifications         enable row level security;
alter table notification_reads    enable row level security;
alter table devices               enable row level security;

-- businesses ---------------------------------------------------------------
drop policy if exists businesses_select on businesses;
create policy businesses_select on businesses for select to authenticated
  using (id = auth_business_id());

drop policy if exists businesses_update on businesses;
create policy businesses_update on businesses for update to authenticated
  using (id = auth_business_id() and is_owner())
  with check (id = auth_business_id() and is_owner());

-- profiles -----------------------------------------------------------------
drop policy if exists profiles_select on profiles;
create policy profiles_select on profiles for select to authenticated
  using (business_id = auth_business_id());

drop policy if exists profiles_update_self_or_owner on profiles;
create policy profiles_update_self_or_owner on profiles for update to authenticated
  using (business_id = auth_business_id() and (is_owner() or id = auth.uid()))
  with check (business_id = auth_business_id() and (is_owner() or id = auth.uid()));

-- services -----------------------------------------------------------------
drop policy if exists services_select on services;
create policy services_select on services for select to authenticated
  using (business_id = auth_business_id());

drop policy if exists services_write on services;
create policy services_write on services for insert to authenticated
  with check (business_id = auth_business_id() and is_owner());

drop policy if exists services_update on services;
create policy services_update on services for update to authenticated
  using (business_id = auth_business_id() and is_owner())
  with check (business_id = auth_business_id() and is_owner());

-- products -----------------------------------------------------------------
drop policy if exists products_select on products;
create policy products_select on products for select to authenticated
  using (business_id = auth_business_id());

drop policy if exists products_insert on products;
create policy products_insert on products for insert to authenticated
  with check (business_id = auth_business_id() and (is_owner() or has_perm('manage_inventory')));

drop policy if exists products_update on products;
create policy products_update on products for update to authenticated
  using (business_id = auth_business_id() and (is_owner() or has_perm('manage_inventory')))
  with check (business_id = auth_business_id() and (is_owner() or has_perm('manage_inventory')));

-- customers ----------------------------------------------------------------
drop policy if exists customers_select on customers;
create policy customers_select on customers for select to authenticated
  using (business_id = auth_business_id());

drop policy if exists customers_insert on customers;
create policy customers_insert on customers for insert to authenticated
  with check (business_id = auth_business_id() and (is_owner() or has_perm('manage_customers')));

drop policy if exists customers_update on customers;
create policy customers_update on customers for update to authenticated
  using (business_id = auth_business_id() and (is_owner() or has_perm('manage_customers')))
  with check (business_id = auth_business_id() and (is_owner() or has_perm('manage_customers')));

-- sales --------------------------------------------------------------------
-- Employees without can_view_all_sales only see their own transactions.
drop policy if exists sales_select on sales;
create policy sales_select on sales for select to authenticated
  using (
    business_id = auth_business_id()
    and (is_owner() or has_perm('view_all_sales') or employee_id = auth.uid())
  );

-- sale_items ---------------------------------------------------------------
drop policy if exists sale_items_select on sale_items;
create policy sale_items_select on sale_items for select to authenticated
  using (
    business_id = auth_business_id()
    and exists (select 1 from sales s where s.id = sale_items.sale_id)
  );

-- payments -----------------------------------------------------------------
drop policy if exists payments_select on payments;
create policy payments_select on payments for select to authenticated
  using (
    business_id = auth_business_id()
    and exists (select 1 from sales s where s.id = payments.sale_id)
  );

-- expenses -----------------------------------------------------------------
drop policy if exists expenses_select on expenses;
create policy expenses_select on expenses for select to authenticated
  using (
    business_id = auth_business_id()
    and (is_owner() or has_perm('view_reports') or employee_id = auth.uid())
  );

-- inventory movements ------------------------------------------------------
drop policy if exists movements_select on inventory_movements;
create policy movements_select on inventory_movements for select to authenticated
  using (business_id = auth_business_id() and (is_owner() or has_perm('manage_inventory')));

-- audit --------------------------------------------------------------------
drop policy if exists audit_select on audit_logs;
create policy audit_select on audit_logs for select to authenticated
  using (business_id = auth_business_id() and is_owner());

-- notifications ------------------------------------------------------------
drop policy if exists notifications_select on notifications;
create policy notifications_select on notifications for select to authenticated
  using (
    business_id = auth_business_id()
    and (
      audience = 'all'
      or (audience = 'owner' and is_owner())
      or (audience = 'employee' and not is_owner())
    )
  );

drop policy if exists reads_select on notification_reads;
create policy reads_select on notification_reads for select to authenticated
  using (profile_id = auth.uid());

drop policy if exists reads_insert on notification_reads;
create policy reads_insert on notification_reads for insert to authenticated
  with check (
    profile_id = auth.uid()
    and exists (
      select 1 from notifications n
      where n.id = notification_reads.notification_id
        and n.business_id = auth_business_id()
    )
  );

-- devices ------------------------------------------------------------------
drop policy if exists devices_select on devices;
create policy devices_select on devices for select to authenticated
  using (business_id = auth_business_id() and (is_owner() or user_id = auth.uid()));

drop policy if exists devices_insert on devices;
create policy devices_insert on devices for insert to authenticated
  with check (business_id = auth_business_id() and user_id = auth.uid());

drop policy if exists devices_update on devices;
create policy devices_update on devices for update to authenticated
  using (business_id = auth_business_id() and user_id = auth.uid())
  with check (business_id = auth_business_id() and user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- Column privileges: clients can never write money or ownership columns
-- directly. Sales/payments/expenses are RPC-only.
-- ---------------------------------------------------------------------------
grant usage on schema public to authenticated;

grant update (name, currency, timezone, phone, address, receipt_prefix)
  on businesses to authenticated;

grant update (full_name, phone, job_title,
              notify_new_sale, notify_payment, notify_expense,
              notify_low_stock, notify_sync_errors)
  on profiles to authenticated;

grant insert (id, business_id, name, category, price, active, sort_order)
  on services to authenticated;
grant update (name, category, price, active, sort_order)
  on services to authenticated;

grant insert (id, business_id, name, sku, category, unit, cost_price, sell_price,
              stock_qty, low_stock_threshold, supplier, active)
  on products to authenticated;
grant update (name, sku, category, unit, cost_price, sell_price, low_stock_threshold, supplier, active)
  on products to authenticated;

alter table customers alter column created_by set default auth.uid();
grant insert (id, business_id, name, phone, vehicle_type, vehicle_plate, notes)
  on customers to authenticated;
grant update (name, phone, vehicle_type, vehicle_plate, notes)
  on customers to authenticated;

grant insert (notification_id, profile_id) on notification_reads to authenticated;

grant insert (id, business_id, user_id, name, platform, app_version, last_seen_at)
  on devices to authenticated;
grant update (name, app_version, last_seen_at) on devices to authenticated;
