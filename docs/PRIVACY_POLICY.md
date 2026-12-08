# Privacy Policy — Puncture Shop

_Last updated: December 2026._

Puncture Shop helps independent tyre and puncture shops record sales, payments,
customers, inventory, expenses, employees, reports, and shop operations.

## Information we process

Depending on features you use, the app processes:

- **Google account identity:** Google ID token for authentication; authenticated
  account id; verified account email; name; profile picture if Google provides it.
  We use Google identity only to sign you in, match shop membership, and match
  employee invitations. We never trust an email address alone as proof of login.
- **Shop business data:** shop name, owner/employee name, optional phone/address,
  currency/language, sales, payments, debts, customers (name, phone, vehicle,
  address/notes as entered), products/inventory, expenses, reports, audit events.
- **Device/session data:** encrypted session tokens on device; offline cache;
  pending sync queue; app version/diagnostic error messages. No advertising
  trackers.

## How data is used

- Provide authentication, shop creation, employee invitations, role + permission
  checks, business management, offline operation, synchronization, reporting,
  backup/restore, audit trail.
- Strict shop isolation: you only access shops you own or are invited to; server
  RLS checks membership; ordinary employees cannot read/write owner-only data.
- Data is processed by **Supabase** (Auth, PostgreSQL, Realtime, backups,
  Edge Functions), **Google** (Google Sign-In / OAuth verification), and, if you
  deploy the web dashboard, your static host. Region/processors depend on your
  deployment configuration.
- We do not sell shop data. We do not use shop data for advertising.

## Security

Supabase anon/publishable keys are not secrets; security relies on auth + RLS +
server checks. Service-role keys and Google client secrets are never shipped in
Android/web. Google OAuth requests verified identity, not a shared shop account.
Sessions use secure storage, refresh, logout; offline data stays on device until
synced; corrections use voids + audit, not silent rewriting.

## Sharing + retention

Information is shared only with infrastructure needed to run your shop (Google,
Supabase/your deployment, backup providers), your invited shop members, or when
required by law. Financial/audit history is retained for shop accounting and
correction trails; you may request export/deletion subject to legal retention.
Logout clears local session/cache; cloud data remains in your shop until you
delete it.

## Contact + choices

For privacy requests contact your shop administrator or application maintainer.
You can logout, switch Google accounts, revoke employee invitations, disable
employees, export CSV/PDF/Excel, restore from cloud backup, and review audit
(owner). Google account access can be revoked in your Google account settings.
