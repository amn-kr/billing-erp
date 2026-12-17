import { describe, expect, it } from 'vitest';
import { cashOrBank, ledger, payStatus, stSummary, txnType } from './ledger';

/** the approved ledger picture: opening 5,000 Dr, two sales, two receipts, one credit note */
const E = [
  { date: '2026-12-02', no: 'SAMPLE-001', type: 'Sale', kind: 'Sale', dr: 1033, cr: 0 },
  { date: '2026-12-05', no: 'RCPT-001', type: 'Payment-In', kind: 'Payment received', dr: 0, cr: 3000, mode: 'Cash' },
  { date: '2026-12-10', no: 'SAMPLE-002', type: 'Sale', kind: 'Sale', dr: 2360, cr: 0 },
  { date: '2026-12-18', no: 'CN-001', type: 'Credit note', kind: 'Credit note', dr: 0, cr: 236 },
  { date: '2026-12-22', no: 'RCPT-002', type: 'Payment-In', kind: 'Payment received', dr: 0, cr: 2000, mode: 'UPI' },
];

describe('Party Statement, Accounting mode (Tally ledger)', () => {
  it('names the other account, its side and the voucher type', () => {
    const L = ledger(5000, E, '2026-12-01');
    expect(L.rows.map((r) => [r.dc, r.part, r.vch])).toEqual([
      ['Dr', 'Opening Balance', ''], ['Cr', 'Sale A/c', 'Sales'], ['Dr', 'Cash', 'Receipt'], ['Cr', 'Sale A/c', 'Sales'], ['Dr', 'Sales Return', 'Credit Note'], ['Dr', 'Bank A/c', 'Receipt'],
    ]);
  });

  it('adds up like the picture: 8,393 Dr, 5,236 Cr, closing 3,157 Dr on the credit side', () => {
    const L = ledger(5000, E);
    expect(L.dr).toBe(8393);
    expect(L.cr).toBe(5236);
    expect(L.close).toEqual({ dc: 'Dr', amt: 3157, col: 'cr' });
    expect(L.total).toBe(8393);
  });

  it('an advance (credit balance) closes on the debit side', () => {
    const L = ledger(0, [{ date: '2026-12-01', no: 'R1', type: 'Payment-In', kind: '', dr: 0, cr: 500, mode: 'Cash' }]);
    expect(L.close).toEqual({ dc: 'Cr', amt: 500, col: 'dr' });
    expect(L.total).toBe(500);
  });

  it('leaves out cancelled bills and the opening row when there is none', () => {
    const L = ledger(0, [{ date: '2026-12-01', no: 'X', type: 'Sale', kind: 'Sale (cancelled)', dr: 0, cr: 0 }]);
    expect(L.rows).toEqual([]);
    expect(L.close.dc).toBe('');
  });

  it('cash is Cash; UPI, card, cheque and bank are Bank A/c', () => {
    expect(cashOrBank('Cash')).toBe('Cash');
    expect(['UPI', 'Card', 'Cheque', 'Bank', undefined].map(cashOrBank)).toEqual(Array(5).fill('Bank A/c'));
  });
});

describe('Party Statement, Accounting view on screen', () => {
  it('payment status: bills Paid / Partly Paid / Unpaid, payments and notes Used / Partly Used / Unused', () => {
    expect(payStatus('Sale', 1000, 0).t).toBe('Paid');
    expect(payStatus('Sale', 1000, 400).t).toBe('Partly Paid');
    expect(payStatus('Purchase', 1000, 1000).t).toBe('Unpaid');
    expect(payStatus('Payment-In', 500, 0).t).toBe('Used');
    expect(payStatus('Payment-Out', 500, 200).t).toBe('Partly Used');
    expect(payStatus('Credit note', 236, 236).t).toBe('Unused');
    expect(payStatus('Sale', 0, undefined, true).t).toBe('Cancelled');
    expect(payStatus('Refund', 100, undefined).t).toBe('');
  });

  it('transaction names', () => {
    expect(txnType('Opening balance', 5000)).toBe('Opening Balance');
    expect(txnType('Credit note', 0)).toBe('Credit Note');
    expect(txnType('Payment-Out', 10)).toBe('Payment-Out');
  });

  it('summary: sale less returns, money in and out', () => {
    expect(stSummary(E)).toEqual({ sale: 3157, purchase: 0, moneyIn: 5000, moneyOut: 0 });
  });
});
