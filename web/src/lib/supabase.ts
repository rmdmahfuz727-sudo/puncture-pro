import { createClient, type SupabaseClient } from '@supabase/supabase-js';

const url = (import.meta.env.VITE_SUPABASE_URL ?? '').trim();
const anonKey = (import.meta.env.VITE_SUPABASE_ANON_KEY ?? '').trim();

export const serverConfigured = Boolean(url && anonKey && url.startsWith('http'));

export const supabase: SupabaseClient | null = serverConfigured ? createClient(url, anonKey) : null;

export type Session = { userId: string; email: string } | null;

// Minor units everywhere. No floating-point money.
export const money = (minor: number | bigint, currency = 'QAR', symbol = true) => {
  const value = Number(minor) / 100;
  const body = value.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return symbol ? `${currency} ${body}` : body;
};

export const toMinor = (value: string): number | null => {
  const cleaned = value.replace(/,/g, '.').trim();
  if (!cleaned) return null;
  const n = Number(cleaned);
  if (!Number.isFinite(n)) return null;
  return Math.round(n * 100);
};

export const pct = (part: number, total: number) => (total > 0 ? Math.round((part / total) * 100) : 0);

export const fmtDate = (iso?: string | null, ms?: number) => {
  const date = iso ? new Date(iso) : ms ? new Date(ms) : null;
  if (!date || Number.isNaN(date.getTime())) return '';
  return date.toLocaleDateString(undefined, { day: '2-digit', month: 'short', year: 'numeric' });
};
export const fmtTime = (iso?: string | null) => (iso ? new Date(iso).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' }) : '');
export const fmtStamp = (iso?: string | null) => (iso ? `${fmtDate(iso)} ${fmtTime(iso)}` : '');

export const shortNo = (id: string) => id.slice(0, 8).toUpperCase();
export const initials = (name: string) => name.split(/\s+/).slice(0, 2).map((w) => w[0]?.toUpperCase() ?? '').join('') || '?';
