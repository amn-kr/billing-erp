import { describe, expect, it } from 'vitest';
import { purchaseTotals, saleTotals, type DocIn } from '../src/invoice';
import { isInterState, monthEnd, monthName, netLines, spread, taxClassOf, uqcOf } from '../src/gst';

const bill = (o: Partial<DocIn> = {}): DocIn => ({
  mode: 'gst', incl: false, inter: false, roundOff: false,
  lines: [{ qty: 1, price: 1000, gst: 18 }, { qty: 1, price: 500, gst: 5 }, { qty: 3, price: '33.33', gst: 0 }], ...o,
});
const f = (v: { toFixed(n: number): string }) => v.toFixed(2);
const add = (L: { taxable: { toNumber(): number }; tax: { toNumber(): number } }[]) => [L.reduce((a, l) => a + Math.round(l.taxable.toNumber() * 100), 0), L.reduce((a, l) => a + Math.round(l.tax.toNumber() * 100), 0)];

describe('net value of each line', () => {
  it('spreads to the paisa', () => {
    expect(spread('10.00', [1, 1, 1]).map(f)).toEqual(['3.34', '3.33', '3.33']);
    expect(spread('5', [0, 0]).map(f)).toEqual(['5.00', '0.00']);
  });

  it('adds up to the bill after a bill discount, whatever the bill', () => {
    let seed = 7;
    const rnd = (n: number) => { seed = (seed * 16807) % 2147483647; return seed % n; };
    for (let i = 0; i < 500; i++) {
      const d = bill({
        incl: !!rnd(2), chGst: !!rnd(2), chTr: rnd(300), chLab: rnd(90), bdiscP: rnd(2) ? rnd(40) : null, bdisc: rnd(200),
        lines: Array.from({ length: 1 + rnd(8) }, () => ({ qty: 1 + rnd(9), price: (1 + rnd(99999)) / 100, disc: rnd(20), gst: [0, 5, 18, 40][rnd(4)]! })),
      });
      for (const t of [saleTotals(d), purchaseTotals(d)]) {
        const doc = { taxable: t.taxable, tax: t.tax, transport: t.chTr, labour: t.chLab, chargeGst: d.chGst };
        const N = netLines(doc, t.rows.map((r) => ({ taxable: r.tv, tax: r.tx })));
        const value = t.taxable.plus(d.chGst ? t.chTr.plus(t.chLab) : 0);
        expect(add(N)).toEqual([Math.round(value.toNumber() * 100), Math.round(t.tax.toNumber() * 100)]);
      }
    }
  });

  it('gives each rate its share of the discount', () => {
    const t = saleTotals(bill({ bdiscP: 10 }));
    const N = netLines({ taxable: t.taxable, tax: t.tax }, t.rows.map((r) => ({ taxable: r.tv, tax: r.tx })));
    expect(N.map((l) => f(l.taxable))).toEqual(['900.00', '450.00', '89.99']);
    expect(N.map((l) => f(l.tax))).toEqual(['162.00', '22.50', '0.00']);
  });
});

describe('GST on transport and labour', () => {
  const one = { lines: [{ qty: 1, price: 1000, gst: 18 }], chTr: 100, chLab: 50 };
  it('is off unless asked for', () => {
    expect(f(saleTotals(bill(one)).total)).toBe('1330.00');
    expect(f(purchaseTotals(bill(one)).total)).toBe('1330.00');
  });
  it('adds the bill’s rate on the charges', () => {
    for (const t of [saleTotals(bill({ ...one, chGst: true })), purchaseTotals(bill({ ...one, chGst: true }))]) {
      expect([f(t.taxable), f(t.tax), f(t.total)]).toEqual(['1000.00', '207.00', '1357.00']);
      expect(f(t.byRate['18']!.tv)).toBe('1150.00');
    }
  });
  it('shares mixed rates by value, and never taxes a bill without GST', () => {
    const lines = [{ qty: 1, price: 600, gst: 18 }, { qty: 1, price: 400, gst: 0 }];
    expect(f(saleTotals(bill({ lines, chTr: 100, chGst: true })).tax)).toBe('118.80');
    expect(f(saleTotals(bill({ ...one, mode: 'bos', chGst: true })).tax)).toBe('0.00');
  });
});

describe('reverse charge on a purchase', () => {
  it('works out the GST but the supplier is not owed it', () => {
    const t = purchaseTotals(bill({ lines: [{ qty: 2, price: 500, gst: 5 }], rcm: true, incl: true, bdisc: 100 }));
    expect([f(t.taxable), f(t.tax), f(t.total), f(t.rows[0]!.amt)]).toEqual(['900.00', '45.00', '900.00', '1000.00']);
  });
});

describe('supply facts', () => {
  it('class of a line', () => {
    expect([taxClassOf(18, 'exempt'), taxClassOf(0), taxClassOf('0', 'exempt'), taxClassOf(0, 'nongst'), taxClassOf(0, 'taxable')]).toEqual(['taxable', 'nil', 'exempt', 'nongst', 'nil']);
  });
  it('IGST for another state, SEZ and overseas', () => {
    expect([isInterState('09', '09'), isInterState('09', '27'), isInterState('09', '09', 'SEZ'), isInterState('09', '09', 'Overseas'), isInterState('09', '09', 'Registered business – regular')]).toEqual([false, true, true, true, false]);
  });
  it('unit codes', () => {
    expect([uqcOf('PCS'), uqcOf('kg'), uqcOf('DZN'), uqcOf('COIL'), uqcOf('COIL', 'ROL')]).toEqual(['PCS', 'KGS', 'DOZ', '', 'ROL']);
  });
  it('months', () => {
    expect([monthEnd('2026-11'), monthEnd('2028-02'), monthName('2026-11-05')]).toEqual(['2026-11-30', '2028-02-29', 'Nov 2026']);
  });
});
