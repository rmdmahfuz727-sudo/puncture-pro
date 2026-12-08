import { useState } from 'react';
import { supabase } from '../lib/supabase';
import { useShop } from '../shop';

export function SettingsPage() {
  const { business, profile, refresh, signOut } = useShop();
  const isOwner = profile?.role === 'owner';

  return (
    <div>
      <div className="topbar"><div><h1>Settings</h1><div className="subtitle">Shop, profile, notifications.</div></div></div>
      <ProfileSection profile={profile} refresh={refresh} />
      {isOwner && business && <BusinessSection businessName={business.name} phone={business.phone ?? ''} address={business.address ?? ''} currency={business.currency} timezone={business.timezone} businessId={business.id} refresh={refresh} />}
      <NotificationPrefs profile={profile} refresh={refresh} />
      <div className="glass">
        <div className="section-title">App</div>
        <div className="list-row"><div className="body">Edition</div><div className="muted">Puncture Pro Owner · Web</div></div>
        <div className="list-row"><div className="body">Role</div><div className="muted">{isOwner ? 'Owner' : 'Employee'}</div></div>
        <div className="list-row"><div className="body">Money</div><div className="muted">integer minor units, no floating-point errors</div></div>
      </div>
      <button className="btn danger" onClick={() => signOut()}>Sign out</button>
    </div>
  );
}

function ProfileSection({ profile, refresh }: { profile: ReturnType<typeof useShop>['profile']; refresh: () => Promise<void> }) {
  const [name, setName] = useState(profile?.full_name ?? '');
  const [phone, setPhone] = useState(profile?.phone ?? '');
  const [jobTitle, setJobTitle] = useState(profile?.job_title ?? '');
  const [saved, setSaved] = useState(false);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase || !profile) return;
    await supabase.from('profiles').update({ full_name: name, phone: phone || null, job_title: jobTitle || null }).eq('id', profile.id);
    await refresh(); setSaved(true); setTimeout(() => setSaved(false), 2500);
  }

  return (
    <form className="glass" onSubmit={save}>
      <div className="section-title">Your profile</div>
      <div className="form-row">
        <div className="field"><label>Name</label><input value={name} onChange={(e) => setName(e.target.value)} /></div>
        <div className="field"><label>Phone</label><input value={phone} onChange={(e) => setPhone(e.target.value)} /></div>
        <div className="field"><label>Job title</label><input value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} /></div>
      </div>
      {saved && <span className="chip accent">Saved</span>} <button className="btn small" type="submit" disabled={!name.trim()}>Save profile</button>
    </form>
  );
}

function BusinessSection({ businessName, phone, address, currency, timezone, refresh }: { businessName: string; phone: string; address: string; currency: string; timezone: string; businessId: string; refresh: () => Promise<void> }) {
  const [name, setName] = useState(businessName);
  const [ph, setPh] = useState(phone);
  const [addr, setAddr] = useState(address);
  const [cur, setCur] = useState(currency);
  const [tz, setTz] = useState(timezone);
  const [saved, setSaved] = useState(false);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    const { data } = await supabase.from('profiles').select('business_id').eq('id', (await supabase.auth.getUser()).data.user?.id ?? '').maybeSingle();
    const businessId = (data as { business_id: string } | null)?.business_id;
    if (!businessId) return;
    await supabase.from('businesses').update({ name, phone: ph || null, address: addr || null, currency: cur.toUpperCase(), timezone: tz }).eq('id', businessId);
    await refresh(); setSaved(true); setTimeout(() => setSaved(false), 2500);
  }

  return (
    <form className="glass" onSubmit={save}>
      <div className="section-title">Shop<span className="muted">name, contact, currency, timezone</span></div>
      <div className="form-row"><div className="field"><label>Shop name</label><input value={name} onChange={(e) => setName(e.target.value)} /></div><div className="field"><label>Phone</label><input value={ph} onChange={(e) => setPh(e.target.value)} /></div></div>
      <div className="field"><label>Address</label><input value={addr} onChange={(e) => setAddr(e.target.value)} /></div>
      <div className="form-row"><div className="field"><label>Currency</label><input value={cur} onChange={(e) => setCur(e.target.value)} maxLength={3} /></div><div className="field"><label>Timezone</label><input value={tz} onChange={(e) => setTz(e.target.value)} /></div></div>
      {saved && <span className="chip accent">Saved</span>} <button className="btn small" type="submit" disabled={!name.trim()}>Save shop settings</button>
    </form>
  );
}

function NotificationPrefs({ profile, refresh }: { profile: ReturnType<typeof useShop>['profile']; refresh: () => Promise<void> }) {
  async function toggle(key: 'notify_new_sale' | 'notify_payment' | 'notify_expense' | 'notify_low_stock' | 'notify_sync_errors') {
    if (!supabase || !profile) return;
    await supabase.from('profiles').update({ [key]: !profile[key] }).eq('id', profile.id);
    await refresh();
  }
  if (!profile) return null;
  const rows: Array<[keyof typeof profile & string, string]> = [
    ['notify_new_sale', 'New sales'], ['notify_payment', 'Payments'], ['notify_expense', 'Expenses'], ['notify_low_stock', 'Low stock'], ['notify_sync_errors', 'Sync errors'],
  ];
  return (
    <div className="glass">
      <div className="section-title">Notification preferences</div>
      {rows.map(([key, label]) => (
        <div className="list-row" key={key}>
          <div className="body">{label}</div>
          <button className={`btn small ${profile[key] ? '' : 'ghost'}`} onClick={() => toggle(key as never)}>{profile[key] ? 'On' : 'Off'}</button>
        </div>
      ))}
    </div>
  );
}
