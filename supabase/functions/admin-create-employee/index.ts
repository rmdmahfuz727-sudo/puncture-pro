// admin-create-employee — owner-only employee provisioning.
// Secure boundary: the service-role key exists ONLY in this server function.
// Deploy: supabase functions deploy admin-create-employee
// Secrets: supabase secrets set SUPABASE_SERVICE_ROLE_KEY=...

import { createClient } from 'npm:@supabase/supabase-js@2';

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

const PERMISSION_KEYS = [
  'can_view_reports', 'can_view_all_sales', 'can_void_payment', 'can_record_expense', 'can_manage_inventory',
  'can_manage_customers', 'can_apply_discount', 'can_view_costs',
] as const;

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json' } });
}

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS });
  if (req.method !== 'POST') return json({ error: 'method_not_allowed' }, 405);

  try {
    const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
    const anonKey = Deno.env.get('SUPABASE_ANON_KEY')!;
    const serviceRoleKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
    if (!supabaseUrl || !anonKey || !serviceRoleKey) return json({ error: 'server_not_configured' }, 500);

    const authHeader = req.headers.get('Authorization') ?? '';
    const jwt = authHeader.replace(/^Bearer\s+/i, '');
    if (!jwt) return json({ error: 'not_authenticated' }, 401);

    // Verify the CALLER using their own session, not service role.
    const caller = createClient(supabaseUrl, anonKey, { global: { headers: { Authorization: `Bearer ${jwt}` } } });
    const { data: userData, error: userError } = await caller.auth.getUser();
    if (userError || !userData.user) return json({ error: 'not_authenticated' }, 401);
    const callerId = userData.user.id;

    const { data: callerProfile, error: profileError } = await caller
      .from('profiles').select('id, business_id, role, active').eq('id', callerId).maybeSingle();
    if (profileError) return json({ error: profileError.message }, 400);
    if (!callerProfile || callerProfile.role !== 'owner' || !callerProfile.active) return json({ error: 'not_allowed' }, 403);

    const body = await req.json().catch(() => ({}));
    const email = String(body.email ?? '').trim().toLowerCase();
    const password = String(body.password ?? '');
    const fullName = String(body.full_name ?? '').trim();
    const phone = body.phone ? String(body.phone).trim() : null;
    const jobTitle = body.job_title ? String(body.job_title).trim() : null;
    const permissionsIn = (body.permissions ?? {}) as Record<string, unknown>;

    if (!email || !email.includes('@')) return json({ error: 'invalid_email' }, 422);
    if (password.length < 8) return json({ error: 'password_too_short' }, 422);
    if (!fullName) return json({ error: 'name_required' }, 422);

    const permissions: Record<string, boolean> = {};
    for (const key of PERMISSION_KEYS) permissions[key] = permissionsIn[key] === true;
    const maxDiscountRaw = Number(permissionsIn.max_discount_percent ?? permissionsIn.maxDiscountPercent ?? 0);
    const maxDiscountPercent = Number.isFinite(maxDiscountRaw) ? Math.max(0, Math.min(100, Math.round(maxDiscountRaw))) : 0;

    const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { autoRefreshToken: false, persistSession: false } });

    // Create the auth account. Email pre-confirmed so a shop employee can sign in immediately;
    // shop-level authorization still comes from profiles.role + permission flags + RLS.
    const { data: created, error: createError } = await admin.auth.admin.createUser({
      email, password, email_confirm: true, user_metadata: { full_name: fullName },
    });
    if (createError || !created.user) return json({ error: createError?.message ?? 'create_failed' }, 422);

    const profileRow = {
      id: created.user.id,
      business_id: callerProfile.business_id,
      full_name: fullName,
      role: 'employee',
      phone, job_title: jobTitle,
      ...permissions,
      max_discount_percent: maxDiscountPercent,
    };

    const { data: inserted, error: insertError } = await admin.from('profiles').insert(profileRow).select().maybeSingle();
    if (insertError) {
      // Roll back the auth user so failed attempts can be retried cleanly.
      await admin.auth.admin.deleteUser(created.user.id).catch(() => undefined);
      return json({ error: insertError.message }, 422);
    }

    return json({ ok: true, profile: inserted, id: created.user.id });
  } catch (e) {
    return json({ error: e instanceof Error ? e.message : String(e) }, 500);
  }
});
