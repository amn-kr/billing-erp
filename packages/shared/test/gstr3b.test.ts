import { describe, expect, it } from 'vitest';
import { gstOffset, gstr1, gstr3b, money, type Gstr1Doc, type Gstr3bDoc, type Heads } from '../src';

const none = { taxable: '0', igst: '0', cgst: '0', sgst: '0' };
const heads = (igst: number, cgst: number, sgst: number) => ({ taxable: '0', igst: String(igst), cgst: String(cgst), sgst: String(sgst) });
const pay = (tax: ReturnType<typeof heads>, credit: ReturnType<typeof heads>, reverse = none, opening?: Partial<Heads>) => gstOffset({ sales: tax, zeroRated: none, reverse, netCredit: credit }, opening);

describe('setting off the credit', () => {
  it('each head on itself first', () => expect(pay(heads(100, 50, 50), heads(40, 60, 20))).toMatchObject({ cash: { igst: '50.00', cgst: '0.00', sgst: '30.00' }, left: { igst: '0.00', cgst: '0.00', sgst: '0.00' }, cashTotal: '80.00' }));
  it('IGST credit goes where the own credit falls short', () => expect(pay(heads(0, 100, 100), heads(100, 100, 0))).toMatchObject({ cashTotal: '0.00', left: { igst: '0.00', cgst: '0.00' } }));
  it('IGST credit is used up before CGST and SGST credit', () => expect(pay(heads(0, 100, 100), heads(150, 100, 100)).left).toEqual({ igst: '0.00', cgst: '100.00', sgst: '50.00' }));
  it('CGST credit never pays SGST', () => expect(pay(heads(0, 0, 100), heads(0, 500, 0))).toMatchObject({ cash: { sgst: '100.00' }, left: { cgst: '500.00' } }));
  it('reverse charge is always paid in cash', () => expect(pay(heads(0, 0, 0), heads(0, 25, 25), heads(0, 25, 25))).toMatchObject({ cash: { cgst: '25.00', sgst: '25.00' }, left: { cgst: '25.00' } }));
  it('credit brought forward; returned credit is paid back', () => {
    expect(pay(heads(0, 100, 100), heads(0, 0, 0), none, { cgst: '30', sgst: '' }).cash).toEqual({ igst: '0.00', cgst: '70.00', sgst: '100.00' });
    expect(pay(heads(0, 10, 10), heads(0, -5, 0)).cash).toEqual({ igst: '0.00', cgst: '15.00', sgst: '10.00' });
  });
  it('never loses a paisa, and no cash is asked while usable credit is left (2,000 random)', () => {
    let seed = 3;
    const rnd = () => { seed = (seed * 1103515245 + 12345) % 2147483648; return (seed % 100000) / 100; };
    for (let i = 0; i < 2000; i++) {
      const t = heads(rnd(), rnd(), rnd()), c = heads(rnd(), rnd(), rnd()), r = pay(t, c);
      const sum = (h: { igst: string; cgst: string; sgst: string }) => money(h.igst).plus(h.cgst).plus(h.sgst);
      expect(sum(t).minus(sum(c)).toFixed(2)).toBe(sum(r.cash).minus(sum(r.left)).toFixed(2));
      if (sum(r.cash).gt(0)) expect(Number(r.left.igst)).toBe(0);
      if (Number(r.cash.igst) > 0) expect(Number(r.left.cgst) + Number(r.left.sgst)).toBe(0);
      expect(Number(r.cash.cgst) && Number(r.left.cgst)).toBe(0);
    }
  });
});

const G = '09AAACK1234L1Z5';
const sale = (o: Partial<Gstr1Doc>): Gstr1Doc => ({ id: 's', kind: 'invoice', number: 'S', date: '2026-11-05', name: 'x', gstin: '', gstType: '', pos: '27', taxable: 100, tax: 18, cgst: 0, sgst: 0, igst: 18, total: 118, lines: [{ hsn: '7323', uqc: 'PCS', qty: 1, gstRate: 18, taxClass: 'taxable', taxable: 100, tax: 18 }], ...o });
const buy = (o: Partial<Gstr3bDoc>): Gstr3bDoc => ({ id: 'p', kind: 'bill', number: 'P', date: '2026-11-05', name: 'y', gstin: G, gstType: '', inter: false, reverseCharge: false, taxable: 100, tax: 18, cgst: 9, sgst: 9, igst: 0, lines: [{ taxClass: 'taxable', taxable: 100, tax: 18 }], ...o });
const r = (s: Gstr1Doc[], p: Gstr3bDoc[]) => gstr3b('09', gstr1('09', s, []), p);

describe('GSTR-3B tables', () => {
  it('sales: SEZ and exports apart, credit notes taken off, other states by place', () => {
    const x = r([sale({}), sale({ gstin: G }), sale({ gstin: G, gstType: 'SEZ' }), sale({ gstType: 'Overseas' }), sale({ gstin: G, gstType: 'Registered business – composition' }), sale({ kind: 'credit_note' }), sale({ kind: 'credit_note', gstin: G })], []);
    expect(x.sales).toMatchObject({ taxable: '100.00', igst: '18.00' });
    expect(x.zeroRated).toMatchObject({ taxable: '200.00', igst: '36.00' });
    expect(x.interState).toEqual([{ pos: '27', to: 'composition', taxable: '100.00', igst: '18.00' }]);
  });
  it('credit: by kind of supplier; none without a GSTIN', () => {
    const free = { tax: 0, cgst: 0, sgst: 0 };
    const x = r([], [
      buy({}), buy({ kind: 'debit_note', taxable: 50, tax: 9, cgst: 4.5, sgst: 4.5 }), buy({ kind: 'expense', gstin: '' }), buy({ reverseCharge: true, gstin: '' }),
      buy({ gstin: '', gstType: 'Overseas', inter: true, igst: 18, cgst: 0, sgst: 0 }), buy({ ...free, gstType: 'Registered business – composition' }),
      buy({ ...free, inter: true, lines: [{ taxClass: 'nongst', taxable: 100, tax: 0 }] }),
    ]);
    expect(x.credit).toMatchObject({ other: { taxable: '50.00', cgst: '4.50' }, noGstin: { cgst: '9.00' }, reverse: { cgst: '9.00' }, importGoods: { igst: '18.00' } });
    expect(x.netCredit).toMatchObject({ igst: '18.00', cgst: '13.50' });
    expect(x.reverse).toMatchObject({ taxable: '100.00', cgst: '9.00' });
    expect(x.inward).toEqual({ exempt: { inter: '0.00', intra: '100.00' }, nonGst: { inter: '100.00', intra: '0.00' } });
    expect(x.rows).toHaveLength(5);
  });
});
