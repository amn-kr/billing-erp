import { expect, it } from 'vitest';
import { gstOffset, gstr1, gstr3b } from '@billing/shared';
import { gstr3bSheets } from './gstr3bFile';

it('the GSTR-3B Excel file has the tables, the payment and the bills', () => {
  const g = gstr3b('09', gstr1('09', [], []), [{ id: '1', kind: 'bill', number: 'PB-1', date: '2026-11-05', name: 'Kanpur Steel', gstin: '09AAACS1234L1Z5', gstType: '', inter: false, reverseCharge: false, taxable: 100, tax: 18, cgst: 9, sgst: 9, igst: 0, lines: [{ taxClass: 'taxable', taxable: 100, tax: 18 }] }]);
  const [a, b] = gstr3bSheets({ ...g, name: 'Nov 2026', gstin: '' }, gstOffset(g));
  const row = (t: string) => a!.rows.find((r) => r[0] === t);
  expect(row('(C) Net credit')).toEqual(['(C) Net credit', 100, 0, 9, 9]);
  expect(row('Credit left for later')).toEqual(['Credit left for later', '', 0, 9, 9]);
  expect(b!.rows[1]).toEqual(['Purchase bill', 'PB-1', '05/11/2026', 'Kanpur Steel', '09AAACS1234L1Z5', 'Other bills and expenses', 100, 0, 9, 9]);
});
