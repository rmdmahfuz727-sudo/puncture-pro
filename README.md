# PUNCTURE PRO

A complete puncture & tyre shop management system for a real workshop: two Android
apps (shop counter + owner), a responsive web dashboard, and a secured Supabase
backend. Offline-first, audit-friendly, and built around strict accounting rules.

| Part | Stack | Package |
| --- | --- | --- |
| Shop app | Kotlin · Compose M3 · Room · Hilt · WorkManager | `com.puncturepro.shop` |
| Owner app | Same codebase, owner flavor | `com.puncturepro.owner` |
| Web dashboard | Vite · React · TypeScript · supabase-js | `web/` |
| Backend | Supabase (Postgres 15+, Auth, RLS, Realtime) | `supabase/` |

## Why this exists

Small tyre shops run on notebooks and memory. PUNCTURE PRO keeps the money honest:
every sale, payment, debt and expense is an append-only ledger entry, profits are
derived from snapshots (never recomputed from today's prices), and employees can
work fast without being able to rewrite history.

## Core guarantees

- **Money is integers.** All amounts are minor units (fils) in Postgres `bigint`,
  Kotlin `Long` and JavaScript `number`-safe integers. No floating point money.
- **No double counting.** A partial payment is one `payments` row; the sale's
  `amount_paid`/`balance` are derived by database functions in the same transaction.
- **Outstanding debt is not cash.** Cash/card/digital totals come from payments;
  unpaid balances are reported separately.
- **COGS is historical.** Sale items store `unit_cost` at the time of sale.
- **Inventory purchases are capitalised**, not operating expenses.
- **Corrections are voids**, with reason, actor and audit log — rows are never deleted.
- **Server-authoritative financial writes.** Clients call `SECURITY DEFINER` RPCs;
  direct table writes are revoked and RLS-scoped.
- **Offline-first.** Room mirrors the server; an outbox queue replays idempotent,
  client-generated UUIDs so retries never duplicate sales or payments.
- **Role enforcement in depth.** UI, PostgREST RLS and database functions each
  check the employee permission flags.

## Repository layout

```
android/                 Android project (shop + owner flavors)
  app/src/main/java/com/puncturepro/
    core/                money, dates, ids, formatting
    data/local/          Room entities, DAOs, database
    data/remote/         Supabase DTOs, auth, REST/RPC, realtime
    data/repository/     domain repositories
    data/sync/           outbox + WorkManager sync
    ui/                  design system, screens, navigation
supabase/
  migrations/            schema, RLS, functions, triggers (ordered)
  tests/                 real-Postgres (PGlite) accounting + RLS suite
docs/                    setup, architecture, operations
web/                     owner dashboard
.github/workflows/       CI: Android APK/AAB + backend tests
```

## Backend

Migrations are plain SQL and run in order:

1. `0001_schema.sql` — enums, tables, indexes, updated_at triggers.
2. `0002_rls.sql` — tenant helpers, RLS policies, column grants, guards.
3. `0003_functions.sql` — bootstrap, sales, payments, voids, expenses, stock,
   employee admin, dashboard summary.
4. `0004_triggers.sql` — audit triggers, notifications, financial delete block,
   realtime publication.

The backend test suite runs the exact production migrations against a real
PostgreSQL engine (PGlite) and asserts accounting invariants, permission
enforcement, idempotency and tenant isolation:

```bash
cd supabase/tests
npm install
npm test
```

## Android

```bash
cd android
./gradlew :app:assembleShopDebug     # shop app
./gradlew :app:assembleOwnerDebug    # owner app
```

Supabase credentials are injected at build time and never committed:

```bash
./gradlew :app:assembleShopRelease \
  -PSUPABASE_URL="https://<project>.supabase.co" \
  -PSUPABASE_ANON_KEY="<anon-key>"
```

Without credentials the app starts in a clearly-labelled setup state; it never
pretends the cloud is connected. The service-role key must never be shipped in
an APK — only the anon key is embedded.

## Roles

| Capability | Owner | Employee |
| --- | --- | --- |
| Sell, take payments, manage customers | ✓ | ✓ (permission flags) |
| Record operational expenses | ✓ | ✓ if granted |
| View all sales / reports / costs | ✓ | only if granted |
| Discounts | unlimited | capped by `max_discount_percent` |
| Void payments / sales | ✓ | only if granted |
| Manage employees, settings, backup | ✓ | ✗ |
| Audit log | ✓ | ✗ |

## Status

- [x] Database schema, RLS, RPCs, triggers (migrations 0001–0004)
- [x] Backend accounting/RLS test suite (66 checks on a real PostgreSQL engine)
- [x] Android offline-first data layer + outbox sync + reliable retry + realtime
- [x] Android shop + owner apps: dashboard, sales, customers, inventory, services,
      expenses, reports, employees, notifications, settings, sync, backup, audit
- [x] Liquid-glass design, spring motion, haptics
- [x] PDF / CSV / Excel exports
- [x] Responsive web owner dashboard (+ realtime)
- [x] `admin-create-employee` secure edge function
- [x] GitHub Actions: APK + AAB (both flavors, debug + release), backend tests, web build
- [x] Setup / architecture / accounting / permissions / releasing docs
- [ ] Supabase live-project verification (no cloud credentials in this environment)
- [ ] Release signing + store assets

## License

Apache License 2.0 — see [LICENSE](LICENSE).
