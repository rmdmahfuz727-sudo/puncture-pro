import { useEffect, useState } from 'react';
import { supabase } from './lib/supabase';
import { useShop } from './shop';

const PRIVACY_URL = 'https://github.com/rmdmahfuz727-sudo/puncture-pro/blob/main/docs/PRIVACY_POLICY.md';
const TERMS_URL = 'https://github.com/rmdmahfuz727-sudo/puncture-pro/blob/main/docs/TERMS.md';

function GoogleIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 48 48" aria-hidden="true">
      <path fill="#4285F4" d="M45.12 24.5c0-1.56-.14-3.06-.4-4.5L24 24.5v8.52h11.84c-.51 2.75-2.07 5.08-4.41 6.64v5.51h7.14c4.18-3.85 6.55-9.52 6.55-16.17z" />
      <path fill="#34A853" d="M24 46c5.94 0 10.92-1.97 14.56-5.33l-7.14-5.51c-1.98 1.33-4.51 2.12-7.42 2.12-5.71 0-10.55-3.85-12.27-9.03H4.39v5.69C8.02 41.34 15.49 46 24 46z" />
      <path fill="#FBBC05" d="M11.73 28.25c-.44-1.33-.69-2.75-.69-4.25s.25-2.92.69-4.25v-5.69H4.39A21.94 21.94 0 0 0 2 24c0 3.55.85 6.9 2.39 9.94l7.34-5.69z" />
      <path fill="#EA4335" d="M24 10.47c3.22 0 6.11 1.11 8.39 3.29l6.29-6.29C34.91 3.86 29.93 2 24 2 15.49 2 8.02 6.66 4.39 14.06l7.34 5.69C13.45 14.32 18.29 10.47 24 10.47z" />
    </svg>
  );
}

/** Production: connection error. Debug: polished developer checklist, no secrets. */
export function SetupScreen() {
  const developer = import.meta.env.DEV;
  return (
    <div className="auth-wrap">
      <div className="glass auth-card">
        <div className="brand-mark" style={{ marginBottom: 14 }}>P</div>
        <h1 className="auth-title">Puncture Shop</h1>
        <h2 className="section-title">{developer ? 'Developer configuration required' : 'Connection error'}</h2>
        <p className="subtitle">
          {developer
            ? "We can't reach Google/Supabase yet. We won't pretend login or cloud sync works."
            : "We can't connect securely right now. Check your internet connection and try again."}
        </p>
        {developer && (
          <div className="banner warn" style={{ marginTop: 14 }}>
            Check Google provider + OAuth clients, Supabase URL + publishable key, migrations and Supabase callback. No secrets are displayed.
          </div>
        )}
        <button className="btn" style={{ width: '100%', marginTop: 16 }} onClick={() => window.location.reload()}>Retry</button>
      </div>
    </div>
  );
}

/** Real Google OAuth through Supabase; no password or email-only login. */
export function LoginScreen() {
  const [error, setError] = useState<string | null>(() => oauthErrorFromUrl());
  const [busy, setBusy] = useState(false);

  useEffect(() => { setError(oauthErrorFromUrl()); }, []);

  async function googleSignIn() {
    if (!supabase) return;
    setError(null); setBusy(true);
    try {
      const returnTo = `${window.location.origin}${window.location.pathname}`;
      const { error } = await supabase.auth.signInWithOAuth({
        provider: 'google',
        options: {
          redirectTo: returnTo,
          queryParams: { prompt: 'select_account' }, // account switching; Supabase verifies identity
        },
      });
      if (error) throw error;
      // Browser now returns to `returnTo`; ShopProvider picks up the verified session.
    } catch (err) { setError(authErrorMessage(err)); setBusy(false); }
  }

  return (
    <div className="auth-wrap">
      <section className="glass auth-card" aria-label="Puncture Shop login">
        <div className="brand-mark" style={{ marginBottom: 14 }}>P</div>
        <h1 className="auth-title">Puncture Shop</h1>
        <p className="subtitle">Smart Tyre Shop Management</p>
        <div style={{ height: 22 }} />
        <h2 style={{ margin: '0 0 5px', fontSize: 20 }}>Welcome back</h2>
        <p className="muted" style={{ fontSize: 12, marginBottom: 18 }}>Sign in securely and pick up where you left off.</p>

        {busy ? (
          <div className="glass" style={{ textAlign: 'center', padding: 17, background: 'transparent' }} role="status">
            <div className="spinner" style={{ display: 'inline-block', width: 22, height: 22, border: '2px solid var(--stroke)', borderTopColor: 'var(--accent)', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
            <div className="muted" style={{ fontSize: 12, marginTop: 9 }}>Connecting securely…</div>
          </div>
        ) : (
          <button className="btn" style={{ width: '100%', background: 'var(--text)', color: 'var(--ink)', padding: '13px 16px', gap: 11 }} onClick={googleSignIn}>
            <GoogleIcon /> Continue with Google
          </button>
        )}

        <div style={{ textAlign: 'center', marginTop: 13, fontSize: 11.5, color: 'var(--muted)' }}>🔒 Secure authentication · protected access</div>
        {error && <div className="banner warn" style={{ color: 'var(--danger)', marginTop: 14 }} role="alert">{error}</div>}

        <div style={{ display: 'flex', justifyContent: 'center', gap: 12, marginTop: 18 }}>
          <a href={PRIVACY_URL} target="_blank" rel="noreferrer" style={{ fontSize: 11.5 }}>Privacy policy</a>
          <span className="muted">·</span>
          <a href={TERMS_URL} target="_blank" rel="noreferrer" style={{ fontSize: 11.5 }}>Terms & conditions</a>
        </div>
      </section>
      <style>{`@keyframes spin { to { transform: rotate(360deg); } }`}</style>
    </div>
  );
}

function oauthErrorFromUrl(): string | null {
  const params = new URLSearchParams(window.location.search);
  const error = params.get('error') || params.get('error_code');
  if (!error) return null;
  const description = params.get('error_description') || params.get('message');
  if (error.includes('access_denied') || description?.includes('access_denied')) return 'Google sign-in was cancelled.';
  return description ? description.replace(/\+/g, ' ') : 'Google sign-in failed. Try again or choose another account.';
}

function authErrorMessage(err: unknown): string {
  const raw = err instanceof Error ? err.message : String(err);
  if (raw.toLowerCase().includes('network') || raw.toLowerCase().includes('fetch')) return 'Check your internet connection and try again.';
  if (raw.toLowerCase().includes('provider') || raw.toLowerCase().includes('config')) return 'Google sign-in is not configured correctly. Please contact your shop administrator.';
  return raw || 'Google sign-in failed. Try again.';
}

export function BootstrapScreen() {
  const { session } = useShop();
  const [shopName, setShopName] = useState('');
  const [ownerName, setOwnerName] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    async function prefill() {
      const user = (await supabase?.auth.getUser())?.data.user;
      if (!user || cancelled) return;
      const metadata = user.user_metadata ?? {};
      const name = typeof metadata.full_name === 'string' ? metadata.full_name : typeof metadata.name === 'string' ? metadata.name : '';
      if (name) setOwnerName((v) => v || name);
      const email = session?.email;
      if (email && !name) setOwnerName((v) => v || email.split('@')[0]);
    }
    void prefill();
    return () => { cancelled = true; };
  }, [session?.email]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    if (!shopName.trim()) { setError('What is your shop called?'); return; }
    if (!ownerName.trim()) { setError('What should we call you?'); return; }
    setError(null); setBusy(true);
    const { error } = await supabase.rpc('bootstrap_business', {
      p_business_name: shopName.trim(),
      p_full_name: ownerName.trim(),
      p_currency: 'QAR',
      p_timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Qatar',
      p_phone: phone.trim() || null,
      p_address: address.trim() || null,
    });
    if (error) { setError(error.message); setBusy(false); } else { window.location.reload(); }
  }

  return (
    <div className="auth-wrap">
      <form className="glass auth-card" onSubmit={submit}>
        <h1 className="auth-title">CREATE YOUR SHOP</h1>
        <p className="subtitle">Your Google account will be the verified owner.</p>
        {session?.email && <p className="muted" style={{ fontSize: 12 }}>{session.email}</p>}
        <div style={{ height: 16 }} />
        <div className="field"><label>Shop name</label><input value={shopName} onChange={(e) => setShopName(e.target.value)} required /></div>
        <div className="field"><label>Owner name</label><input value={ownerName} onChange={(e) => setOwnerName(e.target.value)} required /></div>
        <div className="field"><label>Phone number (optional)</label><input value={phone} onChange={(e) => setPhone(e.target.value)} type="tel" /></div>
        <div className="field"><label>Shop address (optional)</label><input value={address} onChange={(e) => setAddress(e.target.value)} /></div>
        <div className="form-row">
          <div className="field"><label>Currency</label><input value="QAR" readOnly /></div>
          <div className="field"><label>Default language</label><input value="English" readOnly /></div>
        </div>
        {error && <div className="banner warn" style={{ color: 'var(--danger)' }}>{error}</div>}
        <button className="btn" style={{ width: '100%' }} disabled={busy} type="submit">{busy ? 'Creating…' : 'Create My Shop'}</button>
      </form>
    </div>
  );
}
