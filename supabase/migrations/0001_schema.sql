-- ============================================================================
-- PUNCTURE PRO — 0001 schema
-- Multi-tenant tyre/puncture shop management.
--
-- Money rule: every monetary value is an integer number of MINOR UNITS
-- (fils/cents). 100 QAR is stored as 10000. This keeps sums exact in
-- PostgreSQL, Kotlin and JavaScript. Display formatting is a client concern.
-- All timestamps are stored as timestamptz in UTC.
-- ============================================================================


-- ---------------------------------------------------------------------------
-- Enums
-- ---------------------------------------------------------------------------
do $$ begin
  create type member_role as enum ('owner', 'employee');
exception when duplicate_object then null; end $$;

do $$ begin
  create type payment_method as enum ('cash', 'card', 'digital', 'bank_transfer', 'other');
exception when duplicate_object then null; end $$;

do $$ begin
  create type sale_status as enum ('paid', 'partial', 'unpaid', 'void');
exception when duplicate_object then null; end $$;

do $$ begin
  create type expense_category as enum (
    'rent', 'electricity', 'water', 'salaries', 'equipment',
    'repairs', 'inventory_purchase', 'other'
  );
exception when duplicate_object then null; end $$;

do $$ begin
  create type movement_kind as enum ('purchase', 'sale', 'adjustment', 'return', 'void');
exception when duplicate_object then null; end $$;

-- ---------------------------------------------------------------------------
-- Businesses (tenant root)
-- ---------------------------------------------------------------------------
create table if not exists businesses (
  id              uuid primary key default gen_random_uuid(),
  name            text not null check (char_length(btrim(name)) between 1 and 120),
  currency        text not null default 'QAR' check (char_length(currency) between 3 and 3),
  timezone        text not null default 'Asia/Qatar' check (char_length(timezone) between 1 and 64),
  phone           text,
  address         text,
  receipt_prefix  text not null default 'INV' check (char_length(receipt_prefix) between 1 and 8),
  receipt_seq     bigint not null default 0,
  owner_id        uuid not null references auth.users(id) on delete restrict,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- Profiles (one per auth user, bound to exactly one business)
-- Permissions are explicit columns so RLS and the UI can rely on them.
-- Owners always hold every permission; the columns matter for employees.
-- ---------------------------------------------------------------------------
create table if not exists profiles (
  id                     uuid primary key references auth.users(id) on delete cascade,
  business_id            uuid not null references businesses(id) on delete cascade,
  full_name              text not null check (char_length(btrim(full_name)) between 1 and 80),
  role                   member_role not null default 'employee',
  active                 boolean not null default true,
  phone                  text,
  job_title              text,
  can_view_reports       boolean not null default false,
  can_view_all_sales     boolean not null default true,
  can_void_payment       boolean not null default false,
  can_record_expense     boolean not null default true,
  can_manage_inventory   boolean not null default false,
  can_manage_customers   boolean not null default true,
  can_apply_discount     boolean not null default false,
  max_discount_percent   integer not null default 0 check (max_discount_percent between 0 and 100),
  can_view_costs         boolean not null default false,
  notify_new_sale        boolean not null default true,
  notify_payment         boolean not null default true,
  notify_expense         boolean not null default true,
  notify_low_stock       boolean not null default true,
  notify_sync_errors     boolean not null default true,
  created_at             timestamptz not null default now(),
  updated_at             timestamptz not null default now()
);
create index if not exists profiles_business_idx on profiles (business_id);

-- ---------------------------------------------------------------------------
-- Catalog: services and products
-- ---------------------------------------------------------------------------
create table if not exists services (
  id           uuid primary key default gen_random_uuid(),
  business_id  uuid not null references businesses(id) on delete cascade,
  name         text not null check (char_length(btrim(name)) between 1 and 120),
  category     text not null default 'repair',
  price        bigint not null default 0 check (price >= 0),
  active       boolean not null default true,
  sort_order   integer not null default 100,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);
create index if not exists services_business_idx on services (business_id, active);

create table if not exists products (
  id                   uuid primary key default gen_random_uuid(),
  business_id          uuid not null references businesses(id) on delete cascade,
  name                 text not null check (char_length(btrim(name)) between 1 and 120),
  sku                  text,
  category             text not null default 'tyres',
  unit                 text not null default 'pcs',
  cost_price           bigint not null default 0 check (cost_price >= 0),
  sell_price           bigint not null default 0 check (sell_price >= 0),
  stock_qty            integer not null default 0 check (stock_qty >= 0),
  low_stock_threshold  integer not null default 5 check (low_stock_threshold >= 0),
  supplier             text,
  active               boolean not null default true,
  created_at           timestamptz not null default now(),
  updated_at           timestamptz not null default now()
);
create index if not exists products_business_idx on products (business_id, active);
create index if not exists products_low_stock_idx on products (business_id, active, stock_qty);

-- ---------------------------------------------------------------------------
-- Customers
-- ---------------------------------------------------------------------------
create table if not exists customers (
  id             uuid primary key default gen_random_uuid(),
  business_id    uuid not null references businesses(id) on delete cascade,
  name           text not null check (char_length(btrim(name)) between 1 and 120),
  phone          text,
  vehicle_type   text,
  vehicle_plate  text,
  notes          text,
  created_by     uuid references profiles(id),
  created_at     timestamptz not null default now(),
  updated_at     timestamptz not null default now()
);
create index if not exists customers_business_idx on customers (business_id, name);
create index if not exists customers_phone_idx on customers (business_id, phone);

-- ---------------------------------------------------------------------------
-- Sales
-- ---------------------------------------------------------------------------
create table if not exists sales (
  id              uuid primary key default gen_random_uuid(),
  business_id     uuid not null references businesses(id) on delete cascade,
  receipt_no      text,
  customer_id     uuid references customers(id) on delete set null,
  customer_name   text,
  vehicle_type    text,
  subtotal        bigint not null default 0 check (subtotal >= 0),
  discount        bigint not null default 0 check (discount >= 0),
  total           bigint not null default 0 check (total >= 0),
  cost_total      bigint not null default 0 check (cost_total >= 0),
  amount_paid     bigint not null default 0 check (amount_paid >= 0),
  balance         bigint not null default 0 check (balance >= 0),
  status          sale_status not null default 'unpaid',
  payment_method  payment_method,
  employee_id     uuid references profiles(id) on delete set null,
  note            text,
  voided_at       timestamptz,
  voided_by       uuid references profiles(id),
  void_reason     text,
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  unique (business_id, receipt_no)
);
create index if not exists sales_business_created_idx on sales (business_id, created_at desc);
create index if not exists sales_customer_idx on sales (customer_id, created_at desc);
create index if not exists sales_employee_idx on sales (employee_id, created_at desc);
create index if not exists sales_balance_idx on sales (business_id, balance) where balance > 0;

create table if not exists sale_items (
  id          uuid primary key default gen_random_uuid(),
  sale_id     uuid not null references sales(id) on delete cascade,
  business_id uuid not null references businesses(id) on delete cascade,
  kind        text not null check (kind in ('service', 'product')),
  item_id     uuid,
  name        text not null,
  qty         integer not null check (qty > 0),
  unit_price  bigint not null check (unit_price >= 0),
  unit_cost   bigint not null default 0 check (unit_cost >= 0),
  discount    bigint not null default 0 check (discount >= 0),
  line_total  bigint not null check (line_total >= 0),
  created_at  timestamptz not null default now()
);
create index if not exists sale_items_sale_idx on sale_items (sale_id);
create index if not exists sale_items_business_idx on sale_items (business_id);
create index if not exists sale_items_item_idx on sale_items (item_id);

-- ---------------------------------------------------------------------------
-- Payments (append-only ledger; corrections are voids, never edits/deletes)
-- ---------------------------------------------------------------------------
create table if not exists payments (
  id           uuid primary key default gen_random_uuid(),
  business_id  uuid not null references businesses(id) on delete cascade,
  sale_id      uuid not null references sales(id) on delete restrict,
  customer_id  uuid references customers(id) on delete set null,
  amount       bigint not null check (amount > 0),
  method       payment_method not null default 'cash',
  reference    text,
  note         text,
  employee_id  uuid references profiles(id) on delete set null,
  voided       boolean not null default false,
  voided_by    uuid references profiles(id),
  voided_at    timestamptz,
  void_reason  text,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);
create index if not exists payments_business_created_idx on payments (business_id, created_at desc);
create index if not exists payments_sale_idx on payments (sale_id);
create index if not exists payments_customer_idx on payments (customer_id);

-- ---------------------------------------------------------------------------
-- Expenses
-- capitalized = true  -> stock purchase: an asset swap, EXCLUDED from P&L
-- capitalized = false -> operating expense: INCLUDED in net profit
-- ---------------------------------------------------------------------------
create table if not exists expenses (
  id            uuid primary key default gen_random_uuid(),
  business_id   uuid not null references businesses(id) on delete cascade,
  category      expense_category not null default 'other',
  amount        bigint not null check (amount > 0),
  description   text not null default '',
  method        payment_method not null default 'cash',
  expense_date  date not null default current_date,
  capitalized   boolean not null default false,
  employee_id   uuid references profiles(id) on delete set null,
  voided        boolean not null default false,
  voided_by     uuid references profiles(id),
  voided_at     timestamptz,
  void_reason   text,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now()
);
create index if not exists expenses_business_date_idx on expenses (business_id, expense_date desc);

-- ---------------------------------------------------------------------------
-- Inventory movements (append-only)
-- ---------------------------------------------------------------------------
create table if not exists inventory_movements (
  id            uuid primary key default gen_random_uuid(),
  business_id   uuid not null references businesses(id) on delete cascade,
  product_id    uuid not null references products(id) on delete restrict,
  kind          movement_kind not null,
  qty_delta     integer not null,
  unit_cost     bigint not null default 0 check (unit_cost >= 0),
  reference_id  uuid,
  note          text,
  employee_id   uuid references profiles(id) on delete set null,
  created_at    timestamptz not null default now()
);
create index if not exists movements_business_idx on inventory_movements (business_id, created_at desc);
create index if not exists movements_product_idx on inventory_movements (product_id, created_at desc);

-- ---------------------------------------------------------------------------
-- Audit log (append-only; no client grants at all)
-- ---------------------------------------------------------------------------
create table if not exists audit_logs (
  id           bigint generated always as identity primary key,
  business_id  uuid not null references businesses(id) on delete cascade,
  actor_id     uuid,
  actor_name   text,
  action       text not null,
  entity       text not null,
  entity_id    text,
  summary      text,
  before_data  text,
  after_data   text,
  created_at   timestamptz not null default now()
);
create index if not exists audit_business_idx on audit_logs (business_id, created_at desc);

-- ---------------------------------------------------------------------------
-- Notifications + per-user read state
-- ---------------------------------------------------------------------------
create table if not exists notifications (
  id           uuid primary key default gen_random_uuid(),
  business_id  uuid not null references businesses(id) on delete cascade,
  audience     text not null default 'owner' check (audience in ('owner', 'all', 'employee')),
  type         text not null,
  title        text not null,
  body         text not null default '',
  entity_type  text,
  entity_id    uuid,
  amount       bigint,
  created_at   timestamptz not null default now()
);
create index if not exists notifications_business_idx on notifications (business_id, created_at desc);

create table if not exists notification_reads (
  notification_id uuid not null references notifications(id) on delete cascade,
  profile_id      uuid not null references profiles(id) on delete cascade,
  read_at         timestamptz not null default now(),
  primary key (notification_id, profile_id)
);

-- ---------------------------------------------------------------------------
-- Devices (session/device registry, shown in settings + audit)
-- ---------------------------------------------------------------------------
create table if not exists devices (
  id           uuid primary key default gen_random_uuid(),
  business_id  uuid not null references businesses(id) on delete cascade,
  user_id      uuid not null references profiles(id) on delete cascade,
  name         text not null default 'Android device',
  platform     text not null default 'android',
  app_version  text,
  last_seen_at timestamptz not null default now(),
  created_at   timestamptz not null default now()
);
create index if not exists devices_business_idx on devices (business_id, last_seen_at desc);

-- ---------------------------------------------------------------------------
-- updated_at maintenance
-- ---------------------------------------------------------------------------
create or replace function set_updated_at() returns trigger
language plpgsql as $$
begin
  new.updated_at := now();
  return new;
end $$;

do $$
declare t text;
begin
  foreach t in array array['businesses','profiles','services','products','customers','sales','payments','expenses']
  loop
    execute format('drop trigger if exists trg_%s_updated on %I', t, t);
    execute format('create trigger trg_%s_updated before update on %I for each row execute function set_updated_at()', t, t);
  end loop;
end $$;

-- ---------------------------------------------------------------------------
-- Baseline privileges: nothing for anon, read for authenticated.
-- Financial writes are RPC-only and are granted explicitly in 0002.
-- ---------------------------------------------------------------------------
revoke all on all tables in schema public from anon;
revoke all on all tables in schema public from authenticated;
grant select on all tables in schema public to authenticated;
