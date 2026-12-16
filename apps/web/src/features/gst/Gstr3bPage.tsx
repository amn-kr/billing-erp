/**
 * GST › GSTR-3B: the summary return of a month or quarter (packages/shared gstr3b, worked out on the
 * server) and what is left to pay after the credit (gstOffset). Built from GSTR-1's parts.
 */
import { useState, type KeyboardEvent, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { gstOffset, stateName, type Amounts, type CreditBox, type Gstr3b, type Heads, type InwardRow } from '@billing/shared';
import { api } from '../../lib/api';
import { saveFile, xlsxBlob } from '../../lib/files';
import { dmy, inr2f } from '../../lib/format';
import { useFitTables } from '../../lib/useFitTables';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { ui } from '../../styles/uiSize';
import { BOX_LABEL, KIND_LABEL, gstr3bSheets } from './gstr3bFile';
import { PeriodPick, useGstPeriod } from './period';

type Data = Gstr3b & { month: string; name: string; gst: boolean; quarterly: boolean; filed: boolean; ended: boolean; gstin: string };
type Key = 'gstr1' | 'interState' | 'reverse' | CreditBox | 'inward';
const press = (f: () => void) => ({ className: 'psclk', style: { cursor: 'pointer' }, tabIndex: 0, onClick: f, onKeyDown: (e: KeyboardEvent) => { if (e.key === 'Enter') f(); } });
const some = (a: Amounts) => [a.taxable, a.igst, a.cgst, a.sgst].some(Number);
const HEADS = [['igst', 'IGST'], ['cgst', 'CGST'], ['sgst', 'SGST']] as const;
const TITLE: Record<Exclude<Key, 'gstr1'>, string> = { ...BOX_LABEL, interState: 'Sales to other states', reverse: 'Reverse charge', inward: 'Purchases without GST' };

export function Gstr3bPage() {
  useFitTables();
  const nav = useNavigate();
  const { showToast } = useShell();
  const { ready, quarterly, month, setMonth } = useGstPeriod();
  const [open, setOpen] = useState<Exclude<Key, 'gstr1'> | null>(null);
  /** credit already on the portal, typed for this period only */
  const [had, setHad] = useState<{ month: string; v: Partial<Heads> }>({ month: '', v: {} });
  const opening = had.month === month ? had.v : {};
  const q = useQuery({ queryKey: ['gstr3b', month], queryFn: () => api<Data>(`/gst/gstr3b?month=${month}`), staleTime: 0, enabled: ready });
  const chk = useQuery({ queryKey: ['gst-check', month], queryFn: () => api<{ problems: { level: string }[] }>(`/gst/check?month=${month}`), staleTime: 0, enabled: ready });
  const g = q.data;
  const o = g ? gstOffset(g, opening) : null;
  const fix = chk.data?.problems.filter((p) => p.level === 'fix').length ?? 0;
  const word = quarterly ? 'quarter' : 'month';
  const excel = async () => {
    if (!g || !o) return;
    try {
      saveFile(`GSTR-3B ${g.name}${g.gstin ? ' ' + g.gstin : ''}.xlsx`, await xlsxBlob(gstr3bSheets(g, o)));
      showToast('GSTR-3B downloaded');
    } catch { showToast('Could not make the Excel file. Try again.'); }
  };
  const go = (k: Key) => (k === 'gstr1' ? nav('/gstr-1') : setOpen(k));
  const doc = (r: InwardRow) => (r.kind === 'expense' ? nav('/expenses', { state: { open: 'EX:' + r.number } }) : nav(`/purchases/new?edit=${r.id}`));

  const line = (no: string, title: string, what: string, a: Amounts, k: Key, valueOnly = false) => (
    <tr data-t={k} {...(some(a) ? press(() => go(k)) : {})}><td>{no}</td><td><b className="bkpn">{title}</b><small className="mu">{what}</small></td>
      <td className="n">{inr2f(a.taxable)}</td>{HEADS.map(([h]) => <td className="n" key={h}>{valueOnly ? '' : inr2f(a[h])}</td>)}</tr>
  );
  const none = { igst: '0', cgst: '0', sgst: '0' };

  return (
    <section id="vGr3">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>GSTR-3B</h1><span className="pttot">Tax on your sales, your credit, and what to pay</span><div className="sp"></div>{g?.gst ? <button className="btn p" type="button" id="gr3Xls" onClick={() => void excel()}><Icon name="dn" />Download Excel</button> : null}</div>
      <div className="card bkrbar"><PeriodPick id="gr3Month" quarterly={quarterly} month={month} setMonth={setMonth} /></div>
      {!g || !o ? (q.isError ? <div className="bkmsg bad"><Icon name="alert" /><span>Could not open this {word}. Try again.</span></div> : null) : !g.gst ? <div className="bkmsg">GST is not charged on your bills, so there is no GSTR-3B to file.</div> : <>
        <div className="sumrow" id="gr3Sum"><div><small>Tax on sales</small><b>{inr2f(add(o.tax))}</b></div><div><small>Paid with credit</small><b>{inr2f(add(o.used))}</b></div><div><small>Reverse charge</small><b>{inr2f(add(o.reverse))}</b></div><div><small>To pay in cash</small><b>{inr2f(o.cashTotal)}</b></div></div>
        <div id="gr3Msg">{fix
          ? <div className="bkmsg bad"><Icon name="alert" /><span><b>{fix} {fix > 1 ? 'things' : 'thing'} to fix for {g.name}.</b> The return can be wrong until {fix > 1 ? 'these are' : 'this is'} put right. <button type="button" className="lnk" onClick={() => nav('/gst-check')}>Open GST Check</button></span></div>
          : g.filed ? <div className="bkmsg ok"><Icon name="check" /><span><b>{g.name} is filed.</b> Its entries can’t be changed.</span></div>
            : !g.ended ? <div className="bkmsg"><span>{g.name} is not over yet, so these figures can still change.</span></div> : null}</div>
        {open ? <div className="card ptxc" id="gr3Open">
          <div className="ptfil" style={{ padding: ui.sp('12px 16px'), alignItems: 'center' }}><button type="button" className="btn sm" id="gr3Back" onClick={() => setOpen(null)}>All tables</button><b>{TITLE[open]}</b></div>
          <div className="tw" style={{ margin: 0 }}><Detail k={open} g={g} onDoc={doc} /></div></div> : <>
          <div className="card ptxc" style={{ marginBottom: ui.sp(14) }}>
            <div className="ptfil" style={{ padding: ui.sp('12px 16px'), alignItems: 'center' }}><b>Payment</b><span className="mu">An estimate. The GST portal makes the final one.</span></div>
            <div className="tw" style={{ margin: 0 }}><table className="ptt2 bkt"><thead><tr><th>Step</th>{HEADS.map(([h, n]) => <th className="n" key={h}>{n}</th>)}</tr></thead><tbody id="gr3Pay">
              <tr><td>Tax on sales</td>{HEADS.map(([h]) => <td className="n" key={h}>{inr2f(o.tax[h])}</td>)}</tr>
              <tr><td>Credit of this {word}</td>{HEADS.map(([h]) => <td className="n" key={h}>{inr2f(g.netCredit[h])}</td>)}</tr>
              <tr><td>Credit already on the portal<small className="mu">Type it from your Electronic Credit Ledger</small></td>{HEADS.map(([h, n]) => <td className="n" key={h}><input className="fi" id={`gr3Had-${h}`} inputMode="decimal" aria-label={`${n} credit already on the portal`} placeholder="0.00" style={{ width: ui.w(120), margin: '0 0 0 auto', textAlign: 'right' }} value={opening[h] ?? ''} onChange={(e) => { const v = e.target.value.replace(/,/g, ''); if (/^\d{0,11}(\.\d{0,2})?$/.test(v)) setHad({ month, v: { ...opening, [h]: v } }); }} /></td>)}</tr>
              <tr><td>Paid with credit</td>{HEADS.map(([h]) => <td className="n" key={h}>{inr2f(o.used[h])}</td>)}</tr>
              <tr><td>Reverse charge, always in cash</td>{HEADS.map(([h]) => <td className="n" key={h}>{inr2f(o.reverse[h])}</td>)}</tr>
              <tr><td><b className="bkpn">To pay in cash</b></td>{HEADS.map(([h]) => <td className="n" key={h} data-cash={h}><b>{inr2f(o.cash[h])}</b></td>)}</tr>
              <tr><td>Credit left for later</td>{HEADS.map(([h]) => <td className="n" key={h}>{inr2f(o.left[h])}</td>)}</tr>
            </tbody></table></div></div>
          <div className="card ptxc"><div className="tw" style={{ margin: 0 }}><table className="ptt2 bkt"><thead><tr><th>Table</th><th>What it has</th><th className="n">Value before GST</th>{HEADS.map(([h, n]) => <th className="n" key={h}>{n}</th>)}</tr></thead><tbody id="gr3Rows">
            {line('3.1 (a)', 'Taxable Sales', 'Less credit notes, same as GSTR-1', g.sales, 'gstr1')}
            {line('3.1 (b)', 'Exports And SEZ', 'Zero-rated sales', g.zeroRated, 'gstr1')}
            {line('3.1 (c)', 'Nil-Rated And Exempt Sales', 'No GST on these', g.exempt, 'gstr1', true)}
            {line('3.1 (d)', 'Reverse Charge Purchases', 'You pay this GST, not the supplier', g.reverse, 'reverse')}
            {line('3.1 (e)', 'Non-GST Sales', 'Goods outside GST', g.nonGst, 'gstr1', true)}
            {line('3.2', 'Sales To Other States', 'Without GSTIN or to Composition parties, already in 3.1', { ...none, ...total(g) }, 'interState')}
            {line('4 (A)(1)', 'Credit: Import Of Goods', 'From overseas suppliers', g.credit.importGoods, 'importGoods')}
            {line('4 (A)(2)', 'Credit: Import Of Services', 'From overseas suppliers, under reverse charge', g.credit.importServices, 'importServices')}
            {line('4 (A)(3)', 'Credit: Reverse Charge', 'The GST you pay yourself', g.credit.reverse, 'reverse')}
            {line('4 (A)(5)', 'Credit: All Other', 'Purchase bills less debit notes, and expenses', g.credit.other, 'other')}
            {line('', 'Not Claimed', 'GST on bills with no supplier’s GSTIN', g.credit.noGstin, 'noGstin')}
            {line('5', 'Purchases Without GST', 'Composition, exempt, nil-rated and non-GST', { ...none, taxable: String(inwardTotal(g)) }, 'inward', true)}
          </tbody></table></div></div></>}
        <p className="hint">Check the credit with GSTR-2B on the portal before you file: only bills your suppliers have filed count. GST you can’t claim, such as on food or a personal car, has to be taken off there (table 4B). {quarterly ? 'Tax you already paid in the first two months of the quarter is not taken off here. ' : ''}Late fee and interest are not included.</p>
      </>}
    </section>
  );
}

const cents = (v: string) => Math.round(Number(v) * 100);
const add = (h: Heads) => ((cents(h.igst) + cents(h.cgst) + cents(h.sgst)) / 100).toFixed(2);
const total = (g: Gstr3b) => ({ taxable: (g.interState.reduce((a, x) => a + cents(x.taxable), 0) / 100).toFixed(2), igst: (g.interState.reduce((a, x) => a + cents(x.igst), 0) / 100).toFixed(2) });
const inwardTotal = (g: Gstr3b) => ([g.inward.exempt.inter, g.inward.exempt.intra, g.inward.nonGst.inter, g.inward.nonGst.intra].reduce((a, v) => a + cents(v), 0) / 100).toFixed(2);

function Detail({ k, g, onDoc }: { k: Exclude<Key, 'gstr1'>; g: Data; onDoc: (r: InwardRow) => void }) {
  const frame = (heads: string[], nums: string[], rows: ReactNode) => <table className="ptt2 bkt"><thead><tr>{heads.map((h) => <th key={h}>{h}</th>)}{nums.map((h) => <th className="n" key={h}>{h}</th>)}</tr></thead><tbody id="gr3Detail">{rows}</tbody></table>;
  if (k === 'interState') return frame(['Place of supply', 'Sold to'], ['Value before GST', 'IGST'], g.interState.map((x) => <tr key={x.to + x.pos}><td>{x.pos} · {stateName(x.pos)}</td><td>{x.to === 'composition' ? 'Composition parties' : 'Without GSTIN'}</td><td className="n">{inr2f(x.taxable)}</td><td className="n">{inr2f(x.igst)}</td></tr>));
  if (k === 'inward') return frame(['Purchases'], ['From other states', 'From your state'], ([['Composition suppliers, exempt and nil-rated', g.inward.exempt], ['Non-GST', g.inward.nonGst]] as const).map(([t, x]) => <tr key={t}><td>{t}</td><td className="n">{inr2f(x.inter)}</td><td className="n">{inr2f(x.intra)}</td></tr>));
  const R = g.rows.filter((r) => r.box === k || (k === 'reverse' && r.box === 'importServices'));
  return frame(['Supplier', 'Entry'], ['Value before GST', 'IGST', 'CGST', 'SGST'], R.map((r) => (
    <tr key={r.id} {...press(() => onDoc(r))}><td><b className="bkpn">{r.name || 'No name'}</b><small className="mu">{r.gstin || 'No GSTIN'}</small></td><td>{KIND_LABEL[r.kind]} {r.number}<small className="mu">{dmy(r.date)}</small></td>{[r.taxable, r.igst, r.cgst, r.sgst].map((v, i) => <td className="n" key={i}>{inr2f(v)}</td>)}</tr>
  )));
}
