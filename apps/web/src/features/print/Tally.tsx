/**
 * "Tally" print layout (owner, 17 Dec 2026): the boxed Tax Invoice of Tally, in the app's own
 * theme (Arial like all paper, the chosen line colour). Seller, Consignee (Ship to) and Buyer (Bill to) on the
 * left, the order and dispatch boxes on the right, the item table with Rate (Incl. of Tax),
 * the taxes and Round Off inside the table, the HSN-wise tax table, the tax in words, the
 * Declaration and the signature.
 *
 * A long bill prints on several pages: each page repeats the whole header, pages before the
 * last end with "continued to page number N", and only the last page carries the totals.
 * The pages are split by measuring the real rows in a hidden copy (see tallySplit.ts).
 *
 * The columns and boxes need about an A4 sheet. On a smaller one (A5, a sheet on its side)
 * the whole page prints smaller, only as much as it must, so that nothing is cut
 * (owner, 25 Dec 2026; the phone app's PDF does the same).
 *
 * Only the look differs from the other layouts: every amount comes from the saved bill.
 */
import { useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { amountInWords, money, netLines } from '@billing/shared';
import { inr2f } from '../../lib/format';
import { qfmt } from '../items/ItemsPage';
import type { PrintOpts } from './opts';
import { docNo, docTitle, stateName, type Biz, type PDoc, type PLine } from './Paper';
import { estimatePages, splitPages } from './tallySplit';

const MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
/** "01 Apr 2026", as on the approved picture */
export const dMon = (iso?: string | null) => {
  if (!iso) return '';
  const [y, m, d] = iso.slice(0, 10).split('-');
  return y && m && d ? `${d} ${MON[Number(m) - 1] ?? ''} ${y}` : '';
};
const r2 = (n: number) => Math.round(n * 100) / 100;
const upiOk = (v: string) => /^[\w.\-]{2,}@[a-zA-Z][\w.\-]{1,}$/.test((v || '').trim());
const pct = (n: number) => n.toLocaleString('en-IN', { maximumFractionDigits: 2 }) + '%';

interface TCol { k: string; h: ReactNode; w?: number; n?: boolean; v: (l: PLine, i: number) => ReactNode }

/** One row of the HSN table: taxable value and tax of an HSN code at one GST rate, after the bill discount. */
export function hsnRows(d: PDoc): { hsn: string; rate: number; tv: number; tx: number }[] {
  const net = netLines({ ...d, tax: money(d.cgst).plus(money(d.sgst)).plus(money(d.igst)) }, d.lines);
  const out = new Map<string, { hsn: string; rate: number; tv: number; tx: number }>();
  d.lines.forEach((l, i) => {
    const rate = Number(l.gst);
    const k = `${l.hsn}|${rate}`;
    const r = out.get(k) ?? { hsn: l.hsn, rate, tv: 0, tx: 0 };
    r.tv += net[i]!.taxable.toNumber();
    r.tx += net[i]!.tax.toNumber();
    out.set(k, r);
  });
  return [...out.values()].map((r) => ({ ...r, tv: r2(r.tv), tx: r2(r.tx) }));
}

export function Tally({ d, o, biz, states, copy, style, w, h, pad }: { d: PDoc; o: PrintOpts; biz?: Biz; states: readonly (readonly [string, string])[]; copy: string; style: CSSProperties; w: number; h: number; pad: number }) {
  const m = (v: string | number) => (o.grouping ? inr2f(String(v)) : Number(v).toFixed(2));
  const g = d.taxMode === 'gst';
  const dc = d.kind === 'challan';
  const q = d.kind === 'quotation';
  const inter = Number(d.igst) > 0;
  const show = (b: string) => !o.hide.includes(b);
  const name = biz?.name || 'My Business';
  const title = docTitle(d, o);
  const st = (c?: string) => (c ? `${stateName(c, states)}, Code : ${c}` : '');
  const anyDisc = !dc && d.lines.some((l) => Number(l.discPct) > 0);

  /* ---------- item columns: fixed, as in Tally ---------- */
  const qn = (l: PLine) => Number(l.qty) || 1;
  const base = (l: PLine) => {
    const dd = Number(l.discPct) > 0 ? 1 - Number(l.discPct) / 100 : 1;
    return m(r2(Number(g ? l.taxable : l.amount) / qn(l) / dd));
  };
  const cols: TCol[] = [
    { k: 'sl', h: <>Sl<br />No.</>, w: 28, v: (_, i) => i + 1 },
    { k: 'name', h: dc ? 'Description of Goods' : 'Description of Goods', v: (l) => <><b>{l.name}</b>{l.batch ? <small className="tlbatch">{l.batch}</small> : null}</> },
    ...(g ? [{ k: 'hsn', h: 'HSN/SAC', w: 68, v: (l: PLine) => l.hsn }] : []),
    ...(g && !dc ? [{ k: 'gst', h: <>GST<br />Rate</>, w: 44, n: true, v: (l: PLine) => `${Number(l.gst)} %` }] : []),
    { k: 'qty', h: 'Quantity', w: 72, n: true, v: (l) => <b>{qfmt(l.qty)} {l.unit}</b> },
    ...(dc ? [] : [
      ...(g ? [{ k: 'incl', h: <>Rate<br />(Incl. of Tax)</>, w: 72, n: true, v: (l: PLine) => m(r2(Number(l.amount) / qn(l))) }] : []),
      { k: 'rate', h: 'Rate', w: g ? 64 : 76, n: true, v: base },
    ]),
    { k: 'per', h: 'per', w: 38, v: (l) => l.unit },
    ...(anyDisc ? [{ k: 'disc', h: <>Disc.<br />%</>, w: 44, n: true, v: (l: PLine) => (Number(l.discPct) > 0 ? `${r2(Number(l.discPct))} %` : '') }] : []),
    ...(dc ? [] : [{ k: 'amount', h: 'Amount', w: 92, n: true, v: (l: PLine) => <b>{m(g ? l.taxable : l.amount)}</b> }]),
  ];
  const nc = cols.length;
  const amtCol = cols.findIndex((c) => c.k === 'amount');
  const qtyCol = cols.findIndex((c) => c.k === 'qty');

  /* ---------- the header, the same on every page ---------- */
  const addr = (line?: string, city?: string, pin?: string) => [...(line ?? '').split('\n'), [city, pin].filter(Boolean).join(', ')].map((x) => x.trim()).filter(Boolean);
  const kv = (gstin: string, state: string) => (gstin || state ? <div className="tlkv">{g && gstin ? <><small>GSTIN/UIN</small><small>: {gstin}</small></> : null}{state ? <><small>State</small><small>: {state}</small></> : null}</div> : null);
  const buyer = { name: d.party.name, lines: addr(d.party.address, d.party.city, d.party.pin), gstin: d.party.gstin, state: st(d.party.state || (g ? d.placeOfSupply : '')), phone: d.party.phone };
  const ship = d.ship ? { ...buyer, name: d.ship.name, lines: d.ship.address.split('\n').map((x) => x.trim()).filter(Boolean), gstin: d.ship.gstin, state: st(d.ship.state) } : buyer;
  const party = (lbl: string, p: typeof buyer) => (
    <div><span>{lbl}</span><b>{p.name}</b>{p.lines.map((x, i) => <small key={i}>{x}</small>)}{!p.lines.length && p.phone ? <small>Phone: {p.phone}</small> : null}{kv(p.gstin, p.state)}</div>
  );
  const T = d.tl ?? { challanNo: '', poNo: '', poDate: '', quote: '', ewb: '', transport: '', vehicle: '', deliveryDate: '', deliveryTerms: '' };
  const noLbl = dc ? 'Challan No.' : q ? 'Quotation No.' : d.kind === 'credit_note' ? 'Credit Note No.' : 'Invoice No.';
  const terms = d.mode === 'cash' ? `Cash${d.payMode ? ` · ${d.payMode}` : ''}` : `Credit${d.dueDate ? ` · Due ${dMon(d.dueDate)}` : ''}`;
  const meta: [string, string][] = [
    ...(d.hideNo ? [] : [[noLbl, docNo(d)] as [string, string]]), ['Dated', dMon(d.date) + (d.time ? ` · ${d.time}` : '')],
    dc ? ['Reference', d.dc?.sub[1] ?? ''] : ['Challan No.', T.challanNo], q ? ['Valid Till', dMon(d.dueDate)] : dc ? ['Mode/Terms of Payment', ''] : ['Mode/Terms of Payment', terms],
    ["Buyer's Order No.", T.poNo], ['Dated', dMon(T.poDate)],
    ['Quotation No.', q ? '' : T.quote], g ? ['E-way Bill No.', T.ewb] : ['Other References', ''],
    ['Dispatched through', T.transport], ['Vehicle / Bilty No.', T.vehicle],
    ['Delivery Date', dMon(T.deliveryDate)], g ? ['Place of Supply', `${stateName(d.placeOfSupply, states)} (${d.placeOfSupply})`] : ['Destination', d.party.city],
  ];
  if (meta.length % 2) meta.push(['', '']);
  const header = (
    <div className="tltop" data-m="top">
      <div className="tllf">
        <div className="tlsh">{o.showName ? <b>{name}</b> : null}{o.showAddr ? addr(biz?.address, biz?.city, biz?.pin).map((x, i) => <small key={i}>{x}</small>) : null}
          {o.showPhone && biz?.phone ? <small>Phone: {biz.phone}</small> : null}{o.showEmail && biz?.email ? <small>Email: {biz.email}</small> : null}{o.firm ? <small>Firm Name: {o.firm}</small> : null}
          {kv(biz?.gstin ?? '', st(biz?.stateCode))}</div>
        {party(dc ? 'Consignee (Deliver to)' : 'Consignee (Ship to)', ship)}
        {party('Buyer (Bill to)', buyer)}
      </div>
      <div className="tlrt">{meta.map(([k, v], i) => <div key={i}>{k ? <><span>{k}</span><b>{v}</b></> : null}</div>)}<div className="tlwide"><span>Terms of Delivery</span><b>{T.deliveryTerms}</b></div></div>
    </div>
  );
  const thead = <thead data-m="thead"><tr>{cols.map((c) => <th key={c.k} className={c.k === 'name' ? 'tlnm' : undefined}>{c.h}</th>)}</tr></thead>;
  const colgroup = <colgroup>{cols.map((c) => <col key={c.k} style={c.w ? { width: c.w } : undefined} />)}</colgroup>;

  /* ---------- the last page's rows and tail ---------- */
  const empty = (k: string, label: ReactNode, v: ReactNode, cls = 'tax') => <tr className={cls} key={k} data-e>{cols.map((c, i) => <td key={c.k} className={i === amtCol ? 'n' : c.k === 'name' ? 'l' : undefined}>{c.k === 'name' ? label : i === amtCol ? v : null}</td>)}</tr>;
  const sum = d.lines.reduce((a, l) => a.plus(money(g ? l.taxable : l.amount)), money(0));
  const signed = (v: number) => `(${v >= 0 ? '+' : '-'})${m(Math.abs(v))}`;
  const lastRows: ReactNode[] = [];
  if (o.description && d.description) lastRows.push(<tr className="tldesc" key="desc" data-e>{cols.map((c) => <td key={c.k}>{c.k === 'name' ? d.description : null}</td>)}</tr>);
  if (!dc) {
    lastRows.push(<tr className="tlsub" key="sub" data-e>{cols.map((c, i) => <td key={c.k} className={i === amtCol ? 'n tlrule' : undefined}>{i === amtCol ? m(sum.toFixed(2)) : null}</td>)}</tr>);
    if (Number(d.billDiscount)) lastRows.push(empty('disc', <><i className="tlless">Less :</i> Discount</>, <b>(-){m(d.billDiscount)}</b>));
    if (g) {
      if (inter) lastRows.push(empty('igst', 'IGST', <b>{m(d.igst)}</b>));
      else lastRows.push(empty('cgst', 'CGST', <b>{m(d.cgst)}</b>), empty('sgst', 'SGST', <b>{m(d.sgst)}</b>));
    }
    if (Number(d.tcs)) lastRows.push(empty('tcs', 'TCS', <b>{m(d.tcs)}</b>));
    if (Number(d.transport)) lastRows.push(empty('tr', 'Transport Charge', <b>{m(d.transport)}</b>));
    if (Number(d.labour)) lastRows.push(empty('lab', 'Labour Charge', <b>{m(d.labour)}</b>));
    if (Number(d.bankCharge)) lastRows.push(empty('bank', 'Bank Comm.', <b>{m(d.bankCharge)}</b>));
    if (Number(d.roundAmount)) lastRows.push(empty('round', 'Round Off', <b>{signed(Number(d.roundAmount))}</b>));
  }
  const qty = d.lines.reduce((a, l) => a.plus(money(l.qty)), money(0));
  const totalRow = (
    <tr className="tltot" key="tot" data-e>{cols.map((c, i) => <td key={c.k} className={i === amtCol ? 'n tlbig' : c.k === 'name' || i === qtyCol ? 'n' : undefined}>{c.k === 'name' ? 'Total' : i === qtyCol && o.totalQty ? qfmt(qty.toFixed(3)) : i === amtCol ? `₹ ${m(d.total)}` : null}</td>)}</tr>
  );
  const rates = g && o.taxTable ? hsnRows(d) : [];
  const tax = money(d.cgst).plus(money(d.sgst)).plus(money(d.igst));
  const notes = d.notes || o.terms;
  const tail = dc ? (
    <div className="tlft" data-e><div className="tlsig"><b>Received by</b><span>Name &amp; Signature</span></div><div className="tlsig"><b>for {name}</b><span>{o.sign || 'Authorised Signatory'}</span></div></div>
  ) : (
    <>
      {o.words && show('words') ? <div className="tlwd" data-e><div><span>Amount Chargeable (in words)</span><b>{d.words}</b></div><i>E. &amp; O.E</i></div> : null}
      {rates.length ? (
        <table className="tlhs" data-e>
          <thead>{inter
            ? <><tr><th rowSpan={2} className="l">HSN/SAC</th><th rowSpan={2}>Taxable<br />Value</th><th colSpan={2}>IGST</th><th rowSpan={2}>Total<br />Tax Amount</th></tr><tr><th>Rate</th><th>Amount</th></tr></>
            : <><tr><th rowSpan={2} className="l">HSN/SAC</th><th rowSpan={2}>Taxable<br />Value</th><th colSpan={2}>CGST</th><th colSpan={2}>SGST/UTGST</th><th rowSpan={2}>Total<br />Tax Amount</th></tr><tr><th>Rate</th><th>Amount</th><th>Rate</th><th>Amount</th></tr></>}</thead>
          <tbody>
            {rates.map((r) => <tr key={r.hsn + r.rate}><td>{r.hsn}</td><td className="n">{m(r.tv)}</td>{inter
              ? <><td className="c">{pct(r.rate)}</td><td className="n">{m(r.tx)}</td></>
              : <><td className="c">{pct(r.rate / 2)}</td><td className="n">{m(r2(r.tx / 2))}</td><td className="c">{pct(r.rate / 2)}</td><td className="n">{m(r2(r.tx / 2))}</td></>}<td className="n">{m(r.tx)}</td></tr>)}
            <tr className="tlht"><td className="n">Total</td><td className="n">{m(d.taxable)}</td>{inter ? <><td></td><td className="n">{m(d.igst)}</td></> : <><td></td><td className="n">{m(d.cgst)}</td><td></td><td className="n">{m(d.sgst)}</td></>}<td className="n">{m(tax.toFixed(2))}</td></tr>
          </tbody>
        </table>
      ) : null}
      {g && tax.gt(0) ? <div className="tltw" data-e><span>Tax Amount (in words) : </span><b>{amountInWords(tax)}</b></div> : null}
      <div className="tlft" data-e>
        <div>{o.declaration && !q ? <><u>Declaration</u><p>{o.declaration}</p></> : null}
          {notes && show('terms') ? <><u>Terms and Conditions</u><p className="ivxpre">{notes}</p></> : null}
          {upiOk(d.upi) && !q && show('bank') ? <p className="tlbk"><span>UPI : </span>{d.upi}</p> : null}</div>
        <div className="tlsig"><b>for {name}</b><span>{o.sign || 'Authorised Signatory'}</span></div>
      </div>
    </>
  );
  const cg = `This is a Computer Generated ${dc ? 'Document' : q ? 'Quotation' : d.kind === 'credit_note' ? 'Credit Note' : 'Invoice'}`;

  /** `k`: the page is laid out on a sheet k times the real one, then shown k times smaller */
  const page = (rows: PLine[], from: number, p: number, last: boolean, k: number, measure = false) => (
    <div className="tlpg ppage" key={p} style={{ ...style, width: w * k, height: measure ? 'auto' : h * k, padding: pad * k, ...(k > 1 ? { zoom: 1 / k, '--phmm': `calc(${(style as Record<string, string>)['--phmm']} * ${k})` } as CSSProperties : null) }}>
      {d.cancelled ? <div className="ivcan">CANCELLED</div> : null}
      <div className="tlt" data-m="title"><b>{p ? `${title} (Page ${p + 1})` : title}</b>{copy ? <small>{copy}</small> : null}</div>
      <div className="tlbox">
        {header}
        <div className="tlit"><table>{colgroup}{thead}
          <tbody>
            {rows.map((l, i) => <tr key={i} data-r>{cols.map((c) => <td key={c.k} className={c.n ? 'n' : c.k === 'sl' ? 'c' : undefined}>{c.v(l, from + i)}</td>)}</tr>)}
            {last ? lastRows : null}
            {measure ? null : <tr className="tlfill">{cols.map((c) => <td key={c.k}></td>)}</tr>}
            {last ? totalRow : null}
          </tbody></table></div>
        {last ? tail : null}
        {!last || measure ? <div className="tlcont" data-c>continued to page number {p + 2}</div> : null}
      </div>
      <div className="tlcg" data-m="cg">{cg}</div>
    </div>
  );

  /* ---------- split into pages by measuring a hidden copy ---------- */
  const key = JSON.stringify([d, o, biz, copy, w, h, pad]);
  const [split, setSplit] = useState<{ key: string; pages: number[]; k: number } | null>(null);
  const meas = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    let live = true;
    const run = () => {
      const el = meas.current;
      const sheet = el?.firstElementChild as HTMLElement | null;
      if (!live || !el || !sheet) return;
      const hh = (sel: string) => [...el.querySelectorAll<HTMLElement>(sel)].reduce((a, x) => a + x.getBoundingClientRect().height, 0);
      const wide = () => [...el.querySelectorAll<HTMLElement>('table')].some((t) => t.offsetWidth > t.parentElement!.clientWidth + 1);
      // printed pages are 1 mm shorter than the screen page (296 mm): leave a little room; the stamp has 12 px under it
      const roomAt = (k: number) => (h - 2 * pad - 8) * k - hh('[data-m]') - 2 - (d.cancelled ? hh('.ivcan') + 12 : 0);
      let k = 1;
      // the smallest sheet on which every column fits and the last page's tail fits under the header
      while (k < 3 && (wide() || hh('[data-e]') > roomAt(k))) {
        k = Math.round((k + 0.05) * 100) / 100;
        sheet.style.width = `${w * k}px`;
        sheet.style.padding = `${pad * k}px`;
      }
      const room = roomAt(k);
      const rows = [...el.querySelectorAll<HTMLElement>('tr[data-r]')].map((x) => x.getBoundingClientRect().height);
      const cont = hh('[data-c]'), tail = hh('[data-e]');
      sheet.style.width = `${w}px`;
      sheet.style.padding = `${pad}px`;
      if (room <= 0 || rows.some((x) => !x)) return;
      const pages = splitPages(rows, { rows: room, cont, tail });
      setSplit((s) => (s && s.key === key && s.k === k && s.pages.join() === pages.join() ? s : { key, pages, k }));
    };
    run();
    void document.fonts?.ready.then(run);
    return () => { live = false; };
  }, [key, w, h, pad, d.cancelled]);
  const k = split && split.key === key ? split.k : 1;
  const pages = split && split.key === key ? split.pages : estimatePages(d.lines.length);
  let at = 0;
  const out = pages.map((n, p) => { const from = at; at += n; return page(d.lines.slice(from, from + n), from, p, p === pages.length - 1, k); });
  return (
    <>
      {out}
      {typeof document !== 'undefined' ? createPortal(<div ref={meas} className="tlmeasure" aria-hidden="true">{page(d.lines, 0, 0, true, 1, true)}</div>, document.body) : null}
    </>
  );
}
