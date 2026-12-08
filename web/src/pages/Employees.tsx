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

      {showCreate && <CreateEmployee cur={business?.currency ?? 'QAR'} onDone={(m) => { setShowCreate(false); notify(m); void reload(); }} onError={(m) => notify(m, true)} />}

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

function CreateEmployee({ onDone, onError }: { cur: string; onDone: (m: string) => void; onError: (m: string) => void }) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [phone, setPhone] = useState('');
  const [jobTitle, setJobTitle] = useState('');
  const [perms, setPerms] = useState<Record<string, boolean>>({ can_view_all_sales: true, can_manage_customers: true, can_record_expense: true });
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      const { error } = await supabase!.functions.invoke('admin-create-employee', {
        body: { email, password, full_name: name, phone: phone || null, job_title: jobTitle || null, permissions: perms },
      });
      if (error) throw error;
      onDone('Employee created.');
    } catch (err) { onError(err instanceof Error ? err.message : String(err)); } finally { setBusy(false); }
  }

  return (
    <form className="glass accented" onSubmit={submit} style={{ marginBottom: 14 }}>
      <div className="section-title">Add employee</div>
      <div className="form-row">
        <div className="field"><label>Full name</label><input value={name} onChange={(e) => setName(e.target.value)} required /></div>
        <div className="field"><label>Email</label><input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required /></div>
      </div>
      <div className="form-row">
        <div className="field"><label>Temporary password (8+)</label><input type="password" minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} required /></div>
        <div className="field"><label>Phone</label><input value={phone} onChange={(e) => setPhone(e.target.value)} /></div>
        <div className="field"><label>Job title</label><input value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} /></div>
      </div>
      {PERMISSIONS.map((p) => (
        <label key={p.serverKey} className="list-row" style={{ cursor: 'pointer' }}>
          <input type="checkbox" style={{ width: 'auto' }} checked={Boolean(perms[p.key as string])} onChange={(e) => setPerms((s) => ({ ...s, [p.key as string]: e.target.checked }))} />
          <div className="body"><div className="title" style={{ fontSize: 12.5 }}>{p.label}</div></div>
        </label>
      ))}
      <div className="banner">Passwords are set once by the secure server-side employee function; this app never stores them.</div>
      <button className="btn" type="submit" disabled={busy}>{busy ? 'Creating…' : 'Create employee'}</button>
    </form>
  );
}
