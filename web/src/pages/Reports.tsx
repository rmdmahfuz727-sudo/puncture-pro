import { useMemo, useState } from 'react';
import { supabase, money, fmtStamp } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad, RangePicker, rangeBounds, BarChart, ShareBar, type RangeKey, type DashboardSummary } from './Dashboard';

const emptyTotals = { sales: 0, transactions: 0, discount: 0, collected: 0, cash: 0, card: 0, digital: 0, bank_transfer: 0, other: 0, outstanding: 0, expenses: 0, cogs: 0, gross_profit: 0, net_profit: 0, customers: 0, walkins: 0, services_qty: 0, products_qty: 0 };

export function ReportsPage() {
  const { business } = useShop();
  const cur = business?.currency ?? 'QAR';
  const [range, setRange] = useState<RangeKey>('month');
  const bounds = useMemo(() => rangeBounds(range), [range]);

  const { data } = useLoad<DashboardSummary>(async () => {
    if (!supabase) return { totals: emptyTotals, series: [], employees: [], top_products: [] };
    const { data } = await supabase.rpc('dashboard_summary', { p_from: bounds.from, p_to: bounds.to });
    return (data as DashboardSummary) ?? { totals: emptyTotals, series: [], employees: [], top_products: [] };
  }, [bounds.from, bounds.to], { totals: emptyTotals, series: [], employees: [], top_products: [] });

  const { data: expenseRows } = useLoad<Array<{ category: string; amount: number; voided: boolean; capitalized: boolean }>>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('expenses').select('category, amount, voided, capitalized, expense_date').eq('business_id', business.id)
      .gte('expense_date', bounds.from.slice(0, 10)).lt('expense_date', bounds.to.slice(0, 10)).eq('voided', false).eq('capitalized', false);
    return (data as never[]) ?? [];
  }, [business?.id, bounds.from, bounds.to], []);

  const t = data.totals ?? emptyTotals;
  const series = data.series ?? [];
  const paymentTotal = t.cash + t.card + t.digital + t.bank_transfer + t.other;
  const revenuePerSale = t.transactions > 0 ? Math.round(t.sales / t.transactions) : 0;

  const expenseCategories = Object.entries(expenseRows.reduce<Record<string, number>>((acc, e) => { acc[e.category] = (acc[e.category] ?? 0) + e.amount; return acc; }, {})).sort((a, b) => b[1] - a[1]);
  const maxExp = Math.max(1, ...expenseCategories.map(([, v]) => v));

  const kv: Array<[string, string]> = [
    ['Shop', business?.name ?? ''], ['Period', rangeBounds(range).label], ['Generated', fmtStamp(new Date().toISOString())], ['Currency', cur],
    ['Total sales', money(t.sales, cur)], ['Cash', money(t.cash, cur)], ['Card', money(t.card, cur)], ['Digital', money(t.digital, cur)],
    ['Bank', money(t.bank_transfer, cur)], ['Other', money(t.other, cur)], ['Outstanding', money(t.outstanding, cur)],
    ['Expenses', money(t.expenses, cur)], ['COGS', money(t.cogs, cur)], ['Gross profit', money(t.gross_profit, cur)], ['Net profit', money(t.net_profit, cur)],
    ['Transactions', String(t.transactions)], ['Services sold', String(t.services_qty)], ['Products sold', String(t.products_qty)],
  ];

  function exportCsv() { download('report-' + today() + '.csv', csv(['Metric', 'Value'], kv), 'text/csv'); }
  function exportXls() {
    const sections: Array<[string, string[], string[][]]> = [
      ['Summary', ['Metric', 'Value'], kv],
      ['Daily', ['Day', 'Revenue', 'Collected', 'Expenses', 'Profit'], series.map((s) => [s.day, m(s.revenue), m(s.collected), m(s.expenses), m(s.profit)])],
      ['Payment methods', ['Method', 'Amount'], [['Cash', m(t.cash)], ['Card', m(t.card)], ['Digital', m(t.digital)], ['Bank', m(t.bank_transfer)], ['Other', m(t.other)]]],
      ['Top products', ['Product', 'Qty', 'Revenue'], (data.top_products ?? []).map((p) => [p.name, String(p.qty), m(p.revenue)])],
      ['Employees', ['Employee', 'Sales', 'Total', 'Collected'], (data.employees ?? []).map((e) => [e.name, String(e.sales_count), m(e.total), m(e.collected)])],
    ];
    function m(minor: number) { return (minor / 100).toFixed(2); }
    const body = sections.map(([name, headers, rows]) => `<Worksheet ss:Name="${esc(name)}"><Table><Row>${headers.map((h) => `<Cell ss:StyleID="h"><Data ss:Type="String">${esc(h)}</Data></Cell>`).join('')}</Row>${rows.map((r) => `<Row>${r.map((c) => `<Cell><Data ss:Type="String">${esc(c)}</Data></Cell>`).join('')}</Row>`).join('')}</Table></Worksheet>`).join('');
    const xml = `<?xml version="1.0"?><Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"><Styles><Style ss:ID="h"><Font ss:Bold="1"/></Style></Styles>${body}</Workbook>`;
    download('report-' + today() + '.xls', xml, 'application/vnd.ms-excel', true);
  }
  function esc(s: string) { return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function today() { return new Date().toISOString().slice(0, 10); }
  function csv(headers: string[], rows: Array<[string, string] | string[]>) {
    const e = (v: string) => `"${v.replace(/"/g, '""')}"`;
    return '\ufeff' + [headers.join(','), ...rows.map((r) => r.map((c) => e(String(c))).join(','))].join('\r\n');
  }
  function download(name: string, content: string, type: string, raw = false) {
    const blob = new Blob(raw ? [content] : [content], { type });
    const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = name; a.click(); URL.revokeObjectURL(a.href);
  }

  return (
    <div>
      <div className="topbar no-print">
        <div><h1>Reports</h1><div className="subtitle">Profit you can verify, periods you choose.</div></div>
        <div className="spacer" />
        <button className="btn ghost small" onClick={exportCsv}>CSV</button>
        <button className="btn ghost small" onClick={exportXls}>Excel</button>
        <button className="btn ghost small" onClick={() => window.print()}>PDF</button>
      </div>

      <div className="no-print"><RangePicker value={range} onChange={setRange} /><div style={{ height: 14 }} /></div>

      <div className="glass accented">
        <div className="subtitle">{rangeBounds(range).label}</div>
        <div className="value" style={{ fontSize: 28, fontWeight: 800 }}>{money(t.sales, cur)}</div>
        <div className="muted" style={{ fontSize: 12 }}>Total sales · {t.transactions} transactions · {money(revenuePerSale, cur)} / sale</div>
      </div>

      <div className="grid kpis" style={{ marginTop: 14 }}>
        <div className="glass kpi"><div className="label">Cash</div><div className="value">{money(t.cash, cur)}</div></div>
        <div className="glass kpi"><div className="label">Digital + card</div><div className="value">{money(t.digital + t.card + t.bank_transfer, cur)}</div></div>
        <div className="glass kpi"><div className="label">Outstanding</div><div className="value">{money(t.outstanding, cur)}</div></div>
        <div className="glass kpi"><div className="label">Expenses</div><div className="value">{money(t.expenses, cur)}</div></div>
      </div>
      <div className="grid kpis" style={{ marginTop: 14 }}>
        <div className="glass kpi"><div className="label">COGS</div><div className="value">{money(t.cogs, cur)}</div></div>
        <div className="glass kpi"><div className="label">Gross profit</div><div className="value">{money(t.gross_profit, cur)}</div><div className="sub">sales − COGS</div></div>
        <div className="glass kpi accented"><div className="label">Net profit</div><div className="value" style={{ color: t.net_profit >= 0 ? 'var(--accent)' : 'var(--danger)' }}>{money(t.net_profit, cur)}</div><div className="sub">− operating expenses</div></div>
        <div className="glass kpi"><div className="label">Services / products</div><div className="value">{t.services_qty} / {t.products_qty}</div></div>
      </div>

      <div className="grid two" style={{ marginTop: 14 }}>
        <div className="glass"><div className="section-title">Revenue by day</div><BarChart points={series.map((s) => ({ label: s.day.slice(5), value: s.revenue }))} /></div>
        <div className="glass"><div className="section-title">Costs by day</div><BarChart points={series.map((s) => ({ label: s.day.slice(5), value: s.expenses }))} color="var(--danger)" /></div>
      </div>

      <div className="grid two" style={{ marginTop: 14 }}>
        <div className="glass">
          <div className="section-title">Payment methods<span className="muted">{money(paymentTotal, cur)}</span></div>
          <ShareBar label="Cash" value={t.cash} total={paymentTotal} color="var(--accent)" />
          <ShareBar label="Card" value={t.card} total={paymentTotal} color="var(--accent-2)" />
          <ShareBar label="Digital" value={t.digital} total={paymentTotal} color="var(--violet)" />
          <ShareBar label="Bank" value={t.bank_transfer} total={paymentTotal} color="var(--accent-2)" />
          <ShareBar label="Other" value={t.other} total={paymentTotal} color="var(--muted)" />
        </div>
        <div className="glass">
          <div className="section-title">Profit split</div>
          <ShareBar label="COGS" value={t.cogs} total={t.sales || 1} color="var(--amber)" />
          <ShareBar label="Expenses" value={t.expenses} total={t.sales - t.cogs || 1} color="var(--danger)" />
          <ShareBar label="Net profit" value={Math.max(0, t.net_profit)} total={t.sales || 1} color="var(--accent)" />
        </div>
      </div>

      <div className="grid two" style={{ marginTop: 14 }}>
        <div className="glass"><div className="section-title">Expense categories</div>
          {expenseCategories.length === 0 ? <div className="empty">No expenses.</div> : expenseCategories.map(([c, v]) => (
            <div className="share-row" key={c}><div className="top"><span>{c.replace('_', ' ')}</span><span className="muted">{money(v, cur)}</span></div><div className="track"><div className="fill" style={{ width: `${(v / maxExp) * 100}%`, background: 'var(--danger)' }} /></div></div>
          ))}</div>
        <div className="glass"><div className="section-title">Top products</div>
          {(data.top_products ?? []).length === 0 ? <div className="empty">No products sold.</div> : (data.top_products ?? []).map((p, i) => (
            <div className="list-row" key={i}><div className="body"><div className="title">{p.name}</div><div className="meta">{p.qty} sold</div></div><div>{money(p.revenue, cur)}</div></div>
          ))}</div>
      </div>

      {(data.employees ?? []).length > 0 && (
        <div className="glass" style={{ marginTop: 14 }}><div className="section-title">Employee performance</div>
          <div className="table-wrap"><table><thead><tr><th>Employee</th><th>Sales</th><th className="right">Total</th><th className="right">Collected</th></tr></thead>
            <tbody>{(data.employees ?? []).map((e, i) => <tr key={i}><td>{e.name}</td><td>{e.sales_count}</td><td className="right">{money(e.total, cur)}</td><td className="right">{money(e.collected, cur)}</td></tr>)}</tbody></table></div></div>
      )}
    </div>
  );
}
