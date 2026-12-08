/* Employee invitation tests on real PostgreSQL. */
const { PGlite } = require('@electric-sql/pglite');
const fs = require('fs');
const path = require('path');

const MIGRATIONS = path.resolve(__dirname, '../migrations');
const OWNER = '11111111-1111-4111-8111-111111111111';
const EMP = '22222222-2222-4222-8222-222222222222';
const OTHER = '33333333-3333-4333-8333-333333333333';

let checks = 0; let failures = 0;
function ok(cond, label) { checks++; if (cond) console.log(`  ✓ ${label}`); else { failures++; console.error(`  ✗ ${label}`); } }
async function fails(db, sql, params, label) { checks++; try { await db.query(sql, params); failures++; console.error(`  ✗ ${label}: no error`); } catch (e) { console.log(`  ✓ ${label} (${e.message.split('\n')[0].slice(0, 65)})`); } }
async function scalar(db, sql, params) { const r = await db.query(sql, params); return Object.values(r.rows[0])[0]; }

async function as(db, user, email, fn, extraClaims = {}) {
  await db.exec(`reset role; set request.jwt.claims = '${JSON.stringify({ sub: user, role: 'authenticated', email, ...extraClaims })}'; set role authenticated;`);
  try { return await fn(); } finally { await db.exec('reset role;'); }
}

(async () => {
  const db = await PGlite.create();
  await db.exec(`
    create role anon nologin; create role authenticated nologin; create role service_role nologin;
    create schema auth; create table auth.users (id uuid primary key, email text unique, raw_user_meta_data jsonb default '{}', created_at timestamptz default now(), email_confirmed_at timestamptz default now());
    create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claims', true)::jsonb->>'sub','')::uuid $$;
    create publication supabase_realtime;
    insert into auth.users (id,email,raw_user_meta_data) values
      ('${OWNER}','owner@shop.qa','{}'::jsonb), ('${EMP}','ali@shop.qa','{"full_name":"Ali"}'::jsonb), ('${OTHER}','noor@shop.qa','{}'::jsonb);
  `);
  for (const f of fs.readdirSync(MIGRATIONS).filter(f => f.endsWith('.sql')).sort()) await db.exec(fs.readFileSync(path.join(MIGRATIONS, f), 'utf8'));

  let invitation;
  await as(db, OWNER, 'owner@shop.qa', async () => {
    await db.query(`select bootstrap_business('Doha Tyre','Owner')`);
    const r = await db.query(`select * from create_employee_invitation(
      p_id => 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'::uuid,
      p_email => 'ALI@shop.qa', p_full_name => 'Ali Mechanic', p_can_manage_inventory => true,
      p_can_apply_discount => true, p_max_discount_percent => 5)`);
    invitation = r.rows[0];
    ok(invitation.email === 'ali@shop.qa', 'invitation email normalized');
    ok(invitation.status === 'pending', 'invitation pending');
    ok(invitation.role !== 'owner', 'no role field / cannot grant owner');
    const list = await db.query(`select * from list_employee_invitations()`);
    ok(list.rows.length === 1, 'owner can list invitations');
  });

  await as(db, EMP, 'ali@shop.qa', async () => {
  await fails(db, `select create_employee_invitation(p_id => gen_random_uuid(), p_email => 'x@x.com')`, [], 'employee without profile cannot invite');
});

  await as(db, OTHER, 'noor@shop.qa', async () => {
    await fails(db, `select claim_invitation($1::uuid, 'Noor')`, [invitation.id], 'other Google account cannot claim');
    await fails(db, `select create_employee_invitation(p_id => gen_random_uuid(), p_email => 'x@x.com')`, [], 'ordinary caller cannot create invitation before membership');
  });

  // Invited employee cannot accidentally bootstrap a separate shop.
  await as(db, EMP, 'ali@shop.qa', async () => {
    await fails(db, `select bootstrap_business('Rogue Shop','Ali')`, [], 'invited employee cannot create separate shop');
    const claimed = await db.query(`select * from claim_invitation($1::uuid, 'Ali Mechanic')`, [invitation.id]);
    const p = claimed.rows[0];
    ok(p.role === 'employee', 'claimed profile hard-coded employee');
    ok(p.business_id === (await db.query(`select business_id from profiles where id='${OWNER}'`)).rows[0].business_id, 'connected to existing business');
    ok(p.can_manage_inventory === true, 'granted permission applied');
    ok(p.can_apply_discount === true && p.max_discount_percent === 5, 'discount grant applied');
    ok(p.can_view_reports === false, 'ungranted permission remains false');
    await fails(db, `update profiles set role='owner' where id='${EMP}'`, [], 'employee cannot promote self');
    await fails(db, `update profiles set can_manage_inventory=true, can_view_reports=true where id='${EMP}'`, [], 'employee cannot alter permissions');
    await fails(db, `select claim_invitation($1::uuid, 'Ali')`, [invitation.id], 'invitation cannot be claimed twice');
  });

  // Re-inviting an already-member account is blocked.
  await as(db, OWNER, 'owner@shop.qa', async () => {
    await fails(db, `select create_employee_invitation(p_id => gen_random_uuid(), p_email => 'ali@shop.qa')`, [], 'cannot re-invite existing member');
  });
})().catch(e => { console.error(e); process.exit(1); }).finally(async () => { console.log(`${checks} checks, ${failures} failures`); process.exit(failures ? 1 : 0); });
