// Local, throwaway Supabase-compatible environment used to validate migrations.
const { PGlite } = require('@electric-sql/pglite');
const fs = require('fs');
const path = require('path');

const MIGRATIONS = path.resolve(__dirname, '../migrations');

async function main() {
  const db = await PGlite.create();
  await db.exec(`
    create role anon nologin;
    create role authenticated nologin;
    create role service_role nologin;
    create schema if not exists auth;
    create table if not exists auth.users (id uuid primary key, email text unique, created_at timestamptz default now());
    create or replace function auth.uid() returns uuid
      language sql stable as $$
        select nullif(current_setting('request.jwt.claims', true)::jsonb->>'sub', '')::uuid
      $$;
    create or replace function auth.role() returns text
      language sql stable as $$
        select coalesce(current_setting('request.jwt.claims', true)::jsonb->>'role', 'authenticated')
      $$;
    create publication supabase_realtime;
  `);
  const files = fs.readdirSync(MIGRATIONS).filter(f => f.endsWith('.sql')).sort();
  for (const f of files) {
    process.stdout.write(`→ ${f} ... `);
    try {
      await db.exec(fs.readFileSync(path.join(MIGRATIONS, f), 'utf8'));
      console.log('ok');
    } catch (e) {
      console.log('FAILED');
      console.error(e.message);
      process.exitCode = 1;
      return;
    }
  }
  const r = await db.query("select proname from pg_proc where pronamespace = 'public'::regnamespace order by 1");
  console.log('functions:', r.rows.map(x => x.proname).join(', '));
  await db.close();
}

main().catch(e => { console.error(e); process.exit(1); });
