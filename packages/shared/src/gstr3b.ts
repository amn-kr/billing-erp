/**
 * GSTR-3B: the period's summary return.
 *
 * - 3.1 and 3.2 come from the GSTR-1 tables, so the two returns always agree
 * - 3.1(d)      purchases and expenses on which the shop itself pays the GST (reverse charge)
 * - 4           input credit: from purchase bills less debit notes, and expenses. GST on a bill with no
 *               supplier's GSTIN is left out of the credit and shown apart
 * - 5           purchases at nil rate, exempt, outside GST, or from Composition suppliers
 * - 6.1         how the credit pays the tax (gstOffset)
 *
 * Not here: credit that has to be given up (4B: section 17(5), rules 37, 42, 43), interest and late fee.
 */
import { money, type Money, type MoneyInput } from './money.js';
import { netLines, spread, type TaxClass } from './gst.js';
import type { Amounts, Gstr1 } from './gstr1.js';

export type InwardKind = 'bill' | 'debit_note' | 'expense';
export interface Gstr3bDoc {
  id: string; kind: InwardKind; number: string; date: string; name: string; gstin: string; gstType: string; inter: boolean; reverseCharge: boolean;
  taxable: MoneyInput; tax: MoneyInput; cgst: MoneyInput; sgst: MoneyInput; igst: MoneyInput;
  transport?: MoneyInput; labour?: MoneyInput; chargeGst?: boolean;
  lines: { taxClass: TaxClass; taxable: MoneyInput; tax: MoneyInput }[];
}
/** import: overseas supplier. noGstin: not claimed, the supplier's GSTIN is missing. */
export type CreditBox = 'importGoods' | 'importServices' | 'reverse' | 'other' | 'noGstin';
export interface InwardRow extends Amounts { id: string; kind: InwardKind; number: string; date: string; name: string; gstin: string; box: CreditBox }
export interface Gstr3b {
  /** 3.1 (a), (b), (c), (d), (e) */
  sales: Amounts; zeroRated: Amounts; exempt: Amounts; reverse: Amounts; nonGst: Amounts;
  /** 3.2: sales to other states, by place of supply */
  interState: { pos: string; to: 'unregistered' | 'composition'; taxable: string; igst: string }[];
  /** 4A, and what is not claimed */
  credit: Record<CreditBox, Amounts>;
  /** 4C: all of 4A */
  netCredit: Amounts;
  inward: { exempt: { inter: string; intra: string }; nonGst: { inter: string; intra: string } };
  /** every bill, debit note (minus) and expense behind 3.1(d) and 4 */
  rows: InwardRow[];
}

const KEYS = ['taxable', 'igst', 'cgst', 'sgst'] as const;
type Sum = Record<(typeof KEYS)[number], Money>;
const zero = (): Sum => ({ taxable: money(0), igst: money(0), cgst: money(0), sgst: money(0) });
const addTo = (a: Sum, b: Record<(typeof KEYS)[number], MoneyInput>, sign = 1) => { for (const k of KEYS) a[k] = a[k].plus(money(b[k]).times(sign)); };
const out = (s: Sum): Amounts => ({ taxable: s.taxable.toFixed(2), igst: s.igst.toFixed(2), cgst: s.cgst.toFixed(2), sgst: s.sgst.toFixed(2) });

export function gstr3b(shopState: string, g: Gstr1, docs: Gstr3bDoc[]): Gstr3b {
  /* 3.1 (a), (b), (c), (e) and 3.2, from GSTR-1 */
  const sales = zero(), zeroRated = zero(), exempt = zero(), nonGst = zero();
  const places = new Map<string, { pos: string; to: 'unregistered' | 'composition'; s: Sum }>();
  const place = (pos: string, to: 'unregistered' | 'composition', r: Amounts, sign: number) => {
    const x = places.get(`${to}|${pos}`) ?? { pos, to, s: zero() };
    addTo(x.s, r, sign);
    places.set(`${to}|${pos}`, x);
  };
  for (const [list, sign] of [[g.b2b, 1], [g.b2cl, 1], [g.exp, 1], [g.cdnr, -1], [g.cdnur, -1]] as const) for (const r of list) {
    const zr = r.gstType === 'Overseas' || (r.gstType === 'SEZ' && !!r.gstin);
    addTo(zr ? zeroRated : sales, r, sign);
    if (zr || r.pos === shopState) continue;
    if (!r.gstin) place(r.pos, 'unregistered', r, sign);
    else if (/composition/i.test(r.gstType)) place(r.pos, 'composition', r, sign);
  }
  for (const r of g.b2cs) { addTo(sales, r); if (r.pos !== shopState) place(r.pos, 'unregistered', r, 1); }
  for (const x of g.exemp) { exempt.taxable = exempt.taxable.plus(x.nil).plus(x.exempt); nonGst.taxable = nonGst.taxable.plus(x.nongst); }

  /* purchases and expenses */
  const reverse = zero(), net = zero();
  const credit: Record<CreditBox, Sum> = { importGoods: zero(), importServices: zero(), reverse: zero(), other: zero(), noGstin: zero() };
  const free = { exempt: { inter: money(0), intra: money(0) }, nonGst: { inter: money(0), intra: money(0) } };
  const rows: InwardRow[] = [];
  for (const d of [...docs].sort((a, b) => a.date.localeCompare(b.date) || a.number.localeCompare(b.number, 'en', { numeric: true }))) {
    const sign = d.kind === 'debit_note' ? -1 : 1;
    const weights = d.lines.map((l) => l.tax);
    const parts = netLines(d, d.lines), ig = spread(d.igst, weights), cg = spread(d.cgst, weights), sg = spread(d.sgst, weights);
    const taxed = zero();
    // a Composition supplier can't charge GST: its bills belong in table 5 whatever the item's rate
    const composition = /composition/i.test(d.gstType) && money(d.tax).isZero();
    d.lines.forEach((l, i) => {
      if (l.taxClass === 'taxable' && !composition) return addTo(taxed, { taxable: parts[i]!.taxable, igst: ig[i]!, cgst: cg[i]!, sgst: sg[i]! }, sign);
      if (d.kind === 'expense') return;
      const box = l.taxClass === 'nongst' ? free.nonGst : free.exempt, k = d.inter ? 'inter' : 'intra';
      box[k] = box[k].plus(parts[i]!.taxable.times(sign));
    });
    if (money(d.tax).isZero()) continue;
    const overseas = d.gstType === 'Overseas';
    const box: CreditBox = overseas ? (d.reverseCharge ? 'importServices' : 'importGoods') : d.reverseCharge ? 'reverse' : d.gstin ? 'other' : 'noGstin';
    if (d.reverseCharge) addTo(reverse, taxed);
    addTo(credit[box], taxed);
    if (box !== 'noGstin') addTo(net, taxed);
    rows.push({ id: d.id, kind: d.kind, number: d.number, date: d.date, name: d.name, gstin: d.gstin, box, ...out(taxed) });
  }

  const two = (x: { inter: Money; intra: Money }) => ({ inter: x.inter.toFixed(2), intra: x.intra.toFixed(2) });
  return {
    sales: out(sales), zeroRated: out(zeroRated), exempt: out(exempt), reverse: out(reverse), nonGst: out(nonGst),
    interState: [...places.values()].filter((x) => !x.s.taxable.isZero() || !x.s.igst.isZero()).sort((a, b) => b.to.localeCompare(a.to) || a.pos.localeCompare(b.pos)).map((x) => ({ pos: x.pos, to: x.to, taxable: x.s.taxable.toFixed(2), igst: x.s.igst.toFixed(2) })),
    credit: { importGoods: out(credit.importGoods), importServices: out(credit.importServices), reverse: out(credit.reverse), other: out(credit.other), noGstin: out(credit.noGstin) },
    netCredit: out(net), inward: { exempt: two(free.exempt), nonGst: two(free.nonGst) }, rows,
  };
}

/* ───────── 6.1: paying the tax ───────── */

export interface Heads { igst: string; cgst: string; sgst: string }
export interface GstOffset { /** tax on sales */ tax: Heads; /** credit of any head used on it */ used: Heads; /** reverse charge: always in cash */ reverse: Heads; cash: Heads; /** credit of each head left for later */ left: Heads; cashTotal: string }
/**
 * The credit set off in the law's order (sections 49, 49A, rule 88A): IGST credit first, on IGST, then on CGST
 * and SGST where their own credit falls short; then CGST credit on CGST and IGST, SGST credit on SGST and IGST.
 * CGST credit never pays SGST, nor the other way. `opening`: credit already on the portal.
 */
export function gstOffset(r: Pick<Gstr3b, 'sales' | 'zeroRated' | 'reverse' | 'netCredit'>, opening: Partial<Heads> = {}): GstOffset {
  const H = ['igst', 'cgst', 'sgst'] as const;
  const max0 = (v: Money) => (v.gt(0) ? v : money(0));
  const min = (a: Money, b: Money) => (a.lt(b) ? a : b);
  const due = {} as Record<(typeof H)[number], Money>, cr = {} as typeof due, tax = {} as typeof due;
  for (const h of H) {
    const c = money(r.netCredit[h]).plus(money(opening[h] || 0));
    // more goods returned to suppliers than bought: that credit has to be paid back
    tax[h] = max0(money(r.sales[h]).plus(r.zeroRated[h])).plus(max0(c.negated()));
    due[h] = tax[h];
    cr[h] = max0(c);
  }
  const use = (from: (typeof H)[number], on: (typeof H)[number], most = cr[from]) => {
    const v = min(min(cr[from], most), due[on]);
    cr[from] = cr[from].minus(v);
    due[on] = due[on].minus(v);
  };
  use('igst', 'igst');
  use('igst', 'cgst', max0(due.cgst.minus(cr.cgst)));
  use('igst', 'sgst', max0(due.sgst.minus(cr.sgst)));
  use('igst', 'cgst'); use('igst', 'sgst');
  use('cgst', 'cgst'); use('cgst', 'igst');
  use('sgst', 'sgst'); use('sgst', 'igst');
  const heads = (f: (h: (typeof H)[number]) => Money): Heads => ({ igst: f('igst').toFixed(2), cgst: f('cgst').toFixed(2), sgst: f('sgst').toFixed(2) });
  const rc = (h: (typeof H)[number]) => max0(money(r.reverse[h]));
  return {
    tax: heads((h) => tax[h]), used: heads((h) => tax[h].minus(due[h])), reverse: heads(rc), cash: heads((h) => due[h].plus(rc(h))), left: heads((h) => cr[h]),
    cashTotal: H.reduce((a, h) => a.plus(due[h]).plus(rc(h)), money(0)).toFixed(2),
  };
}
