/* eslint-disable */
// Real PostgreSQL (PGlite) test suite for Puncture Pro accounting + RLS.
// Run: npm test
const { PGlite } = require('@electric-sql/pglite');
const fs = require('fs');
const path = require('path');

const MIGRATIONS = path.resolve(__dirname, '../migrations');

const OWNER = '11111111-1111-4111-8111-111111111111';
const OWNER2 = '22222222-2222-4222-8222-222222222222';
const EMP = '33333333-3333-4333-8333-333333333333';
const EMP2 = '44444444-4444-4444-8444-444444444444';
const SALE1 = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1';
const SALE2 = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2';
const SALE3 = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa3';
const PAY1 = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1';
const PAY2 = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb2';
const PAY3 = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb3';
const TYRE = 'cccccccc-cccc-4ccc-8ccc-ccccccccccc1';
const TUBE = 'cccccccc-cccc-4ccc-8ccc-ccccccccccc2';
const SERVICE = 'dddddddd-dddd-4ddd-8ddd-ddddddddddd1';
const PURCHASE = 'eeeeeeee-eeee-4eee-8eee-eeeeeeeeeee1';
const EXPENSE = 'ffffffff-ffff-4fff-8fff-fffffffffff1';

let failures = 0;
let checks = 0;
function eq(actual, expected, label) {
  checks++;
  const a = typeof actual === 'bigint' ? Number(actual) : actual;
  if (String(a) !== String(expected)) {
    failures++;
    console.error(`  ✗ ${label}: expected ${expected}, got ${a}`);
  } else {
    console.log(`  ✓ ${label} = ${a}`);
  }
}
function ok(cond, label) {
  eq(cond ? 'yes' : 'no', 'yes', label);
}
async function fails(db, sql, label, params) {
  checks++;
  try {
    await db.query(sql, params);
    failures++;
    console.error(`  ✗ ${label}: expected an error, none raised`);
  } catch (e) {
    const msg = e.message.split('\n')[0];
    console.log(`  ✓ ${label} (${msg.slice(0, 70)})`);
  }
}
async function asFails(db, userId, sql, label, params) {
  await db.exec(`reset role; set request.jwt.claims = '${JSON.stringify({ sub: userId, role: 'authenticated' })}'; set role authenticated;`);
  try {
    await fails(db, sql, label, params);
  } finally {
    await db.exec('reset role;');
  }
}
async function one(db, sql, params) {
  const r = await db.query(sql, params);
  return r.rows[0];
}
async function scalar(db, sql, params) {
  const r = await one(db, sql, params);
  return Object.values(r)[0];
}
async function as(db, userId, fn) {
  await db.exec(`reset role; set request.jwt.claims = '${JSON.stringify({ sub: userId, role: 'authenticated' })}'; set role authenticated;`);
  try {
    return await fn();
  } finally {
    await db.exec('reset role;');
  }
}

(async () => {
  const db = await PGlite.create();
  await db.exec(`
    create role anon nologin;
    create role authenticated nologin;
    create role service_role nologin;
    create schema auth;
    create table auth.users (id uuid primary key, email text unique, created_at timestamptz default now());
    create function auth.uid() returns uuid language sql stable as $$
      select nullif(current_setting('request.jwt.claims', true)::jsonb->>'sub', '')::uuid $$;
    create publication supabase_realtime;
    insert into auth.users (id, email) values
      ('${OWNER}', 'owner@shop.qa'), ('${OWNER2}', 'owner2@shop.qa'),
      ('${EMP}', 'ali@shop.qa'), ('${EMP2}', 'noor@shop.qa');
  `);
  for (const f of fs.readdirSync(MIGRATIONS).filter(f => f.endsWith('.sql')).sort()) {
    await db.exec(fs.readFileSync(path.join(MIGRATIONS, f), 'utf8'));
  }

  console.log('\n— Bootstrap & tenant setup');
  const biz = await as(db, OWNER, async () => {
    const r = await db.query(`select * from bootstrap_business('Doha Tyre Works', 'Hassan Owner', 'QAR', 'Asia/Qatar')`);
    return r.rows[0];
  });
  eq(!!biz.id, true, 'business created');
  eq(biz.owner_id, OWNER, 'owner id bound');
  eq(await scalar(db, `select count(*) from services where business_id = $1`, [biz.id]), 8, '8 default services');
  eq(await scalar(db, `select role::text from profiles where id = $1`, [OWNER]), 'owner', 'owner profile role');

  // Service is created by bootstrap; use its known price (15.00 QAR).
  const svc = await one(db, `select * from services order by sort_order limit 1`);
  const serviceId = svc.id;

  await db.exec(`
    insert into profiles (id, business_id, full_name, role, can_view_all_sales, can_apply_discount)
    values ('${EMP}', '${biz.id}', 'Ali Mechanic', 'employee', true, false),
           ('${EMP2}', '${biz.id}', 'Noor Cashier', 'employee', false, false);
  `);

  console.log('\n— Catalog & stock');
  await as(db, OWNER, async () => {
    await db.query(`insert into products (id, business_id, name, sku, category, cost_price, sell_price, stock_qty, low_stock_threshold)
      values ($1, $2, 'Tyre 195/65 R15', 'TY-195', 'tyres', 12000, 18000, 10, 3)`, [TYRE, biz.id]);
    await db.query(`insert into products (id, business_id, name, sku, category, cost_price, sell_price, stock_qty, low_stock_threshold)
      values ($1, $2, 'Inner tube 15in', 'TB-15', 'tubes', 1500, 2500, 20, 5)`, [TUBE, biz.id]);
  });
  eq(await scalar(db, `select stock_qty from products where id = $1`, [TYRE]), 10, 'tyre stock seeded');
  ok(await scalar(db, `select count(*) from audit_logs where entity = 'products'`) > 0, 'product writes audited');

  console.log('\n— Employee cannot escalate or corrupt money directly');
  await asFails(db, EMP, `update products set stock_qty = 999 where id = '${TYRE}'`, 'direct stock edit blocked');
  await asFails(db, EMP, `insert into payments (business_id, sale_id, amount) values ('${biz.id}', '${SALE1}', 100)`, 'direct payment insert blocked');
  await asFails(db, EMP, `insert into sales (business_id, total) values ('${biz.id}', 100)`, 'direct sale insert blocked');
  await as(db, EMP, async () => {
    await fails(db, `update businesses set owner_id = '${EMP}'`, 'business owner cannot be changed');
    await fails(db, `update profiles set can_apply_discount = true where id = '${EMP}'`, 'employee cannot grant self permissions');
    await fails(db, `select admin_update_employee('${EMP}', null, null, null, null, true)`, 'employee cannot call admin RPC');
  });

  console.log('\n— Sale 1: service + product, partial cash payment');
  const s1 = await as(db, EMP, async () => {
    const r = await db.query(`select * from create_sale(
      p_id => $1::uuid,
      p_items => $2::jsonb,
      p_discount => 0,
      p_payment_method => 'cash',
      p_amount_paid => 10000,
      p_payment_id => $3::uuid
    )`, [SALE1, JSON.stringify([
      { kind: 'service', item_id: serviceId, qty: 1 },
      { kind: 'product', item_id: TYRE, qty: 1 }
    ]), PAY1]);
    return r.rows[0];
  });
  eq(s1.subtotal, 19500, 'sale1 subtotal');
  eq(s1.total, 19500, 'sale1 total');
  eq(s1.amount_paid, 10000, 'sale1 paid');
  eq(s1.balance, 9500, 'sale1 balance');
  eq(s1.status, 'partial', 'sale1 status');
  eq(s1.cost_total, 12000, 'sale1 COGS');
  ok(/^INV\d{6}$/.test(s1.receipt_no), 'receipt number generated');
  eq(await scalar(db, `select stock_qty from products where id = $1`, [TYRE]), 9, 'tyre stock decremented');

  // Idempotent retry must not double-decrement stock or create a second payment.
  await as(db, EMP, async () => {
    await db.query(`select * from create_sale(p_id => $1::uuid, p_items => $2::jsonb, p_amount_paid => 10000, p_payment_id => $3::uuid)`,
      [SALE1, JSON.stringify([{ kind: 'service', item_id: serviceId, qty: 1 }, { kind: 'product', item_id: TYRE, qty: 1 }]), PAY1]);
  });
  eq(await scalar(db, `select stock_qty from products where id = $1`, [TYRE]), 9, 'retry did not decrement twice');
  eq(await scalar(db, `select count(*) from payments where sale_id = $1`, [SALE1]), 1, 'retry did not duplicate payment');

  console.log('\n— Discount guardrails');
  await as(db, EMP, async () => {
    await fails(db, `select create_sale(p_id => gen_random_uuid(), p_items => $1::jsonb, p_discount => 100)`,
      'employee without discount permission rejected',
      [JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 1 }])]);
    await fails(db, `select create_sale(p_id => gen_random_uuid(), p_items => $1::jsonb)`,
      'price override rejected',
      [JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 1, unit_price: 1 }])]);
  });
  // Owner grants 10% discount permission through the audited RPC.
  await as(db, OWNER, async () => {
    await db.query(`select admin_update_employee(p_profile_id => $1, p_can_apply_discount => true, p_max_discount_percent => 10)`, [EMP]);
  });
  await as(db, EMP, async () => {
    await fails(db, `select create_sale(p_id => gen_random_uuid(), p_items => $1::jsonb, p_discount => 600)`,
      'discount above granted limit rejected',
      [JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 2 }])]);
    const r = await db.query(`select * from create_sale(p_id => gen_random_uuid(), p_items => $1::jsonb, p_discount => 250, p_amount_paid => 0)`,
      [JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 1 }])]);
    eq(r.rows[0].total, 2250, '10% discount applied');
  });

  console.log('\n— Sale 2 + payments ledger');
  const s2 = await as(db, EMP, async () => {
    const r = await db.query(`select * from create_sale(p_id => $1::uuid, p_items => $2::jsonb, p_payment_method => 'card', p_amount_paid => 5000, p_payment_id => $3::uuid)`,
      [SALE2, JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 2 }]), PAY2]);
    return r.rows[0];
  });
  eq(s2.status, 'paid', 'sale2 fully paid');
  eq(await scalar(db, `select stock_qty from products where id = $1`, [TUBE]), 17, 'tube stock after 2 + 1 sold');

  await as(db, EMP, async () => {
    await fails(db, `select record_payment(p_id => gen_random_uuid(), p_sale_id => '${SALE1}', p_amount => 10000)`, 'overpayment rejected');
    const p = await db.query(`select * from record_payment(p_id => $1::uuid, p_sale_id => $2::uuid, p_amount => 9500)`, [PAY3, SALE1]);
    eq(p.rows[0].amount, 9500, 'balance payment recorded');
  });
  eq(await scalar(db, `select status::text from sales where id = $1`, [SALE1]), 'paid', 'sale1 now paid');

  console.log('\n— Expense + stock purchase (capitalized)');
  await as(db, EMP, async () => {
    const e = await db.query(`select * from create_expense(p_id => $1::uuid, p_category => 'rent', p_amount => 30000, p_description => 'December rent')`, [EXPENSE]);
    eq(e.rows[0].amount, 30000, 'expense recorded');
    await fails(db, `select create_expense(p_id => gen_random_uuid(), p_category => 'inventory_purchase', p_amount => 100)`, 'inventory purchase must use purchase_stock');
  });
  await as(db, OWNER, async () => {
    const p = await db.query(`select * from purchase_stock(p_id => $1::uuid, p_product_id => $2::uuid, p_qty => 5, p_unit_cost => 12500)`, [PURCHASE, TYRE]);
    eq(p.rows[0].stock_qty, 14, 'stock purchase adds 5');
    eq(p.rows[0].cost_price, 12179, 'weighted average cost');
  });
  eq(await scalar(db, `select capitalized from expenses where id = $1`, [PURCHASE]), true, 'stock purchase is capitalized');

  console.log('\n— Void rules');
  await as(db, OWNER, async () => {
    await fails(db, `select void_sale('${SALE1}', 'mistake')`, 'cannot void sale with live payments');
    const v = await db.query(`select * from void_payment('${PAY3}', 'cashier error')`);
    eq(v.rows[0].voided, true, 'payment voided (row retained)');
  });
  eq(await scalar(db, `select balance from sales where id = $1`, [SALE1]), 9500, 'balance restored after void');
  eq(await scalar(db, `select count(*) from payments where id = $1`, [PAY3]), 1, 'void keeps the payment record');
  await as(db, OWNER, async () => {
    const p = await db.query(`select * from record_payment(p_id => $1::uuid, p_sale_id => $2::uuid, p_amount => 9500, p_method => 'cash')`,
      ['bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb4', SALE1]);
    eq(p.rows[0].amount, 9500, 'debt collected again');
  });

  console.log('\n— Void sale restores stock and is excluded from revenue');
  const s3 = await as(db, EMP, async () => {
    const r = await db.query(`select * from create_sale(p_id => $1::uuid, p_items => $2::jsonb)`,
      [SALE3, JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 1 }])]);
    return r.rows[0];
  });
  const tubeAfterSale3 = await scalar(db, `select stock_qty from products where id = $1`, [TUBE]);
  await as(db, OWNER, async () => {
    await db.query(`select void_sale('${SALE3}', 'test void')`);
  });
  eq(await scalar(db, `select stock_qty from products where id = $1`, [TUBE]), tubeAfterSale3 + 1, 'void sale restores stock');

  console.log('\n— Dashboard accounting');
  const summary = await as(db, OWNER, async () => {
    const r = await db.query(`select dashboard_summary(now() - interval '1 day', now() + interval '1 day') as s`);
    return r.rows[0].s;
  });
  eq(summary.totals.sales, 26750, 'revenue excludes voided sale'); // 19500 + 5000 + 2250
  eq(summary.totals.collected, 24500, 'collected = cash+captured payments');
  eq(summary.totals.cash, 19500, 'cash collected');
  eq(summary.totals.card, 5000, 'card collected');
  eq(summary.totals.cogs, 16500, 'COGS from cost snapshots');
  eq(summary.totals.expenses, 30000, 'operating expenses exclude capitalized stock');
  eq(summary.totals.gross_profit, 10250, 'gross profit');
  eq(summary.totals.net_profit, -19750, 'net profit');
  eq(summary.totals.outstanding, 2250, 'outstanding excludes collected sales');
  eq(summary.totals.services_qty, 1, 'services count');
  eq(summary.totals.products_qty, 4, 'products sold count (1 tyre + 3 tubes)');
  eq(summary.totals.transactions, 3, 'transactions in range');
  ok(summary.series.length >= 2, 'daily series returned');

  await asFails(db, EMP, `select dashboard_summary(now() - interval '1 day', now())`, 'employee cannot read owner dashboard');

  console.log('\n— Restricted sales visibility');
  await as(db, OWNER, async () => {
    await db.query(`select admin_update_employee(p_profile_id => $1, p_can_view_all_sales => false)`, [EMP2]);
  });
  await as(db, EMP2, async () => {
    eq(await scalar(db, `select count(*) from sales`), 0, 'employee with restricted view sees no other sales');
    eq(await scalar(db, `select count(*) from notifications`), 0, 'employee cannot read owner notifications');
    eq(await scalar(db, `select count(*) from audit_logs`), 0, 'employee cannot read the audit log');
  });
  await as(db, EMP, async () => {
    ok(await scalar(db, `select count(*) from sales`) >= 4, 'employee with view_all_sales sees all');
    eq(await scalar(db, `select count(*) from audit_logs`), 0, 'audit hidden even with sales access');
  });

  console.log('\n— Tenant isolation');
  await db.exec(`insert into auth.users (id, email) values ('55555555-5555-4555-8555-555555555555', 'other@shop.qa')`);
  const other = await as(db, '55555555-5555-4555-8555-555555555555', async () => {
    const r = await db.query(`select * from bootstrap_business('Other Tyres', 'Other Owner')`);
    return r.rows[0];
  });
  await as(db, '55555555-5555-4555-8555-555555555555', async () => {
    eq(await scalar(db, `select count(*) from products`), 0, 'other tenant sees no products');
    eq(await scalar(db, `select count(*) from sales`), 0, 'other tenant sees no sales');
    await fails(db, `select create_sale(p_id => gen_random_uuid(), p_items => $1::jsonb)`,
      'cannot sell another tenant product',
      [JSON.stringify([{ kind: 'product', item_id: TUBE, qty: 1 }])]);
    await fails(db, `select * from void_sale('${SALE1}', 'hijack')`, 'cannot void another tenant sale');
  });
  ok(other.id !== biz.id, 'separate workspaces');

  console.log(`\n${checks} checks, ${failures} failure(s)`);
  await db.close();
  process.exit(failures === 0 ? 0 : 1);
})().catch(e => { console.error(e); process.exit(1); });
