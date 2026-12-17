/**
 * Party Statement, Accounting mode (owner, 17 Dec 2026): the statement as a Tally ledger.
 * Each entry names the other account (Particulars) with its side (Dr / Cr), its voucher type
 * and number, and the amount in the Debit or Credit column. The opening balance is the first
 * row; the closing balance goes on the other side so both columns add up to the same total.
 * The amounts are the statement's own: only the way they are shown changes.
 */
export interface LedgerEntry { date: string; no: string; type: string; kind: string; dr: number; cr: number; mode?: string; ref?: string }
export interface LedgerRow { date: string; dc: 'Dr' | 'Cr'; part: string; vch: string; no: string; dr: number; cr: number; e: LedgerEntry | null }
export interface Ledger { rows: LedgerRow[]; dr: number; cr: number; close: { dc: 'Dr' | 'Cr' | ''; amt: number; col: 'dr' | 'cr' }; total: number }

const r2 = (v: number) => Math.round(v * 100) / 100;
/** a payment in cash is the Cash account; UPI, card, cheque and bank transfers go through the bank */
export const cashOrBank = (mode?: string) => (/^\s*cash\b/i.test(mode ?? '') ? 'Cash' : 'Bank A/c');

/** the other account and voucher type of each kind of entry */
function names(e: LedgerEntry): [string, string] {
  switch (e.type) {
    case 'Sale': return ['Sale A/c', 'Sales'];
    case 'Purchase': return ['Purchase A/c', 'Purchase'];
    case 'Payment-In': return [cashOrBank(e.mode), 'Receipt'];
    case 'Payment-Out': return [cashOrBank(e.mode), 'Payment'];
    case 'Refund': return [cashOrBank(e.mode), 'Payment'];
    case 'Credit note': return ['Sales Return', 'Credit Note'];
    case 'Debit note': return ['Purchase Return', 'Debit Note'];
    case 'Cheque bounce': return ['Bank A/c', 'Journal'];
    case 'Opening balance': return ['Opening Balance', ''];
    default: return [e.kind, e.kind];
  }
}

export function ledger(open: number, entries: readonly LedgerEntry[], from = ''): Ledger {
  const rows: LedgerRow[] = [];
  if (open) rows.push({ date: from, dc: open > 0 ? 'Dr' : 'Cr', part: 'Opening Balance', vch: '', no: '', dr: open > 0 ? open : 0, cr: open < 0 ? -open : 0, e: null });
  for (const e of entries) {
    // a cancelled bill moves no money: Tally leaves it out of the ledger
    if (!e.dr && !e.cr) continue;
    const [part, vch] = names(e);
    const ob = e.type === 'Opening balance';
    rows.push({ date: e.date, dc: ob ? (e.dr ? 'Dr' : 'Cr') : e.dr ? 'Cr' : 'Dr', part, vch, no: ob || e.no === '—' ? '' : e.no, dr: e.dr, cr: e.cr, e });
  }
  const dr = r2(rows.reduce((a, x) => a + x.dr, 0));
  const cr = r2(rows.reduce((a, x) => a + x.cr, 0));
  const bal = r2(dr - cr);
  return { rows, dr, cr, close: { dc: bal > 0 ? 'Dr' : bal < 0 ? 'Cr' : '', amt: Math.abs(bal), col: bal > 0 ? 'cr' : 'dr' }, total: Math.max(dr, cr) };
}

/**
 * Accounting view's Payment Status (owner's sample, 17 Dec 2026). `open`: what is still unpaid on a bill or the
 * opening balance, or unused of a payment or note (from the API); missing for a cancelled bill.
 * `c` is the app's status colour class (stt g / a / b / r).
 */
export function payStatus(type: string, total: number, open: number | undefined, cancelled = false): { t: string; c: string } {
  if (cancelled) return { t: 'Cancelled', c: 'r' };
  if (open === undefined) return { t: '', c: '' };
  const used = type === 'Payment-In' || type === 'Payment-Out' || type === 'Credit note' || type === 'Debit note';
  if (open <= 0) return used ? { t: 'Used', c: 'g' } : { t: 'Paid', c: 'g' };
  if (open < total) return used ? { t: 'Partly Used', c: 'b' } : { t: 'Partly Paid', c: 'b' };
  return used ? { t: 'Unused', c: 'a' } : { t: 'Unpaid', c: 'a' };
}

/** The Accounting view's name for each kind of entry, as in the owner's sample (Payment-In, Credit Note, …). */
export function txnType(type: string, dr: number, cancelled = false): string {
  if (type === 'Opening balance') return 'Opening Balance';
  if (cancelled) return 'Sale (Cancelled)';
  return ({ 'Credit note': 'Credit Note', 'Debit note': 'Debit Note', 'Cheque bounce': 'Cheque Bounce' } as Record<string, string>)[type] ?? type;
}

/** The summary under the Accounting view: sale and purchase after returns, money in and out, in the period. */
export function stSummary(entries: readonly LedgerEntry[]) {
  const t = (type: string, k: 'dr' | 'cr') => r2(entries.filter((e) => e.type === type).reduce((a, e) => a + e[k], 0));
  return {
    sale: r2(t('Sale', 'dr') - t('Credit note', 'cr')),
    purchase: r2(t('Purchase', 'cr') - t('Debit note', 'dr')),
    moneyIn: t('Payment-In', 'cr'),
    moneyOut: r2(t('Payment-Out', 'dr') + t('Refund', 'dr')),
  };
}
