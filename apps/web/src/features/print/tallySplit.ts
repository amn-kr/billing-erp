/**
 * Tally layout: which item rows go on which page (owner, 17 Dec 2026).
 *
 * Every page repeats the full header, so each page has the same room for rows. A page that
 * is not the last ends with "continued to page number N"; the last page also carries the
 * tax rows, the Total, the words, the HSN table and the signature. Those never split from
 * the last rows: when they don't fit, rows move on to one more page.
 */
export interface TallyRoom {
  /** height left for item rows on a page, before the "continued" line or the last page's tail */
  rows: number;
  /** the "continued to page number N" line under a page that is not the last */
  cont: number;
  /** everything the last page adds under its rows: tax rows, Total, words, HSN table, Declaration, signature */
  tail: number;
}

/** How many rows each page gets. `heights`: each item row's height. Always at least one page. */
export function splitPages(heights: readonly number[], room: TallyRoom): number[] {
  const out: number[] = [];
  let i = 0;
  const left = () => heights.slice(i).reduce((a, h) => a + h, 0);
  // a page that can't hold its rows plus the tail: rows go on with a "continued" line
  while (i < heights.length && left() + room.tail > room.rows) {
    let used = 0, n = 0;
    while (i + n < heights.length && used + heights[i + n]! <= room.rows - room.cont) { used += heights[i + n]!; n++; }
    // one row taller than a whole page still goes somewhere
    if (!n) n = 1;
    // the rest would need no page of its own: keep going only while rows remain
    out.push(n);
    i += n;
  }
  out.push(heights.length - i);
  return out;
}

/** Before the page is measured (and in tests without a browser): fixed rows per page. */
export function estimatePages(count: number, perPage = 26, lastPage = 12): number[] {
  const h = Array.from({ length: count }, () => 1);
  return splitPages(h, { rows: perPage, cont: 0, tail: perPage - lastPage });
}
