/**
 * GST facts the returns need from each document: what kind of supply a line is, whether IGST applies,
 * each line's value after the bill discount, and the GST portal's unit codes.
 */
import { money, round2, type Money, type MoneyInput } from './money.js';

/* ───────── kind of supply ───────── */

/** taxable: a rate above 0. At 0% the return needs to know which: nil-rated, exempt or outside GST. */
export const TAX_CLASSES = ['taxable', 'nil', 'exempt', 'nongst'] as const;
export type TaxClass = (typeof TAX_CLASSES)[number];
/** The class of a line from its rate and its item's setting: the setting only matters at 0%. */
export const taxClassOf = (rate: MoneyInput, set?: string | null): TaxClass =>
  money(rate).gt(0) ? 'taxable' : set === 'exempt' || set === 'nongst' ? set : 'nil';

/** Party "GST type" values (Add party) that are always inter-state for GST. */
const ALWAYS_INTER = ['SEZ', 'Overseas'];
/** IGST applies: another state, or a SEZ unit / overseas party whatever its state (IGST Act, section 7). */
export const isInterState = (shopState: string, otherState: string, gstType?: string | null): boolean =>
  ALWAYS_INTER.includes(gstType ?? '') || otherState !== shopState;

/* ───────── each line's value after the bill discount ───────── */

/** Splits `total` in proportion to `weights`, to the paisa, so the parts always add up to it. */
export function spread(total: MoneyInput, weights: MoneyInput[]): Money[] {
  const t = round2(total);
  const w = weights.map((x) => money(x));
  const sum = w.reduce((a, x) => a.plus(x), money(0));
  if (!sum.gt(0)) return w.map((_, i) => (i === 0 ? t : money(0)));
  const exact = w.map((x) => t.times(x).div(sum));
  const parts = exact.map((x) => x.toDecimalPlaces(2, 3 /* towards minus infinity */));
  let left = t.minus(parts.reduce((a, x) => a.plus(x), money(0))).times(100).toNumber();
  const order = exact.map((x, i) => [x.minus(parts[i]!).toNumber(), i] as const).sort((a, b) => b[0] - a[0] || a[1] - b[1]);
  for (const [, i] of order) {
    if (left < 1) break;
    parts[i] = parts[i]!.plus('0.01');
    left -= 1;
  }
  return parts;
}

export interface NetDoc { taxable: MoneyInput; tax: MoneyInput; transport?: MoneyInput; labour?: MoneyInput; chargeGst?: boolean }
export interface NetLine { taxable: MoneyInput; tax: MoneyInput }
/**
 * What each line is worth for GST. A saved line holds its value before the bill discount; here the
 * document's final taxable value and tax (with transport and labour when they carry GST) are spread
 * over the lines, so any total by rate or HSN adds up to the document. Works for old documents too.
 */
export function netLines(doc: NetDoc, lines: NetLine[]): { taxable: Money; tax: Money }[] {
  if (!lines.length) return [];
  const value = money(doc.taxable).plus(doc.chargeGst ? money(doc.transport ?? 0).plus(money(doc.labour ?? 0)) : 0);
  const tv = spread(value, lines.map((l) => l.taxable));
  const tx = spread(doc.tax, lines.map((l) => l.tax));
  return lines.map((_, i) => ({ taxable: tv[i]!, tax: tx[i]! }));
}

/* ───────── unit codes ───────── */

/** The GST portal's unit codes (UQC). */
export const UQC: ReadonlyArray<readonly [code: string, name: string]> = [
  ['BAG', 'Bags'], ['BAL', 'Bale'], ['BDL', 'Bundles'], ['BKL', 'Buckles'], ['BOU', 'Billion of units'], ['BOX', 'Box'], ['BTL', 'Bottles'], ['BUN', 'Bunches'],
  ['CAN', 'Cans'], ['CBM', 'Cubic meters'], ['CCM', 'Cubic centimeters'], ['CMS', 'Centimeters'], ['CTN', 'Cartons'], ['DOZ', 'Dozens'], ['DRM', 'Drums'],
  ['GGK', 'Great gross'], ['GMS', 'Grammes'], ['GRS', 'Gross'], ['GYD', 'Gross yards'], ['KGS', 'Kilograms'], ['KLR', 'Kilolitre'], ['KME', 'Kilometre'],
  ['MLT', 'Millilitre'], ['MTR', 'Meters'], ['MTS', 'Metric ton'], ['NOS', 'Numbers'], ['PAC', 'Packs'], ['PCS', 'Pieces'], ['PRS', 'Pairs'], ['QTL', 'Quintal'],
  ['ROL', 'Rolls'], ['SET', 'Sets'], ['SQF', 'Square feet'], ['SQM', 'Square meters'], ['SQY', 'Square yards'], ['TBS', 'Tablets'], ['TGM', 'Ten gross'],
  ['THD', 'Thousands'], ['TON', 'Tonnes'], ['TUB', 'Tubes'], ['UGS', 'US gallons'], ['UNT', 'Units'], ['YDS', 'Yards'], ['OTH', 'Others'],
];
export const UQC_CODES = UQC.map((u) => u[0]);
/** Short names shops use → the portal's code. */
const UQC_OF: Record<string, string> = {
  PC: 'PCS', PIECE: 'PCS', PIECES: 'PCS', KG: 'KGS', KILO: 'KGS', GM: 'GMS', GMS: 'GMS', G: 'GMS', GRAM: 'GMS', M: 'MTR', METER: 'MTR', METRE: 'MTR', CM: 'CMS', KM: 'KME',
  ML: 'MLT', KL: 'KLR', NO: 'NOS', NUM: 'NOS', PAIR: 'PRS', PR: 'PRS', DZN: 'DOZ', DZ: 'DOZ', DOZEN: 'DOZ', PKT: 'PAC', PACK: 'PAC', PACKET: 'PAC', PK: 'PAC', BTLS: 'BTL', BOTTLE: 'BTL',
  ROLL: 'ROL', BUNDLE: 'BDL', BNDL: 'BDL', BUNCH: 'BUN', CARTON: 'CTN', CASE: 'CTN', QTL: 'QTL', QUINTAL: 'QTL', SQFT: 'SQF', SFT: 'SQF', SQMTR: 'SQM', CFT: 'OTH', TAB: 'TBS', TABLET: 'TBS',
  TUBE: 'TUB', UNIT: 'UNT', UNITS: 'UNT', BAGS: 'BAG', BOXES: 'BOX', SETS: 'SET', DRUM: 'DRM', TONNE: 'TON', MT: 'MTS', YD: 'YDS', YARD: 'YDS', GROSS: 'GRS', TIN: 'CAN',
};
/** A unit's GST code: the one chosen for it, else the portal's own code, else the usual match; '' = none known. */
export function uqcOf(unit: string, chosen?: string | null): string {
  if (chosen) return chosen;
  const u = unit.trim().toUpperCase();
  return UQC_CODES.includes(u) ? u : (UQC_OF[u] ?? '');
}

/* ───────── months whose return is filed ───────── */

/** "2026-11" → "2026-11-30" */
export const monthEnd = (ym: string): string => {
  const [y, m] = ym.split('-').map(Number) as [number, number];
  return `${ym}-${String(new Date(Date.UTC(y, m, 0)).getUTCDate()).padStart(2, '0')}`;
};
/** "2026-11-05" → "Nov 2026" */
export const monthName = (iso: string): string =>
  `${['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][Number(iso.slice(5, 7)) - 1]} ${iso.slice(0, 4)}`;

/* ───────── return periods ───────── */

/** Settings › Taxes & GST: turnover slab and how often returns are filed (QRMP: quarterly, only up to ₹5 crore). */
export interface GstChoices { above5cr: boolean; quarterly: boolean }
export const gstChoices = (data: Record<string, unknown> | null | undefined): GstChoices => {
  const above5cr = data?.gstTurnover === 'above5';
  return { above5cr, quarterly: !above5cr && data?.gstPeriod === 'quarter' };
};
/** "2026-11" moved by n months */
export const shiftMonth = (ym: string, n: number): string => new Date(Date.UTC(+ym.slice(0, 4), +ym.slice(5, 7) - 1 + n, 1)).toISOString().slice(0, 7);

export interface GstPeriod { /** first and last month */ from: string; to: string; /** first and last day */ start: string; end: string; name: string }
/** The return period a month falls in: the month itself, or its quarter (Jan to Mar, Apr to Jun, …). */
export function gstPeriod(ym: string, quarterly: boolean): GstPeriod {
  const from = quarterly ? shiftMonth(ym, -((+ym.slice(5, 7) - 1) % 3)) : ym;
  const to = quarterly ? shiftMonth(from, 2) : ym;
  return { from, to, start: `${from}-01`, end: monthEnd(to), name: quarterly ? `${monthName(from + '-01').slice(0, 3)} to ${monthName(to + '-01')}` : monthName(ym + '-01') };
}

/** States whose quarterly GSTR-3B is due on the 22nd; the others on the 24th. */
const DUE_22 = ['22', '23', '24', '25', '26', '27', '29', '30', '31', '32', '33', '34', '35', '36', '37'];
export interface GstDue { form: string; what: string; date: string }
/** The returns due for the period `today` falls in, by the usual dates (extensions by the government are not known here). */
export function gstDues(today: string, o: { composition: boolean; quarterly: boolean; state: string }): GstDue[] {
  const next = shiftMonth(gstPeriod(today.slice(0, 7), o.quarterly || o.composition).to, 1);
  if (o.composition) return [{ form: 'CMP-08', what: 'Quarterly payment', date: `${next}-18` }];
  return [
    { form: 'GSTR-1', what: 'Outward supplies', date: `${next}-${o.quarterly ? '13' : '11'}` },
    { form: 'GSTR-3B', what: 'Summary return + payment', date: `${next}-${o.quarterly ? (DUE_22.includes(o.state) ? '22' : '24') : '20'}` },
  ];
}

/** Digits of HSN the return needs: 4, or 6 above ₹5 crore. */
export const hsnDigits = (above5cr: boolean): number => (above5cr ? 6 : 4);
/** A line's HSN for the return: as saved on the bill, or the item's own when the bill has none or too few digits. */
export const hsnFor = (onBill: string, ofItem: string | null | undefined, digits: number): string =>
  onBill.length >= digits ? onBill : (ofItem ?? '').length > onBill.length ? ofItem! : onBill;
