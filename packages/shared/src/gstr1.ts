/**
 * GSTR-1: the sales of a period put into the return's tables.
 *
 * - 4 / 6B  b2b     invoices to parties with a GSTIN (SEZ units too), by rate
 * - 5       b2cl    inter-state invoices above the limit to people without a GSTIN
 * - 6A      exp     invoices to overseas parties
 * - 7       b2cs    all other sales, by place of supply and rate, less their credit notes
 * - 8       exemp   nil-rated, exempt and non-GST sales
 * - 9B      cdnr    credit notes to parties with a GSTIN
 * - 9B      cdnur   credit notes on b2cl and export invoices
 * - 12      hsn     HSN summary, parties with a GSTIN and the others apart (since May 2025)
 * - 13      docs    numbers used, with the cancelled ones
 *
 * Values are after the bill discount (netLines), so the tables add up to the documents' own value and tax.
 * Not here: amendments of filed periods, advances (tables 10 and 11) and sales through e-commerce operators.
 */
import { money, type Money, type MoneyInput } from './money.js';
import { isInterState, netLines, spread, type TaxClass } from './gst.js';

export interface Gstr1Line { hsn: string; /** GST portal unit; NA for services */ uqc: string; qty: MoneyInput; gstRate: MoneyInput; taxClass: TaxClass; taxable: MoneyInput; tax: MoneyInput }
export interface Gstr1Doc {
  id: string; kind: 'invoice' | 'credit_note'; number: string; date: string; name: string; gstin: string; gstType: string; pos: string;
  taxable: MoneyInput; tax: MoneyInput; cgst: MoneyInput; sgst: MoneyInput; igst: MoneyInput; total: MoneyInput;
  transport?: MoneyInput; labour?: MoneyInput; chargeGst?: boolean; lines: Gstr1Line[];
  /** a credit note's invoice */
  against?: { date: string; total: MoneyInput } | null;
}
export interface Gstr1Number { kind: 'invoice' | 'credit_note'; number: string; cancelled: boolean }

export interface Amounts { taxable: string; igst: string; cgst: string; sgst: string }
export interface RateRow extends Amounts { rate: string }
export interface DocRow extends RateRow { id: string; number: string; date: string; name: string; gstin: string; gstType: string; pos: string; value: string; type: string }
export interface B2csRow extends RateRow { pos: string }
export interface NilRow { key: 'interReg' | 'intraReg' | 'interUnreg' | 'intraUnreg'; nil: string; exempt: string; nongst: string }
export interface HsnRow extends RateRow { hsn: string; uqc: string; qty: string; value: string }
export interface SeriesRow { kind: 'invoice' | 'credit_note'; from: string; to: string; total: number; cancelled: number; net: number }
export interface Gstr1 {
  b2b: DocRow[]; b2cl: DocRow[]; exp: DocRow[]; b2cs: B2csRow[]; exemp: NilRow[]; cdnr: DocRow[]; cdnur: DocRow[];
  hsnB2b: HsnRow[]; hsnB2c: HsnRow[]; docs: SeriesRow[];
  /** all sales less all credit notes: value (taxed and not taxed) and tax */
  net: Amounts;
}

/** B2C Large: above ₹1 lakh since 1 Aug 2024, above ₹2.5 lakh before. */
export const b2clLimit = (date: string): number => (date >= '2024-08-01' ? 100_000 : 250_000);

interface Sum { taxable: Money; igst: Money; cgst: Money; sgst: Money }
const zero = (): Sum => ({ taxable: money(0), igst: money(0), cgst: money(0), sgst: money(0) });
const addTo = (a: Sum, b: Sum, sign = 1) => { for (const k of ['taxable', 'igst', 'cgst', 'sgst'] as const) a[k] = a[k].plus(b[k].times(sign)); };
const out = (s: Sum): Amounts => ({ taxable: s.taxable.toFixed(2), igst: s.igst.toFixed(2), cgst: s.cgst.toFixed(2), sgst: s.sgst.toFixed(2) });
const empty = (s: Sum) => s.taxable.isZero() && s.igst.isZero() && s.cgst.isZero() && s.sgst.isZero();
const rateOf = (v: MoneyInput) => String(money(v).toNumber());
/** INV-9 before INV-10 */
const natural = (a: string, b: string) => a.localeCompare(b, 'en', { numeric: true });

export function gstr1(shopState: string, docs: Gstr1Doc[], numbers: Gstr1Number[]): Gstr1 {
  const r: Gstr1 = { b2b: [], b2cl: [], exp: [], b2cs: [], exemp: [], cdnr: [], cdnur: [], hsnB2b: [], hsnB2c: [], docs: [], net: out(zero()) };
  const net = zero();
  const small = new Map<string, { pos: string; rate: string; s: Sum }>();
  const nil: Record<NilRow['key'], Record<'nil' | 'exempt' | 'nongst', Money>> = { interReg: none(), intraReg: none(), interUnreg: none(), intraUnreg: none() };
  const hsn = { b2b: new Map<string, { hsn: string; uqc: string; rate: string; qty: Money; s: Sum }>(), b2c: new Map<string, { hsn: string; uqc: string; rate: string; qty: Money; s: Sum }>() };

  for (const d of [...docs].sort((a, b) => a.date.localeCompare(b.date) || natural(a.number, b.number))) {
    const note = d.kind === 'credit_note';
    const sign = note ? -1 : 1;
    const inter = isInterState(shopState, d.pos || shopState, d.gstType);
    const overseas = d.gstType === 'Overseas';
    const sez = d.gstType === 'SEZ';
    const reg = !overseas && !!d.gstin;
    const taxed = money(d.tax).gt(0);

    /* each line: value after the bill discount, and its share of the document's own IGST / CGST / SGST */
    const weights = d.lines.map((l) => l.tax);
    const parts = netLines(d, d.lines), ig = spread(d.igst, weights), cg = spread(d.cgst, weights), sg = spread(d.sgst, weights);
    const rates = new Map<string, Sum>();
    d.lines.forEach((l, i) => {
      const s: Sum = { taxable: parts[i]!.taxable, igst: ig[i]!, cgst: cg[i]!, sgst: sg[i]! };
      addTo(net, s, sign);
      const rate = rateOf(l.gstRate);
      // exports and SEZ sales are zero-rated: they stay in their own table at 0% too
      const zeroRated = (overseas || (sez && reg)) && l.taxClass !== 'nongst';
      if (l.taxClass === 'taxable' || zeroRated) {
        const x = rates.get(rate) ?? zero();
        addTo(x, s);
        rates.set(rate, x);
      } else {
        const box = nil[`${inter ? 'inter' : 'intra'}${reg ? 'Reg' : 'Unreg'}`];
        box[l.taxClass] = box[l.taxClass].plus(s.taxable.times(sign));
      }
      if (l.taxClass === 'nongst') return;
      const m = reg ? hsn.b2b : hsn.b2c;
      const key = `${l.hsn}|${l.uqc}|${rate}`;
      const h = m.get(key) ?? { hsn: l.hsn, uqc: l.uqc, rate, qty: money(0), s: zero() };
      h.qty = h.qty.plus(money(l.uqc === 'NA' ? 0 : l.qty).times(sign));
      addTo(h.s, s, sign);
      m.set(key, h);
    });

    const large = !reg && !overseas && inter && (note ? !!d.against && money(d.against.total).gt(b2clLimit(d.against.date)) : money(d.total).gt(b2clLimit(d.date)));
    const list = reg ? (note ? r.cdnr : r.b2b) : overseas ? (note ? r.cdnur : r.exp) : large ? (note ? r.cdnur : r.b2cl) : null;
    const type = overseas ? (note ? (taxed ? 'EXPWP' : 'EXPWOP') : taxed ? 'WPAY' : 'WOPAY') : reg ? (sez ? (taxed ? 'SEZ supplies with payment' : 'SEZ supplies without payment') : 'Regular B2B') : 'B2CL';
    for (const [rate, s] of [...rates].sort((a, b) => Number(a[0]) - Number(b[0]))) {
      if (list) list.push({ id: d.id, number: d.number, date: d.date, name: d.name, gstin: reg ? d.gstin : '', gstType: d.gstType, pos: d.pos || shopState, value: money(d.total).toFixed(2), type, rate, ...out(s) });
      else {
        const pos = d.pos || shopState;
        const x = small.get(`${pos}|${rate}`) ?? { pos, rate, s: zero() };
        addTo(x.s, s, sign);
        small.set(`${pos}|${rate}`, x);
      }
    }
  }

  r.b2cs = [...small.values()].filter((x) => !empty(x.s)).sort((a, b) => a.pos.localeCompare(b.pos) || Number(a.rate) - Number(b.rate)).map((x) => ({ pos: x.pos, rate: x.rate, ...out(x.s) }));
  r.exemp = (Object.keys(nil) as NilRow['key'][]).map((key) => ({ key, nil: nil[key].nil.toFixed(2), exempt: nil[key].exempt.toFixed(2), nongst: nil[key].nongst.toFixed(2) })).filter((x) => [x.nil, x.exempt, x.nongst].some((v) => Number(v)));
  const hsnRows = (m: typeof hsn.b2b): HsnRow[] => [...m.values()].filter((h) => !empty(h.s) || !h.qty.isZero()).sort((a, b) => a.hsn.localeCompare(b.hsn) || a.uqc.localeCompare(b.uqc) || Number(a.rate) - Number(b.rate))
    .map((h) => ({ hsn: h.hsn, uqc: h.uqc, qty: h.qty.toFixed(2), rate: h.rate, value: h.s.taxable.plus(h.s.igst).plus(h.s.cgst).plus(h.s.sgst).toFixed(2), ...out(h.s) }));
  r.hsnB2b = hsnRows(hsn.b2b);
  r.hsnB2c = hsnRows(hsn.b2c);

  /* numbers used, one row for each series (what comes before the last digits) */
  const series = new Map<string, Gstr1Number[]>();
  for (const n of numbers) { const k = `${n.kind}|${n.number.replace(/\d+$/, '')}`; series.set(k, [...(series.get(k) ?? []), n]); }
  r.docs = [...series.values()].map((L) => {
    const S = L.sort((a, b) => natural(a.number, b.number)), cancelled = S.filter((x) => x.cancelled).length;
    return { kind: S[0]!.kind, from: S[0]!.number, to: S[S.length - 1]!.number, total: S.length, cancelled, net: S.length - cancelled };
  }).sort((a, b) => b.kind.localeCompare(a.kind) || natural(a.from, b.from));
  r.net = out(net);
  return r;
}
const none = () => ({ nil: money(0), exempt: money(0), nongst: money(0) });
