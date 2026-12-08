import { useState } from 'react';
import { supabase, money, fmtDate, toMinor } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad, RangePicker, rangeBounds, type RangeKey } from './Dashboard';

const CATEGORIES = [['rent', 'Shop rent'], ['electricity', 'Electricity'], ['water', 'Water'], ['salaries', 'Salaries'], ['equipment', 'Equipment'], ['repairs', 'Repairs'], ['other', 'Other']];
const METHODS = [['cash', 'Cash'], ['card', 'Card'], ['digital', 'Digital'], ['bank_transfer', 'Bank'], ['other', 'Other']];

interface Expense { id: string; category: string; amount: number; description: string; method: string; expense_date: string; capitalized: boolean; voided: boolean; created_at: string; employee_id: string | null }

export function ExpensesPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const canRecord = profile?.role === 'owner' || !!profile?.can_record_expense;
  const isOwner = profile?.role === 'owner';
  const [range, setRange] = useState<RangeKey>('month');
  const [categoryFilter, setCategoryFilter] = useState('all');
  const [showAdd, setShowAdd] = useState(false);
  const [toast, setToast] = useState<{ text: string; error?: boolean } | null>(null);

  const bounds = rangeBounds(range);
  // Expenses filter on expense_date (a DATE); convert.
  const fromDate = bounds.from.slice(0, 10);
  const toDate = bounds.to.slice(0, 10);

  const { data: expenses, reload } = useLoad<Expense[]>(async () => {
    if (!supabase || !business) return [];
    let q = supabase.from('expenses').select('*').eq('business_id', business.id).order('expense_date', { ascending: false }).limit(500);
    if (range !== 'all') q = q.gte('expense_date', fromDate).lt('expense_date', toDate);
    const { data } = await q;
    return (data as Expense[]) ?? [];
  }, [business?.id, range, fromDate, toDate], []);

  const shown = expenses.filter((e) => categoryFilter === 'all' || e.category === categoryFilter);
  const operating = shown.filter((e) => !e.voided && !e.capitalized);
  const totalOperating = operating.reduce((a, e) => a + e.amount, 0);
  const totalCapitalized = shown.filter((e) => !e.voided && e.capitalized).reduce((a, e) => a + e.amount, 0);

  const byCategory = Object.entries(operating.reduce<Record<string, number>>((acc, e) => { acc[e.category] = (acc[e.category] ?? 0) + e.amount; return acc; }, {})).sort((a, b) => b[1] - a[1]);
  const maxCat = Math.max(1, ...byCategory.map(([, v]) => v));
  const label = (c: string) => CATEGORIES.find(([k]) => k === c)?.[1] ?? (c === 'inventory_purchase' ? 'Stock purchase' : c.replace('_', ' '));

  function notify(text: string, error = false) { setToast({ text, error }); setTimeout(() => setToast(null), 3500); }

  async function voidExpense(id: string) {
    const reason = window.prompt('Reason for voiding this expense (recorded in the audit trail):');
    if (!reason) return;
    const { error } = await supabase!.rpc('void_expense', { p_expense_id: id, p_reason: reason });
    if (error) notify(error.message, true); else { notify('Expense voided.'); void reload(); }
  }

  return (
    <div>
      <div className="topbar">
        <div><h1>Expenses</h1><div className="subtitle">Operating costs separate from stock; corrections are voids, never edits.</div></div>
        <div className="spacer" />
        <button className="btn ghost small no-print" onClick={() => exportCsv(shown, label, cur)}>Export CSV</button>
        {canRecord && <button className="btn no-print" onClick={() => setShowAdd(!showAdd)}>+ Add expense</button>}
      </div>

      <div className="no-print"><RangePicker value={range} onChange={setRange} /><div style={{ height: 14 }} /></div>

      <div className="grid kpis">
        <div className="glass kpi"><div className="label">Operating expenses</div><div className="value">{money(totalOperating, cur)}</div></div>
        <div className="glass kpi"><div className="label">Stock purchases (capitalized)</div><div className="value">{money(totalCapitalized, cur)}</div><div className="sub">not an expense until sold</div></div>
      </div>

      {showAdd && <AddExpense cur={cur} onDone={() => { setShowAdd(false); notify('Expense recorded.'); void reload(); }} onError={(m) => notify(m, true)} />}

      {byCategory.length > 0 && (
        <div className="glass">
          <div className="section-title">By category</div>
          {byCategory.map(([c, v]) => (
            <div className="share-row" key={c}>
              <div className="top"><span>{label(c)}</span><span className="muted">{money(v, cur)}</span></div>
              <div className="track"><div className="fill" style={{ width: `${(v / maxCat) * 100}%`, background: 'var(--danger)' }} /></div>
            </div>
          ))}
        </div>
      )}

      <div className="glass no-print"><div className="field"><label>Category</label><select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)}>
        <option value="all">All categories</option>{[...CATEGORIES, ['inventory_purchase', 'Stock purchase']].map(([k, l]) => <option key={k} value={k}>{l}</option>)}
      </select></div></div>

      <div className="glass">
        <div className="table-wrap"><table>
          <thead><tr><th>Date</th><th>Category</th><th>Description</th><th>Method</th><th className="right">Amount</th><th>Status</th><th /></tr></thead>
          <tbody>
            {shown.length === 0 ? <tr><td colSpan={7} className="empty">No expenses in this period.</td></tr> : shown.map((e) => (
              <tr key={e.id} style={{ opacity: e.voided ? 0.5 : 1 }}>
                <td className="muted">{fmtDate(e.expense_date)}</td>
                <td>{label(e.category)}</td>
                <td className="wrap">{e.description || '—'}</td>
                <td className="muted">{e.method.replace('_', ' ')}</td>
                <td className="right">{money(e.amount, cur)}</td>
                <td>{e.voided ? <span className="chip danger">void</span> : e.capitalized ? <span className="chip amber">capitalized</span> : <span className="chip accent">active</span>}</td>
                <td className="right">{isOwner && !e.voided && !e.capitalized ? <button className="btn danger small" onClick={() => voidExpense(e.id)}>Void</button> : ''}</td>
              </tr>
            ))}
          </tbody>
        </table></div>
      </div>

      {toast && <div className={`toast ${toast.error ? 'error' : 'ok'}`}>{toast.text}</div>}
    </div>
  );
}

function AddExpense({ cur, onDone, onError }: { cur: string; onDone: () => void; onError: (m: string) => void }) {
  const { business } = useShop();
  const [category, setCategory] = useState('rent');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [method, setMethod] = useState('cash');
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    const minor = toMinor(amount);
    if (minor === null || minor <= 0) { setError('Enter an amount.'); return; }
    const { error } = await supabase!.rpc('create_expense', {
      p_id: crypto.randomUUID(), p_category: category, p_amount: minor, p_description: description, p_method: method, p_expense_date: date,
    });
    if (error) { setError(error.message); onError(error.message); } else onDone();
  }
  void business;

  return (
    <form className="glass accented" onSubmit={submit} style={{ marginBottom: 14 }}>
      <div className="section-title">Add expense · {cur}</div>
      <div className="form-row">
        <div className="field"><label>Amount</label><input value={amount} onChange={(e) => { setAmount(e.target.value); setError(null); }} placeholder="0.00" /></div>
        <div className="field"><label>Category</label><select value={category} onChange={(e) => setCategory(e.target.value)}>{CATEGORIES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div className="field"><label>Method</label><select value={method} onChange={(e) => setMethod(e.target.value)}>{METHODS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>
        <div className="field"><label>Date</label><input type="date" value={date} onChange={(e) => setDate(e.target.value)} /></div>
      </div>
      <div className="field"><label>Description</label><input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What was it for?" /></div>
      {error && <div className="banner warn" style={{ color: 'var(--danger)' }}>{error}</div>}
      <button className="btn" type="submit">Save expense</button>
    </form>
  );
}

function exportCsv(rows: Expense[], label: (c: string) => string, _cur: string) {
  const esc = (v: string) => `"${v.replace(/"/g, '""')}"`;
  const lines = [['Date', 'Category', 'Type', 'Status', 'Amount', 'Description', 'Method'].join(',')];
  rows.forEach((e) => lines.push([e.expense_date, label(e.category), e.capitalized ? 'capitalized' : 'operating', e.voided ? 'void' : 'active', (e.amount / 100).toFixed(2), e.description, e.method].map((v) => esc(String(v))).join(',')));
  const blob = new Blob(['\ufeff' + lines.join('\r\n')], { type: 'text/csv' });
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = `expenses-${new Date().toISOString().slice(0, 10)}.csv`; a.click(); URL.revokeObjectURL(a.href);
}
