import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { supabase } from './lib/supabase';

export interface Business {
  id: string; name: string; currency: string; timezone: string; phone?: string | null; address?: string | null;
  receipt_prefix: string; receipt_seq: number; owner_id: string;
}

export interface Profile {
  id: string; business_id: string; full_name: string; role: 'owner' | 'employee'; active: boolean;
  phone?: string | null; job_title?: string | null;
  can_view_reports: boolean; can_view_all_sales: boolean; can_void_payment: boolean; can_record_expense: boolean;
  can_manage_inventory: boolean; can_manage_customers: boolean; can_apply_discount: boolean; max_discount_percent: number;
  can_view_costs: boolean; notify_new_sale: boolean; notify_payment: boolean; notify_expense: boolean; notify_low_stock: boolean; notify_sync_errors: boolean;
}

export interface ShopContextValue {
  session: { userId: string; email: string } | null;
  loading: boolean;
  profile: Profile | null;
  business: Business | null;
  error: string | null;
  refresh: () => Promise<void>;
  signOut: () => Promise<void>;
}

const ShopContext = createContext<ShopContextValue | null>(null);

export function ShopProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<{ userId: string; email: string } | null>(null);
  const [loading, setLoading] = useState(true);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [business, setBusiness] = useState<Business | null>(null);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    if (!supabase) { setLoading(false); return; }
    const { data } = await supabase.auth.getSession();
    const s = data.session;
    const current = s ? { userId: s.user.id, email: s.user.email ?? '' } : null;
    setSession(current);
    if (!current) { setProfile(null); setBusiness(null); setLoading(false); return; }
    const { data: profileRow, error: profileError } = await supabase.from('profiles').select('*').eq('id', current.userId).maybeSingle();
    if (profileError) { setError(profileError.message); setLoading(false); return; }
    if (!profileRow) { setProfile(null); setBusiness(null); setLoading(false); return; }
    setProfile(profileRow as Profile);
    const { data: businessRow } = await supabase.from('businesses').select('*').eq('id', (profileRow as Profile).business_id).maybeSingle();
    setBusiness((businessRow as Business) ?? null);
    setLoading(false);
  }, []);

  useEffect(() => { void refresh(); }, [refresh]);

  useEffect(() => {
    if (!supabase) return;
    const { data: sub } = supabase.auth.onAuthStateChange(() => { void refresh(); });
    return () => sub.subscription.unsubscribe();
  }, [refresh]);

  // Realtime: any shop change refreshes derived views.
  const [, setRealtimeTick] = useState(0);
  useEffect(() => {
    const client = supabase;
    if (!client || !business?.id) return;
    const tables = ['sales', 'payments', 'expenses', 'products', 'customers', 'services', 'sale_items', 'notifications', 'inventory_movements', 'profiles'];
    const channel = client.channel(`shop-${business.id}`);
    tables.forEach((table) => {
      channel.on('postgres_changes', { event: '*', schema: 'public', table, filter: `business_id=eq.${business.id}` }, () => {
        setRealtimeTick((t) => t + 1);
        window.dispatchEvent(new CustomEvent('shop-changed', { detail: { table } }));
      });
    });
    void channel.subscribe();
    return () => { void client.removeChannel(channel); };
  }, [business?.id]);

  const signOut = useCallback(async () => { await supabase?.auth.signOut(); setProfile(null); setBusiness(null); }, []);

  const value = useMemo(() => ({ session, loading, profile, business, error, refresh, signOut }), [session, loading, profile, business, error, refresh, signOut]);
  return <ShopContext.Provider value={value}>{children}</ShopContext.Provider>;
}

export function useShop() {
  const ctx = useContext(ShopContext);
  if (!ctx) throw new Error('useShop must be used inside ShopProvider');
  return ctx;
}

/** Re-render + reload when any realtime change arrives. */
export function useShopChanges(load: () => void) {
  useEffect(() => {
    const handler = () => load();
    window.addEventListener('shop-changed', handler);
    return () => window.removeEventListener('shop-changed', handler);
  }, [load]);
}
