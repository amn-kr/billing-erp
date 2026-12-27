/**
 * Fill a purchase bill from a photo or PDF (owner, 27 Dec 2026). The server sends the picture to Claude, which
 * only copies out what is printed. Everything here is plain code around that answer: what may be sent, cleaning
 * what came back, finding the shop's own supplier and items, and marking what a person must check. Nothing is
 * ever saved from a reading: it fills the purchase bill screen, and the person checks it and presses Save.
 */
import { z } from 'zod';
import { parseIso } from './dates.js';
import { GSTIN_RE } from './india.js';
import { money } from './money.js';

export const SCAN_TYPES = ['image/jpeg', 'image/png', 'image/webp', 'application/pdf'] as const;
export type ScanType = (typeof SCAN_TYPES)[number];
/** pages of one bill */
export const SCAN_MAX_FILES = 5;
/** all files together, as sent (base64 letters; about 11 MB of files) */
export const SCAN_MAX_CHARS = 15_000_000;

export const billScanSchema = z
  .object({
    files: z.array(z.object({ type: z.enum(SCAN_TYPES, { message: 'Choose a photo (JPG or PNG) or a PDF.' }), data: z.string().min(1, 'The file is empty.').regex(/^[A-Za-z0-9+/]+={0,2}$/, 'The file could not be read.') }).strict())
      .min(1, 'Choose a photo or PDF of the bill.').max(SCAN_MAX_FILES, `Choose up to ${SCAN_MAX_FILES} pages of one bill.`),
    /** read again with the stronger (costlier) model */
    better: z.boolean().optional().default(false),
  })
  .strict()
  .refine((v) => v.files.reduce((a, f) => a + f.data.length, 0) <= SCAN_MAX_CHARS, 'These files are too big. Choose files up to 10 MB in all.');
export type BillScanInput = z.input<typeof billScanSchema>;

export const SCAN_LINE_FIELDS = ['name', 'hsn', 'qty', 'unit', 'rate', 'disc', 'gst'] as const;
export type ScanLineField = (typeof SCAN_LINE_FIELDS)[number];
export const SCAN_HEAD_FIELDS = ['supplier', 'billNo', 'billDate', 'discount', 'transport', 'labour', 'total'] as const;
export type ScanHeadField = (typeof SCAN_HEAD_FIELDS)[number];

const s = z.string();
/** What the model must answer with. Every value is text; '' = not on the bill, or not readable. */
export const scanAnswerSchema = z.object({
  isBill: z.boolean(),
  supplier: z.object({ name: s, gstin: s, phone: s }),
  billNo: s, billDate: s, ratesIncludeGst: z.boolean(),
  lines: z.array(z.object({ name: s, hsn: s, qty: s, unit: s, rate: s, discPercent: s, discAmount: s, gstPercent: s, amount: s, unsure: z.array(z.enum(SCAN_LINE_FIELDS)) })),
  billDiscount: s, transport: s, labour: s, total: s,
  unsure: z.array(z.enum(SCAN_HEAD_FIELDS)),
});
export type ScanAnswer = z.infer<typeof scanAnswerSchema>;

export interface ScanLine {
  name: string; hsn: string; qty: string; unit: string; rate: string; discPct: string; gstRate: string;
  /** the shop's own item, when one was found */
  itemId: string | null;
  /** what a person must check */
  check: ScanLineField[];
}
export interface ScannedBill {
  supplier: { name: string; gstin: string; phone: string; partyId: string | null };
  billNo: string; billDate: string; ratesIncludeGst: boolean;
  lines: ScanLine[];
  discount: string; transport: string; labour: string; total: string;
  check: ScanHeadField[];
}
/** GET /bill-scans: whether this shop can read bills, and how many it has left this month. */
export interface ScanStatus { available: boolean; used: number; limit: number }
export interface ScanReply { bill: ScannedBill; better: boolean; used: number; limit: number }

/** "₹ 1,450.50" → "1450.50"; anything that isn't a plain positive number → '' (left for the person to fill). */
export function scanNumber(v: string, places = 2): string {
  const t = v.replace(/^\s*(?:₹|rs\.?|inr)\s*/i, '').replace(/[,\s]/g, '').replace(/(?:\/-|%)$/, '');
  if (!/^\d{1,12}(?:\.\d+)?$/.test(t)) return '';
  return money(t).toDecimalPlaces(places).toString();
}
const text = (v: string, max: number) => v.replace(/\s+/g, ' ').trim().slice(0, max);

/** words and numbers of a name, each on its own: "LED Bulb-9W" → led, bulb, 9, w */
const tokens = (v: string): string[] => v.toLowerCase().match(/\d+(?:\.\d+)?|[\p{L}\p{M}]+/gu) ?? [];
const isNum = (t: string) => /^\d/.test(t);
const same = (a: string[], b: string[]) => a.length === b.length && [...a].sort().join('|') === [...b].sort().join('|');

/** How alike two names are, 0 to 1. Different sizes (9W and 12W) are never the same item. */
export function nameLikeness(a: string, b: string): number {
  const x = tokens(a), y = tokens(b);
  if (!x.length || !y.length) return 0;
  const nx = x.filter(isNum), ny = y.filter(isNum);
  if (nx.length && ny.length && !same(nx, ny)) return 0;
  const left = [...y];
  let hit = 0;
  for (const t of x) { const i = left.indexOf(t); if (i >= 0) { left.splice(i, 1); hit++; } }
  return (2 * hit) / (x.length + y.length);
}

/** The one entry whose name is close enough and clearly closer than the next; `sure` when the names are the same. */
function closest<T extends { id: string; name: string }>(name: string, list: T[]): { id: string; sure: boolean } | null {
  const ranked = list.map((x) => ({ x, v: nameLikeness(name, x.name) })).filter((r) => r.v >= 0.6).sort((a, b) => b.v - a.v);
  const [first, second] = ranked;
  if (!first || (second && first.v - second.v < 0.1)) return null;
  return { id: first.x.id, sure: first.v === 1 };
}

const UNIT: Record<string, string> = {
  PC: 'PCS', PIECE: 'PCS', NO: 'PCS', NOS: 'PCS', NUMBER: 'PCS', NUMBERS: 'PCS', EACH: 'PCS', EA: 'PCS', BOXES: 'BOX', BX: 'BOX', KGS: 'KG', KILOGRAM: 'KG', KILO: 'KG', MTRS: 'MTR', METER: 'MTR', METRE: 'MTR', MT: 'MTR', M: 'MTR',
  LTRS: 'LTR', LITRE: 'LTR', LITER: 'LTR', L: 'LTR', PAC: 'PACK', PKT: 'PACK', PACKET: 'PACK', PCK: 'PACK', DZ: 'DOZEN', DOZ: 'DOZEN', PR: 'PAIR', PRS: 'PAIR', GMS: 'GM', GRAM: 'GM', G: 'GM', GRM: 'GM',
};
/** One spelling for a unit: "Pcs.", "Nos" and "Piece" are all PCS. An unknown unit stays as it is. */
export function unitCode(u: string): string {
  const t = u.toUpperCase().replace(/[^A-Z0-9]/g, '');
  const one = t.endsWith('S') ? t.slice(0, -1) : t;
  return UNIT[t] ?? UNIT[one] ?? (t === 'PCS' ? t : one);
}

export interface ScanItem { id: string; name: string; code: string }
export function matchScanItem(name: string, items: ScanItem[]): { id: string; sure: boolean } | null {
  const n = name.trim().toLowerCase();
  if (!n) return null;
  const byCode = items.filter((i) => i.code && i.code.toLowerCase() === n);
  if (byCode.length === 1) return { id: byCode[0]!.id, sure: true };
  return closest(name, items);
}

export interface ScanParty { id: string; name: string; gstin: string; phone: string }
/** GSTIN first, then phone, then the name. A name match with another GSTIN is another business. */
export function matchScanParty(p: { name: string; gstin: string; phone: string }, parties: ScanParty[]): { id: string; sure: boolean } | null {
  const only = (l: ScanParty[]) => (l.length === 1 ? l[0]! : null);
  if (p.gstin) {
    const g = parties.filter((x) => x.gstin === p.gstin);
    const hit = only(g) ?? only(g.filter((x) => nameLikeness(x.name, p.name) === 1));
    if (hit) return { id: hit.id, sure: true };
  }
  const rest = p.gstin ? parties.filter((x) => !x.gstin) : parties;
  const ph = p.phone ? only(rest.filter((x) => x.phone.replace(/\D/g, '').slice(-10) === p.phone)) : null;
  if (ph) return { id: ph.id, sure: nameLikeness(ph.name, p.name) === 1 };
  return closest(p.name, rest);
}

/** The line's own sum against the amount printed beside it (before or after GST), to catch a misread digit. */
function amountAgrees(l: { qty: string; rate: string; discPct: string; gstRate: string }, printed: string): boolean {
  if (!printed || !l.qty || !l.rate) return true;
  const base = money(l.qty).times(l.rate).times(money(100).minus(l.discPct || 0)).div(100);
  const near = (v: ReturnType<typeof money>) => v.minus(printed).abs().lte(1);
  const factor = money(100).plus(l.gstRate || 0).div(100);
  return near(base) || near(base.times(factor)) || near(base.div(factor));
}

/** The model's answer, cleaned and matched to the shop's own supplier and items. */
export function scannedBill(a: ScanAnswer, shop: { gstin: string; today: string; items: ScanItem[]; parties: ScanParty[] }): ScannedBill {
  const check = new Set<ScanHeadField>(a.unsure);
  let gstin = a.supplier.gstin.replace(/\s/g, '').toUpperCase();
  // the shop's own GSTIN is printed on the bill too (as the buyer)
  if (!GSTIN_RE.test(gstin) || gstin === shop.gstin) gstin = '';
  const digits = a.supplier.phone.replace(/\D/g, '');
  const supplier = { name: text(a.supplier.name, 120), gstin, phone: digits.length >= 10 ? digits.slice(-10) : '' };
  const p = matchScanParty(supplier, shop.parties);
  if (!p?.sure) check.add('supplier');

  let billDate = a.billDate.trim();
  try { parseIso(billDate); } catch { billDate = ''; }
  if (!billDate || billDate > shop.today || Number(shop.today.slice(0, 4)) - Number(billDate.slice(0, 4)) > 1) check.add('billDate');
  const billNo = text(a.billNo, 60);
  if (!billNo) check.add('billNo');

  const lines = a.lines.slice(0, 200).flatMap((l): ScanLine[] => {
    const out = { name: text(l.name, 200), hsn: l.hsn.replace(/\D/g, '').slice(0, 8), qty: scanNumber(l.qty, 3), unit: text(l.unit, 20).toUpperCase(), rate: scanNumber(l.rate), discPct: scanNumber(l.discPercent, 4), gstRate: scanNumber(l.gstPercent) };
    if (!out.name && !out.qty && !out.rate) return [];
    const c = new Set<ScanLineField>(l.unsure);
    const discAmt = scanNumber(l.discAmount);
    if (!out.discPct && discAmt && out.qty && out.rate) {
      const gross = money(out.qty).times(out.rate);
      if (gross.gt(0)) out.discPct = money(discAmt).div(gross).times(100).toDecimalPlaces(6).toString();
    }
    if (out.discPct && money(out.discPct).gt(100)) { out.discPct = ''; c.add('disc'); }
    if (!out.qty || money(out.qty).lte(0)) c.add('qty');
    if (!out.rate || money(out.rate).lte(0)) c.add('rate');
    if (!amountAgrees(out, scanNumber(l.amount))) { c.add('qty'); c.add('rate'); }
    const m = matchScanItem(out.name, shop.items);
    if (!m?.sure) c.add('name');
    return [{ ...out, itemId: m?.id ?? null, check: SCAN_LINE_FIELDS.filter((f) => c.has(f)) }];
  });
  const total = scanNumber(a.total);
  if (!total) check.add('total');
  return {
    supplier: { ...supplier, partyId: p?.id ?? null }, billNo, billDate, ratesIncludeGst: a.ratesIncludeGst, lines,
    discount: scanNumber(a.billDiscount), transport: scanNumber(a.transport), labour: scanNumber(a.labour), total,
    check: SCAN_HEAD_FIELDS.filter((f) => check.has(f)),
  };
}
