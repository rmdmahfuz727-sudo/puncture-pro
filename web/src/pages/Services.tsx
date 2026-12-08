import { useState } from 'react';
import { supabase, money } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad } from './Dashboard';

interface Service { id: string; name: string; category: string; price: number; active: boolean; sort_order: number }

export function ServicesPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const isOwner = profile?.role === 'owner';
  const [query, setQuery] = useState('');
  const [toast, setToast] = useState<string | null>(null);

  const { data: services, reload } = useLoad<Service[]>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('services').select('*').eq('business_id', business.id).order('sort_order').order('name');
    return (data as Service[]) ?? [];
  }, [business?.id], []);

  const shown = services.filter((s) => !query || s.name.toLowerCase().includes(query.toLowerCase()));

  async function update(id: string, patch: Partial<Service>) {
    const { error } = await supabase!.from('services').update(patch).eq('id', id);
    if (error) setToast(error.message); else void reload();
    setTimeout(() => setToast(null), 3000);
  }

  return (
    <div>
      <div className="topbar"><div><h1>Services</h1><div className="subtitle">Puncture repairs, tyre changes, checks — priced in {cur}.</div></div></div>
      <div className="glass no-print"><div className="field"><label>Search</label><input value={query} onChange={(e) => setQuery(e.target.value)} /></div></div>
      <div className="glass">
        {shown.length === 0 ? <div className="empty">No services match.</div> : shown.map((s) => <ServiceRow key={s.id} service={s} cur={cur} canEdit={isOwner} onSave={(patch) => update(s.id, patch)} />)}
      </div>
      {isOwner && <AddService businessId={business!.id} cur={cur} onAdded={() => void reload()} />}
      {toast && <div className="toast error">{toast}</div>}
    </div>
  );
}

function ServiceRow({ service, cur, canEdit, onSave }: { service: Service; cur: string; canEdit: boolean; onSave: (patch: Partial<Service>) => void }) {
  const [name, setName] = useState(service.name);
  const [price, setPrice] = useState((service.price / 100).toFixed(2));
  const [category, setCategory] = useState(service.category);
  const [active, setActive] = useState(service.active);

  if (!canEdit) return <div className="list-row"><div className="body"><div className="title">{service.name}</div><div className="meta">{service.category}</div></div><div>{money(service.price, cur)}</div></div>;

  return (
    <div className="glass" style={{ background: 'transparent', border: 'none', boxShadow: 'none', padding: '10px 4px', marginBottom: 4 }}>
      <div className="form-row">
        <div className="field" style={{ flex: 2 }}><label>Name</label><input value={name} onChange={(e) => setName(e.target.value)} /></div>
        <div className="field"><label>Price</label><input value={price} onChange={(e) => setPrice(e.target.value)} /></div>
        <div className="field"><label>Category</label><input value={category} onChange={(e) => setCategory(e.target.value)} /></div>
        <div className="field"><label>Status</label><select value={active ? '1' : '0'} onChange={(e) => setActive(e.target.value === '1')}><option value="1">Active</option><option value="0">Inactive</option></select></div>
        <button type="button" className="btn small" style={{ alignSelf: 'flex-end' }} onClick={() => onSave({ name: name.trim(), price: Math.max(0, Math.round(Number(price) * 100) || 0), category, active })} disabled={!name.trim()}>Save</button>
      </div>
    </div>
  );
}

function AddService({ businessId, cur, onAdded }: { businessId: string; cur: string; onAdded: () => void }) {
  const [name, setName] = useState('');
  const [price, setPrice] = useState('');
  const [category, setCategory] = useState('repair');

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    const minor = Math.max(0, Math.round(Number(price.replace(',', '.')) * 100) || 0);
    if (!name.trim() || minor <= 0) return;
    const { error } = await supabase!.from('services').insert({ id: crypto.randomUUID(), business_id: businessId, name: name.trim(), price: minor, category });
    if (!error) { setName(''); setPrice(''); onAdded(); }
  }

  return (
    <form className="glass accented" onSubmit={submit}>
      <div className="section-title">Add service</div>
      <div className="form-row">
        <div className="field" style={{ flex: 2 }}><label>Name</label><input value={name} onChange={(e) => setName(e.target.value)} placeholder={`e.g. Flat tyre fix`} /></div>
        <div className="field"><label>Price ({cur})</label><input value={price} onChange={(e) => setPrice(e.target.value)} placeholder="15.00" /></div>
        <div className="field"><label>Category</label><input value={category} onChange={(e) => setCategory(e.target.value)} /></div>
        <button className="btn" type="submit" style={{ alignSelf: 'flex-end' }} disabled={!name.trim()}>Add</button>
      </div>
    </form>
  );
}
