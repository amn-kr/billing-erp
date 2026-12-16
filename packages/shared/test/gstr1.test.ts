import { describe, expect, it } from 'vitest';
import { b2clLimit, gstChoices, gstDues, gstPeriod, gstr1, money, saleTotals, type Gstr1Doc, type TaxClass } from '../src';

let n = 0;
const R = 'Registered business – regular';
/** A document worked out by the app's own bill maths. */
function doc(o: Partial<Gstr1Doc> & { L: [price: number, gst: number, cls?: TaxClass, hsn?: string][]; disc?: string; chGst?: boolean; tr?: string }): Gstr1Doc {
  const pos = o.pos ?? '09';
  const t = saleTotals({ mode: 'gst', incl: false, inter: pos !== '09' || ['SEZ', 'Overseas'].includes(o.gstType ?? ''), lines: o.L.map(([price, gst]) => ({ qty: 1, price, disc: 0, gst, counted: true })), bdiscP: o.disc ?? null, bdisc: null, tcsRate: null, chTr: o.tr ?? '0', chLab: '0', chBank: '0', roundOff: false, chGst: o.chGst });
  return {
    id: String(++n), kind: 'invoice', number: `INV-${n}`, date: '2026-11-05', name: 'x', gstin: '', gstType: '', pos,
    taxable: t.taxable, tax: t.tax, cgst: t.cgst, sgst: t.sgst, igst: t.igst, total: t.total, transport: o.tr ?? '0', labour: '0', chargeGst: o.chGst,
    lines: o.L.map(([, gst, cls, hsn], i) => ({ hsn: hsn ?? '7323', uqc: 'PCS', qty: 1, gstRate: gst, taxClass: cls ?? (gst ? 'taxable' : 'nil'), taxable: t.rows[i]!.tv, tax: t.rows[i]!.tx })),
    ...o,
  };
}
const G = '09AAACK1234L1Z5';

describe('GSTR-1 tables', () => {
  it('puts each sale in its own table', () => {
    const r = gstr1('09', [
      doc({ number: 'A1', gstin: G, gstType: R, L: [[1000, 18], [200, 5], [50, 0]] }),
      doc({ number: 'A2', gstin: G, gstType: 'SEZ', L: [[1000, 18]] }),
      doc({ number: 'A3', gstin: G, gstType: 'SEZ', L: [[1000, 0]] }),
      doc({ number: 'A4', gstType: 'Overseas', L: [[500, 0]] }),
      doc({ number: 'A5', pos: '27', L: [[100000, 18]] }),
      doc({ number: 'A6', pos: '27', L: [[1000, 18]] }),
      doc({ number: 'A7', L: [[200000, 18], [100, 0, 'exempt']] }),
      doc({ number: 'A8', L: [[300, 0, 'nongst']] }),
    ], []);
    expect(r.b2b.map((x) => [x.number, x.rate, x.taxable, x.igst, x.cgst, x.type])).toEqual([
      ['A1', '5', '200.00', '0.00', '5.00', 'Regular B2B'], ['A1', '18', '1000.00', '0.00', '90.00', 'Regular B2B'],
      ['A2', '18', '1000.00', '180.00', '0.00', 'SEZ supplies with payment'], ['A3', '0', '1000.00', '0.00', '0.00', 'SEZ supplies without payment'],
    ]);
    expect(r.exp.map((x) => [x.number, x.type, x.taxable])).toEqual([['A4', 'WOPAY', '500.00']]);
    expect(r.b2cl.map((x) => [x.number, x.value, x.igst])).toEqual([['A5', '118000.00', '18000.00']]);
    // a big bill in the shop's own state is not "large"
    expect(r.b2cs.map((x) => [x.pos, x.rate, x.taxable, x.igst, x.cgst])).toEqual([['09', '18', '200000.00', '0.00', '18000.00'], ['27', '18', '1000.00', '180.00', '0.00']]);
    expect(r.exemp).toEqual([{ key: 'intraReg', nil: '50.00', exempt: '0.00', nongst: '0.00' }, { key: 'intraUnreg', nil: '0.00', exempt: '100.00', nongst: '300.00' }]);
    // goods outside GST are not in the HSN summary
    expect(r.hsnB2c.reduce((a, h) => a + Number(h.taxable), 0)).toBe(500 + 100000 + 1000 + 200000 + 100);
  });

  it('credit notes: listed for a GSTIN or a large invoice, taken off the totals for the others', () => {
    const cn = { kind: 'credit_note' as const };
    const r = gstr1('09', [
      doc({ L: [[1000, 18]] }), doc({ ...cn, L: [[400, 18]] }),
      doc({ ...cn, number: 'C1', gstin: G, gstType: R, L: [[100, 18]] }),
      doc({ ...cn, number: 'C2', pos: '27', against: { date: '2026-10-01', total: 118000 }, L: [[100, 18]] }),
      doc({ ...cn, number: 'C3', pos: '27', against: { date: '2026-10-01', total: 1180 }, L: [[100, 18]] }),
    ], []);
    expect(r.b2cs.map((x) => [x.pos, x.taxable])).toEqual([['09', '600.00'], ['27', '-100.00']]);
    expect(r.cdnr.map((x) => [x.number, x.taxable, x.value])).toEqual([['C1', '100.00', '118.00']]);
    expect(r.cdnur.map((x) => [x.number, x.type])).toEqual([['C2', 'B2CL']]);
    expect(r.hsnB2c[0]).toMatchObject({ qty: '-2.00', taxable: '400.00' });
  });

  it('a bill discount and taxed transport change the value in every table', () => {
    const r = gstr1('09', [doc({ gstin: G, gstType: R, disc: '10', tr: '100', chGst: true, L: [[1000, 18]] })], []);
    expect(r.b2b[0]).toMatchObject({ taxable: '1000.00', cgst: '90.00', sgst: '90.00' });
    expect(r.hsnB2b[0]).toMatchObject({ taxable: '1000.00' });
  });

  it('the tables always add up to the documents (300 random months)', () => {
    let seed = 7;
    const rnd = (k: number) => { seed = (seed * 1103515245 + 12345) % 2147483648; return seed % k; };
    for (let m = 0; m < 300; m++) {
      const docs = Array.from({ length: 1 + rnd(8) }, () => {
        const who = rnd(5);
        return doc({
          kind: rnd(4) ? 'invoice' : 'credit_note', pos: rnd(2) ? '09' : '27', gstin: who < 2 ? G : '', gstType: ['SEZ', R, 'Overseas', '', ''][who]!,
          against: rnd(2) ? { date: '2026-10-01', total: 500000 } : null, disc: rnd(2) ? String(rnd(30)) : undefined, tr: String(rnd(300)), chGst: !!rnd(2),
          L: Array.from({ length: 1 + rnd(4) }, () => { const g = [0, 5, 18, 40][rnd(4)]!; return [1 + rnd(9999999) / 100, g, g ? 'taxable' : (['nil', 'exempt', 'nongst'] as const)[rnd(3)]!, ['7323', '1006'][rnd(2)]!]; }),
        });
      });
      const r = gstr1('09', docs, []);
      const want = (k: 'cgst' | 'sgst' | 'igst') => docs.reduce((a, d) => a.plus(money(d[k]).times(d.kind === 'invoice' ? 1 : -1)), money(0)).toFixed(2);
      const add = (k: 'taxable' | 'cgst' | 'sgst' | 'igst') => [...r.b2b, ...r.b2cl, ...r.exp, ...r.b2cs].reduce((a, x) => a.plus(x[k]), money(0)).minus([...r.cdnr, ...r.cdnur].reduce((a, x) => a.plus(x[k]), money(0)));
      for (const k of ['cgst', 'sgst', 'igst'] as const) { expect(r.net[k]).toBe(want(k)); expect(add(k).toFixed(2)).toBe(want(k)); }
      const free = r.exemp.reduce((a, x) => a.plus(x.nil).plus(x.exempt).plus(x.nongst), money(0));
      expect(add('taxable').plus(free).toFixed(2)).toBe(r.net.taxable);
      const nongst = r.exemp.reduce((a, x) => a.plus(x.nongst), money(0));
      expect([...r.hsnB2b, ...r.hsnB2c].reduce((a, x) => a.plus(x.taxable), money(0)).plus(nongst).toFixed(2)).toBe(r.net.taxable);
    }
  });

  it('numbers used: one row for each series, with the cancelled ones', () => {
    const N = (number: string, cancelled = false, kind: 'invoice' | 'credit_note' = 'invoice') => ({ kind, number, cancelled });
    expect(gstr1('09', [], [N('INV-10'), N('INV-9', true), N('INV-11'), N('B/1'), N('CN-1', false, 'credit_note')]).docs).toEqual([
      { kind: 'invoice', from: 'B/1', to: 'B/1', total: 1, cancelled: 0, net: 1 }, { kind: 'invoice', from: 'INV-9', to: 'INV-11', total: 3, cancelled: 1, net: 2 },
      { kind: 'credit_note', from: 'CN-1', to: 'CN-1', total: 1, cancelled: 0, net: 1 },
    ]);
  });
});

describe('return periods', () => {
  it('a month or its quarter; quarterly only up to ₹5 crore', () => {
    expect(gstPeriod('2026-11', false)).toEqual({ from: '2026-11', to: '2026-11', start: '2026-11-01', end: '2026-11-30', name: 'Nov 2026' });
    expect(gstPeriod('2026-02', true)).toEqual({ from: '2026-01', to: '2026-03', start: '2026-01-01', end: '2026-03-31', name: 'Jan to Mar 2026' });
    expect(gstChoices({})).toEqual({ above5cr: false, quarterly: false });
    expect(gstChoices({ gstPeriod: 'quarter' }).quarterly).toBe(true);
    expect(gstChoices({ gstPeriod: 'quarter', gstTurnover: 'above5' }).quarterly).toBe(false);
  });
  it('due dates', () => {
    const at = (o: object) => gstDues('2026-12-16', { composition: false, quarterly: false, state: '09', ...o }).map((d) => `${d.form} ${d.date}`);
    expect(at({})).toEqual(['GSTR-1 2027-01-11', 'GSTR-3B 2027-01-20']);
    expect(at({ quarterly: true })).toEqual(['GSTR-1 2027-01-13', 'GSTR-3B 2027-01-24']);
    expect(at({ quarterly: true, state: '27' })[1]).toBe('GSTR-3B 2027-01-22');
    expect(at({ composition: true })).toEqual(['CMP-08 2027-01-18']);
  });
  it('the B2C large limit', () => { expect([b2clLimit('2024-07-31'), b2clLimit('2024-08-01')]).toEqual([250000, 100000]); });
});
