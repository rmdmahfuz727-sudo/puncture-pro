-- ============================================================================
-- Google authentication + employee invitations
--
-- Google verifies *who* a person is. Puncture Pro verifies *which shop* they
-- belong to and *which permissions* they hold. Employees can never create or
-- escalate their own membership.
-- ============================================================================

create table if not exists employee_invitations (
  id                     uuid primary key default gen_random_uuid(),
  business_id            uuid not null references businesses(id) on delete cascade,
  email                  text not null check (char_length(btrim(email)) between 3 and 320 and position('@' in email) > 1),
  full_name              text check (full_name is null or char_length(btrim(full_name)) between 1 and 80),
  phone                  text,
  job_title              text,
  invited_by             uuid references profiles(id) on delete set null,
  status                 text not null default 'pending' check (status in ('pending','accepted','revoked','expired')),
  expires_at             timestamptz not null default (now() + interval '14 days'),
  accepted_at            timestamptz,
  accepted_profile_id    uuid references profiles(id) on delete set null,
  revoked_at             timestamptz,
  created_at             timestamptz not null default now(),
  updated_at             timestamptz not null default now(),

  can_view_reports       boolean not null default false,
  can_view_all_sales     boolean not null default true,
  can_void_payment       boolean not null default false,
  can_record_expense     boolean not null default true,
  can_manage_inventory   boolean not null default false,
  can_manage_customers   boolean not null default true,
  can_apply_discount     boolean not null default false,
  max_discount_percent   integer not null default 0 check (max_discount_percent between 0 and 100),
  can_view_costs         boolean not null default false
);

create index if not exists employee_invitations_business_idx on employee_invitations (business_id, created_at desc);
create index if not exists employee_invitations_email_idx on employee_invitations (lower(email));
create unique index if not exists employee_invitations_pending_email_idx
  on employee_invitations (business_id, lower(email)) where status = 'pending';

drop trigger if exists trg_employee_invitations_updated on employee_invitations;
create trigger trg_employee_invitations_updated before update on employee_invitations
for each row execute function set_updated_at();

alter table employee_invitations enable row level security;
-- No direct client grants: only owner-only SECURITY DEFINER RPCs expose invitations.
revoke all on table employee_invitations from anon, authenticated;

-- ---------------------------------------------------------------------------
-- Owner creates a securely verified employee invitation.
-- The invitation id itself is a high-entropy, single-purpose capability. It is
-- checked against BOTH invitation + the Google account's verified email.
-- ---------------------------------------------------------------------------
create or replace function public.create_employee_invitation(
  p_id uuid,
  p_email text,
  p_full_name text default null,
  p_phone text default null,
  p_job_title text default null,
  p_can_view_reports boolean default false,
  p_can_view_all_sales boolean default true,
  p_can_void_payment boolean default false,
  p_can_record_expense boolean default true,
  p_can_manage_inventory boolean default false,
  p_can_manage_customers boolean default true,
  p_can_apply_discount boolean default false,
  p_max_discount_percent integer default 0,
  p_can_view_costs boolean default false
) returns employee_invitations
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_owner profiles;
  v_invitation employee_invitations;
  v_email text := lower(btrim(coalesce(p_email, '')));
begin
  select * into v_owner from profiles where id = auth.uid() and active;
  if not found or v_owner.role <> 'owner' then raise exception 'not_allowed' using errcode='42501'; end if;
  if v_email = '' or position('@' in v_email) <= 1 or char_length(v_email) > 320 then
    raise exception 'invalid_email' using errcode='22023';
  end if;
  if p_max_discount_percent is not null and (p_max_discount_percent < 0 or p_max_discount_percent > 100) then
    raise exception 'invalid_discount_limit' using errcode='22023';
  end if;
  if exists (
    select 1 from profiles p join auth.users u on u.id = p.id
     where p.business_id = v_owner.business_id and lower(u.email) = v_email
  ) then raise exception 'employee_already_member' using errcode='23505'; end if;

  update employee_invitations set status = 'expired'
   where business_id = v_owner.business_id and lower(email) = v_email
     and status = 'pending' and expires_at <= now();
  -- Replacing a still-pending invite with a fresh high-entropy id keeps one active link per email.
  update employee_invitations set status = 'revoked', revoked_at = now()
   where business_id = v_owner.business_id and lower(email) = v_email and status = 'pending';

  insert into employee_invitations (
    id, business_id, email, full_name, phone, job_title, invited_by,
    can_view_reports, can_view_all_sales, can_void_payment, can_record_expense,
    can_manage_inventory, can_manage_customers, can_apply_discount,
    max_discount_percent, can_view_costs
  ) values (
    coalesce(p_id, gen_random_uuid()), v_owner.business_id, v_email,
    nullif(btrim(coalesce(p_full_name, '')), ''), nullif(btrim(coalesce(p_phone, '')), ''),
    nullif(btrim(coalesce(p_job_title, '')), ''), auth.uid(),
    coalesce(p_can_view_reports, false), coalesce(p_can_view_all_sales, true),
    coalesce(p_can_void_payment, false), coalesce(p_can_record_expense, true),
    coalesce(p_can_manage_inventory, false), coalesce(p_can_manage_customers, true),
    coalesce(p_can_apply_discount, false), coalesce(p_max_discount_percent, 0),
    coalesce(p_can_view_costs, false)
  ) returning * into v_invitation;

  insert into audit_logs (business_id, actor_id, actor_name, action, entity, entity_id, summary, after_data)
  values (v_owner.business_id, auth.uid(), v_owner.full_name, 'CREATE', 'employee_invitations', v_invitation.id::text,
          'Employee invitation for ' || v_email, to_jsonb(v_invitation)::text);
  return v_invitation;
end $$;

grant execute on function public.create_employee_invitation(
  uuid, text, text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, boolean, integer, boolean
) to authenticated;

-- ---------------------------------------------------------------------------
-- Owner can list invitations (no other employees can enumerate teammates' invites).
-- ---------------------------------------------------------------------------
create or replace function public.list_employee_invitations()
returns setof employee_invitations
language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare v_owner profiles;
begin
  select * into v_owner from profiles where id = auth.uid() and active;
  if not found or v_owner.role <> 'owner' then raise exception 'not_allowed' using errcode='42501'; end if;
  return query
    select * from employee_invitations
     where business_id = v_owner.business_id
     order by created_at desc
     limit 100;
end $$;

grant execute on function public.list_employee_invitations() to authenticated;

-- ---------------------------------------------------------------------------
-- Owner revokes a pending invitation. Revoking access for an accepted employee
-- is admin_update_employee(p_profile_id, p_active => false).
-- ---------------------------------------------------------------------------
create or replace function public.revoke_employee_invitation(p_invitation_id uuid)
returns employee_invitations
language plpgsql security definer set search_path = public, pg_temp
as $$
declare v_owner profiles; v_invitation employee_invitations;
begin
  select * into v_owner from profiles where id = auth.uid() and active;
  if not found or v_owner.role <> 'owner' then raise exception 'not_allowed' using errcode='42501'; end if;
  select * into v_invitation from employee_invitations
   where id = p_invitation_id and business_id = v_owner.business_id for update;
  if not found then raise exception 'invitation_not_found' using errcode='22023'; end if;
  if v_invitation.status = 'accepted' then raise exception 'invitation_already_accepted' using errcode='22023'; end if;
  update employee_invitations set status = 'revoked', revoked_at = now()
   where id = v_invitation.id returning * into v_invitation;
  insert into audit_logs (business_id, actor_id, actor_name, action, entity, entity_id, summary, after_data)
  values (v_owner.business_id, auth.uid(), v_owner.full_name, 'REVOKE', 'employee_invitations', v_invitation.id::text,
          'Invitation revoked for ' || v_invitation.email, to_jsonb(v_invitation)::text);
  return v_invitation;
end $$;

grant execute on function public.revoke_employee_invitation(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- Claim an invitation after GOOGLE + SUPABASE authentication.
-- Caller identity comes from auth.uid(), never from a client-sent email.
-- Verified Google/Supabase account email must match invitation email.
-- Profile insertion hard-codes role='employee'; no privilege fields can be
-- chosen by the employee.
-- ---------------------------------------------------------------------------
create or replace function public.claim_invitation(
  p_invitation_id uuid,
  p_full_name text default null
) returns profiles
language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  v_uid uuid := auth.uid();
  v_email text;
  v_invitation employee_invitations;
  v_profile profiles;
  v_full_name text;
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode='42501'; end if;
  if exists (select 1 from profiles where id = v_uid) then
    raise exception 'profile_already_exists' using errcode='23505';
  end if;

  select lower(btrim(coalesce(u.email, '')))
    into v_email
    from auth.users u
   where u.id = v_uid
     and u.email_confirmed_at is not null;
  if coalesce(v_email, '') = '' then raise exception 'verified_email_required' using errcode='42501'; end if;

  select * into v_invitation from employee_invitations
   where id = p_invitation_id for update;
  if not found then raise exception 'invitation_not_found' using errcode='22023'; end if;
  if v_invitation.status <> 'pending' then raise exception 'invitation_not_pending' using errcode='42501'; end if;
  if v_invitation.expires_at <= now() then
    update employee_invitations set status='expired' where id = v_invitation.id;
    raise exception 'invitation_expired' using errcode='42501';
  end if;
  if lower(v_invitation.email) <> v_email then raise exception 'invitation_email_mismatch' using errcode='42501'; end if;

  v_full_name := coalesce(
    nullif(btrim(coalesce(p_full_name, '')), ''),
    v_invitation.full_name,
    nullif(btrim(coalesce((select raw_user_meta_data->>'full_name' from auth.users where id = v_uid), '')), ''),
    nullif(btrim(coalesce((select raw_user_meta_data->>'name' from auth.users where id = v_uid), '')), ''),
    split_part(v_email, '@', 1)
  );

  insert into profiles (
    id, business_id, full_name, role, active, phone, job_title,
    can_view_reports, can_view_all_sales, can_void_payment, can_record_expense,
    can_manage_inventory, can_manage_customers, can_apply_discount,
    max_discount_percent, can_view_costs
  ) values (
    v_uid, v_invitation.business_id, left(v_full_name, 80), 'employee', true,
    v_invitation.phone, v_invitation.job_title,
    v_invitation.can_view_reports, v_invitation.can_view_all_sales, v_invitation.can_void_payment,
    v_invitation.can_record_expense, v_invitation.can_manage_inventory, v_invitation.can_manage_customers,
    v_invitation.can_apply_discount, v_invitation.max_discount_percent, v_invitation.can_view_costs
  ) returning * into v_profile;

  update employee_invitations
     set status = 'accepted', accepted_at = now(), accepted_profile_id = v_uid
   where id = v_invitation.id;

  insert into audit_logs (business_id, actor_id, actor_name, action, entity, entity_id, summary, after_data)
  values (v_invitation.business_id, v_uid, v_profile.full_name, 'CLAIM', 'employee_invitations', v_invitation.id::text,
          'Employee joined ' || v_invitation.email, to_jsonb(v_profile)::text);
  return v_profile;
end $$;

grant execute on function public.claim_invitation(uuid, text) to authenticated;

-- Realtime for team + invitation updates remains limited by RLS; invitation data
-- itself is exposed only through owner RPCs.
do $$ begin
  alter publication supabase_realtime add table employee_invitations;
exception when duplicate_object then null; end $$;
