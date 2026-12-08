import { useMemo, useState } from 'react';
import { supabase, money, fmtStamp, toMinor } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad } from './Dashboard';

interface Sale {
  id: string; receipt_no: string | null; customer_name: string | null; vehicle_type: string | null; total: number; amount_paid: number;
  balance: number; status: 'unpaid' | 'partial' | 'paid' | 'void'; payment_method: string; created_at: string; voided_at: string | null; discount: number;
  subtotal: number; employee_id: string | null; note: string | null; void_reason?: string | null;
}

const METHODS = [['cash', 'Cash'], ['card', 'Card'], ['digital', 'Digital'], ['bank_transfer', 'Bank'], ['other', 'Other']] as const;
const STATUS_COLOR: Record<string, string> = { paid: 'accent', partial: 'amber', unpaid: 'danger', void: '', };

function StatusChip({ status }: { status: string }) { return <span className={`chip ${STATUS_COLOR[status] ?? ''}`}>{status}</span>; }

export function SalesPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [showCreate, setShowCreate] = useState(false);
  const [selected, setSelected] = useState<string | null>(null);
  const [toast, setToast] = useState<{ text: string; error?: boolean } | null>(null);

  const { data: sales, reload } = useLoad<Sale[]>(async () => {
    if (!supabase || !business) return [];
    let q = supabase.from('sales').select('*').eq('business_id', business.id).order('created_at', { ascending: false }).limit(500);
    const { data } = await q;
    return (data as Sale[]) ?? [];
  }, [business?.id], []);

  const filtered = useMemo(() => sales.filter((s) => {
    const matchQuery = !query || [s.receipt_no, s.customer_name, s.vehicle_type].some((v) => v?.toLowerCase().includes(query.toLowerCase()));
    const matchStatus = statusFilter === 'all' || s.status === statusFilter || (statusFilter === 'outstanding' && s.balance > 0 && s.status !== 'void');
    return matchQuery && matchStatus;
  }), [sales, query, statusFilter]);

  const outstanding = sales.filter((s) => s.balance > 0 && s.status !== 'void').reduce((a, s) => a + s.balance, 0);

  function notify(text: string, error = false) { setToast({ text, error }); setTimeout(() => setToast(null), 3500); }

  return (
    <div>
      <div className="topbar">
        <div><h1>Sales</h1><div className="subtitle">Every transaction, receipt and debt · {money(outstanding, cur)} outstanding</div></div>
        <div className="spacer" />
        <button className="btn no-print" onClick={() => { setShowCreate(!showCreate); }}>+ New sale</button>
      </div>

      <div className="glass no-print">
        <div className="form-row">
          <div className="field" style={{ flex: 2 }}><label>Search</label><input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Receipt, customer, vehicle…" /></div>
          <div className="field"><label>Status</label><select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            {['all', 'unpaid', 'partial', 'paid', 'outstanding', 'void'].map((s) => <option key={s} value={s}>{s}</option>)}
          </select></div>
        </div>
      </div>

      {showCreate && <NewSaleForm cur={cur} onDone={(msg) => { setShowCreate(false); notify(msg); void reload(); }} onError={(m) => notify(m, true)} />}

      <div className="glass">
        <div className="table-wrap">
          <table>
            <thead><tr><th>Receipt</th><th>Customer</th><th>Date</th><th className="right">Total</th><th className="right">Paid</th><th className="right">Balance</th><th>Status</th></tr></thead>
            <tbody>
              {filtered.length === 0 ? <tr><td colSpan={7} className="empty">No sales match.</td></tr> : filtered.map((s) => (
                <tr key={s.id} className="clickable" onClick={() => setSelected(selected === s.id ? null : s.id)}>
                  <td><strong>{s.receipt_no ?? s.id.slice(0, 8)}</strong></td>
                  <td className="wrap">{s.customer_name ?? 'Walk-in'}</td>
                  <td className="muted">{fmtStamp(s.created_at)}</td>
                  <td className="right">{money(s.total, cur)}</td>
                  <td className="right">{money(s.amount_paid, cur)}</td>
                  <td className="right">{money(s.balance, cur)}</td>
                  <td><StatusChip status={s.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {selected && <SaleDetail saleId={selected} cur={cur} canVoidPayment={profile?.role === 'owner' || !!profile?.can_void_payment} isOwner={profile?.role === 'owner'} notify={notify} onClose={() => setSelected(null)} />}

      {toast && <div className={`toast ${toast.error ? 'error' : 'ok'}`}>{toast.text}</div>}
    </div>
  );
}

interface SaleItem { id: string; kind: string; name: string; qty: number; unit_price: number; line_total: number; discount: number }
interface Payment { id: string; amount: number; method: string; created_at: string; voided: boolean; reference: string | null }

function SaleDetail({ saleId, cur, canVoidPayment, isOwner, notify, onClose }: { saleId: string; cur: string; canVoidPayment: boolean; isOwner: boolean; notify: (t: string, e?: boolean) => void; onClose: () => void }) {
  const { data: sale } = useLoad<Sale | null>(async () => {
    if (!supabase) return null;
    const { data } = await supabase.from('sales').select('*').eq('id', saleId).maybeSingle();
    return (data as Sale) ?? null;
  }, [saleId], null);
  const { data: items } = useLoad<SaleItem[]>(async () => supabase ? ((await supabase.from('sale_items').select('*').eq('sale_id', saleId)).data as SaleItem[] ?? []) : [], [saleId], []);
  const { data: payments } = useLoad<Payment[]>(async () => supabase ? ((await supabase.from('payments').select('*').eq('sale_id', saleId).order('created_at', { ascending: false })).data as Payment[] ?? []) : [], [saleId], []);

  const [amount, setAmount] = useState('');
  const [method, setMethod] = useState('cash');
  const [reference, setReference] = useState('');

  if (!sale) return null;
  const livePayments = payments.filter((p) => !p.voided);

  async function recordPayment(e: React.FormEvent) {
    e.preventDefault();
    const minor = toMinor(amount);
    if (!minor || minor <= 0) { notify('Enter a payment amount.', true); return; }
    if (minor > sale!.balance) { notify('Payment is more than the remaining balance.', true); return; }
    const { error } = await supabase!.rpc('record_payment', { p_id: crypto.randomUUID(), p_sale_id: saleId, p_amount: minor, p_method: method, p_reference: reference || null });
    if (error) notify(error.message, true); else { notify('Payment recorded.'); setAmount(''); setReference(''); }
  }

  async function voidPayment(paymentId: string) {
    const reason = window.prompt('Reason for voiding this payment (recorded in the audit trail):');
    if (!reason) return;
    const { error } = await supabase!.rpc('void_payment', { p_payment_id: paymentId, p_reason: reason });
    if (error) notify(error.message, true); else notify('Payment voided.');
  }

  async function voidSale() {
    const reason = window.prompt('Reason for voiding this sale (recorded in the audit trail):');
    if (!reason) return;
    const { error } = await supabase!.rpc('void_sale', { p_sale_id: saleId, p_reason: reason });
    if (error) notify(error.message, true); else { notify('Sale voided.'); onClose(); }
  }

  return (
    <div className="glass accented" style={{ marginTop: 14 }}>
      <div className="topbar" style={{ marginBottom: 10 }}>
        <div><h1 style={{ fontSize: 17 }}>{sale.receipt_no ?? sale.id.slice(0, 8)}</h1><div className="subtitle">{sale.customer_name ?? 'Walk-in'}{sale.vehicle_type ? ` · ${sale.vehicle_type}` : ''} · {fmtStamp(sale.created_at)}</div></div>
        <div className="spacer" />
        <StatusChip status={sale.status} />
        <button className="btn ghost small" onClick={onClose}>Close</button>
      </div>

      <div className="grid two">
        <div>
          <div className="section-title">Items</div>
          <table><tbody>
            {items.map((i) => <tr key={i.id}><td>{i.qty}× {i.name}</td><td className="muted">{i.kind}</td><td className="right">{money(i.line_total - i.discount, cur)}</td></tr>)}
          </tbody></table>
          <div className="section-title" style={{ marginTop: 12 }}>Payments</div>
          {payments.length === 0 ? <div className="empty">No payments.</div> : <table><tbody>
            {payments.map((p) => (
              <tr key={p.id} style={{ opacity: p.voided ? 0.5 : 1 }}>
                <td>{money(p.amount, cur)}</td><td className="muted">{p.method.replace('_', ' ')} · {fmtStamp(p.created_at)}</td>
                <td>{p.voided ? <span className="chip danger">void</span> : (canVoidPayment ? <button className="btn danger small" onClick={() => voidPayment(p.id)}>Void</button> : '')}</td>
              </tr>
            ))}
          </tbody></table>}
        </div>
        <div>
          <div className="section-title">Summary</div>
          <div className="list-row"><div className="body">Subtotal</div><div>{money(sale.subtotal, cur)}</div></div>
          <div className="list-row"><div className="body">Discount</div><div>{money(sale.discount, cur)}</div></div>
          <div className="list-row"><div className="body"><strong>Total</strong></div><strong>{money(sale.total, cur)}</strong></div>
          <div className="list-row"><div className="body">Paid</div><div style={{ color: 'var(--accent)' }}>{money(sale.amount_paid, cur)}</div></div>
          <div className="list-row"><div className="body">Balance</div><div style={{ color: sale.balance > 0 ? 'var(--amber)' : 'var(--accent)' }}>{money(sale.balance, cur)}</div></div>
          {sale.voided_at && <div className="banner warn">Voided{sale.void_reason ? `: ${sale.void_reason}` : ''}</div>}

          {!sale.voided_at && sale.balance > 0 && (
            <form onSubmit={recordPayment} style={{ marginTop: 14 }}>
              <div className="section-title">Record payment</div>
              <div className="form-row">
                <div className="field"><label>Amount</label><input value={amount} onChange={(e) => setAmount(e.target.value)} placeholder={money(sale.balance, cur, false)} /></div>
                <div className="field"><label>Method</label><select value={method} onChange={(e) => setMethod(e.target.value)}>{METHODS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
              </div>
              <div className="field"><label>Reference</label><input value={reference} onChange={(e) => setReference(e.target.value)} placeholder="Optional" /></div>
              <div className="btn-row">
                <button className="btn small ghost" type="button" onClick={() => setAmount(money(sale.balance, cur, false))}>Full</button>
                <button className="btn small" type="submit">Add payment</button>
              </div>
            </form>
          )}

          {!sale.voided_at && isOwner && (
            <div style={{ marginTop: 14 }}>
              <button className="btn danger small" disabled={livePayments.length > 0} title={livePayments.length > 0 ? 'Void payments first' : ''} onClick={voidSale}>Void sale{livePayments.length > 0 ? ' (void payments first)' : ''}</button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

// ---------------------------------------------------------------------------
// New sale
// ---------------------------------------------------------------------------
interface CatalogService { id: string; name: string; price: number; category: string }
interface CatalogProduct { id: string; name: string; sell_price: number; stock_qty: number; sku: string | null; unit: string }
interface CartItem { kind: 'service' | 'product'; item_id: string; name: string; qty: number; unit_price: number }

function NewSaleForm({ cur, onDone, onError }: { cur: string; onDone: (msg: string) => void; onError: (msg: string) => void }) {
  const { business, profile } = useShop();
  const [kind, setKind] = useState<'service' | 'product'>('service');
  const [query, setQuery] = useState('');
  const [cart, setCart] = useState<CartItem[]>([]);
  const [customerName, setCustomerName] = useState('');
  const [vehicleType, setVehicleType] = useState('');
  const [discountText, setDiscountText] = useState('');
  const [paidText, setPaidText] = useState('');
  const [paidMode, setPaidMode] = useState<'full' | 'part' | 'none'>('full');
  const [method, setMethod] = useState('cash');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);

  const { data: services } = useLoad<CatalogService[]>(async () => supabase && business ? ((await supabase.from('services').select('*').eq('business_id', business.id).eq('active', true)).data as CatalogService[] ?? []) : [], [business?.id], []);
  const { data: products } = useLoad<CatalogProduct[]>(async () => supabase && business ? ((await supabase.from('products').select('*').eq('business_id', business.id).eq('active', true)).data as CatalogProduct[] ?? []) : [], [business?.id], []);

  const subtotal = cart.reduce((a, l) => a + l.unit_price * l.qty, 0);
  const discount = Math.min(subtotal, Math.max(0, toMinor(discountText) ?? 0));
  const total = subtotal - discount;
  const paid = paidMode === 'full' ? total : paidMode === 'none' ? 0 : Math.min(total, Math.max(0, toMinor(paidText) ?? 0));
  const balance = total - paid;
  const discountPct = subtotal > 0 ? (discount / subtotal) * 100 : 0;
  const discountBlocked = discount > 0 && profile?.role !== 'owner' && (!profile?.can_apply_discount || discountPct > (profile?.max_discount_percent ?? 0));

  function addItem(item: CartItem) {
    setCart((c) => {
      const existing = c.find((l) => l.item_id === item.item_id && l.kind === item.kind);
      if (existing) return c.map((l) => (l === existing ? { ...l, qty: l.qty + 1 } : l));
      return [...c, { ...item, qty: 1 }];
    });
  }
  function setQty(kind: string, id: string, qty: number) {
    setCart((c) => c.flatMap((l) => (l.item_id === id && l.kind === kind ? (qty <= 0 ? [] : [{ ...l, qty }]) : [l])));
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (cart.length === 0) { onError('Add at least one service or product.'); return; }
    if (discountBlocked) { onError('Discount not permitted.'); return; }
    if (paid > total) { onError('Amount paid is more than the total.'); return; }
    setBusy(true);
    const { error } = await supabase!.rpc('create_sale', {
      p_id: crypto.randomUUID(),
      p_items: cart,
      p_customer_name: customerName || null,
      p_vehicle_type: vehicleType || null,
      p_discount: discount,
      p_payment_method: method,
      p_amount_paid: paid,
      p_payment_id: paid > 0 ? crypto.randomUUID() : null,
      p_note: note || null,
    });
    setBusy(false);
    if (error) onError(error.message); else onDone('Sale recorded.');
  }

  const shownServices = services.filter((s) => !query || s.name.toLowerCase().includes(query.toLowerCase()));
  const shownProducts = products.filter((p) => !query || p.name.toLowerCase().includes(query.toLowerCase()) || p.sku?.toLowerCase().includes(query.toLowerCase()));

  return (
    <form className="glass accented no-print" onSubmit={submit} style={{ marginBottom: 14 }}>
      <div className="section-title">New sale</div>
      <div className="grid two">
        <div>
          <div className="form-row">
            <div className="field"><label>Search catalog</label><input value={query} onChange={(e) => setQuery(e.target.value)} /></div>
            <div className="field"><label>Type</label><select value={kind} onChange={(e) => setKind(e.target.value as 'service' | 'product')}><option value="service">Services</option><option value="product">Products</option></select></div>
          </div>
          <div style={{ maxHeight: 260, overflowY: 'auto', border: '1px solid var(--stroke)', borderRadius: 14 }}>
            {kind === 'service' ? shownServices.map((s) => (
              <div className="list-row" key={s.id}><div className="body"><div className="title">{s.name}</div><div className="meta">{s.category}</div></div><div className="muted">{money(s.price, cur)}</div><button type="button" className="btn small" onClick={() => addItem({ kind: 'service', item_id: s.id, name: s.name, qty: 1, unit_price: s.price })}>Add</button></div>
            )) : shownProducts.map((p) => (
              <div className="list-row" key={p.id}><div className="body"><div className="title">{p.name}</div><div className="meta">{p.stock_qty} in stock</div></div><div className="muted">{money(p.sell_price, cur)}</div><button type="button" className="btn small" disabled={p.stock_qty < 1} onClick={() => addItem({ kind: 'product', item_id: p.id, name: p.name, qty: 1, unit_price: p.sell_price })}>Add</button></div>
            ))}
          </div>
        </div>
        <div>
          <div className="section-title">Cart</div>
          {cart.length === 0 ? <div className="empty">Pick services or products.</div> : cart.map((l) => (
            <div className="list-row" key={l.kind + l.item_id}>
              <div className="body"><div className="title">{l.name}</div><div className="meta">{money(l.unit_price, cur)}</div></div>
              <input type="number" min={0} style={{ width: 64 }} value={l.qty} onChange={(e) => setQty(l.kind, l.item_id, Number(e.target.value) || 0)} />
              <div style={{ minWidth: 80, textAlign: 'right' }}>{money(l.unit_price * l.qty, cur)}</div>
            </div>
          ))}
          <div className="form-row" style={{ marginTop: 10 }}>
            <div className="field"><label>Customer</label><input value={customerName} onChange={(e) => setCustomerName(e.target.value)} placeholder="Walk-in" /></div>
            <div className="field"><label>Vehicle</label><input value={vehicleType} onChange={(e) => setVehicleType(e.target.value)} /></div>
          </div>
          <div className="form-row">
            <div className="field"><label>Discount</label><input value={discountText} onChange={(e) => setDiscountText(e.target.value)} placeholder="0.00" /></div>
            <div className="field"><label>Method</label><select value={method} onChange={(e) => setMethod(e.target.value)}>{METHODS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
          </div>
          <div className="btn-row" style={{ marginBottom: 10 }}>
            <button type="button" className={`btn small ${paidMode === 'full' ? '' : 'ghost'}`} onClick={() => setPaidMode('full')}>Paid in full</button>
            <button type="button" className={`btn small ${paidMode === 'part' ? '' : 'ghost'}`} onClick={() => setPaidMode('part')}>Part payment</button>
            <button type="button" className={`btn small ${paidMode === 'none' ? '' : 'ghost'}`} onClick={() => setPaidMode('none')}>Pay later</button>
          </div>
          {paidMode === 'part' && <div className="field"><label>Amount paid</label><input value={paidText} onChange={(e) => setPaidText(e.target.value)} /></div>}
          <div className="field"><label>Note</label><input value={note} onChange={(e) => setNote(e.target.value)} /></div>

          <div className="list-row"><div className="body muted">Subtotal</div><div>{money(subtotal, cur)}</div></div>
          {discount > 0 && <div className="list-row"><div className="body muted">Discount</div><div>−{money(discount, cur)}</div></div>}
          <div className="list-row"><div className="body"><strong>Total</strong></div><strong>{money(total, cur)}</strong></div>
          <div className="list-row"><div className="body muted">Paid</div><div style={{ color: 'var(--accent)' }}>{money(paid, cur)}</div></div>
          <div className="list-row"><div className="body muted">Balance</div><div>{money(balance, cur)}</div></div>
          {discountBlocked && <div className="banner warn">Discount exceeds what your account allows.</div>}
          <button className="btn" style={{ width: '100%', marginTop: 10 }} type="submit" disabled={busy || cart.length === 0}>Complete sale · {money(total, cur)}</button>
        </div>
      </div>
    </form>
  );
}
