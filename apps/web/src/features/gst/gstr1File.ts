/**
 * GSTR-1 as an Excel file laid out like the GST portal's offline tool: the same sheet names and column
 * headings, headings on row 4, dates as 05-Nov-2026, places as 09-Uttar Pradesh and units as PCS-PIECES.
 */
import { UQC, money, monthName, stateName, type DocRow, type Gstr1, type HsnRow } from '@billing/shared';
import type { Sheet } from '../../lib/files';

const place = (c: string) => `${c}-${stateName(c)}`;
const date = (iso: string) => `${iso.slice(8)}-${monthName(iso).replace(' ', '-')}`;
const unit = (u: string) => { const n = UQC.find((x) => x[0] === u)?.[1]; return n ? `${u}-${n.toUpperCase()}` : u; };
const n = Number;
/** Table 8's four lines, in the portal's words */
export const NIL_LABEL = {
  interReg: 'Inter-State supplies to registered persons', intraReg: 'Intra-State supplies to registered persons',
  interUnreg: 'Inter-State supplies to unregistered persons', intraUnreg: 'Intra-State supplies to unregistered persons',
} as const;

/** `sums`: columns totalled on row 3, with their names on row 2 (the tool's own layout). */
function sheet(name: string, title: string, cols: string[], rows: (string | number)[][], sums: string[]): Sheet {
  const at = sums.map((s) => cols.indexOf(s));
  const total = (i: number) => rows.reduce((a, r) => a.plus(r[i] as number), money(0)).toNumber();
  return {
    name, rows: [[title], cols.map((c, i) => (at.includes(i) ? `Total ${c.replace(/^Total /, '')}` : '')), cols.map((_, i) => (at.includes(i) ? total(i) : '')), cols, ...rows],
    widths: cols.map((c) => Math.max(14, Math.min(30, c.length + 2))), freeze: 4, styles: { 0: 3, 1: 1, 3: 1 }, money: at,
  };
}

export function gstr1Sheets(g: Gstr1): Sheet[] {
  const TAX = ['Taxable Value', 'Cess Amount'];
  const hsn = (name: string, title: string, L: HsnRow[]) =>
    sheet(name, title, ['HSN', 'Description', 'UQC', 'Total Quantity', 'Total Value', 'Rate', 'Taxable Value', 'Integrated Tax Amount', 'Central Tax Amount', 'State/UT Tax Amount', 'Cess Amount'],
      L.map((h) => [h.hsn, '', unit(h.uqc), n(h.qty), n(h.value), n(h.rate), n(h.taxable), n(h.igst), n(h.cgst), n(h.sgst), 0]),
      ['Total Value', 'Taxable Value', 'Integrated Tax Amount', 'Central Tax Amount', 'State/UT Tax Amount', 'Cess Amount']);
  const own = (d: DocRow) => [n(d.rate), n(d.taxable), 0];
  return [
    sheet('b2b,sez,de', 'Summary For B2B, SEZ, DE (4A, 4B, 6B, 6C)', ['GSTIN/UIN of Recipient', 'Receiver Name', 'Invoice Number', 'Invoice date', 'Invoice Value', 'Place Of Supply', 'Reverse Charge', 'Applicable % of Tax Rate', 'Invoice Type', 'E-Commerce GSTIN', 'Rate', ...TAX],
      g.b2b.map((d) => [d.gstin, d.name, d.number, date(d.date), n(d.value), place(d.pos), 'N', '', d.type, '', ...own(d)]), TAX),
    sheet('b2cl', 'Summary For B2CL (5)', ['Invoice Number', 'Invoice date', 'Invoice Value', 'Place Of Supply', 'Applicable % of Tax Rate', 'Rate', ...TAX, 'E-Commerce GSTIN'],
      g.b2cl.map((d) => [d.number, date(d.date), n(d.value), place(d.pos), '', ...own(d), '']), TAX),
    sheet('b2cs', 'Summary For B2CS (7)', ['Type', 'Place Of Supply', 'Applicable % of Tax Rate', 'Rate', ...TAX, 'E-Commerce GSTIN'],
      g.b2cs.map((r) => ['OE', place(r.pos), '', n(r.rate), n(r.taxable), 0, '']), TAX),
    sheet('cdnr', 'Summary For CDNR (9B)', ['GSTIN/UIN of Recipient', 'Receiver Name', 'Note Number', 'Note Date', 'Note Type', 'Place Of Supply', 'Reverse Charge', 'Note Supply Type', 'Note Value', 'Applicable % of Tax Rate', 'Rate', ...TAX],
      g.cdnr.map((d) => [d.gstin, d.name, d.number, date(d.date), 'C', place(d.pos), 'N', d.type, n(d.value), '', ...own(d)]), TAX),
    sheet('cdnur', 'Summary For CDNUR (9B)', ['UR Type', 'Note Number', 'Note Date', 'Note Type', 'Place Of Supply', 'Note Value', 'Applicable % of Tax Rate', 'Rate', ...TAX],
      g.cdnur.map((d) => [d.type, d.number, date(d.date), 'C', d.type === 'B2CL' ? place(d.pos) : '', n(d.value), '', ...own(d)]), TAX),
    sheet('exp', 'Summary For EXP (6A)', ['Export Type', 'Invoice Number', 'Invoice date', 'Invoice Value', 'Port Code', 'Shipping Bill Number', 'Shipping Bill Date', 'Rate', ...TAX],
      g.exp.map((d) => [d.type, d.number, date(d.date), n(d.value), '', '', '', ...own(d)]), TAX),
    sheet('exemp', 'Summary For Nil rated, exempted and non GST outward supplies (8)', ['Description', 'Nil Rated Supplies', 'Exempted(other than nil rated/non GST supply)', 'Non-GST Supplies'],
      g.exemp.map((x) => [NIL_LABEL[x.key], n(x.nil), n(x.exempt), n(x.nongst)]), ['Nil Rated Supplies', 'Exempted(other than nil rated/non GST supply)', 'Non-GST Supplies']),
    hsn('hsn(b2b)', 'Summary For HSN B2B (12)', g.hsnB2b),
    hsn('hsn(b2c)', 'Summary For HSN B2C (12)', g.hsnB2c),
    sheet('docs', 'Summary of documents issued during the tax period (13)', ['Nature of Document', 'Sr. No. From', 'Sr. No. To', 'Total Number', 'Cancelled'],
      g.docs.map((s) => [s.kind === 'invoice' ? 'Invoices for outward supply' : 'Credit Note', s.from, s.to, s.total, s.cancelled]), ['Total Number', 'Cancelled']),
  ];
}
