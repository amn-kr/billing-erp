/**
 * Settings › Print & invoice drives every printed invoice (owner's bug, 14 Oct 2026:
 * the Sales preview kept the old layout). One renderer draws the Settings preview,
 * the preview windows, Print and "Save as PDF"; these tests keep it that way.
 */
import { expect, test, type Page } from '@playwright/test';
import { APP, freshShop, newPage, savePrint, signInAs } from './setup';

const norm = (t: string) => t.replace(/\s+/g, ' ').trim();

async function openPrintSettings(page: Page) {
  await page.goto(APP + '/settings');
  await page.click('#subnav button:has-text("Print & invoice")');
  await page.waitForSelector('#pv #pvPaper .ppage');
}
/** the invoice preview window, from the invoice's row menu (Preview) */
async function previewInvoice(page: Page, no: string) {
  await page.goto(APP + '/sales');
  const row = page.locator(`#slRows tr[data-sno="${no}"]`);
  await row.waitFor();
  const b = await row.boundingBox();
  await page.mouse.click(b!.x + 200, b!.y + 10, { button: 'right' });
  await page.click('#slCtx [data-sla="prev"]');
  await page.waitForSelector('#ipv:not([hidden]) #ipvSheet .ppage');
}
const saved = (page: Page) => page.waitForResponse((r) => r.url().endsWith('/api/settings') && r.request().method() === 'PATCH' && r.ok());

test('a change in Settings › Print shows in the Sales invoice preview', async ({ browser, request }) => {
  const page = await newPage(browser, 1366);
  await signInAs(page, await freshShop(request, 'sales-shop'));

  // default: the boxed layout from the owner's sample bill
  await previewInvoice(page, 'INV-0101');
  await expect(page.locator('#ipvSheet .ivx')).toBeVisible();
  await expect(page.locator('#ipvSheet')).toContainText('Tax Invoice');
  await expect(page.locator('#ipvSheet')).toContainText('Billed Qty');

  // rename the sale, change a column heading and add the Brand column
  await openPrintSettings(page);
  await page.click('#pNamesBtn');
  await page.fill('#tn_sale', 'Rough Invoice');
  let s = saved(page);
  await page.click('#tnmSave');
  await s;
  await page.click('[data-prsub="what"]');
  await page.click('#pColsBtn');
  await page.fill('#ictm input[aria-label="Heading for Billed Qty"]', 'Qty Billed');
  await page.check('#ictm input[aria-label="Print Brand"]');
  s = saved(page);
  await page.click('#ictmDone');
  await s;

  await previewInvoice(page, 'INV-0101');
  const sheet = page.locator('#ipvSheet');
  await expect(sheet).toContainText('Rough Invoice');
  await expect(sheet).toContainText('Qty Billed');
  await expect(sheet.locator('.ivxtab thead')).toContainText('Brand');
  await expect(sheet).not.toContainText('Tax Invoice');

  // switch to the Simple layout: the preview window follows
  await openPrintSettings(page);
  await page.click('[data-prsub="look"]');
  s = saved(page);
  await page.click('#cPrLayout button:has-text("Simple")');
  await s;
  await previewInvoice(page, 'INV-0101');
  await expect(page.locator('#ipvSheet .ivpg')).toBeVisible();
  await expect(page.locator('#ipvSheet .ivx')).toHaveCount(0);
  await expect(page.locator('#ipvSheet .ivt b')).toHaveText('ROUGH INVOICE');
});

test('Settings preview, Sales preview, print and PDF show the same invoice, and only the invoice', async ({ browser, request }) => {
  const who = await freshShop(request, 'sales-shop');
  await savePrint(who, { names: { sale: 'Rough Invoice' } });
  const page = await newPage(browser, 1366);
  await signInAs(page, who);

  // Settings preview with the shop's last invoice
  await openPrintSettings(page);
  await page.click('#pv [data-pvs="last"]');
  await expect(page.locator('#pvPaper .ivxmeta b').first()).not.toHaveText('SAMPLE-001');
  const no = (await page.locator('#pvPaper .ivxmeta b').first().innerText()).trim();
  const inSettings = norm(await page.locator('#pvPaper .ppage').innerText());

  // the Sales preview window shows the same paper
  await previewInvoice(page, no);
  const inDialog = norm(await page.locator('#ipvSheet .ppage').innerText());
  expect(inDialog).toBe(inSettings);
  expect(inDialog).toContain('Rough Invoice');

  // Print: the same paper is what prints, named for "Save as PDF"
  await page.evaluate(() => { window.print = () => undefined; });
  await page.click('#ipvPrint');
  await expect(page).toHaveTitle(`Rough Invoice ${no}`);
  // the copy is hidden on screen, so read it as the printer sees it
  await page.emulateMedia({ media: 'print' });
  const printed = page.locator('body > .prclone .ppage').first();
  expect(norm(await printed.innerText())).toBe(inDialog);

  // the PDF has the invoice and nothing of the page behind it
  const pdf = await page.pdf({ preferCSSPageSize: true, printBackground: true });
  const pdfjs = await import('pdfjs-dist/legacy/build/pdf.mjs');
  const doc = await pdfjs.getDocument({ data: new Uint8Array(pdf) }).promise;
  let text = '';
  for (let i = 1; i <= doc.numPages; i++) text += (await (await doc.getPage(i)).getTextContent()).items.map((x) => ('str' in x ? x.str : '')).join(' ') + '\n';
  // the PDF's text comes out in pieces whose spacing depends on the font (with Inter: "INV -0106"),
  // so it is compared with all spaces taken out
  const flat = (s: string) => s.replace(/\s+/g, '');
  expect(flat(text)).toContain(flat('Rough Invoice'));
  expect(flat(text)).toContain(flat(no));
  for (const behind of ['Sales invoices', 'Payment link', 'Share on WhatsApp', 'New invoice', 'Dashboard']) expect(flat(text)).not.toContain(flat(behind));
  // page.pdf() prints with the page's current media: it stayed "print" (as a real print) until here
  await page.emulateMedia({ media: 'screen' });

  // a delivery challan prints only its own paper too
  await page.goto(APP + '/delivery-challans');
  await page.click('#dcRows [data-dcprint="DC-0001"]');
  await page.waitForSelector('#ipv:not([hidden]) #ipvSheet .ppage');
  await page.evaluate(() => { window.print = () => undefined; });
  await page.click('#ipvPrint');
  await expect(page.locator('body > .prclone .ppage').first()).toContainText('DC-0001');
  await expect(page).toHaveTitle('Delivery Challan DC-0001');
});

/** every font used by the text inside an element */
const fontsOf = (page: Page, sel: string) => page.locator(sel).first().evaluate((root) =>
  [...new Set([root, ...root.querySelectorAll('*')].map((e) => getComputedStyle(e).fontFamily))]);

test('paper is Arial in every layout, and the screen stays Inter (owner, 24 Dec 2026)', async ({ browser, request }) => {
  const who = await freshShop(request, 'sales-shop');
  const page = await newPage(browser, 1366);
  await signInAs(page, who);
  for (const theme of ['classic', 'simple', 'tally']) {
    await savePrint(who, { theme });
    await previewInvoice(page, 'INV-0101');
    expect(await fontsOf(page, '#ipvSheet')).toEqual(['Arial, Helvetica, sans-serif']);
    await page.evaluate(() => { window.print = () => undefined; });
    await page.click('#ipvPrint');
    expect(await fontsOf(page, 'body > .prclone')).toEqual(['Arial, Helvetica, sans-serif']);
    expect(await page.evaluate(() => getComputedStyle(document.body).fontFamily)).toContain('Inter');
  }
});

test('Tally: only the title, shop name, table headings, Total row and signature are bold (owner, 24 Dec 2026)', async ({ browser, request }) => {
  const who = await freshShop(request, 'sales-shop');
  await savePrint(who, { theme: 'tally' });
  const page = await newPage(browser, 1366);
  await signInAs(page, who);
  await previewInvoice(page, 'INV-0101');
  const r = await page.locator('#ipvSheet .tlpg').first().evaluate((root) => {
    const okay = '.tlt,.tlsh,th,.tltot,.tlsig';
    const wrong: string[] = [], bold: string[] = [];
    const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    while (w.nextNode()) {
      const e = w.currentNode.parentElement!, t = w.currentNode.textContent!.trim();
      if (!t || Number(getComputedStyle(e).fontWeight) < 600) continue;
      const k = okay.split(',').find((x) => e.closest(x));
      if (k) bold.push(k); else wrong.push(t);
    }
    return { wrong, bold: [...new Set(bold)].sort() };
  });
  expect(r.wrong).toEqual([]);
  expect(r.bold).toEqual(['.tlsh', '.tlsig', '.tlt', '.tltot', 'th']);
});

test('Tally fits every paper: nothing is cut on A5 or on its side, and A4 stays full size (owner, 25 Dec 2026)', async ({ browser, request }) => {
  const who = await freshShop(request, 'sales-shop');
  const page = await newPage(browser, 1366);
  await signInAs(page, who);
  let full = false;
  // the fullest bill: cancelled, with a discount column and every charge
  await page.route(/\/api\/sales\/[^/?]+$/, async (r) => {
    if (r.request().method() !== 'GET') return r.continue();
    const res = await r.fetch();
    const d = await res.json();
    if (full && d?.lines) {
      Object.assign(d, { cancelled: true, billDiscount: '50.00', tcs: '4.00', transport: '120.00', labour: '30.00', bankCharge: '12.00', roundAmount: '-0.24' });
      d.lines[0].discPct = '7.5';
    }
    await r.fulfill({ response: res, json: d });
  });
  const check = (root: string) => page.evaluate((sel) => [...document.querySelectorAll<HTMLElement>(sel + ' .tlpg')].map((p) => {
    const sheet = p.getBoundingClientRect(), box = p.querySelector('.tlbox')!.getBoundingClientRect(), cut: string[] = [];
    const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT);
    while (w.nextNode()) {
      const t = w.currentNode, inBox = t.parentElement!.closest('.tlbox');
      if (!t.textContent!.trim()) continue;
      const g = document.createRange();
      g.selectNodeContents(t);
      const r = g.getBoundingClientRect(), b = inBox ? box : sheet;
      if (r.left < b.left || r.right > b.right + 0.5 || r.top < b.top || r.bottom > b.bottom + 0.5) cut.push(t.textContent!);
    }
    if (box.bottom > sheet.bottom) cut.push('the box itself');
    return { cut, zoom: Number(getComputedStyle(p).zoom), last: !!p.querySelector('.tltot'), amount: [...p.querySelectorAll('.tlit th')].some((x) => x.textContent === 'Amount') };
  }), root);
  for (const paper of ['A4', 'A5'] as const) for (const landscape of [false, true]) for (full of [false, true]) {
    const at = `${paper}${landscape ? ' landscape' : ''}${full ? ', full bill' : ''}`;
    await savePrint(who, { theme: 'tally', paper, landscape });
    await page.emulateMedia({ media: 'screen' });
    await previewInvoice(page, 'INV-0101');
    await page.evaluate(() => { window.print = () => undefined; });
    const seen = await check('#ipvSheet');
    await page.click('#ipvPrint');
    await page.emulateMedia({ media: 'print' });
    const [w, h] = paper === 'A4' ? [794, 1123] : [559, 794];
    await page.setViewportSize(landscape ? { width: h, height: w } : { width: w, height: h });
    for (const pages of [seen, await check('body > .prclone')]) {
      expect(pages.flatMap((p) => p.cut), at).toEqual([]);
      expect(pages.every((p) => p.amount), at).toBe(true);
      expect(pages.map((p) => p.last), at).toEqual(pages.map((_, i) => i === pages.length - 1));
      if (paper === 'A4' && !landscape) expect(pages.map((p) => p.zoom), at).toEqual([1]);
    }
    // each page takes one sheet of paper
    const pdf = await page.pdf({ preferCSSPageSize: true, printBackground: true, path: process.env.TALLY_PDF ? `${process.env.TALLY_PDF}/${at.replace(/\W+/g, '-')}.pdf` : undefined });
    expect(pdf.toString('latin1').match(/\/Type\s*\/Page\b(?!s)/g), at).toHaveLength(seen.length);
    await page.setViewportSize({ width: 1366, height: 768 });
  }
});
