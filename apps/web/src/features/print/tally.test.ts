import { describe, expect, it } from 'vitest';
import { estimatePages, splitPages } from './tallySplit';
import { dMon, hsnRows } from './Tally';
import { sampleDoc } from './sample';

describe('Tally layout: rows per page', () => {
  const room = { rows: 100, cont: 10, tail: 40 };

  it('a short bill is one page with its tail', () => {
    expect(splitPages([10, 10, 10], room)).toEqual([3]);
    expect(splitPages([], room)).toEqual([0]);
  });

  it('rows that fit but leave no room for the tail move on, with a "continued" line', () => {
    // 7 rows = 70: fits a page (100) but 70 + 40 tail does not; a full page holds 9 rows (90 + 10 continued line)
    expect(splitPages(Array(7).fill(10), room)).toEqual([7, 0]);
    expect(splitPages(Array(12).fill(10), room)).toEqual([9, 3]);
  });

  it('three pages: two full pages, the rest with the tail', () => {
    expect(splitPages(Array(22).fill(10), room)).toEqual([9, 9, 4]);
  });

  it('every row is placed once, in order', () => {
    const h = Array.from({ length: 50 }, (_, i) => 8 + (i % 4) * 6);
    const p = splitPages(h, room);
    expect(p.reduce((a, n) => a + n, 0)).toBe(50);
    // pages before the last never overflow their room
    let at = 0;
    for (const n of p.slice(0, -1)) { expect(h.slice(at, at + n).reduce((a, x) => a + x, 0)).toBeLessThanOrEqual(room.rows - room.cont); at += n; }
    // the last page fits its rows and the tail
    expect(h.slice(at).reduce((a, x) => a + x, 0) + room.tail).toBeLessThanOrEqual(room.rows);
  });

  it('a row taller than a page still prints (alone on its page)', () => {
    expect(splitPages([300, 10], room)).toEqual([1, 1]);
  });

  it('estimate before measuring: 26 rows a page, 12 on the last', () => {
    expect(estimatePages(10)).toEqual([10]);
    expect(estimatePages(30)).toEqual([26, 4]);
  });
});

describe('Tally layout: HSN table and dates', () => {
  it('groups the sample GST bill by HSN and rate, adding up to the bill tax', () => {
    const d = sampleDoc(true);
    const r = hsnRows(d);
    expect(r).toEqual([{ hsn: '9999', rate: 18, tv: 875, tx: 157.5 }]);
  });

  it('splits one HSN at two rates into two rows', () => {
    const d = sampleDoc(true);
    d.lines[1] = { ...d.lines[1]!, gst: '12', tax: '24.00', amount: '224.00' };
    d.cgst = '72.75'; d.sgst = '72.75';
    const r = hsnRows(d);
    expect(r.map((x) => [x.hsn, x.rate, x.tv])).toEqual([['9999', 18, 675], ['9999', 12, 200]]);
    expect(r.reduce((a, x) => a + x.tx, 0)).toBeCloseTo(145.5, 2);
  });

  it('dates read 01 Apr 2026', () => {
    expect(dMon('2026-04-01')).toBe('01 Apr 2026');
    expect(dMon('2026-12-17T10:00:00Z')).toBe('17 Dec 2026');
    expect(dMon(null)).toBe('');
  });
});
