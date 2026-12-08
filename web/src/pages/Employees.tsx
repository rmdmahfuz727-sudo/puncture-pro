import { useState } from 'react';
import { supabase, initials } from '../lib/supabase';
import { useShop, type Profile } from '../shop';
import { useLoad } from './Dashboard';

interface PermDef { key: keyof Profile; serverKey: string; label: string; description: string }

const PERMISSIONS: PermDef[] = [
  { key: 'can_view_reports', serverKey: 'p_can_view_reports', label: 'View reports', description: 'Profit, reports, costs' },
  { key: 'can_view_all_sales', serverKey: 'p_can_view_all_sales', label: 'See all sales', description: 'Not just own transactions' },
  { key: 'can_void_payment', serverKey: 'p_can_void_payment', label: 'Void payments', description: 'Correct payments with reason' },
  { key: 'can_record_expense', serverKey: 'p_can_record_expense', label: 'Record expenses', description: 'Add operational expenses' },
  { key: 'can_manage_inventory', serverKey: 'p_can_manage_inventory', label: 'Manage inventory', description: 'Products, stock, restock' },
  { key: 'can_manage_customers', serverKey: 'p_can_manage_customers', label: 'Manage customers', description: 'Add and edit customers' },
  { key: 'can_apply_discount', serverKey: 'p_can_apply_discount', label: 'Apply discounts', description: 'Up to the cap below' },
  { key: 'can_view_costs', serverKey: 'p_can_view_costs', label: 'View costs', description: 'Cost prices and margins' },
];

export function EmployeesPage() {
  const { business, profile, refresh } = useShop();
  const [showCreate, setShowCreate] = useState(false);
  const [toast, setToast] = useState<{ text: string; error?: boolean } | null>(null);
  const isOwner = profile?.role === 'owner';

  const { data: team, reload } = useLoad<Profile[]>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('profiles').select('*').eq('business_id', business.id).order('role').order('full_name');
    return (data as Profile[]) ?? [];
  }, [business?.id], []);
  const [createdInvitationCode, setCreatedInvitationCode] = useState<string | null>(null);

  const { data: invitations, reload: reloadInvitations } = useLoad<Array<{ id: string; email: string; full_name: string | null; status: string; expires_at: string | null }>>(async () => {
    if (!supabase || !business || profile?.role !== 'owner') return [];
    const { data } = await supabase.rpc('list_employee_invitations');
    return (data as Array<{ id: string; email: string; full_name: string | null; status: string; expires_at: string | null }>) ?? [];
  }, [business?.id, profile?.role], []);

  function notify(text: string, error = false) { setToast({ text, error }); setTimeout(() => setToast(null), 3500); }

  async function update(profileId: string, patch: Record<string, unknown>) {
    const { error } = await supabase!.rpc('admin_update_employee', { p_profile_id: profileId, ...patch });
    if (error) notify(error.message, true); else { notify('Updated.'); void reload(); void refresh(); }
  }

  if (!isOwner) return <div className="glass"><div className="empty">Only the owner can manage employees.</div></div>;
  const employees = team.filter((p) => p.role !== 'owner');

  return (
    <div>
      <div className="topbar">
        <div><h1>Employees</h1><div className="subtitle">Give the right access, keep history safe.</div></div>
        <div className="spacer" />
        <button className="btn no-print" onClick={() => setShowCreate(!showCreate)}>+ Add employee</button>
      </div>

      {createdInvitationCode && (
        <div className="glass accented">
          <div className="section-title">Invitation created</div>
          <p className="muted" style={{ fontSize: 12 }}>Share this secure code. It expires in 14 days and can only be claimed by the invited Google account.</p>
          <code style={{ display: 'block', padding: 10, background: 'rgba(0,0,0,.25)', borderRadius: 10, marginBottom: 10 }}>{createdInvitationCode}</code>
          <div className="btn-row">
            <button className="btn small" onClick={() => navigator.clipboard.writeText(createdInvitationCode)}>Copy code</button>
            <button className="btn ghost small" onClick={() => setCreatedInvitationCode(null)}>Done</button>
          </div>
        </div>
      )}

      {showCreate && <CreateInvitation onDone={(code) => { setShowCreate(false); setCreatedInvitationCode(code); notify('Invitation created.'); void reloadInvitations(); }} onError={(m) => notify(m, true)} />}

      {invitations.some((i) => i.status === 'pending') && (
        <div className="glass">
          <div className="section-title">Pending invitations</div>
          {invitations.filter((i) => i.status === 'pending').map((i) => (
            <div className="list-row" key={i.id}>
              <div className="body"><div className="title">{i.email}</div><div className="meta">{i.full_name ?? ''}</div></div>
              <button className="btn danger small" onClick={async () => { await supabase!.rpc('revoke_employee_invitation', { p_invitation_id: i.id }); void reloadInvitations(); }}>Revoke</button>
            </div>
          ))}
        </div>
      )}

      {employees.length === 0 ? <div className="glass"><div className="empty">No employees yet.</div></div> : employees.map((employee) => (
        <EmployeeCard key={employee.id} employee={employee} onUpdate={(patch) => update(employee.id, patch)} />
      ))}

      {toast && <div className={`toast ${toast.error ? 'error' : 'ok'}`}>{toast.text}</div>}
    </div>
  );
}

function EmployeeCard({ employee, onUpdate }: { employee: Profile; onUpdate: (patch: Record<string, unknown>) => void }) {
  const [open, setOpen] = useState(false);
  const [maxDiscount, setMaxDiscount] = useState(String(employee.max_discount_percent ?? 0));

  return (
    <div className="glass clickable" onClick={(e) => { if ((e.target as HTMLElement).tagName !== 'BUTTON' && (e.target as HTMLElement).tagName !== 'INPUT') setOpen(!open); }}>
      <div className="list-row" style={{ border: 'none', padding: 0 }}>
        <div className="avatar">{initials(employee.full_name)}</div>
        <div className="body"><div className="title">{employee.full_name}</div><div className="meta">{[employee.job_title, employee.phone].filter(Boolean).join(' · ') || 'Employee'}</div></div>
        <span className={`chip ${employee.active ? 'accent' : 'danger'}`}>{employee.active ? 'active' : 'disabled'}</span>
        <button className="btn ghost small" onClick={() => setOpen(!open)}>{open ? 'Close' : 'Permissions'}</button>
      </div>
      {open && (
        <div style={{ marginTop: 12 }} onClick={(e) => e.stopPropagation()}>
          {PERMISSIONS.map((p) => {
            const enabled = Boolean(employee[p.key]);
            return (
              <div className="list-row" key={p.serverKey}>
                <div className="body"><div className="title" style={{ fontSize: 12.5 }}>{p.label}</div><div className="meta">{p.description}</div></div>
                <button className={`btn small ${enabled ? '' : 'ghost'}`} onClick={() => onUpdate({ [p.serverKey]: !enabled })}>{enabled ? 'On' : 'Off'}</button>
              </div>
            );
          })}
          <div className="list-row">
            <div className="body"><div className="title" style={{ fontSize: 12.5 }}>Max discount %</div><div className="meta">0–100, enforced on the server</div></div>
            <input type="number" min={0} max={100} style={{ width: 70 }} value={maxDiscount} onChange={(e) => setMaxDiscount(e.target.value)} />
            <button className="btn small" onClick={() => onUpdate({ p_max_discount_percent: Math.max(0, Math.min(100, Number(maxDiscount) || 0)) })}>Set</button>
          </div>
          <div className="btn-row" style={{ marginTop: 10 }}>
            <button className="btn ghost small" onClick={() => onUpdate({ p_active: !employee.active })}>{employee.active ? 'Disable employee' : 'Reactivate employee'}</button>
          </div>
        </div>
      )}
    </div>
  );
}

function CreateInvitation({ onDone, onError }: { onDone: (code: string) => void; onError: (m: string) => void }) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [jobTitle, setJobTitle] = useState('');
  const [perms, setPerms] = useState<Record<string, boolean>>({ can_view_all_sales: true, can_manage_customers: true, can_record_expense: true });
  const [maxDiscount, setMaxDiscount] = useState(0);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault(); setBusy(true);
    const { data, error } = await supabase!.rpc('create_employee_invitation', {
      p_id: crypto.randomUUID(),
      p_email: email.trim().toLowerCase(),
      p_full_name: name.trim(),
      p_phone: phone || null,
      p_job_title: jobTitle || null,
      p_can_view_reports: perms.can_view_reports === true,
      p_can_view_all_sales: perms.can_view_all_sales === true,
      p_can_void_payment: perms.can_void_payment === true,
      p_can_record_expense: perms.can_record_expense === true,
      p_can_manage_inventory: perms.can_manage_inventory === true,
      p_can_manage_customers: perms.can_manage_customers === true,
      p_can_apply_discount: perms.can_apply_discount === true,
      p_max_discount_percent: maxDiscount,
      p_can_view_costs: perms.can_view_costs === true,
    });
    setBusy(false);
    if (error) { onError(error.message); return; }
    const invitation = data as { id: string } | null;
    if (!invitation?.id) { onError('Invitation was created but no code was returned.'); return; }
    onDone(invitation.id);
  }

  return (
    <form className="glass accented" onSubmit={submit} style={{ marginBottom: 14 }}>
      <div className="section-title">Invite employee · own Google account</div>
      <div className="form-row">
        <div className="field"><label>Full name</label><input value={name} onChange={(e) => setName(e.target.value)} required /></div>
        <div className="field"><label>Employee Google account email</label><input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required /></div>
      </div>
      <div className="form-row">
        <div className="field"><label>Phone</label><input value={phone} onChange={(e) => setPhone(e.target.value)} /></div>
        <div className="field"><label>Job title</label><input value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} /></div>
      </div>
      {PERMISSIONS.map((p) => (
        <label key={p.serverKey} className="list-row" style={{ cursor: 'pointer' }}>
          <input type="checkbox" style={{ width: 'auto' }} checked={Boolean(perms[p.key as string])} onChange={(e) => setPerms((s) => ({ ...s, [p.key as string]: e.target.checked }))} />
          <div className="body"><div className="title" style={{ fontSize: 12.5 }}>{p.label}</div></div>
        </label>
      ))}
      <div className="field"><label>Max discount %</label><input type="number" min={0} max={100} value={maxDiscount} onChange={(e) => setMaxDiscount(Math.max(0, Math.min(100, Number(e.target.value) || 0)))} /></div>
      <div className="banner">No password. The employee signs in with their own verified Google account and joins your existing shop.</div>
      <button className="btn" type="submit" disabled={busy}>{busy ? 'Creating…' : 'Send invitation'}</button>
    </form>
  );
}
