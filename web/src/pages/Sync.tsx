import { useState } from 'react';
import { fmtStamp } from '../lib/supabase';
import { useShop } from '../shop';

export function SyncPage() {
  const { refresh } = useShop();
  const [lastCheck, setLastCheck] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function checkNow() { setBusy(true); await refresh(); setLastCheck(new Date().toISOString()); setBusy(false); }

  return (
    <div>
      <div className="topbar"><div><h1>Sync</h1><div className="subtitle">Cloud is the source of truth; realtime + pull-refresh keep every device current.</div></div></div>
      <div className="glass accented">
        <span className="chip accent">● Connected</span>
        <div style={{ height: 10 }} />
        <div className="list-row"><div className="body">Transport</div><div className="muted">Supabase Realtime + REST</div></div>
        <div className="list-row"><div className="body">Duplicate safety</div><div className="muted">client-generated UUIDs · idempotent RPCs</div></div>
        <div className="list-row"><div className="body">Conflicts</div><div className="muted">server-authoritative financial ledger; corrections are voids</div></div>
        <div className="list-row"><div className="body">Last checked</div><div className="muted">{lastCheck ? fmtStamp(lastCheck) : '—'}</div></div>
        <div style={{ height: 10 }} />
        <button className="btn" onClick={checkNow} disabled={busy}>{busy ? 'Checking…' : 'Reload from cloud'}</button>
      </div>
    </div>
  );
}
