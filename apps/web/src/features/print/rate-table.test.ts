import { describe, expect, it } from 'vitest';
import { byRate, type PDoc } from './Paper';

/** The printed "GST rate" table adds up to the bill's own tax. */
const doc = (o: Partial<PDoc>) => ({
  lines: [{ gst: '18.00', taxable: '1000.00', tax: '180.00' }, { gst: '5.00', taxable: '100.00', tax: '5.00' }],
  cgst: '92.50', sgst: '92.50', igst: '0.00', taxable: '1100.00', transport: '0.00', labour: '0.00', ...o,
}) as unknown as PDoc;

describe('printed GST rate table', () => {
  it('no bill discount: the lines as they are', () => {
    expect(byRate(doc({}))).toEqual({ 18: { tv: 1000, tx: 180 }, 5: { tv: 100, tx: 5 } });
  });
  it('a 10% bill discount comes off every rate', () => {
    expect(byRate(doc({ taxable: '990.00', cgst: '83.25', sgst: '83.25' }))).toEqual({ 18: { tv: 900, tx: 162 }, 5: { tv: 90, tx: 4.5 } });
  });
  it('transport with GST is part of the value taxed', () => {
    const r = byRate(doc({ transport: '110.00', chargeGst: true, cgst: '101.75', sgst: '101.75' }));
    expect(r).toEqual({ 18: { tv: 1100, tx: 198 }, 5: { tv: 110, tx: 5.5 } });
  });
});
