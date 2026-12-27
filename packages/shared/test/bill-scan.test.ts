import { describe, expect, it } from 'vitest';
import { unitCode, matchScanItem, matchScanParty, nameLikeness, scanNumber, scannedBill, type ScanAnswer } from '../src/index';

const line = (p: Partial<ScanAnswer['lines'][number]>): ScanAnswer['lines'][number] => ({ name: 'LED Bulb 9W', hsn: '8539', qty: '10', unit: 'pcs', rate: '80', discPercent: '', discAmount: '', gstPercent: '18', amount: '800', unsure: [], ...p });
const answer = (p: Partial<ScanAnswer> = {}): ScanAnswer => ({ isBill: true, supplier: { name: 'Verma Traders', gstin: '', phone: '' }, billNo: '118', billDate: '2026-12-20', ratesIncludeGst: false, lines: [line({})], billDiscount: '', transport: '', labour: '', total: '944', unsure: [], ...p });
const shop = { gstin: '09ABCPS4821K1Z6', today: '2026-12-27', items: [{ id: 'i9', name: 'LED Bulb 9W', code: 'LB9' }, { id: 'i12', name: 'LED Bulb 12W', code: 'LB12' }], parties: [{ id: 'p1', name: 'Verma Traders', gstin: '', phone: '' }] };

describe('numbers from a bill', () => {
  it.each([['₹ 1,450.50', '1450.5'], ['Rs. 500/-', '500'], ['18%', '18'], ['1.2345', '1.23'], ['', ''], ['abc', ''], ['-5', ''], ['1.2.3', ''], ['12 34x', '']])('%s → %s', (a, b) => expect(scanNumber(a)).toBe(b));
});

describe('units', () => {
  it.each([['Pcs.', 'PCS'], ['NOS', 'PCS'], ['Pieces', 'PCS'], ['Mtrs', 'MTR'], ['boxes', 'BOX'], ['Coils', 'COIL'], ['Rolls', 'ROLL'], ['', '']])('%s → %s', (a, b) => expect(unitCode(a)).toBe(b));
});

describe('finding the shop’s own item', () => {
  it('the same words in any order or case are the same item', () => expect(matchScanItem('led  BULB-9 W', shop.items)).toEqual({ id: 'i9', sure: true }));
  it('a different size is never the same item', () => { expect(nameLikeness('LED Bulb 9W', 'LED Bulb 12W')).toBe(0); expect(matchScanItem('LED Bulb 15W', shop.items)).toBeNull(); });
  it('two equally close items: none is picked', () => expect(matchScanItem('LED Bulb', shop.items)).toBeNull());
  it('a close name is offered but not sure', () => expect(matchScanItem('Philips LED Bulb 9W', shop.items)).toEqual({ id: 'i9', sure: false }));
  it('by item code', () => expect(matchScanItem('lb12', shop.items)).toEqual({ id: 'i12', sure: true }));
  it('Hindi names', () => expect(matchScanItem('तांबा तार 2 mm', [{ id: 'h', name: 'तांबा तार 2mm', code: '' }])).toEqual({ id: 'h', sure: true }));
});

describe('finding the supplier', () => {
  const P = [{ id: 'a', name: 'Verma Traders', gstin: '09AAACV1234F1Z5', phone: '' }, { id: 'b', name: 'Om Electricals', gstin: '', phone: '98390 22222' }];
  it('GSTIN first, whatever the name', () => expect(matchScanParty({ name: 'V. Traders', gstin: '09AAACV1234F1Z5', phone: '' }, P)).toEqual({ id: 'a', sure: true }));
  it('the same name with another GSTIN is another business', () => expect(matchScanParty({ name: 'Verma Traders', gstin: '27AAACV1234F1Z5', phone: '' }, P)).toBeNull());
  it('phone', () => expect(matchScanParty({ name: 'Om Elec', gstin: '', phone: '9839022222' }, P)).toEqual({ id: 'b', sure: false }));
});

describe('the cleaned bill', () => {
  it('a clear bill needs no checking', () => {
    const b = scannedBill(answer(), shop);
    expect(b.check).toEqual([]);
    expect(b.lines).toEqual([{ name: 'LED Bulb 9W', hsn: '8539', qty: '10', unit: 'PCS', rate: '80', discPct: '', gstRate: '18', itemId: 'i9', check: [] }]);
  });
  it('a line that does not add up to its printed amount is marked', () => expect(scannedBill(answer({ lines: [line({ rate: '30' })] }), shop).lines[0]!.check).toEqual(['qty', 'rate']));
  it('the printed amount may include GST', () => expect(scannedBill(answer({ lines: [line({ amount: '944' })] }), shop).lines[0]!.check).toEqual([]));
  it('a discount in money becomes a percentage', () => expect(scannedBill(answer({ lines: [line({ discAmount: '80', amount: '720' })] }), shop).lines[0]).toMatchObject({ discPct: '10', check: [] }));
  it('what could not be read is empty and marked, never guessed', () => {
    const b = scannedBill(answer({ billNo: '', billDate: '32/13', total: '', lines: [line({ qty: '', rate: '??', amount: '' })] }), shop);
    expect(b).toMatchObject({ billNo: '', billDate: '', total: '', check: ['billNo', 'billDate', 'total'] });
    expect(b.lines[0]).toMatchObject({ qty: '', rate: '', check: ['qty', 'rate'] });
  });
  it('a date after today is marked', () => expect(scannedBill(answer({ billDate: '2027-01-05' }), shop).check).toEqual(['billDate']));
  it('the shop’s own GSTIN is not taken as the supplier’s', () => expect(scannedBill(answer({ supplier: { name: 'X', gstin: shop.gstin, phone: '' } }), shop).supplier.gstin).toBe(''));
});
