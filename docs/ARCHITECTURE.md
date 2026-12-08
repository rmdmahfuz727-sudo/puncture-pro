# Architecture

## Principles

1. **The database is the source of truth.** Clients (Android shop, Android owner,
   web) are caches and forms; every rule that protects money is enforced again in
   PostgreSQL, inside `SECURITY DEFINER` RPCs, with RLS on every table.
2. **Append-only financial history.** Sales, payments and expenses are never
   deleted or rewritten. Corrections are `void` + reason, with `voided_by`,
   `voided_at` and an `audit_logs` row. The `block_financial_delete` trigger
   rejects `DELETE`.
3. **Integer money.** All amounts are integer minor units. No floating-point
   money anywhere on the money path.
4. **Idempotent clients.** Every offline-capable write uses a client-generated
   UUID. Server RPCs return the existing row on retry; nothing can double-charge
   or double-decrement stock.
5. **Offline-first, cloud-authoritative.** Android writes to Room and an outbox;
   sync replays to Supabase; server truth is pulled back. Conflicts resolve
   server-side (e.g. `create_sale` rejects overselling; inventory counts are
   server-adjusted; money is recomputed inside transactions).

## Backend (supabase/)

- `migrations/0001_schema.sql` — `businesses`, `profiles`, `services`,
  `products`, `customers`, `sales`, `sale_items`, `payments`, `expenses`,
  `inventory_movements`, `audit_logs`, `notifications`, `notification_reads`,
  `devices`, enums, indexes, `updated_at` triggers. Tenant key `business_id`
  everywhere.
- `migrations/0002_rls.sql` — `auth_business_id`, `auth_role_name`, `is_owner`,
  `has_perm`, `is_active_member`; `guard_business_id`; per-table policies;
  column-level `GRANT`s. Financial tables are read-only for clients.
- `migrations/0003_functions.sql` — `bootstrap_business`, `create_sale`,
  `record_payment`, `void_payment`, `void_sale`, `create_expense`, `void_expense`,
  `purchase_stock`, `adjust_stock`, `admin_update_employee`, `dashboard_summary`,
  `report_sync_error`. Discounts are capped server-side; unit prices are
  validated; stock is locked `FOR UPDATE`.
- `migrations/0004_triggers.sql` — audit on catalog/financial/void changes,
  notifications (sale/payment/expense/low-stock with dedupe), realtime
  publication for the app tables, financial delete block.
- `migrations/0005_google_auth_invitations.sql` — verified Google auth
  integration + `employee_invitations`; `create_employee_invitation`,
  `list_employee_invitations`, `revoke_employee_invitation`, `claim_invitation`;
  `bootstrap_business` returns an existing shop instead of duplicating and blocks
  invited employees from creating a separate shop.
- `functions/admin-create-employee` — legacy/secure admin Edge Function;
  **service-role key lives only here if deployed**; verifies active owner;
  creates auth user + employee; rolls back on failure. Ordinary onboarding uses
  invitations instead of shared passwords.
- `tests/` — runs the real migrations on PGlite (real PostgreSQL) and checks
  accounting invariants, permission enforcement, idempotency, void semantics,
  capitalized vs operating expenses, weighted-average cost, tenant isolation.

## Android (android/)

One Kotlin + Jetpack Compose Material 3 codebase, two flavors:

| Flavor | App id | Name | `BuildConfig.EDITION` |
| --- | --- | --- | --- |
| shop | `com.puncturepro.shop` | Puncture Pro Shop | `shop` |
| owner | `com.puncturepro.owner` | Puncture Pro Owner | `owner` |

Owner edition rejects employee accounts; permission-gated screens + server-side
checks. Role-based UI never relies on hiding a button.

- `core/` — money (minor units), dates, ids.
- `data/local/` — Room `ProDatabase`, entities for every server table + `outbox`
  + `meta`; DAOs incl. dashboard aggregates and ledger queries.
- `data/remote/` — `SupabaseClient` (auth refresh, REST, RPC, functions; no
  service key), `SessionStore` (encrypted), DTOs.
- `data/repository/` — `AuthRepository`, `SaleRepository`, `ExpenseRepository`,
  `InventoryRepository`, `CatalogRepository`, permissions, audit-safe voids.
- `data/sync/` — `SyncManager` (push outbox in order, paged pulls, retry with
  backoff, failed queue, periodic 15 min + immediate sync, `restoreFromCloud`),
  `SyncWorker` (HiltWorker + network constraint), `RealtimeService` (Supabase
  Realtime websocket → trigger sync; reconnecting; silently degrades to
  polling).
- `ui/` — glass design system (kyant backdrop blur/lens/vibrancy; spring
  press; haptics; animated counters; share bars; charts), screens: Dashboard,
  Sales (+composer +detail +receipt PDF +partial payments +corrections),
  Customers (+ledger +debts), Inventory (products +services +stock +purchases +
  adjustments +movements +low stock), Expenses, Reports (PDF/CSV/XLS), Employees
  (permission matrix +create +disable), Notifications, Settings, Sync, Backup,
  Audit; owner/shop gating; navigation.

## Web (web/)

Vite + React + TypeScript + supabase-js; responsive sidebar → bottom-nav;
pages Dashboard / Sales (+new +detail +payments +corrections) / Services /
Customers (+ledger) / Inventory (+purchase +adjust) / Expenses / Reports
(PDF print + CSV + Excel + charts) / Employees / Notifications / Sync /
Settings; Realtime subscription refresh; owner/employee gating; anon key only.

## Sync semantics

- Push order = insertion order; sale outbox inserted before its payment.
- `sale` create uses server `create_sale`; server line ids replace provisional
  local ids on pull; stock is moved server-side; local stock is a provisional
  cache reconciled on pull.
- `payment`, `expense`, `stock`, `customer`, `product`, `service`, `business`,
  `profile_*`, `notification_read`, voids. Failed items show reason in Sync;
  retry resets `failed` → `pending`. A failed sale blocks its payment; nothing
  is silently dropped.
- Multi-device: pulls merge server rows by UUID; server recomputes payment
  totals in one transaction; voided rows propagate.
- `restoreFromCloud` clears local cache and re-pulls everything; cloud untouched.
