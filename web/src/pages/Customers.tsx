import { useState } from 'react';
import { supabase, money, fmtDate, initials } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad } from './Dashboard';

interface CustomerStats {
  id: string; name: string; phone: string | null; vehicle_type: string | null; vehicle_plate: string | null; notes: string | null; created_at: string;
  outstanding?: number; visits?: number;
}

// Server doesn't precompute; we fetch balances from sales.
async function fetchCustomers(businessId: string): Promise<CustomerStats[]> {
  if (!supabase) return [];
  const { data: customers } = await supabase.from('customers').select('*').eq('business_id', businessId).order('name');
  const { data: sales } = await supabase.from('sales').select('customer_id, balance, voided_at').eq('business_id', businessId);
  const balances = new Map<string, number>();
  const visits = new Map<string, number>();
  (sales ?? []).forEach((s: { customer_id: string | null; balance: number; voided_at: string | null }) => {
    if (!s.customer_id || s.voided_at) return;
    balances.set(s.customer_id, (balances.get(s.customer_id) ?? 0) + s.balance);
    visits.set(s.customer_id, (visits.get(s.customer_id) ?? 0) + 1);
  });
  return ((customers as CustomerStats[]) ?? []).map((c) => ({ ...c, outstanding: balances.get(c.id) ?? 0, visits: visits.get(c.id) ?? 0 }));
}

export function CustomersPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const canManage = profile?.role === 'owner' || !!profile?.can_manage_customers;
  const [query, setQuery] = useState('');
  const [showCreate, setShowCreate] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const { data: customers, reload } = useLoad<CustomerStats[]>(() => (business ? fetchCustomers(business.id) : Promise.resolve([])), [business?.id], []);

  const shown = customers.filter((c) => !query || [c.name, c.phone, c.vehicle_plate].some((v) => v?.toLowerCase().includes(query.toLowerCase())));
  const totalOutstanding = customers.reduce((a, c) => a + (c.outstanding ?? 0), 0);

  return (
    <div>
      <div className="topbar">
        <div><h1>Customers</h1><div className="subtitle">{customers.length} customers · {money(totalOutstanding, cur)} outstanding</div></div>
        <div className="spacer" />
        {canManage && <button className="btn no-print" onClick={() => setShowCreate(!showCreate)}>+ Add customer</button>}
      </div>

      <div className="glass no-print"><div className="field"><label>Search</label><input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Name, phone, plate…" /></div></div>

      {showCreate && <CustomerForm onDone={() => { setShowCreate(false); setToast('Customer saved.'); void reload(); setTimeout(() => setToast(null), 3000); }} />}

      <div className="glass">
        <div className="table-wrap"><table>
          <thead><tr><th>Name</th><th>Phone</th><th>Vehicle</th><th>Visits</th><th className="right">Outstanding</th></tr></thead>
          <tbody>
            {shown.length === 0 ? <tr><td colSpan={5} className="empty">No customers match.</td></tr> : shown.map((c) => (
              <tr key={c.id}>
                <td><div className="list-row" style={{ padding: 0, border: 'none' }}><div className="avatar">{initials(c.name)}</div><div className="body"><div className="title">{c.name}</div><div className="meta">{fmtDate(c.created_at)}</div></div></div></td>
                <td>{c.phone ?? '—'}</td>
                <td className="muted">{[c.vehicle_type, c.vehicle_plate].filter(Boolean).join(' · ') || '—'}</td>
                <td>{c.visits ?? 0}</td>
                <td className="right">{money(c.outstanding ?? 0, cur)}</td>
              </tr>
            ))}
          </tbody>
        </table></div>
      </div>

      {/* per-customer ledger */}
      <CustomerLedger customers={shown} cur={cur} />

      {toast && <div className="toast ok">{toast}</div>}
    </div>
  );
}

function CustomerForm({ onDone }: { onDone: () => void }) {
  const { business } = useShop();
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [vehicleType, setVehicleType] = useState('');
  const [vehiclePlate, setVehiclePlate] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim()) { setError('Name is required.'); return; }
    const { error } = await supabase!.from('customers').insert({
      id: crypto.randomUUID(), business_id: business!.id, name: name.trim(), phone: phone || null,
      vehicle_type: vehicleType || null, vehicle_plate: vehiclePlate || null, notes: notes || null,
    });
    if (error) setError(error.message); else onDone();
  }

  return (
    <form className="glass accented no-print" onSubmit={submit} style={{ marginBottom: 14 }}>
      <div className="section-title">Add customer</div>
      <div className="form-row">
        <div className="field"><label>Name</label><input value={name} onChange={(e) => setName(e.target.value)} required /></div>
        <div className="field"><label>Phone</label><input value={phone} onChange={(e) => setPhone(e.target.value)} /></div>
      </div>
      <div className="form-row">
        <div className="field"><label>Vehicle type</label><input value={vehicleType} onChange={(e) => setVehicleType(e.target.value)} /></div>
        <div className="field"><label>Vehicle plate</label><input value={vehiclePlate} onChange={(e) => setVehiclePlate(e.target.value)} /></div>
      </div>
      <div className="field"><label>Notes</label><input value={notes} onChange={(e) => setNotes(e.target.value)} /></div>
      {error && <div className="banner warn" style={{ color: 'var(--danger)' }}>{error}</div>}
      <button className="btn" type="submit">Save customer</button>
    </form>
  );
}

function CustomerLedger({ customers, cur }: { customers: CustomerStats[]; cur: string }) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selected = customers.find((c) => c.id === selectedId);

  const { data: sales } = useLoad<Array<{ id: string; receipt_no: string | null; total: number; amount_paid: number; balance: number; created_at: string; status: string }>>(async () => {
    if (!supabase || !selectedId) return [];
    const { data } = await supabase.from('sales').select('id, receipt_no, total, amount_paid, balance, created_at, status').eq('customer_id', selectedId).order('created_at', { ascending: false });
    return (data as never[]) ?? [];
  }, [selectedId], []);

  const { data: payments } = useLoad<Array<{ id: string; amount: number; method: string; created_at: string; voided: boolean; sale_id: string }>>(async () => {
    if (!supabase || !selectedId) return [];
    const { data } = await supabase.from('payments').select('*').eq('customer_id', selectedId).order('created_at', { ascending: false });
    return (data as never[]) ?? [];
  }, [selectedId], []);

  if (!selectedId) {
    return (
      <div className="glass">
        <div className="section-title">Customer ledger</div>
        {customers.length === 0 ? <div className="empty">No customers.</div> : customers.slice(0, 10).map((c) => (
          <div className="list-row clickable" key={c.id} onClick={() => setSelectedId(c.id)} style={{ cursor: 'pointer' }}>
            <div className="avatar">{initials(c.name)}</div>
            <div className="body"><div className="title">{c.name}</div><div className="meta">{(c.outstanding ?? 0) > 0 ? `${money(c.outstanding ?? 0, cur)} owing` : 'settled'}</div></div>
            <span className="muted">→</span>
          </div>
        ))}
      </div>
    );
  }

  return (
    <div className="glass accented">
      <div className="topbar" style={{ marginBottom: 10 }}>
        <div><h1 style={{ fontSize: 17 }}>{selected?.name}</h1><div className="subtitle">Full ledger · {money(selected?.outstanding ?? 0, cur)} outstanding</div></div>
        <div className="spacer" />
        <button className="btn ghost small" onClick={() => setSelectedId(null)}>Close</button>
      </div>
      <div className="grid two">
        <div><div className="section-title">Sales (charges)</div>
          {sales.length === 0 ? <div className="empty">No sales.</div> : <table><tbody>{sales.map((s) => (
            <tr key={s.id}><td className="muted">{fmtDate(s.created_at)}</td><td>{s.receipt_no ?? s.id.slice(0, 8)}</td><td className="right">{money(s.total, cur)}</td><td className="muted">{s.status}</td></tr>
          ))}</tbody></table>}</div>
        <div><div className="section-title">Payments</div>
          {payments.length === 0 ? <div className="empty">No payments.</div> : <table><tbody>{payments.map((p) => (
            <tr key={p.id} style={{ opacity: p.voided ? 0.5 : 1 }}><td className="muted">{fmtDate(p.created_at)}</td><td>{p.method.replace('_', ' ')}</td><td className="right">{money(p.amount, cur)}</td><td>{p.voided ? 'void' : ''}</td></tr>
          ))}</tbody></table>}</div>
      </div>
    </div>
  );
}
