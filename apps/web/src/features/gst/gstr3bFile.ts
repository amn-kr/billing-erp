/** GSTR-3B as an Excel file: the return's own tables on one sheet, and the bills behind them on another. */
import { stateName, type Amounts, type Gstr3b, type GstOffset, type Heads } from '@billing/shared';
import type { Sheet } from '../../lib/files';
import { dmy } from '../../lib/format';

type Row = (string | number)[];
const n = Number;
const four = (a: Amounts): Row => [n(a.taxable), n(a.igst), n(a.cgst), n(a.sgst)];
const three = (h: Heads): Row => ['', n(h.igst), n(h.cgst), n(h.sgst)];
export const BOX_LABEL = {
  importGoods: 'Import of goods', importServices: 'Import of services', reverse: 'Reverse charge', other: 'Other bills and expenses', noGstin: 'Not claimed: supplier’s GSTIN missing',
} as const;
export const KIND_LABEL = { bill: 'Purchase bill', debit_note: 'Debit note', expense: 'Expense' } as const;

export function gstr3bSheets(g: Gstr3b & { name: string; gstin: string }, o: GstOffset): Sheet[] {
  const rows: Row[] = [];
  const styles: Sheet['styles'] = {};
  const put = (r: Row, s?: 1 | 3 | 4) => { if (s) styles[rows.length] = s; rows.push(r); };
  const H = ['Value before GST', 'IGST', 'CGST', 'SGST'];
  put([`GSTR-3B ${g.name}${g.gstin ? ' · ' + g.gstin : ''}`], 3);
  put([]);
  put(['3.1 Sales and reverse charge', ...H], 1);
  put(['(a) Taxable sales', ...four(g.sales)]);
  put(['(b) Zero-rated sales (exports and SEZ)', ...four(g.zeroRated)]);
  put(['(c) Nil-rated and exempt sales', n(g.exempt.taxable)]);
  put(['(d) Purchases under reverse charge', ...four(g.reverse)]);
  put(['(e) Non-GST sales', n(g.nonGst.taxable)]);
  put([]);
  put(['3.2 Sales to other states', 'Value before GST', 'IGST'], 1);
  for (const p of g.interState) put([`${p.pos}-${stateName(p.pos)} (${p.to === 'composition' ? 'Composition parties' : 'without GSTIN'})`, n(p.taxable), n(p.igst)]);
  put([]);
  put(['4 Input credit', ...H], 1);
  put(['(A)(1) Import of goods', ...four(g.credit.importGoods)]);
  put(['(A)(2) Import of services', ...four(g.credit.importServices)]);
  put(['(A)(3) Reverse charge', ...four(g.credit.reverse)]);
  put(['(A)(5) All other credit', ...four(g.credit.other)]);
  put(['(C) Net credit', ...four(g.netCredit)], 4);
  put([BOX_LABEL.noGstin, ...four(g.credit.noGstin)]);
  put([]);
  put(['5 Purchases without GST', 'From other states', 'From your state'], 1);
  put(['Composition suppliers, exempt and nil-rated', n(g.inward.exempt.inter), n(g.inward.exempt.intra)]);
  put(['Non-GST', n(g.inward.nonGst.inter), n(g.inward.nonGst.intra)]);
  put([]);
  put(['6.1 Payment (estimate)', '', 'IGST', 'CGST', 'SGST'], 1);
  put(['Tax on sales', ...three(o.tax)]);
  put(['Paid with credit', ...three(o.used)]);
  put(['Reverse charge, in cash', ...three(o.reverse)]);
  put(['To pay in cash', ...three(o.cash)], 4);
  put(['Credit left for later', ...three(o.left)]);
  return [
    { name: 'GSTR-3B', rows, styles, widths: [46, 18, 16, 16, 16], money: [1, 2, 3, 4] },
    {
      name: 'Purchases and expenses', freeze: 1, styles: { 0: 1 }, widths: [16, 14, 12, 30, 20, 34, 18, 14, 14, 14], money: [6, 7, 8, 9],
      rows: [['Entry', 'Number', 'Date', 'Supplier', 'GSTIN', 'Credit', ...H], ...g.rows.map((r) => [KIND_LABEL[r.kind], r.number, dmy(r.date), r.name, r.gstin, BOX_LABEL[r.box], ...four(r)])],
    },
  ];
}
