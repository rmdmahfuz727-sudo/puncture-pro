import { useCallback, useEffect, useMemo, useState } from 'react';
import { supabase, money, fmtDate, initials } from '../lib/supabase';
import { useShop, useShopChanges } from '../shop';

export type RangeKey = 'today' | 'week' | 'month' | '30days' | 'year' | 'all';

export function rangeBounds(key: RangeKey): { from: string; to: string; label: string } {
  const now = new Date();
  const startOfDay = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const to = new Date(startOfDay.getTime() + 86_400_000).toISOString();
  let fromDate = new Date(startOfDay);
  let label = 'Today';
  switch (key) {
    case 'today': break;
    case 'week': fromDate = new Date(startOfDay.getTime() - 6 * 86_400_000); label = 'Last 7 days'; break;
    case 'month': fromDate = new Date(now.getFullYear(), now.getMonth(), 1); label = 'This month'; break;
    case '30days': fromDate = new Date(startOfDay.getTime() - 29 * 86_400_000); label = 'Last 30 days'; break;
    case 'year': fromDate = new Date(now.getFullYear() - 1, now.getMonth(), now.getDate()); label = 'Last year'; break;
    case 'all': return { from: '2000-01-01T00:00:00Z', to: new Date(now.getTime() + 86_400_000).toISOString(), label: 'All time' };
  }
  return { from: fromDate.toISOString(), to, label };
}

export function useLoad<T>(loader: () => Promise<T>, deps: unknown[], initial: T) {
  const [data, setData] = useState<T>(initial);
  const [loading, setLoading] = useState(true);
  const reload = useCallback(async () => {
    try { setData(await loader()); } finally { setLoading(false); }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  // re-run when deps change
  useEffect(() => { void reload(); }, [reload]);
  useShopChanges(useCallback(() => { void reload(); }, [reload]));
  return { data, loading, reload, setData };
}

export interface DashboardSummary {
  totals: {
    sales: number; transactions: number; discount: number; collected: number; cash: number; card: number; digital: number;
    bank_transfer: number; other: number; outstanding: number; expenses: number; cogs: number; gross_profit: number;
    net_profit: number; customers: number; walkins: number; services_qty: number; products_qty: number;
  };
  series: Array<{ day: string; revenue: number; collected: number; expenses: number; profit: number }>;
  employees: Array<{ name: string; sales_count: number; total: number; collected: number }>;
  top_products: Array<{ name: string; qty: number; revenue: number }>;
  currency?: string;
}

const emptyTotals: DashboardSummary['totals'] = {
  sales: 0, transactions: 0, discount: 0, collected: 0, cash: 0, card: 0, digital: 0, bank_transfer: 0, other: 0,
  outstanding: 0, expenses: 0, cogs: 0, gross_profit: 0, net_profit: 0, customers: 0, walkins: 0, services_qty: 0, products_qty: 0,
};

export function KpiCard({ label, value, sub, accent }: { label: string; value: string; sub?: string; accent?: boolean }) {
  return (
    <div className={`glass kpi${accent ? ' accented' : ''}`}>
      <div className="label"><span className="dot" style={{ background: accent ? 'var(--accent)' : 'var(--accent-2)' }} />{label}</div>
      <div className="value">{value}</div>
      {sub && <div className="sub">{sub}</div>}
    </div>
  );
}

export function BarChart({ points, color = 'var(--accent)', height = 140 }: { points: Array<{ label: string; value: number }>; color?: string; height?: number }) {
  const maxV = Math.max(...points.map((p) => p.value), 1);
  const shown = points.slice(-14);
  if (points.length === 0) return <div className="empty">No data yet</div>;
  return (
    <div className="bars" style={{ height }}>
      {shown.map((p, i) => (
        <div className="bar-col" key={i}>
          <div className="bar" style={{ height: `${Math.max(2, ((height - 22) * p.value) / maxV)}px`, background: color, width: '60%' }} />
          <div className="bar-label">{p.label}</div>
        </div>
      ))}
    </div>
  );
}

export function ShareBar({ label, value, total, color = 'var(--accent)' }: { label: string; value: number; total: number; color?: string }) {
  const fraction = total > 0 ? Math.min(1, value / total) : 0;
  return (
    <div className="share-row">
      <div className="top"><span>{label}</span><span className="muted">{Math.round(fraction * 100)}%</span></div>
      <div className="track"><div className="fill" style={{ width: `${fraction * 100}%`, background: color }} /></div>
    </div>
  );
}

export function RangePicker({ value, onChange }: { value: RangeKey; onChange: (v: RangeKey) => void }) {
  const options: Array<[RangeKey, string]> = [['today', 'Today'], ['week', 'Week'], ['month', 'Month'], ['30days', '30 days'], ['year', 'Last year'], ['all', 'All time']];
  return (
    <div className="btn-row no-print">
      {options.map(([k, label]) => (
        <button key={k} className={`btn small ${value === k ? '' : 'ghost'}`} onClick={() => onChange(k)}>{label}</button>
      ))}
    </div>
  );
}

export function DashboardPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const [range, setRange] = useState<RangeKey>('today');
  const bounds = useMemo(() => rangeBounds(range), [range]);

  const { data } = useLoad<DashboardSummary>(async () => {
    if (!supabase) return { totals: emptyTotals, series: [], employees: [], top_products: [] };
    const { data, error } = await supabase.rpc('dashboard_summary', { p_from: bounds.from, p_to: bounds.to });
    if (error) throw error;
    return (data as DashboardSummary) ?? { totals: emptyTotals, series: [], employees: [], top_products: [] };
  }, [bounds.from, bounds.to], { totals: emptyTotals, series: [], employees: [], top_products: [] });

  const t = data.totals ?? emptyTotals;
  const paymentTotal = t.cash + t.card + t.digital + t.bank_transfer + t.other;

  const { data: recentSales } = useLoad<Array<Record<string, unknown>>>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('sales').select('id, receipt_no, customer_name, total, amount_paid, balance, status, created_at').eq('business_id', business.id).order('created_at', { ascending: false }).limit(8);
    return (data as Array<Record<string, unknown>>) ?? [];
  }, [business?.id], []);

  const { data: lowStock } = useLoad<Array<{ id: string; name: string; stock_qty: number; low_stock_threshold: number }>>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('products').select('id, name, stock_qty, low_stock_threshold').eq('business_id', business.id).eq('active', true).order('stock_qty').limit(50);
    return ((data ?? []) as Array<{ id: string; name: string; stock_qty: number; low_stock_threshold: number }>).filter((p) => p.stock_qty <= p.low_stock_threshold).slice(0, 6);
  }, [business?.id], []);

  const seriesPoints = (data.series ?? []).map((s) => ({ label: s.day.slice(5), value: s.revenue }));

  return (
    <div>
      <div className="topbar">
        <div><h1>Welcome{profile ? `, ${profile.full_name.split(' ')[0]}` : ''}</h1><div className="subtitle">{business?.name} · {bounds.label}</div></div>
        <div className="spacer" />
        <span className="chip accent">● Live</span>
      </div>

      <RangePicker value={range} onChange={setRange} />
      <div style={{ height: 14 }} />

      <div className="grid kpis">
        <KpiCard accent label="Total sales" value={money(t.sales, cur)} sub={`${t.transactions} transactions`} />
        <KpiCard label="Collected" value={money(t.collected, cur)} sub={`${money(t.cash, cur)} cash`} />
        <KpiCard label="Outstanding" value={money(t.outstanding, cur)} sub="customer debts" />
        <KpiCard label="Net profit" value={money(t.net_profit, cur)} sub="revenue − COGS − expenses" />
      </div>
      <div className="grid kpis" style={{ marginTop: 14 }}>
        <KpiCard label="Cash" value={money(t.cash, cur)} />
        <KpiCard label="Card" value={money(t.card, cur)} />
        <KpiCard label="Digital" value={money(t.digital, cur)} />
        <KpiCard label="Bank transfer" value={money(t.bank_transfer, cur)} />
      </div>
      <div className="grid kpis" style={{ marginTop: 14 }}>
        <KpiCard label="Expenses" value={money(t.expenses, cur)} />
        <KpiCard label="COGS" value={money(t.cogs, cur)} sub="cost of goods sold" />
        <KpiCard label="Gross profit" value={money(t.gross_profit, cur)} />
        <KpiCard label="Services / products" value={`${t.services_qty} / ${t.products_qty}`} />
      </div>

      <div className="grid two" style={{ marginTop: 14 }}>
        <div className="glass">
          <div className="section-title">Daily sales<span className="muted">revenue</span></div>
          <BarChart points={seriesPoints} />
        </div>
        <div className="glass">
          <div className="section-title">Payment methods<span className="muted">{money(paymentTotal, cur)}</span></div>
          <ShareBar label="Cash" value={t.cash} total={paymentTotal} color="var(--accent)" />
          <ShareBar label="Card" value={t.card} total={paymentTotal} color="var(--accent-2)" />
          <ShareBar label="Digital" value={t.digital} total={paymentTotal} color="var(--violet)" />
          <ShareBar label="Bank" value={t.bank_transfer} total={paymentTotal} color="var(--accent-2)" />
          <ShareBar label="Other" value={t.other} total={paymentTotal} color="var(--muted)" />
        </div>
      </div>

      <div className="grid two" style={{ marginTop: 14 }}>
        <div className="glass">
          <div className="section-title">Recent sales</div>
          {recentSales.length === 0 ? <div className="empty">No sales yet.</div> : recentSales.map((s, i) => (
            <div className="list-row" key={i}>
              <div className="avatar">{initials(String(s.customer_name ?? 'W'))}</div>
              <div className="body">
                <div className="title">{String(s.receipt_no ?? '—')} · {String(s.customer_name ?? 'Walk-in')}</div>
                <div className="meta">{fmtDate(String(s.created_at ?? ''))} · {String(s.status ?? '')}</div>
              </div>
              <div style={{ textAlign: 'right' }}><div className="title">{money(Number(s.total ?? 0), cur)}</div><div className="meta">{money(Number(s.amount_paid ?? 0), cur)} paid</div></div>
            </div>
          ))}
        </div>
        <div className="glass">
          <div className="section-title">Low stock<span className="muted">needs restock</span></div>
          {lowStock.length === 0 ? <div className="empty">Everything is stocked.</div> : lowStock.map((p) => (
            <div className="list-row" key={p.id}>
              <div className="avatar">▦</div>
              <div className="body"><div className="title">{p.name}</div><div className="meta">alert at {p.low_stock_threshold}</div></div>
              <span className={`chip ${p.stock_qty <= 0 ? 'danger' : 'amber'}`}>{p.stock_qty} left</span>
            </div>
          ))}
        </div>
      </div>

      {(data.employees ?? []).length > 0 && profile?.role === 'owner' ? (
        <div className="glass" style={{ marginTop: 14 }}>
          <div className="section-title">Employee activity</div>
          <table><thead><tr><th>Employee</th><th>Sales</th><th className="right">Total</th><th className="right">Collected</th></tr></thead>
            <tbody>{(data.employees ?? []).map((e, i) => (<tr key={i}><td>{e.name}</td><td>{e.sales_count}</td><td className="right">{money(e.total, cur)}</td><td className="right">{money(e.collected, cur)}</td></tr>))}</tbody></table>
        </div>
      ) : null}
    </div>
  );
}
