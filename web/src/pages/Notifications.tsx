import { useState } from 'react';
import { supabase, money, fmtDate, fmtTime } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad } from './Dashboard';

interface Notification { id: string; type: string; title: string; body: string; created_at: string; amount: number | null; entity_type: string | null; entity_id: string | null; audience: string }

export function NotificationsPage() {
  const { business, session } = useShop();
  const cur = business?.currency ?? 'QAR';
  const [unreadOnly, setUnreadOnly] = useState(false);

  const { data: notifications, reload } = useLoad<Notification[]>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('notifications').select('*').eq('business_id', business.id).order('created_at', { ascending: false }).limit(200);
    return (data as Notification[]) ?? [];
  }, [business?.id], []);

  const { data: reads, reload: reloadReads } = useLoad<Array<{ notification_id: string }>>(async () => {
    if (!supabase || !session) return [];
    const { data } = await supabase.from('notification_reads').select('notification_id').eq('profile_id', session.userId);
    return (data as Array<{ notification_id: string }>) ?? [];
  }, [session?.userId], []);

  const readIds = new Set(reads.map((r) => r.notification_id));
  const shown = notifications.filter((n) => !unreadOnly || !readIds.has(n.id));
  const unreadCount = notifications.filter((n) => !readIds.has(n.id)).length;

  async function markRead(id: string) {
    if (!supabase || !session || readIds.has(id)) return;
    await supabase.from('notification_reads').insert({ notification_id: id, profile_id: session.userId });
    void reload(); void reloadReads();
  }
  async function markAllRead() {
    if (!supabase || !session) return;
    const unread = notifications.filter((n) => !readIds.has(n.id));
    if (unread.length === 0) return;
    await supabase.from('notification_reads').insert(unread.map((n) => ({ notification_id: n.id, profile_id: session.userId })));
    void reload(); void reloadReads();
  }

  const icon = (type: string) => ({ sale: '🧾', payment: '💰', expense: '📤', low_stock: '⚠️', sync_error: '⚠️' }[type] ?? '🔔');

  return (
    <div>
      <div className="topbar">
        <div><h1>Notifications</h1><div className="subtitle">{unreadCount > 0 ? `${unreadCount} unread` : 'All caught up'}</div></div>
        <div className="spacer" />
        <button className="btn ghost small no-print" onClick={markAllRead} disabled={unreadCount === 0}>Mark all read</button>
      </div>
      <div className="btn-row" style={{ marginBottom: 12 }}>
        <button className={`btn small ${!unreadOnly ? '' : 'ghost'}`} onClick={() => setUnreadOnly(false)}>All</button>
        <button className={`btn small ${unreadOnly ? '' : 'ghost'}`} onClick={() => setUnreadOnly(true)}>Unread</button>
      </div>
      <div className="glass">
        {shown.length === 0 ? <div className="empty">No notifications.</div> : shown.map((n) => (
          <div className="list-row clickable" key={n.id} onClick={() => markRead(n.id)} style={{ cursor: 'pointer' }}>
            <div className="avatar">{icon(n.type)}</div>
            <div className="body"><div className="title">{n.title}</div>{n.body && <div className="meta">{n.body}</div>}<div className="meta">{fmtDate(n.created_at)} · {fmtTime(n.created_at)}</div></div>
            {n.amount != null && n.amount > 0 && <div className="title">{money(n.amount, cur)}</div>}
            {readIds.has(n.id) ? <span className="muted" style={{ fontSize: 12 }}>✓</span> : <span className="dot" style={{ background: 'var(--danger)' }} />}
          </div>
        ))}
      </div>
    </div>
  );
}
