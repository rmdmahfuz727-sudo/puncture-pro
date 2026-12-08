# Accounting rules

## Money

- Integer minor units (fils/cents): Postgres `bigint`, Kotlin `Long`, JS safe
  integer. `Money.toMinor`/`Money.format` convert user input with `BigDecimal`
  `HALF_UP`, never `Double`.
- No rounding of money in reports; all totals derive from integer rows.
- Discounts are `bigint` minor units applied per sale (not percentage floats in
  money math); permission caps are integer percents checked server-side.

## Recognition

- **Revenue** = `sum(sales.total)` for non-voided sales created in the period.
  Revenue is recognised at sale time, whether paid, partial or unpaid.
- **Outstanding debts** = `sum(sales.balance)` for non-voided sales with
  `balance > 0`. Not cash; never added to collected totals.
- **Cash / card / digital / bank / other** = payments (`payments.amount`,
  `voided = false`) on non-voided sales, in period, split by `method`. `card`
  and `digital` are **not** cash. Total sales ≠ total collected when there are
  debts.
- **Partial payments** are individual `payments` rows. `sales.amount_paid` is a
  derived cache; `sales.balance = total - amount_paid`. Retrying a payment
  request with the same UUID returns the existing row; it can't double-count.
- **COGS** = `sum(sale_items.unit_cost * sale_items.qty)` for non-voided sales
  in period, snapshotted at sale time. Later cost changes don't rewrite history.
- **Operating expenses** = non-voided, non-capitalized `expenses.amount` dated
  in period. `inventory_purchase` expenses created by `purchase_stock` are
  `capitalized = true` and **excluded from operating expenses**; buying stock
  moves money but doesn't reduce profit until the stock is sold as COGS.
- **Gross profit** = revenue − COGS.
- **Net profit** = revenue − COGS − operating expenses. Purchases of stock are
  not counted twice (not expense + COGS); outstanding debts are not counted;
  voided sales/payments/expenses are excluded; payment timing does not change
  revenue recognition.

## Stock

- `purchase_stock` adds quantity; `cost_price` becomes **weighted-average**;
  `inventory_movements.kind = purchase`; capitalized expense `inventory_purchase`
  records cash out; idempotent on `p_id`.
- `create_sale` locks product rows, rejects insufficient stock, decrements
  quantity, inserts `kind = sale` movement with `unit_cost` snapshot.
- `adjust_stock` (+/−, reason, idempotent on `p_id`); cannot go below zero;
  `inventory_movements.kind = adjustment`.
- `void_sale` restores quantity for product lines, inserts `kind = void`
  movement, requires all payments voided first, excludes sale from revenue/COGS.
- Stock purchases can't be voided; service lines don't touch stock.

## Corrections

- `void_payment(payment_id, reason)` — flips `voided`, recomputes
  `amount_paid`/`balance`/`status`, keeps row + audit. Reason required.
- `void_payment`, `void_sale`, `void_expense`, `create_*`, `record_payment`,
  `purchase_stock`, `adjust_stock` all write `audit_logs`.
- **Employees** can sell, take payments, manage authorized stock/customers,
  record permitted expenses; **cannot** delete anything, edit historical
  transactions, view restricted costs/reports, change financial settings, void
  payments/sales/expenses or void sales unless granted; voiding a sale is
  owner-only. Server rejects anything the UI doesn't.

## Sample invariants (tested)

- Partial payment leaves `balance`, `status = partial`; balance payment clears
  it; overpayment rejected; void payment restores balance; void sale restores
  stock; retry creates no duplicates; revenue unaffected by payment splits;
  outstanding reduces on payment; expense ≠ stock purchase; COGS uses sale-time
  cost; net = gross − operating; tenant isolation; permission denial.
