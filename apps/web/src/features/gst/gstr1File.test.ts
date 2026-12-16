import { describe, expect, it } from 'vitest';
import { gstr1 } from '@billing/shared';
import { gstr1Sheets } from './gstr1File';

describe('the GSTR-1 Excel file', () => {
  const g = gstr1('09', [{
    id: '1', kind: 'invoice', number: 'INV-1', date: '2026-11-05', name: 'Gupta Traders', gstin: '09AAACK1234L1Z5', gstType: '', pos: '09',
    taxable: '100', tax: '18', cgst: '9', sgst: '9', igst: '0', total: '118', lines: [{ hsn: '7323', uqc: 'PCS', qty: '1', gstRate: '18', taxClass: 'taxable', taxable: '100', tax: '18' }],
  }], [{ kind: 'invoice', number: 'INV-1', cancelled: false }]);
  const S = gstr1Sheets(g);
  it('has the offline tool’s sheets, headings on row 4', () => {
    expect(S.map((s) => s.name)).toEqual(['b2b,sez,de', 'b2cl', 'b2cs', 'cdnr', 'cdnur', 'exp', 'exemp', 'hsn(b2b)', 'hsn(b2c)', 'docs']);
    for (const s of S) for (const r of s.rows.slice(4)) expect(r).toHaveLength(s.rows[3]!.length);
  });
  it('writes dates, places and units the portal’s way', () => {
    expect(S[0]!.rows[4]).toEqual(['09AAACK1234L1Z5', 'Gupta Traders', 'INV-1', '05-Nov-2026', 118, '09-Uttar Pradesh', 'N', '', 'Regular B2B', '', 18, 100, 0]);
    expect(S[0]!.rows[2]![11]).toBe(100);
    expect(S[7]!.rows[4]).toEqual(['7323', '', 'PCS-PIECES', 1, 118, 18, 100, 0, 9, 9, 0]);
    expect(S[9]!.rows[4]).toEqual(['Invoices for outward supply', 'INV-1', 'INV-1', 1, 0]);
  });
});
