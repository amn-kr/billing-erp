/**
 * Sale orders (owner, 18 Dec 2026): what a customer asked for, with its own number. An order changes
 * neither stock nor dues; "Convert to invoice" opens the invoice editor filled in at the order's rates.
 * Built like the Delivery challans screen. A salesman sees the orders they took; the server gives the rates.
 */
import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { loosePrice, money } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useCan } from '../../lib/access';
import { useFeature } from '../../lib/features';
import { dmy, inr, inr2f } from '../../lib/format';
import { today } from '../../lib/time';
import { useFitTables } from '../../lib/useFitTables';
import { useOpenFocus } from '../../lib/useOpenFocus';
import { Icon, RawIcon } from '../../components/Icon';
import { useDiscardGuard } from '../../components/Discard';
import { actionsFor, atButton, RowMenu, RowMenuButton, rowMenuHandlers, type RowAction, type RowMenuAt } from '../../components/RowMenu';
import { useShell } from '../shell/store';
import { toastSaveFailed, toastSaved } from '../shell/saved';
import type { Party } from '../parties/PartiesPage';
import type { PriceList } from '../prices/model';
import { qfmt, type Item } from '../items/ItemsPage';
import { cancelAsk, editAsk, withPasscode } from '../settings/passcode';
import { deleteModal } from './deleteDoc';
import { SlModal, type SlModalProps } from './SlModal';
import type { SaleDoc, SaleRow } from './model';
import { ui } from '../../styles/uiSize';

type OrderRow = SaleRow & { by: string; mine: boolean };
const KEY = ['sale-orders'] as const;
const SEARCH = '<circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/>';
const PLUS = '<path d="M12 5v14M5 12h14"/>';
const ACT: RowAction[] = [['view', 'View'], ['edit', 'Edit'], ['conv', 'Convert to invoice'], '-', ['cancel', 'Cancel order'], ['del', 'Delete', 'dz']];
const ST: Record<string, { t: string; c: string }> = { open: { t: 'Open', c: 'b' }, invoiced: { t: 'Invoiced', c: 'g' }, cancelled: { t: 'Cancelled', c: 'x' } };

export function SaleOrdersPage() {
  useFitTables();
  const can = useCan();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const { showToast } = useShell();
  // an order a salesman sends from the road shows here by itself
  const list = useQuery({ queryKey: KEY, queryFn: () => api<OrderRow[]>('/sale-orders'), refetchInterval: 30_000 });
  const [q, setQ] = useState('');
  const [st, setSt] = useState('all');
  const [open, setOpen] = useState<{ party?: string; edit?: string } | null>(null);
  const [menu, setMenu] = useState<RowMenuAt<OrderRow> | null>(null);
  const [modal, setModal] = useState<SlModalProps | null>(null);
  const [params, setParams] = useSearchParams();
  useEffect(() => {
    if (params.get('new')) { setOpen({ party: params.get('party') ?? undefined }); setParams({}, { replace: true }); }
  }, [params, setParams]);
  if (!list.data) return <section id="vSos"></section>;
  const A = list.data;
  const openL = A.filter((d) => d.status === 'open');
  const s = q.toLowerCase();
  const L = A.filter((d) => (st === 'all' || d.status === st) && (!s || d.number.toLowerCase().includes(s) || d.partyName.toLowerCase().includes(s) || d.by.toLowerCase().includes(s) || d.lineNames.some((n) => n.toLowerCase().includes(s))));
  const all = can('sales.view');
  const cols = all ? 8 : 7;
  const convert = (d: OrderRow) => navigate(`/sales/new?order=${d.id}`);
  const mayEdit = (d: OrderRow) => d.mine || can('sales.edit_all');
  const refresh = () => Promise.all(['sale-orders', 'sale-order', 'my-beat', 'team-overview'].map((k) => qc.invalidateQueries({ queryKey: [k] })));
  const view = async (d: OrderRow) => {
    try {
      const v = await qc.fetchQuery({ queryKey: ['sale-order', d.id], queryFn: () => api<SaleDoc>(`/sale-orders/${d.id}`) });
      setModal({
        title: `Sale order ${d.number}`, sub: `${d.partyName} · ${dmy(d.date)}${d.by ? ` · taken by ${d.by}` : ''}`, wide: 1,
        body: <><div className="tw" style={{ margin: 0 }}><table className="ptt2 slht"><thead><tr><th>Item</th><th className="n">Qty</th><th className="n">Rate</th><th className="n">Amount</th></tr></thead><tbody>{v.lines.map((l) => <tr key={l.id}><td>{l.name}</td><td className="n">{qfmt(l.qty)} {l.unit}</td><td className="n">{inr2f(l.price)}</td><td className="n">{inr2f(l.amount)}</td></tr>)}</tbody></table></div>
          <div className="slhs"><span>{v.notes ? <>Note: <b>{v.notes}</b></> : null}</span><span>Total <b>{inr2f(v.total)}</b></span></div></>,
        ...(d.status === 'open' && can('sales.create') ? { ok: 'Convert to invoice', cancel: 'Close', onOk: () => { setModal(null); convert(d); } } : {}),
      });
    } catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not open the order.'); }
  };
  const askCancel = (d: OrderRow) => setModal({
    title: `Cancel ${d.number}?`, sub: `${d.partyName} · ₹${inr2f(d.total)}`, ok: 'Cancel order', danger: true, body: <p style={{ margin: 0 }}>The order stays in your records, marked <b>Cancelled</b>. Stock and dues don’t change.</p>,
    onOk: async () => {
      try {
        if (!(await withPasscode(qc, cancelAsk(d.number, 'sale order'), (h) => api(`/sales/${d.id}/cancel`, { method: 'POST', body: {}, headers: h })))) return;
        setModal(null);
        await refresh();
        showToast(`${d.number} cancelled`);
      } catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not cancel the order.'); }
    },
  });
  const askDelete = (d: OrderRow) => setModal(deleteModal({
    qc, number: d.number, sub: `${d.partyName} · ₹${inr2f(d.total)}`, what: 'sale order', url: `/sales/${d.id}/delete`, keys: ['sale-orders', 'sale-order'],
    body: <>Stock and dues don’t change.</>, done: () => setModal(null), toast: showToast,
  }));
  const rm = rowMenuHandlers('tr[data-sono]', (tr) => A.find((d) => d.number === tr.dataset.sono), setMenu);
  const m = menu?.row;
  const shut = !m || m.status === 'open' ? '' : m.status === 'invoiced' ? `Already turned into invoice ${m.invoiceNo}` : 'Cancelled order';
  const pick = (a: string, d: OrderRow) => {
    setMenu(null);
    if (a === 'view') return void view(d);
    if (a === 'edit') return setOpen({ edit: d.id });
    if (a === 'conv') return convert(d);
    if (a === 'cancel') return askCancel(d);
    if (a === 'del') return askDelete(d);
  };
  return (
    <section id="vSos">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>Sale orders</h1><span className="pttot">What customers asked for, before billing</span><div className="sp"></div>{can('orders.create') ? <button className="btn p" id="soNew" onClick={() => setOpen({})}><RawIcon d={PLUS} />New sale order</button> : null}</div>
      <div className="card ptxc"><div className="ptfil" style={{ padding: ui.sp('14px 16px'), alignItems: 'center' }}><label className="search" htmlFor="soQ" style={{ maxWidth: 300, height: ui.h(36) }}><RawIcon d={SEARCH} /><input id="soQ" placeholder="Search order, party or item" autoComplete="off" value={q} onChange={(e) => setQ(e.target.value)} /></label>
        <div className="sumrow sumin" id="soSum"><div><small>Open orders</small><b>{openL.length}</b></div><div><small>Open order value</small><b>{inr(openL.reduce((a, d) => a.plus(d.total), money(0)).toFixed(2))}</b></div><div><small>Invoiced</small><b className="pos">{A.filter((d) => d.status === 'invoiced').length}</b></div><div><small>Total orders</small><b>{A.length}</b></div></div>
        <select className="fi" id="soSt" aria-label="Status" style={{ width: 'auto' }} value={st} onChange={(e) => setSt(e.target.value)}><option value="all">All orders</option><option value="open">Open (not billed)</option><option value="invoiced">Invoiced</option><option value="cancelled">Cancelled</option></select></div>
        <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Date</th><th>Order no.</th><th>Party</th><th>Items</th>{all ? <th>Taken by</th> : null}<th className="n">Total</th><th>Status</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
          <tbody id="soRows" onContextMenu={rm.onContextMenu} onKeyDown={(e) => { if (rm.menuKey(e)) return; const r = (e.target as HTMLElement).closest<HTMLElement>('tr[data-sono]'); if (r && e.key === 'Enter' && e.target === r) { e.preventDefault(); r.click(); } }}>
            {L.length ? L.map((d) => (
              <tr tabIndex={0} data-sono={d.number} key={d.id} className={menu?.row.id === d.id ? 'ctxon' : undefined} onClick={(e) => { if (!(e.target as HTMLElement).closest('button')) void view(d); }}><td>{dmy(d.date)}</td><td className="mono">{d.number}</td><td><b style={{ fontWeight: 600 }}>{d.partyName}</b></td>
                <td>{d.lineNames.slice(0, 2).map((n) => n.split(' · ')[0]).join(', ')}{d.items > 2 ? <> <small className="mu">+{d.items - 2} more</small></> : null}</td>{all ? <td>{d.by || '—'}</td> : null}<td className="n"><b>{inr2f(d.total)}</b></td>
                <td><span className={`stt ${ST[d.status]?.c ?? 'b'}`}>{ST[d.status]?.t ?? d.status}</span>{d.invoiceNo ? <small className="mu" style={{ display: 'block' }}>{d.invoiceNo}</small> : null}</td>
                <td className="n" style={{ whiteSpace: 'nowrap' }}>{d.status === 'open' && can('sales.create') ? <><button className="btn p sm" data-soconv={d.number} onClick={() => convert(d)}>Convert to invoice</button>{' '}</> : d.status === 'open' && mayEdit(d) && can('orders.create') ? <><button className="btn sm" data-soedit={d.number} onClick={() => setOpen({ edit: d.id })}>Edit</button>{' '}</> : null}<RowMenuButton no={d.number} label={`Actions for ${d.number}`} onOpen={(b) => setMenu({ row: d, ...atButton(b), tr: b.closest('tr') })} /></td></tr>
            )) : <tr><td colSpan={cols}><div className="ptempty pue"><b>No sale orders</b><span>Write down what a customer wants. Turn it into an invoice in one click when the goods go out.</span>{can('orders.create') ? <button className="btn p sm" id="soNew2" onClick={() => setOpen({})}>New sale order</button> : null}</div></td></tr>}
          </tbody></table></div></div>
      <RowMenu id="soCtx" label="Sale order actions" rows="#soRows tr[data-sono]" menu={menu} head={m ? <><b>{m.number}</b> · {m.partyName}</> : null}
        actions={actionsFor(ACT, (k) => (k === 'conv' ? can('sales.create') : k === 'cancel' || k === 'del' ? can('sales.cancel') : k !== 'edit' || can('orders.create')))}
        off={{ edit: shut || (m && !mayEdit(m) ? 'Taken by someone else' : ''), conv: shut, cancel: shut, del: m?.status === 'invoiced' ? shut : '' }} onClose={() => { const tr = menu?.tr; setMenu(null); return tr; }} onPick={(a) => menu && pick(a, menu.row)} />
      <OrderDialog open={open} onClose={() => setOpen(null)} onSaved={refresh} />
      <SlModal m={modal} onClose={() => setModal(null)} />
    </section>
  );
}

interface L1 { id: string; name: string; qty: string; unit: string }

/** New sale order; with `open.edit` the same window edits a saved one (same number, its rates kept). */
function OrderDialog({ open: want, onClose, onSaved }: { open: { party?: string; edit?: string } | null; onClose: () => void; onSaved: () => Promise<unknown> }) {
  const open = !!want;
  const editId = want?.edit ?? null;
  const qc = useQueryClient();
  const ref = useRef<HTMLDivElement>(null);
  const parties = useQuery({ queryKey: ['parties'], queryFn: () => api<Party[]>('/parties'), enabled: open });
  const items = useQuery({ queryKey: ['items'], queryFn: () => api<Item[]>('/items'), enabled: open });
  const lists = useQuery({ queryKey: ['price-lists'], queryFn: () => api<PriceList[]>('/price-lists'), enabled: open });
  const prices = useQuery({ queryKey: ['prices'], queryFn: () => api<{ items: { id: string; lists: Record<string, { price: string }> }[] }>('/prices'), enabled: open });
  const no = useQuery({ queryKey: ['next-number', 'order'], queryFn: () => api<{ number: string }>('/sales/next-number?kind=order'), enabled: open && !editId });
  const saved = useQuery({ queryKey: ['sale-order', editId], queryFn: () => api<SaleDoc>(`/sale-orders/${editId}`), enabled: !!editId });
  const doc = editId && saved.data?.id === editId ? saved.data : null;
  const packOn = useFeature('pack_loose');
  const [party, setParty] = useState('');
  const [lines, setLines] = useState<L1[]>([]);
  const [date, setDate] = useState(today());
  const [note, setNote] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  useOpenFocus(open, ref);
  const close = useDiscardGuard(open, ref, 'sale order', onClose);
  const closeRef = useRef(close);
  closeRef.current = close;
  useEffect(() => {
    if (!want) return;
    if (!want.edit) { setParty(want.party ?? ''); setLines([]); setDate(today()); setNote(''); }
    setErr('');
    const esc = (e: KeyboardEvent) => { if (e.key === 'Escape' && document.getElementById('dcf')?.hidden !== false) closeRef.current(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [want]);
  useEffect(() => {
    if (!open || !doc) return;
    setParty(doc.party?.id ?? ''); setDate(doc.date); setNote(doc.notes);
    setLines(doc.lines.map((l) => ({ id: l.itemId ?? '', name: l.name, qty: String(Number(l.qty)), unit: l.unit })));
  }, [open, doc]);
  const IT = items.data ?? [];
  // this customer's rate, as the server saves it: their group's price list, else the default one, else the sale price
  const group = (parties.data ?? []).find((p) => p.id === party)?.group;
  const PL = (lists.data ?? []).filter((l) => l.active);
  const list = PL.find((l) => !l.isDefault && !!group && l.groups.includes(group)) ?? PL.find((l) => l.isDefault);
  const rateOf = (l: L1): string => {
    const it = IT.find((i) => i.id === l.id);
    // a line already on the saved order keeps its rate
    const was = doc?.lines.find((x) => x.itemId === l.id && x.unit === l.unit);
    if (was) return was.price;
    const full = (list && prices.data?.items.find((p) => p.id === l.id)?.lists[list.id]?.price) ?? it?.sale ?? '0';
    return it?.packSize && it.packUnit !== l.unit ? loosePrice(full, it.packSize).toFixed(2) : full;
  };
  const total = lines.reduce((a, l) => a.plus(money(rateOf(l)).times(Number(l.qty) || 0)), money(0)).toDecimalPlaces(0);
  const save = async () => {
    const fail = (m: string) => { setErr(m); toastSaveFailed(m); };
    const L = lines.filter((l) => Number(l.qty) > 0);
    if (!party) { fail('Choose the customer.'); return document.getElementById('soParty')?.focus(); }
    if (!L.length) return fail('Add at least one item with a quantity.');
    setBusy(true);
    try {
      const body = { partyId: party, date, lines: L.map((l) => ({ itemId: l.id, qty: l.qty, unit: l.unit })), note: note.trim() };
      if (doc) { if (!(await withPasscode(qc, editAsk(doc.number), (h) => api(`/sale-orders/${doc.id}`, { method: 'PUT', body, headers: h })))) return; }
      else await api('/sale-orders', { method: 'POST', body });
      onClose();
      await Promise.all([onSaved(), qc.invalidateQueries({ queryKey: ['next-number'] })]);
      toastSaved('sale_order');
    } catch (e) { fail(e instanceof ApiError ? e.message : 'Could not save the order.'); }
    finally { setBusy(false); }
  };
  return (
    <div className="ov c" id="som" hidden={!open} ref={ref} onClick={(e) => { if ((e.target as HTMLElement).id === 'som') close(); }}>
      <div className="mdl" role="dialog" aria-modal="true" aria-labelledby="soT" style={{ width: 'min(760px,100%)' }}>
        <div className="dh"><div><h3 id="soT" style={{ margin: 0, fontSize: ui.fs(18) }}>{editId ? 'Edit sale order' : 'New sale order'}</h3><small className="mu mono" id="soNo">{editId ? (doc?.number ?? '') : (no.data?.number ?? '')}</small></div><button className="ib" type="button" id="soClose" aria-label="Close" onClick={close}><Icon name="x" /></button></div>
        <div className="two" style={{ marginTop: ui.sp(14) }}><label className="fl" htmlFor="soParty">Customer<select className="fi" id="soParty" value={party} onChange={(e) => setParty(e.target.value)}>
          <option value="">Choose customer</option>{(parties.data ?? []).filter((p) => p.kind !== 'supplier').map((p) => <option value={p.id} key={p.id}>{p.name}{p.billing?.city ? ' · ' + p.billing.city : ''}</option>)}</select></label>
          <label className="fl" htmlFor="soDate">Date<input className="fi" type="date" id="soDate" value={date} onChange={(e) => setDate(e.target.value)} /></label></div>
        <div className="tw" style={{ margin: ui.sp('4px 0 0') }}><table className="ptt2 pyt spt"><thead><tr><th>Item</th><th className="n">In stock</th><th className="n">Rate</th><th className="n">Qty</th><th>Unit</th><th className="n">Amount</th><th></th></tr></thead>
          <tbody id="soRowsI">{lines.length ? lines.map((l, k) => {
            const it = IT.find((i) => i.id === l.id);
            const stock = Number(it?.stock ?? 0);
            const need = (Number(l.qty) || 0) * (it?.packUnit === l.unit && it?.packSize ? Number(it.packSize) : 1);
            return <tr data-sok={k} key={k}><td><b style={{ fontWeight: 600 }}>{l.name}</b></td><td className={`n ${it?.kind !== 'service' && stock < need ? 'neg' : 'mu'}`}>{it?.kind === 'service' ? '—' : qfmt(stock)}</td><td className="n">{inr2f(rateOf(l))}</td>
              <td className="n"><input className="fi sm n" data-soq aria-label={`Quantity of ${l.name}`} value={l.qty} inputMode="decimal" style={{ width: 80 }} onChange={(e) => { const v = e.target.value.replace(/[^\d.]/g, ''); setLines((x) => x.map((y, i) => (i === k ? { ...y, qty: v } : y))); }} /></td>
              <td>{it?.packUnit && packOn ? <select className="fi sm" aria-label={`Unit for ${l.name}`} value={l.unit} onChange={(e) => { const v = e.target.value; setLines((x) => x.map((y, i) => (i === k ? { ...y, unit: v } : y))); }}><option value={it.packUnit}>{it.packUnit}</option><option value={it.unit}>{it.unit}</option></select> : l.unit}</td><td className="n">{inr2f(money(rateOf(l)).times(Number(l.qty) || 0).toFixed(2))}</td>
              <td><button type="button" className="ix" data-sodel={k} aria-label="Remove" onClick={() => setLines((x) => x.filter((_, i) => i !== k))}><Icon name="x" /></button></td></tr>;
          }) : <tr><td colSpan={7} className="ptempty">Add the items the customer wants.</td></tr>}</tbody>{lines.length ? <tfoot><tr><td colSpan={5}><b>Total</b></td><td className="n"><b id="soTotal">{inr2f(total.toFixed(2))}</b></td><td></td></tr></tfoot> : null}</table></div>
        <div className="cnadd"><input className="fi" id="soAddI" list="soItemsL" placeholder="+ Add an item (type to search)" autoComplete="off" onChange={(e) => {
          const it = IT.find((i) => i.name === e.target.value);
          if (!it) return;
          setLines((x) => (x.some((l) => l.id === it.id) ? x.map((l) => (l.id === it.id ? { ...l, qty: String((Number(l.qty) || 0) + 1) } : l)) : [...x, { id: it.id, name: it.name, qty: '1', unit: it.packUnit && packOn ? it.packUnit : it.unit }]));
          e.target.value = '';
          setTimeout(() => { const qs = document.querySelectorAll<HTMLInputElement>('#soRowsI [data-soq]'); const last = qs[qs.length - 1]; last?.focus(); last?.select(); }, 0);
        }} /><datalist id="soItemsL">{IT.map((i) => <option value={i.name} key={i.id} />)}</datalist></div>
        <label className="fl" htmlFor="soNote">Note<input className="fi" id="soNote" autoComplete="off" placeholder="e.g. Deliver by Saturday" value={note} onChange={(e) => setNote(e.target.value)} /></label>
        <p className="hint" style={{ margin: 0 }}>These are this customer’s rates. The order doesn’t change stock or dues; the invoice made from it does.</p>
        <div className="msg bad" id="soErr" role="alert">{err}</div>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', marginTop: ui.sp(12) }}><button className="btn" type="button" id="soCancel" onClick={close}>Cancel</button><button className="btn p" type="button" id="soSave" disabled={busy} onClick={() => void save()}>Save order</button></div>
      </div>
    </div>
  );
}
