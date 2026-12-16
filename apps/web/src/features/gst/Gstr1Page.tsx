/**
 * GST › GSTR-1: the sales of a month or quarter in the return's own tables (worked out on the server by
 * packages/shared gstr1), each opened by a click, and the Excel file. Built from GST Check's parts.
 */
import { useState, type KeyboardEvent, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { money, stateName, type Amounts, type DocRow, type Gstr1, type HsnRow } from '@billing/shared';
import { api } from '../../lib/api';
import { saveFile, xlsxBlob } from '../../lib/files';
import { dmy, inr2f } from '../../lib/format';
import { useFitTables } from '../../lib/useFitTables';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { ui } from '../../styles/uiSize';
import { NIL_LABEL, gstr1Sheets } from './gstr1File';
import { PeriodPick, useGstPeriod } from './period';

type Data = Gstr1 & { month: string; name: string; gst: boolean; quarterly: boolean; filed: boolean; ended: boolean; gstin: string };
interface Check { problems: { level: string; area: string }[] }
type Key = 'b2b' | 'b2cl' | 'exp' | 'b2cs' | 'exemp' | 'cdnr' | 'cdnur' | 'hsnB2b' | 'hsnB2c' | 'docs';
const TABLES: [key: Key, no: string, title: string, what: string][] = [
  ['b2b', '4, 6B', 'Sales To Parties With GSTIN', 'B2B and SEZ, bill by bill'],
  ['b2cl', '5', 'Large Sales To Other States', 'Without GSTIN, bills above ₹1 lakh'],
  ['exp', '6A', 'Exports', 'Bills to overseas parties'],
  ['b2cs', '7', 'All Other Sales', 'Without GSTIN, totals by state and rate, less credit notes'],
  ['exemp', '8', 'Sales Without GST', 'Nil-rated, exempt and non-GST goods, less credit notes'],
  ['cdnr', '9B', 'Credit Notes, With GSTIN', 'Taken off table 4'],
  ['cdnur', '9B', 'Credit Notes, Without GSTIN', 'For large sales and exports'],
  ['hsnB2b', '12', 'HSN Summary, With GSTIN', 'Sales by HSN code, less credit notes'],
  ['hsnB2c', '12', 'HSN Summary, Without GSTIN', 'Sales by HSN code, less credit notes'],
  ['docs', '13', 'Document Numbers', 'Numbers used, with the cancelled ones'],
];

const add = (L: string[]) => L.reduce((a, x) => a.plus(x), money(0)).toFixed(2);
const sum = (L: Amounts[]): Amounts => ({ taxable: add(L.map((x) => x.taxable)), igst: add(L.map((x) => x.igst)), cgst: add(L.map((x) => x.cgst)), sgst: add(L.map((x) => x.sgst)) });
const isNote = (k: Key) => k === 'cdnr' || k === 'cdnur';
const place = (c: string) => `${c} · ${stateName(c)}`;
/** what a table has, and its totals */
function total(g: Data, k: Key): { count: string; t: Amounts | null } {
  const many = (n: number, one: string, more = one + 's') => (n ? `${n} ${n === 1 ? one : more}` : '');
  if (k === 'docs') return { count: many(g.docs.reduce((a, s) => a + s.total, 0), 'number'), t: null };
  if (k === 'exemp') return { count: many(g.exemp.length, 'row'), t: { taxable: add(g.exemp.flatMap((x) => [x.nil, x.exempt, x.nongst])), igst: '0', cgst: '0', sgst: '0' } };
  if (k === 'b2cs' || k === 'hsnB2b' || k === 'hsnB2c') return { count: many(g[k].length, 'row'), t: sum(g[k]) };
  const n = new Set((g[k] as DocRow[]).map((d) => d.id)).size;
  return { count: many(n, isNote(k) ? 'note' : 'bill'), t: sum(g[k] as DocRow[]) };
}
const press = (f: () => void) => ({ style: { cursor: 'pointer' }, tabIndex: 0, onClick: f, onKeyDown: (e: KeyboardEvent) => { if (e.key === 'Enter') f(); } });

export function Gstr1Page() {
  useFitTables();
  const nav = useNavigate();
  const { showToast } = useShell();
  const { ready, quarterly, month, setMonth } = useGstPeriod();
  const [open, setOpen] = useState<Key | null>(null);
  const q = useQuery({ queryKey: ['gstr1', month], queryFn: () => api<Data>(`/gst/gstr1?month=${month}`), staleTime: 0, enabled: ready });
  const chk = useQuery({ queryKey: ['gst-check', month], queryFn: () => api<Check>(`/gst/check?month=${month}`), staleTime: 0, enabled: ready });
  const g = q.data;
  // purchases and expenses are not part of this return
  const fix = chk.data?.problems.filter((p) => p.level === 'fix' && p.area !== 'Purchases' && p.area !== 'Expenses').length ?? 0;
  const word = quarterly ? 'quarter' : 'month';
  const t = TABLES.find((x) => x[0] === open);
  const excel = async () => {
    if (!g) return;
    try {
      saveFile(`GSTR-1 ${g.name}${g.gstin ? ' ' + g.gstin : ''}.xlsx`, await xlsxBlob(gstr1Sheets(g)));
      showToast('GSTR-1 downloaded');
    } catch { showToast('Could not make the Excel file. Try again.'); }
  };
  const doc = (d: DocRow) => (isNote(open!) ? nav('/credit-notes', { state: { view: d.id } }) : nav(`/sales/new?edit=${d.id}`));

  return (
    <section id="vGr1">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>GSTR-1</h1><span className="pttot">Your sales, in the tables of the return</span><div className="sp"></div>{g?.gst ? <button className="btn p" type="button" id="gr1Xls" onClick={() => void excel()}><Icon name="dn" />Download Excel</button> : null}</div>
      <div className="card bkrbar"><PeriodPick id="gr1Month" quarterly={quarterly} month={month} setMonth={setMonth} /></div>
      {!g ? (q.isError ? <div className="bkmsg bad"><Icon name="alert" /><span>Could not open this {word}. Try again.</span></div> : null) : !g.gst ? <div className="bkmsg">GST is not charged on your bills, so there is no GSTR-1 to file.</div> : <>
        <div className="sumrow" id="gr1Sum"><div><small>Net sales, before GST</small><b>{inr2f(g.net.taxable)}</b></div><div><small>IGST</small><b>{inr2f(g.net.igst)}</b></div><div><small>CGST</small><b>{inr2f(g.net.cgst)}</b></div><div><small>SGST</small><b>{inr2f(g.net.sgst)}</b></div></div>
        <div id="gr1Msg">{fix
          ? <div className="bkmsg bad"><Icon name="alert" /><span><b>{fix} {fix > 1 ? 'things' : 'thing'} to fix in the sales of {g.name}.</b> The return can be wrong or refused. <button type="button" className="lnk" onClick={() => nav('/gst-check')}>Open GST Check</button></span></div>
          : g.filed ? <div className="bkmsg ok"><Icon name="check" /><span><b>{g.name} is filed.</b> Its entries can’t be changed.</span></div>
            : !g.ended ? <div className="bkmsg"><span>{g.name} is not over yet, so these figures can still change.</span></div> : null}</div>
        {t ? <div className="card ptxc" id="gr1Open">
          <div className="ptfil" style={{ padding: ui.sp('12px 16px'), alignItems: 'center' }}><button type="button" className="btn sm" id="gr1Back" onClick={() => setOpen(null)}>All tables</button><b>{t[2]}</b><span className="mu">Table {t[1]}</span></div>
          <div className="tw" style={{ margin: 0 }}><Table k={t[0]} g={g} onDoc={doc} /></div></div>
          : <div className="card ptxc"><div className="tw" style={{ margin: 0 }}><table className="ptt2 bkt"><thead><tr><th>Table</th><th>What it has</th><th>Entries</th><th className="n">Value before GST</th><th className="n">IGST</th><th className="n">CGST</th><th className="n">SGST</th></tr></thead>
            <tbody id="gr1Rows">{TABLES.map(([k, no, title, what]) => {
              const { count, t: s } = total(g, k);
              const amt = (v: string) => (isNote(k) && Number(v) ? '−' : '') + inr2f(v);
              return <tr key={k} data-t={k} {...(count ? { className: 'psclk', ...press(() => setOpen(k)) } : {})}><td>{no}</td><td><b className="bkpn">{title}</b><small className="mu">{what}</small></td><td>{count || 'Nothing'}</td>
                {count && s ? [s.taxable, s.igst, s.cgst, s.sgst].map((v, i) => <td className="n" key={i}>{amt(v)}</td>) : <><td></td><td></td><td></td><td></td></>}</tr>;
            })}</tbody></table></div></div>}
        <p className="hint">Not in these tables: corrections to a return already filed, GST on advances, and sales through online marketplaces. Enter those on the GST portal. For exports, add the shipping bill there too.</p>
      </>}
    </section>
  );
}

function Table({ k, g, onDoc }: { k: Key; g: Data; onDoc: (d: DocRow) => void }) {
  const amounts = (a: Amounts) => [a.taxable, a.igst, a.cgst, a.sgst].map((v, i) => <td className="n" key={i}>{inr2f(v)}</td>);
  const H = ['Value before GST', 'IGST', 'CGST', 'SGST'];
  const frame = (heads: string[], nums: string[], rows: ReactNode) => <table className="ptt2 bkt"><thead><tr>{heads.map((h) => <th key={h}>{h}</th>)}{nums.map((h) => <th className="n" key={h}>{h}</th>)}</tr></thead><tbody id="gr1Detail">{rows}</tbody></table>;
  if (k === 'b2cs') return frame(['Place of supply'], ['GST', ...H], g.b2cs.map((r) => <tr key={r.pos + r.rate}><td>{place(r.pos)}</td><td className="n">{r.rate}%</td>{amounts(r)}</tr>));
  if (k === 'exemp') return frame(['Sales'], ['Nil-rated', 'Exempt', 'Non-GST'], g.exemp.map((x) => <tr key={x.key}><td>{NIL_LABEL[x.key]}</td>{[x.nil, x.exempt, x.nongst].map((v, i) => <td className="n" key={i}>{inr2f(v)}</td>)}</tr>));
  if (k === 'docs') return frame(['Document', 'From', 'To'], ['Total', 'Cancelled', 'Issued'], g.docs.map((s) => <tr key={s.kind + s.from}><td>{s.kind === 'invoice' ? 'Invoices' : 'Credit notes'}</td><td>{s.from}</td><td>{s.to}</td><td className="n">{s.total}</td><td className="n">{s.cancelled}</td><td className="n">{s.net}</td></tr>));
  if (k === 'hsnB2b' || k === 'hsnB2c') return frame(['HSN / SAC', 'Unit'], ['Quantity', 'GST', ...H], g[k].map((h: HsnRow) => <tr key={h.hsn + h.uqc + h.rate}><td>{h.hsn || 'Not entered'}</td><td>{h.uqc}</td><td className="n">{h.uqc === 'NA' ? '' : Number(h.qty).toLocaleString('en-IN')}</td><td className="n">{h.rate}%</td>{amounts(h)}</tr>));
  return frame(['Party', isNote(k) ? 'Credit note' : 'Bill', 'Place of supply'], [isNote(k) ? 'Note value' : 'Bill value', 'GST', ...H], g[k].map((d) => (
    <tr key={d.id + d.rate} className="psclk" {...press(() => onDoc(d))}><td><b className="bkpn">{d.name || 'Counter sale'}</b>{d.gstin ? <small className="mu">{d.gstin}</small> : null}</td><td>{d.number}<small className="mu">{dmy(d.date)}</small></td><td>{place(d.pos)}</td><td className="n">{inr2f(d.value)}</td><td className="n">{d.rate}%</td>{amounts(d)}</tr>
  )));
}
