import { useState } from 'react';
import { supabase, money } from '../lib/supabase';
import { useShop } from '../shop';
import { useLoad } from './Dashboard';

interface Product {
  id: string; name: string; sku: string | null; category: string; unit: string; cost_price: number; sell_price: number;
  stock_qty: number; low_stock_threshold: number; supplier: string | null; active: boolean;
}

const CATEGORIES = ['tyres', 'tubes', 'oil', 'battery', 'spare_part', 'accessory', 'fluid', 'other'];
const PRODUCT_CATEGORIES = CATEGORIES;

export function InventoryPage() {
  const { business, profile } = useShop();
  const cur = business?.currency ?? 'QAR';
  const canManage = profile?.role === 'owner' || !!profile?.can_manage_inventory;
  const [query, setQuery] = useState('');
  const [lowOnly, setLowOnly] = useState(false);
  const [editing, setEditing] = useState<Product | 'new' | null>(null);
  const [toast, setToast] = useState<{ text: string; error?: boolean } | null>(null);

  const { data: products, reload } = useLoad<Product[]>(async () => {
    if (!supabase || !business) return [];
    const { data } = await supabase.from('products').select('*').eq('business_id', business.id).order('name');
    return (data as Product[]) ?? [];
  }, [business?.id], []);

  const shown = products.filter((p) => {
    const matchQ = !query || [p.name, p.sku, p.category, p.supplier].some((v) => v?.toLowerCase().includes(query.toLowerCase()));
    return matchQ && (!lowOnly || p.stock_qty <= p.low_stock_threshold);
  });

  const stockValue = products.reduce((a, p) => a + p.stock_qty * p.cost_price, 0);
  const lowCount = products.filter((p) => p.active && p.stock_qty <= p.low_stock_threshold).length;

  function notify(text: string, error = false) { setToast({ text, error }); setTimeout(() => setToast(null), 3500); }

  return (
    <div>
      <div className="topbar">
        <div><h1>Inventory</h1><div className="subtitle">{products.length} SKUs · {lowCount} low stock · stock value {money(stockValue, cur)}</div></div>
        <div className="spacer" />
        {canManage && <button className="btn no-print" onClick={() => setEditing(editing === 'new' ? null : 'new')}>+ Add product</button>}
      </div>

      <div className="glass no-print">
        <div className="form-row">
          <div className="field" style={{ flex: 2 }}><label>Search</label><input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Name, SKU, supplier…" /></div>
          <div className="field"><label>Filter</label><button className={`btn ${lowOnly ? '' : 'ghost'}`} onClick={() => setLowOnly(!lowOnly)}>Low stock</button></div>
        </div>
      </div>

      {editing === 'new' && <ProductForm cur={cur} product={null} onSaved={(m) => { setEditing(null); notify(m); void reload(); }} onError={(m) => notify(m, true)} onCancel={() => setEditing(null)} />}
      {editing && editing !== 'new' && <ProductForm cur={cur} product={editing} onSaved={(m) => { setEditing(null); notify(m); void reload(); }} onError={(m) => notify(m, true)} onCancel={() => setEditing(null)} />}

      <div className="glass">
        <div className="table-wrap"><table>
          <thead><tr><th>Product</th><th>SKU</th><th>Category</th><th className="right">Cost</th><th className="right">Sell</th><th className="right">Stock</th><th>Status</th>{canManage && <th />}</tr></thead>
          <tbody>
            {shown.length === 0 ? <tr><td colSpan={8} className="empty">No products match.</td></tr> : shown.map((p) => {
              const status = p.stock_qty <= 0 ? ['danger', 'out of stock'] : p.stock_qty <= p.low_stock_threshold ? ['amber', 'low'] : ['accent', 'in stock'];
              return (
                <tr key={p.id} className={canManage ? 'clickable' : ''} onClick={() => canManage && setEditing(p)}>
                  <td><div className="title">{p.name}</div>{p.supplier && <div className="meta">{p.supplier}</div>}</td>
                  <td className="muted">{p.sku ?? '—'}</td>
                  <td className="muted">{p.category.replace('_', ' ')}</td>
                  <td className="right">{money(p.cost_price, cur)}</td>
                  <td className="right">{money(p.sell_price, cur)}</td>
                  <td className="right"><strong>{p.stock_qty}</strong> <span className="muted">{p.unit}</span></td>
                  <td><span className={`chip ${status[0]}`}>{status[1]}</span></td>
                  {canManage && <td className="right"><button className="btn ghost small" onClick={(e) => { e.stopPropagation(); setEditing(p); }}>Edit</button></td>}
                </tr>
              );
            })}
          </tbody>
        </table></div>
      </div>

      {toast && <div className={`toast ${toast.error ? 'error' : 'ok'}`}>{toast.text}</div>}
    </div>
  );
}

function ProductForm({ cur, product, onSaved, onError, onCancel }: { cur: string; product: Product | null; onSaved: (m: string) => void; onError: (m: string) => void; onCancel: () => void }) {
  const { business } = useShop();
  const isNew = product === null;
  const [name, setName] = useState(product?.name ?? '');
  const [sku, setSku] = useState(product?.sku ?? '');
  const [category, setCategory] = useState(product?.category ?? 'tyres');
  const [unit, setUnit] = useState(product?.unit ?? 'pcs');
  const [costPrice, setCostPrice] = useState(product ? (product.cost_price / 100).toFixed(2) : '');
  const [sellPrice, setSellPrice] = useState(product ? (product.sell_price / 100).toFixed(2) : '');
  const [threshold, setThreshold] = useState(String(product?.low_stock_threshold ?? 5));
  const [supplier, setSupplier] = useState(product?.supplier ?? '');
  const [initialStock, setInitialStock] = useState('');
  const [active, setActive] = useState(product?.active ?? true);
  const [mode, setMode] = useState<'edit' | 'purchase' | 'adjust'>('edit');

  // stock actions for existing products
  const [qty, setQty] = useState('');
  const [unitCost, setUnitCost] = useState(product ? (product.cost_price / 100).toFixed(2) : '');
  const [adjustDelta, setAdjustDelta] = useState('');
  const [reason, setReason] = useState('');
  const [note, setNote] = useState('');

  function minor(value: string): number { return Math.max(0, Math.round(Number(value.replace(',', '.')) * 100) || 0); }

  async function saveProduct(e: React.FormEvent) {
    e.preventDefault();
    if (!name.trim()) { onError('Product name is required.'); return; }
    if (isNew) {
      const { error } = await supabase!.from('products').insert({
        id: crypto.randomUUID(), business_id: business!.id, name: name.trim(), sku: sku || null, category, unit,
        cost_price: minor(costPrice), sell_price: minor(sellPrice), stock_qty: Number(initialStock) || 0,
        low_stock_threshold: Number(threshold) || 0, supplier: supplier || null, active,
      });
      if (error) onError(error.message); else onSaved('Product added.');
    } else {
      const { error } = await supabase!.from('products').update({
        name: name.trim(), sku: sku || null, category, unit, cost_price: minor(costPrice), sell_price: minor(sellPrice),
        low_stock_threshold: Number(threshold) || 0, supplier: supplier || null, active,
      }).eq('id', product!.id);
      if (error) onError(error.message); else onSaved('Product updated.');
    }
  }

  async function purchaseStock(e: React.FormEvent) {
    e.preventDefault();
    const q = Number(qty) || 0;
    const cost = minor(unitCost);
    if (q <= 0) { onError('Quantity must be greater than zero.'); return; }
    const { error } = await supabase!.rpc('purchase_stock', {
      p_id: crypto.randomUUID(), p_product_id: product!.id, p_qty: q, p_unit_cost: cost, p_supplier: supplier || null, p_note: note || null,
    });
    if (error) onError(error.message); else onSaved('Stock purchase recorded (not counted as an expense).');
  }

  async function adjustStock(e: React.FormEvent) {
    e.preventDefault();
    const delta = Number(adjustDelta) || 0;
    if (delta === 0) { onError('Enter a +/− change.'); return; }
    if (!reason.trim()) { onError('Give a reason.'); return; }
    const { error } = await supabase!.rpc('adjust_stock', { p_id: crypto.randomUUID(), p_product_id: product!.id, p_qty_delta: delta, p_reason: reason });
    if (error) onError(error.message); else onSaved('Stock adjusted.');
  }

  return (
    <div className="glass accented no-print" style={{ marginBottom: 14 }}>
      <div className="topbar" style={{ marginBottom: 10 }}>
        <div className="section-title" style={{ margin: 0 }}>{isNew ? 'Add product' : `Edit ${product!.name}`}</div>
        <div className="spacer" />
        {!isNew && <div className="btn-row">
          {(['edit', 'purchase', 'adjust'] as const).map((m) => <button type="button" key={m} className={`btn small ${mode === m ? '' : 'ghost'}`} onClick={() => setMode(m)}>{m === 'edit' ? 'Details' : m === 'purchase' ? 'Add stock' : 'Adjust'}</button>)}
        </div>}
      </div>

      {(isNew || mode === 'edit') && (
        <form onSubmit={saveProduct}>
          <div className="form-row">
            <div className="field"><label>Name</label><input value={name} onChange={(e) => setName(e.target.value)} required /></div>
            <div className="field"><label>SKU</label><input value={sku} onChange={(e) => setSku(e.target.value)} /></div>
          </div>
          <div className="form-row">
            <div className="field"><label>Category</label><select value={category} onChange={(e) => setCategory(e.target.value)}>{PRODUCT_CATEGORIES.map((c) => <option key={c} value={c}>{c.replace('_', ' ')}</option>)}</select></div>
            <div className="field"><label>Unit</label><input value={unit} onChange={(e) => setUnit(e.target.value)} /></div>
          </div>
          <div className="form-row">
            <div className="field"><label>Cost ({cur})</label><input value={costPrice} onChange={(e) => setCostPrice(e.target.value)} placeholder="0.00" /></div>
            <div className="field"><label>Sell ({cur})</label><input value={sellPrice} onChange={(e) => setSellPrice(e.target.value)} placeholder="0.00" /></div>
            <div className="field"><label>Low-stock alert</label><input type="number" min={0} value={threshold} onChange={(e) => setThreshold(e.target.value)} /></div>
          </div>
          <div className="form-row">
            <div className="field"><label>Supplier</label><input value={supplier} onChange={(e) => setSupplier(e.target.value)} /></div>
            {isNew && <div className="field"><label>Opening stock</label><input type="number" min={0} value={initialStock} onChange={(e) => setInitialStock(e.target.value)} /></div>}
            <div className="field"><label>Status</label><select value={active ? '1' : '0'} onChange={(e) => setActive(e.target.value === '1')}><option value="1">Active</option><option value="0">Inactive</option></select></div>
          </div>
          <div className="btn-row"><button className="btn" type="submit">Save</button><button className="btn ghost" type="button" onClick={onCancel}>Cancel</button></div>
        </form>
      )}

      {!isNew && mode === 'purchase' && (
        <form onSubmit={purchaseStock}>
          <div className="banner">Buying stock increases quantity at weighted-average cost. The money comes out of your shop cash, but it's not a shop expense (it's stock, not COGS yet).</div>
          <div className="form-row">
            <div className="field"><label>Quantity</label><input type="number" min={1} value={qty} onChange={(e) => setQty(e.target.value)} /></div>
            <div className="field"><label>Unit cost ({cur})</label><input value={unitCost} onChange={(e) => setUnitCost(e.target.value)} /></div>
            <div className="field"><label>Supplier</label><input value={supplier} onChange={(e) => setSupplier(e.target.value)} /></div>
          </div>
          <div className="field"><label>Note</label><input value={note} onChange={(e) => setNote(e.target.value)} /></div>
          <button className="btn" type="submit">Add stock</button>
        </form>
      )}

      {!isNew && mode === 'adjust' && (
        <form onSubmit={adjustStock}>
          <div className="form-row">
            <div className="field"><label>+/− change</label><input type="number" value={adjustDelta} onChange={(e) => setAdjustDelta(e.target.value)} /></div>
            <div className="field"><label>Reason</label><input value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Stock count, damage, return…" /></div>
          </div>
          <button className="btn" type="submit" disabled={!reason.trim()}>Adjust stock</button>
        </form>
      )}
    </div>
  );
}
