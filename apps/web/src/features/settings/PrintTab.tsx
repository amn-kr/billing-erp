import { APP_NAME } from '../../lib/brand';
/**
 * Settings › Print & invoice, in two halves: Look & paper, and What prints (19 Dec 2026).
 * Choices save on their own into the shop settings (data.print) and drive the one
 * shared renderer (features/print/Paper): this preview, every preview window, Print and PDF.
 */
import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { create } from 'zustand';
import { STATES } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { inr2f } from '../../lib/format';
import type { ShopSettings } from '../../lib/settings';
import { useSettings } from '../../lib/settings';
import { Icon, RawIcon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { useBiz } from '../sales/InvoicePreview';
import { useSale, useSales } from '../sales/model';
import { Paper, PaperFit, columns, copiesOf, fromSale } from '../print/Paper';
import { sampleDoc } from '../print/sample';
import { usePrintStyles } from '../print/printer';
import { BOT, COLDEF, COLORS, COLS0, NAMES, PRINT_DEF, TOP, useHiddenCols, usePrintOpts, type ColSet, type PrintOpts } from '../print/opts';
import { Card, Col, Line, Opt, Seg, Tick } from './cards';
import { useSetTab } from './model';
import { txnOpts } from '../sales/editor/state';
import { ui } from '../../styles/uiSize';
import { desktop, type DesktopPrinter } from '../../lib/desktop';

export const PRINT_ICON = '<path d="M7 9V3h10v6M7 17H4v-7h16v7h-3M7 14h10v7H7z"/>';
const UP = '<path d="M6 15l6-6 6 6"/>';
const DN = '<path d="M6 9l6 6 6-6"/>';
const DEF = PRINT_DEF;

type Dlg = null | 'cols' | 'names';
type Sample = 'plain' | 'gst' | 'last';
export const usePrint = create<{ dlg: Dlg; sample: Sample; open: (d: Dlg) => void; setSample: (s: Sample) => void }>((set) => ({
  dlg: null, sample: 'plain', open: (dlg) => set({ dlg }), setSample: (sample) => set({ sample }),
}));

let timer: ReturnType<typeof setTimeout> | undefined;
/** The shop's print choices and a setter: the screen (and every open preview) changes at once, the server is told half a second later. */
function useEdit() {
  const o = usePrintOpts();
  const qc = useQueryClient();
  const { showToast } = useShell();
  const set = (p: Partial<PrintOpts>) => {
    const n = { ...o, ...p };
    qc.setQueriesData<ShopSettings>({ queryKey: ['settings'] }, (x) => (x ? { ...x, data: { ...x.data, print: n } } : x));
    clearTimeout(timer);
    timer = setTimeout(() => {
      api('/settings', { method: 'PATCH', body: { data: { print: n } } })
        .catch((e) => showToast(e instanceof ApiError ? e.message : 'Could not save the print settings.'))
        .finally(() => void qc.invalidateQueries({ queryKey: ['settings'] }));
    }, 500);
  };
  return { o, set };
}

/**
 * Windows app only (owner, 10 Nov 2026): the printer Print buttons use on THIS computer. Saved on the PC,
 * not in the shop's settings, so the counter PC and the office PC can each have their own.
 */
function PcPrinter() {
  const d = desktop();
  const { showToast } = useShell();
  const [list, setList] = useState<DesktopPrinter[] | null>(null);
  const [chosen, setChosen] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    d?.printers().then((r) => { if (live) { setList(r.printers); setChosen(r.chosen); } }).catch(() => live && setList([]));
    return () => { live = false; };
  }, [d]);
  if (!d) return null;
  const gone = !!chosen && !!list && !list.some((p) => p.name === chosen);
  const choose = (v: string) => {
    const n = v || null;
    d.choosePrinter(n).then((r) => { setChosen(r.chosen); showToast(r.chosen ? `Print buttons now print on ${r.chosen}` : 'Print buttons now open the print window', 'ok'); })
      .catch(() => showToast('Could not save the printer.', 'error'));
  };
  return (
    <Card id="cPrDevice" title="Printer on this PC" help="Print buttons go straight to this printer, on the paper chosen here. Each computer keeps its own choice.">
      <label className="st-f" htmlFor="pDevice">Printer
        <select className="fi" id="pDevice" value={chosen ?? ''} disabled={!list} onChange={(e) => choose(e.target.value)}>
          <option value="">Ask every time (open the print window)</option>
          {gone ? <option value={chosen!}>{chosen} (not connected)</option> : null}
          {(list ?? []).map((p) => <option key={p.name} value={p.name}>{p.displayName}</option>)}
        </select>
      </label>
      <p className="hint">{list && !list.length ? 'Windows shows no printers on this PC. Add the printer in Windows Settings › Bluetooth & devices › Printers & scanners, then open this page again.' : 'Ctrl+P still opens the print window, to pick another printer once.'}</p>
    </Card>
  );
}

/** The two halves of the tab, the live preview beside them, and their windows. */
export function PrintTab() {
  const { sub, setSub } = useSetTab();
  return (
    <>
      <div className="seg2 sm st-sub" id="prSub" role="tablist" aria-label="Print settings">
        {([['look', 'Look & paper'], ['what', 'What prints']] as const).map(([k, t]) => <button type="button" role="tab" aria-selected={sub === k} className={sub === k ? 'on' : ''} data-prsub={k} key={k} onClick={() => setSub(k)}>{t}</button>)}
      </div>
      {sub === 'look' ? <Look /> : <What />}
      <PrintPreview />
      <ColsDialog />
      <NamesDialog />
    </>
  );
}

/** Layout, colour, paper, the header and the party statement. */
function Look() {
  const { o, set } = useEdit();
  const open = usePrint((x) => x.open);
  return (
    <>
      <Col>
        <PcPrinter />
        <Card id="cPrLayout" title="Layout & colour">
          <Seg wide t="Invoice layout" v={o.theme} list={[['classic', 'Classic boxed'], ['simple', 'Simple'], ['tally', 'Tally']]} onChange={(theme) => set({ theme })}
            help={'Classic boxed: everything in one box with grid lines. Items get the most space.\nSimple: clean lines, without boxes.\nTally: the Tally Tax Invoice, with Ship to and Bill to, order and dispatch boxes and the HSN tax table. Long bills repeat the header on every page.'} />
          <span className="st-lb">Colour of lines and headings</span>
          <div className="st-cs" role="radiogroup" aria-label="Invoice colour">
            {COLORS.map(([n, c]) => <button className="po" type="button" role="radio" aria-checked={o.color === c} key={c} onClick={() => set({ color: c })}><span className="sw"><i style={{ background: c }}></i></span><b>{n}</b></button>)}
          </div>
          <Line t="Transaction names" help="The name printed at the top of each document, e.g. Tax Invoice or Quotation."><button type="button" className="btn st-btn" id="pNamesBtn" onClick={() => open('names')}>Change names</button></Line>
        </Card>
        <Card id="cPrStmt" title="Party statement">
          <Seg id="pStmt" wide t="Statement style" v={o.stmt} list={[['app', APP_NAME], ['accounting', 'Accounting']]} onChange={(stmt) => set({ stmt })}
            help={`How the Party Statement shows and prints. You can also switch on the statement itself.\n${APP_NAME}: type, details and the balance after every entry, with overdue amount.\nAccounting: the Tally ledger, with Particulars, Vch Type, Vch No., Debit and Credit and the closing balance.`} />
        </Card>
      </Col>
      <Col>
        <Card id="cPrHead" title="Header & paper" help="Your business details at the top of the invoice. They come from Settings › Business.">
          <span className="st-lb">Show at the top</span>
          <div className="st-cks">
            <Tick id="pName" t="Company name" on={o.showName} onChange={(v) => set({ showName: v })} />
            <Tick id="pAddr" t="Address" on={o.showAddr} onChange={(v) => set({ showAddr: v })} />
            <Tick id="pEmail" t="Email" on={o.showEmail} onChange={(v) => set({ showEmail: v })} />
            <Tick id="pPhone" t="Phone number" on={o.showPhone} onChange={(v) => set({ showPhone: v })} />
          </div>
          <Seg t="Paper size" v={o.paper} list={[['A4', 'A4'], ['A5', 'A5']]} onChange={(paper) => set({ paper })} />
          <Seg t="Orientation" v={o.landscape ? 'l' : 'p'} list={[['p', 'Portrait'], ['l', 'Landscape']]} onChange={(v) => set({ landscape: v === 'l' })} />
          <label className="st-f" htmlFor="pNameSize">Company name size<select className="fi" id="pNameSize" value={o.nameSize} onChange={(e) => set({ nameSize: e.target.value as PrintOpts['nameSize'] })}><option value="s">Small</option><option value="m">Medium</option><option value="l">Large</option><option value="xl">Extra large</option></select></label>
          <label className="st-f" htmlFor="pTextSize">Invoice text size<select className="fi" id="pTextSize" value={o.textSize} onChange={(e) => set({ textSize: e.target.value as PrintOpts['textSize'] })}><option value="s">Small</option><option value="m">Medium</option><option value="l">Large</option></select></label>
          <label className="st-f wide" htmlFor="pFirm">Firm name (optional)<input className="fi" id="pFirm" value={o.firm} placeholder="e.g. ABC Enterprises" autoComplete="off" onChange={(e) => set({ firm: e.target.value })} /></label>
        </Card>
      </Col>
    </>
  );
}

/** Which parts, columns, totals and copies print. */
function What() {
  const hidden = useHiddenCols();
  const { o, set } = useEdit();
  const open = usePrint((x) => x.open);
  const move = (k: 'top' | 'bot', i: number, d: -1 | 1) => { const a = [...o[k]] as string[]; const j = i + d; const t = a[i]!; a[i] = a[j]!; a[j] = t; set({ [k]: a } as Partial<PrintOpts>); };
  const without = (k: string) => o.hide.filter((x) => x !== k);
  const hid = (k: string, v: boolean) => set({ hide: v ? without(k) : [...o.hide, k] });
  const blocks = (k: 'top' | 'bot', lbl: Record<string, readonly [string, string]>) => (o[k] as string[]).map((b, i, a) => (
    <Opt key={b} id={`pB_${b}`} on={!o.hide.includes(b)} t={lbl[b]![0]} help={lbl[b]![1]} onChange={(v) => hid(b, v)}>
      <button type="button" className="ix" aria-label={`Move ${lbl[b]![0]} up`} disabled={!i} onClick={() => move(k, i, -1)}><RawIcon d={UP} /></button>
      <button type="button" className="ix" aria-label={`Move ${lbl[b]![0]} down`} disabled={i === a.length - 1} onClick={() => move(k, i, 1)}><RawIcon d={DN} /></button>
    </Opt>
  ));
  // two places could hide the amount in words before; now one tick turns both on, or the main one off
  const words = o.words && !o.hide.includes('words');
  return (
    <>
      <Col>
        <Card id="cPrPage" title="Page parts" help="Show, hide and order the parts of the invoice. The item table always prints and sits in the middle."
          act={<button type="button" className="btn st-btn" id="pReset" title="Back to the default order, parts, margins and text sizes" onClick={() => set({ top: DEF.top, bot: DEF.bot, hide: [], margin: DEF.margin, area: DEF.area, minRows: DEF.minRows, nameSize: DEF.nameSize, textSize: DEF.textSize })}>Reset</button>}>
          <span className="st-lb">Top of the page</span>
          {blocks('top', TOP)}
          <span className="st-lb">Bottom row (side by side)</span>
          {blocks('bot', BOT)}
          <Seg wide t="Item area" v={o.area} list={[['auto', 'Auto'], ['fill', 'Fill page'], ['min', 'Minimum rows']]} onChange={(area) => set({ area })}
            help={'Auto: the table is as tall as the items.\nFill page: the empty part of the table stretches down so the bottom row sits at the foot of the page.\nMinimum rows: the table always has at least this many rows.\nLong bills continue on the next page with the table headings repeated.'} />
          {o.area === 'min' ? <label className="st-f in" htmlFor="pMinRows">Minimum rows<input className="fi" id="pMinRows" type="number" min="1" max="40" inputMode="numeric" value={o.minRows} onChange={(e) => set({ minRows: e.target.value })} /></label> : null}
          <Seg wide t="Page margins" v={o.margin} list={[['narrow', 'Narrow'], ['normal', 'Normal'], ['wide', 'Wide']]} onChange={(margin) => set({ margin })} />
        </Card>
      </Col>
      <Col>
        <Card id="cPrTot" title="Item table & totals">
          <Line t="Item table columns" help={`Choose which columns print and what their headings say. Printing now: ${COLDEF.filter(([, k]) => o.cols[k].on && !hidden.includes(k)).map(([, k]) => o.cols[k].label).join(' · ')}`}><button type="button" className="btn st-btn" id="pColsBtn" onClick={() => open('cols')}>Choose columns</button></Line>
          <span className="st-lb">Print in the totals</span>
          <div className="st-cks">
            <Tick id="pB_amts" t="Amounts box" title="Sub total, taxes, total, received and balance" on={!o.hide.includes('amts')} onChange={(v) => hid('amts', v)} />
            <Tick id="pTq" t="Total quantity" title="The Total row at the bottom of the item table" on={o.totalQty} onChange={(v) => set({ totalQty: v })} />
            <Tick id="pRecv" t="Received amount" title="Money taken with this invoice" on={o.received} onChange={(v) => set({ received: v })} />
            <Tick id="pBal" t="Balance due" title="What the customer still owes on this invoice" on={o.balance} onChange={(v) => set({ balance: v })} />
            <Tick id="pPBal" t="Party’s balance" title="Everything the customer owes you, including this invoice" on={o.partyBal} onChange={(v) => set({ partyBal: v })} />
            <Tick id="pTax" t="Tax details" title="The GST table by rate (CGST, SGST or IGST). GST invoices only" on={o.taxTable} onChange={(v) => set({ taxTable: v })} />
            <Tick id="pSaved" t="“You saved”" title="How much less than MRP the customer paid" on={o.saved} onChange={(v) => set({ saved: v })} />
            <Tick id="pWords" t="Amount in words" title="Indian style, in lakh and crore" on={words} onChange={(v) => set(v ? { words: true, hide: without('words') } : { words: false })} />
            <Tick id="pGroup" t="Amounts with commas" title="Indian grouping, e.g. 1,25,000.00. Turned off: 125000.00" on={o.grouping} onChange={(v) => set({ grouping: v })} />
          </div>
        </Card>
        <Card id="cPrFoot" title="Footer & copies" help="The bottom row of the invoice. Each copy prints on its own page with its label at the top.">
          <label className="st-f wide" htmlFor="pTerms">Terms and conditions<textarea className="fi ta" id="pTerms" rows={2} placeholder="e.g. Goods once sold will not be taken back." value={o.terms} onChange={(e) => set({ terms: e.target.value })} /></label>
          {o.theme === 'tally' ? <label className="st-f wide" htmlFor="pDecl">Declaration (Tally layout)<textarea className="fi ta" id="pDecl" rows={3} placeholder="Leave empty to print no Declaration" value={o.declaration} onChange={(e) => set({ declaration: e.target.value })} /></label> : null}
          <label className="st-f wide" htmlFor="pSign">Signature text<input className="fi" id="pSign" value={o.sign} placeholder="Authorized Signatory" autoComplete="off" onChange={(e) => set({ sign: e.target.value })} /></label>
          <span className="st-lb">Also print</span>
          <div className="st-cks">
            <Tick id="pDesc" t="Description" title="The invoice’s description, when you add one in the sale" on={o.description} onChange={(v) => set({ description: v })} />
            <Tick id="pMode" t="Payment mode" title="Cash, UPI, card or bank next to the received amount" on={o.payMode} onChange={(v) => set({ payMode: v })} />
          </div>
          <span className="st-lb">Copies to print</span>
          <div className="st-cks c3">
            <Tick id="pOrig" t="Original" title="Original for recipient: for the customer" on={o.copies.orig} onChange={(v) => set({ copies: { ...o.copies, orig: v } })} />
            <Tick id="pDup" t="Duplicate" title="Duplicate for transporter: travels with the goods" on={o.copies.dup} onChange={(v) => set({ copies: { ...o.copies, dup: v } })} />
            <Tick id="pTrip" t="Triplicate" title="Triplicate for supplier: kept in your file" on={o.copies.trip} onChange={(v) => set({ copies: { ...o.copies, trip: v } })} />
          </div>
        </Card>
      </Col>
    </>
  );
}

/** the prototype's dialog frame (.ov.c > .mdl.wide, .dh header, buttons bottom right) */
function Dialog({ id, title, sub, onClose, children, foot }: { id: string; title: string; sub: string; onClose: () => void; children: React.ReactNode; foot: React.ReactNode }) {
  useEffect(() => { const k = (e: KeyboardEvent) => e.key === 'Escape' && onClose(); document.addEventListener('keydown', k); return () => document.removeEventListener('keydown', k); }, [onClose]);
  return (
    <div className="ov c" id={id} onClick={(e) => { if ((e.target as HTMLElement).id === id) onClose(); }}>
      <div className="mdl wide" role="dialog" aria-modal="true" aria-labelledby={id + 'T'}>
        <div className="dh"><div><h3 id={id + 'T'} style={{ margin: 0, fontSize: ui.fs(18) }}>{title}</h3><small className="mu">{sub}</small></div><button className="ib" type="button" aria-label="Close" onClick={onClose}><Icon name="x" /></button></div>
        {children}
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', flexWrap: 'wrap', marginTop: ui.sp(18) }}>{foot}</div>
      </div>
    </div>
  );
}

function ColsDialog() {
  const hidden = useHiddenCols();
  const { o, set } = useEdit();
  const { dlg, open } = usePrint();
  const [c, setC] = useState<ColSet>(o.cols);
  // fresh copy each time the dialog opens (not on every change while it is open)
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { if (dlg === 'cols') setC(o.cols); }, [dlg]);
  if (dlg !== 'cols') return null;
  const close = () => open(null);
  const pcols = columns(sampleDoc(false), { ...o, cols: c }, (v) => inr2f(String(v)));
  const row = ([, k, , , x]: (typeof COLDEF)[number]) => (
    <div className="mselr" key={k} style={{ padding: ui.sp('4px 0') }}><input type="checkbox" checked={c[k]!.on} disabled={x?.lock} aria-label={`Print ${COLS0[k]!.label}`} onChange={(e) => setC({ ...c, [k]: { ...c[k]!, on: e.target.checked } })} />
      <input className="fi" style={{ margin: 0, height: ui.h(36), flex: 1, minWidth: 0 }} value={c[k]!.label} aria-label={`Heading for ${COLS0[k]!.label}`} placeholder={COLS0[k]!.label} onChange={(e) => setC({ ...c, [k]: { ...c[k]!, label: e.target.value } })} /></div>
  );
  const grp = (g: 1 | 2 | 3, t: string, d: string) => <div><h4 style={{ margin: ui.sp('0 0 2px'), fontSize: ui.fs(14) }}>{t}</h4><p className="mu" style={{ margin: ui.sp('0 0 8px'), fontSize: ui.fs(12) }}>{d}</p>{COLDEF.filter((x) => x[0] === g && !hidden.includes(x[1])).map(row)}</div>;
  return (
    <Dialog id="ictm" title="Item table customisation" sub="Tick the columns to print. Type to change a heading, e.g. “Billed Qty”." onClose={close}
      foot={<><button className="btn" type="button" onClick={() => setC(COLS0)}>Reset columns</button><button className="btn p" type="button" id="ictmDone" onClick={() => { set({ cols: c }); close(); }}>Done</button></>}>
      <div className="tw" style={{ margin: ui.sp('14px 0 16px'), background: '#fff', borderRadius: 10, border: '1px solid var(--bd)' }}>
        <table className="ivtab" style={{ margin: 0 }}><thead><tr>{pcols.map((x) => <th key={x.key} className={x.n ? 'n' : undefined}>{x.label}</th>)}</tr></thead>
          <tbody><tr>{pcols.map((x) => <td key={x.key} className={x.n ? 'n' : undefined}>{x.v(sampleDoc(false).lines[0]!, 0)}</td>)}</tr></tbody></table></div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3,minmax(0,1fr))', gap: ui.sp(18), maxHeight: ui.h('calc(100vh - 360px)'), overflow: 'auto' }}>
        {grp(1, 'Item columns', 'Item Name always prints.')}
        {grp(2, 'Additional columns', 'From the item’s details.')}
        {grp(3, 'Amounts & taxes', 'Amount always prints.')}
      </div>
    </Dialog>
  );
}

function NamesDialog() {
  const { o, set } = useEdit();
  const { dlg, open } = usePrint();
  const [n, setN] = useState(o.names);
  const [bos, setBos] = useState(o.bos);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { if (dlg === 'names') { setN(o.names); setBos(o.bos); } }, [dlg]);
  if (dlg !== 'names') return null;
  const close = () => open(null);
  return (
    <Dialog id="tnm" title="Change transaction names" sub="The name printed at the top of each document. Your entries keep their numbers." onClose={close}
      foot={<><button className="btn" type="button" onClick={close}>Cancel</button><button className="btn p" type="button" id="tnmSave" onClick={() => { set({ names: n, bos }); close(); }}>Save</button></>}>
      <div className="two" style={{ marginTop: ui.sp(16) }}>
        {NAMES.map(([k, l, d], i) => (
          <div key={k}>
            <label className="fl" htmlFor={`tn_${k}`}>{l}<input className="fi" id={`tn_${k}`} value={n[k]} placeholder={d} autoComplete="off" onChange={(e) => setN({ ...n, [k]: e.target.value })} /></label>
            {i === 0 ? <label className="mselr" style={{ padding: ui.sp('0 0 6px') }}><input type="checkbox" checked={bos} onChange={(e) => setBos(e.target.checked)} /><span>Bill of Supply for sales without tax</span></label> : null}
          </div>
        ))}
      </div>
      <p className="hint" style={{ margin: ui.sp('6px 0 0') }}>Not listed because the app doesn’t have them yet: Other Income, Sale Order, Proforma Invoice.</p>
    </Dialog>
  );
}

/** Right column: the live preview, drawn by the shared renderer exactly as it prints. */
function PrintPreview() {
  const hidden = useHiddenCols();
  usePrintStyles();
  const o = usePrintOpts();
  const { sample, setSample } = usePrint();
  const biz = useBiz().data;
  const sdata = useSettings().data?.data ?? {};
  const upi = (sdata as { upi?: string }).upi ?? '';
  const last = useSales('invoice').data?.[0]?.id ?? null;
  const doc = useSale(sample === 'last' ? last : null).data;
  const d = sample === 'last' && doc ? fromSale(doc, { upi, txn: txnOpts(sdata) }) : sampleDoc(sample === 'gst', biz?.stateCode || '09');
  const copies = copiesOf(o);
  const opts: [Sample, string][] = [['plain', 'Bill without tax'], ['gst', 'GST bill'], ...(last ? [['last', 'Last invoice'] as [Sample, string]] : [])];
  return (
    <aside className="card pv" id="pv">
      <div className="hd"><h3>Live preview</h3><span className="pill">{o.paper} {o.landscape ? 'landscape' : 'portrait'}</span></div>
      <div className="pvc"><div className="seg2 sm" role="radiogroup" aria-label="Preview with">{opts.map(([k, t]) => <button role="radio" aria-checked={sample === k} className={sample === k ? 'on' : ''} key={k} data-pvs={k} onClick={() => setSample(k)}>{t}</button>)}</div></div>
      <div className="ppframe" id="pvPaper"><PaperFit o={o}><Paper d={{ ...d, hideCols: hidden }} o={o} biz={biz} states={STATES} /></PaperFit></div>
      <p className="pvsub" style={{ margin: ui.sp('10px 0 0') }}>{copies.length ? `Prints ${copies.length === 1 ? '1 copy' : copies.length + ' copies'}: ${copies.map((c) => c.split(' ')[0]).join(', ')}.` : 'No copy chosen: tick at least one under Copies to print.'}</p>
    </aside>
  );
}
