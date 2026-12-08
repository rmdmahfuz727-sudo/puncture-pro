# Permissions & roles

Two roles: `owner` (full access) and `employee`. Permissions are **typed
boolean columns on `profiles`**, checked in RLS policies, `has_perm`, and inside
financial `SECURITY DEFINER` functions. Hiding a button is never the only
control. Tenant isolation: `business_id` is stamped server-side, immutable, and
checked by `guard_business_id`; cross-tenant ids fail even if an id is known.

## Permission matrix

| Capability | Owner | Employee |
| --- | --- | --- |
| Sell: create sales, quantities, customer name/vehicle | ✓ | ✓ |
| Split pricing (unit price override) | ✓ | ✗ |
| Discounts | unlimited | `can_apply_discount`, cap `max_discount_percent`, checked server-side |
| Record payments (full / partial) | ✓ | ✓ |
| Void payment | ✓ | `can_void_payment` + reason + audit |
| Void sale | ✓ | ✗ |
| Void expense | ✓ | ✗ |
| Record expense | ✓ | `can_record_expense`, non-capitalized categories only (stock uses purchase_stock) |
| Add/edit customers | ✓ | `can_manage_customers` |
| View all sales | ✓ | `can_view_all_sales`, else only own `employee_id` |
| Manage products + stock + restock + adjust | ✓ | `can_manage_inventory`; stock quantity itself only changes via `purchase_stock` / `adjust_stock` / `create_sale` / `void_sale`, never direct table update |
| Manage services | ✓ | ✗ |
| View costs / margins | ✓ | `can_view_costs` |
| Reports + profit + expenses view | ✓ | `can_view_reports`, still no restricted fields |
| Employee admin | ✓ | ✗ (no creating owner, no editing self permissions, no escalation) |
| Shop settings, receipt numbering, currency, timezone | ✓ | ✗ |
| Audit log | ✓ | ✗ |
| Notifications | own + shop notifications per RLS/audience; preferences for self | own preferences for self |
| Sync health | ✓ | own errors |
| Backup / restore (cloud restore) | ✓ | restricted in app; cloud always preserves data |

## Employee creation

Employees are created only by an active owner. The ordinary onboarding flow is
a secure `employee_invitations` record + permissions; the invited employee signs
in with their own verified Google account and calls `claim_invitation`. Server
checks invitation id, pending/unexpired status, matching verified email, tenant,
and hard-codes `role=employee`. Pending invitations can be revoked; accepted
employees can be disabled or permission-adjusted. A legacy secure
`admin-create-employee` Edge Function remains for separate admin integrations;
it is not shown in ordinary employee onboarding.

You cannot create or promote an `owner`, insert profiles for other tenants,
accept an invitation for another email, reuse/re-claim an invitation, set your own
permissions, or have an invited employee accidentally `bootstrap_business`.
Disabling an employee sets `active = false`; history stays.

## What employees can never do

- Delete anything, or alter historical sales/payments/expenses; voids only,
  with reason + audit.
- Change `role`, `business_id`, ownership, permission flags.
- Change shop financial settings (currency, receipt prefix, owner credentials).
- Reach `service_role`; it is not in the app. Only server Edge Functions hold it.
- Access other shops (`business_id` checks + RLS).
