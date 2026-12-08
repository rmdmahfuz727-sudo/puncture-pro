import { useState } from 'react';
import { supabase } from './lib/supabase';

export function SetupScreen() {
  return (
    <div className="auth-wrap">
      <div className="glass auth-card">
        <div className="brand-mark" style={{ marginBottom: 14 }}>P</div>
        <h1 className="auth-title">Puncture Pro</h1>
        <p className="subtitle">This build has no server configured. It never pretends the cloud is connected.</p>
        <div className="banner warn" style={{ marginTop: 14 }}>
          Create a Supabase project, apply <code>supabase/migrations</code>, then rebuild with:
        </div>
        <pre style={{ background: 'rgba(0,0,0,.35)', padding: 12, borderRadius: 12, fontSize: 12, overflowX: 'auto' }}>
{`VITE_SUPABASE_URL="https://<project>.supabase.co"
VITE_SUPABASE_ANON_KEY="<anon-key>"`}
        </pre>
        <p className="muted" style={{ fontSize: 12 }}>Only the anon key is shipped. The service-role key stays on the server.</p>
      </div>
    </div>
  );
}

export function LoginScreen() {
  const [mode, setMode] = useState<'in' | 'up'>('in');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setError(null); setInfo(null); setBusy(true);
    try {
      if (mode === 'in') {
        const { error } = await supabase.auth.signInWithPassword({ email: email.trim(), password });
        if (error) throw error;
      } else {
        const { error } = await supabase.auth.signUp({ email: email.trim(), password });
        if (error) throw error;
        setInfo('Account created. If email confirmation is on, confirm, then sign in.');
      }
    } catch (err) { setError(err instanceof Error ? err.message : String(err)); } finally { setBusy(false); }
  }

  return (
    <div className="auth-wrap">
      <form className="glass auth-card" onSubmit={submit}>
        <div className="brand-mark" style={{ marginBottom: 14 }}>P</div>
        <h1 className="auth-title">Puncture Pro</h1>
        <p className="subtitle">Owner dashboard · sales, profit, inventory</p>
        <div style={{ height: 18 }} />
        <div className="field"><label>Email</label><input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="owner@shop.com" required /></div>
        <div className="field"><label>Password</label><input type="password" value={password} onChange={(e) => setPassword(e.target.value)} placeholder="••••••••" minLength={8} required /></div>
        {error && <div className="banner warn" style={{ color: 'var(--danger)' }}>{error}</div>}
        {info && <div className="banner">{info}</div>}
        <button className="btn" style={{ width: '100%' }} disabled={busy} type="submit">{busy ? 'Please wait…' : mode === 'in' ? 'Sign in' : 'Create account'}</button>
        <div style={{ textAlign: 'center', marginTop: 12 }}>
          <button type="button" className="muted" style={{ background: 'none', border: 'none', fontSize: 12 }} onClick={() => { setMode(mode === 'in' ? 'up' : 'in'); setError(null); }}>
            {mode === 'in' ? 'New shop? Create owner account' : 'Back to sign in'}
          </button>
        </div>
      </form>
    </div>
  );
}

export function BootstrapScreen() {
  const [shopName, setShopName] = useState('');
  const [ownerName, setOwnerName] = useState('');
  const [currency, setCurrency] = useState('QAR');
  const [timezone, setTimezone] = useState(Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Qatar');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setError(null); setBusy(true);
    const { error } = await supabase.rpc('bootstrap_business', {
      p_business_name: shopName.trim(),
      p_full_name: ownerName.trim(),
      p_currency: currency.toUpperCase(),
      p_timezone: timezone,
    });
    if (error) { setError(error.message); setBusy(false); } else { window.location.reload(); }
  }

  return (
    <div className="auth-wrap">
      <form className="glass auth-card" onSubmit={submit}>
        <h1 className="auth-title">Set up your shop</h1>
        <p className="subtitle">One shop, your account, every number tracked.</p>
        <div style={{ height: 18 }} />
        <div className="field"><label>Shop name</label><input value={shopName} onChange={(e) => setShopName(e.target.value)} required /></div>
        <div className="field"><label>Your name</label><input value={ownerName} onChange={(e) => setOwnerName(e.target.value)} required /></div>
        <div className="form-row">
          <div className="field"><label>Currency</label><input value={currency} onChange={(e) => setCurrency(e.target.value)} maxLength={3} /></div>
          <div className="field"><label>Timezone</label><input value={timezone} onChange={(e) => setTimezone(e.target.value)} /></div>
        </div>
        {error && <div className="banner warn" style={{ color: 'var(--danger)' }}>{error}</div>}
        <button className="btn" style={{ width: '100%' }} disabled={busy} type="submit">{busy ? 'Creating…' : 'Create shop'}</button>
      </form>
    </div>
  );
}
