/** GST data for the returns: supplier bill date, reverse charge, exempt items, GST on charges, GST Check and filed months. */
import { expect, test, type Page } from '@playwright/test';
import { gstinCheckChar } from '@billing/shared';
import { fitCheck } from './fit';
import { APP, freshShop, newPage, signInAs } from './setup';
import { signedApi } from './bulk.data';

const OPTION = (name: string) => `.cbl:not([hidden]) .cbo:not(.add):has-text("${name}")`;
const gstin = (f: string) => f + gstinCheckChar(f);
const shot = async (page: Page, sel: string, name: string) => {
  await fitCheck(page, sel, name);
  if (process.env.GST_SHOTS) await page.screenshot({ path: `${process.env.GST_SHOTS}/${name}.png` });
};

test('GST settings, items, purchase bill, expense, GST Check and filing a month', async ({ browser, request }) => {
  test.setTimeout(150_000);
  const who = await freshShop(request);
  const { post } = await signedApi(request, who);
  const bottle = await post('/items', { name: 'Steel bottle 1 L', hsn: '7323', sale: '250', purchase: '150', gstRate: 18, openingQty: '50' }) as { id: string };
  const pipe = await post('/items', { name: 'Garden pipe', unit: 'COIL', sale: '500', purchase: '300', gstRate: 18, openingQty: '5' }) as { id: string };
  const cust = await post('/parties', { name: 'Gupta Traders', gstin: gstin('09AAACK1234L1Z') }) as { id: string };
  await post('/parties', { name: 'Kanpur Steel', kind: 'supplier', gstin: gstin('09AAACS1234L1Z') });
  const line = (it: { id: string }, name: string, price: string) => ({ itemId: it.id, name, qty: '1', price, discPct: '0', gstRate: '18' });
  await post('/sales', { partyId: cust.id, date: '2026-09-10', pricesInclTax: false, transport: '40', lines: [line(bottle, 'Steel bottle 1 L', '250'), line(pipe, 'Garden pipe', '500')] });
  const local = await post('/parties', { name: 'Local Maker', kind: 'supplier' }) as { id: string };
  await post('/purchases', { kind: 'bill', partyId: local.id, date: '2026-09-12', lines: [{ itemId: bottle.id, name: 'Steel bottle 1 L', qty: '5', rate: '150', gstRate: '18' }] });

  const page = await newPage(browser, 1366);
  await signInAs(page, who);

  // Settings › Taxes & GST
  await page.goto(APP + '/settings');
  await page.click('[data-settab="tax"]');
  await page.click('#oChGst');
  await page.click('#oRcm');
  await page.locator('#oChGst').scrollIntoViewIfNeeded();
  await shot(page, '#cGst', 'gst-settings');

  // an exempt item, and a new unit with its GST unit
  await page.goto(APP + '/items');
  await page.keyboard.press('Alt+I').catch(() => undefined);
  if (!(await page.locator('#ai').isVisible())) await page.getByRole('button', { name: /Add item/ }).first().click();
  await page.locator('#ai select[data-f="gst"]').selectOption('0:exempt');
  await shot(page, '#ai', 'gst-item');

  // purchase bill: supplier's bill date, GST on transport, reverse charge
  await page.goto(APP + '/purchases/new?kind=bill');
  await page.fill('#peParty', 'Kanpur Steel');
  await page.click(OPTION('Kanpur Steel'));
  await page.fill('#peRef', 'KS/101');
  await page.fill('#peRefDate', '2026-09-28');
  await page.fill('#peRows .pe-item', 'Steel bottle 1 L');
  await page.click(OPTION('Steel bottle 1 L'));
  await page.fill('#peChTr', '100');
  await expect(page.locator('#peTot .tt b')).toHaveText(/277/);
  await page.check('#peChGst');
  await expect(page.locator('#peTot .tt b')).toHaveText(/295/);
  await page.check('#peRcm');
  await expect(page.locator('#peTot .tt b')).toHaveText(/250/);
  await expect(page.locator('#peTot')).toContainText('GST of 45.00 is not in the total');
  // the header stays in place while the page scrolls, so check it from the top
  await page.evaluate(() => scrollTo(0, 0));
  await shot(page, '#vPEd', 'gst-purchase');

  // expense: the supplier's GSTIN comes from the party
  await page.goto(APP + '/expenses');
  await page.click('#exNew');
  await page.fill('#xpPayee', 'Kanpur Steel');
  await expect(page.locator('#xpGstin')).toHaveValue(gstin('09AAACS1234L1Z'));
  await page.fill('#xpLines [data-f="rate"]', '1180');
  await page.selectOption('#xpLines [data-f="gst"]', '18');
  await expect(page.locator('#xpTot')).toContainText('includes GST 180.00');
  await shot(page, '#xpm', 'gst-expense');

  // GST Check: the month before this one opens first
  await page.goto(APP + '/gst-check');
  await expect(page.locator('#gckMonth option:checked')).toHaveText('Sep 2026');
  await expect(page.locator('#gckMsg')).toContainText('to fix for Sep 2026');
  // the whole table fits, with its buttons
  expect(await page.locator('#vGck .tw').evaluate((e) => e.scrollWidth - e.clientWidth)).toBe(0);
  await shot(page, '#vGck', 'gst-check');
  const unit = page.locator('#gckRows tr', { hasText: 'COIL' });
  await unit.locator('select').selectOption('ROL');
  await expect(unit).toHaveCount(0);
  await page.locator('#gckRows tr', { hasText: 'Garden pipe' }).getByRole('button', { name: 'Open item' }).click();
  await expect(page).toHaveURL(/\/items/);

  // file the month: its entries can't change until it is reopened
  await page.goto(APP + '/gst-check');
  await page.click('#gckFile');
  await shot(page, '#gckAsk', 'gst-file');
  await page.click('#gckYes');
  await expect(page.locator('#gckMsg')).toContainText('Sep 2026 is filed.');
  await page.locator('#gckRows tr', { hasText: 'PB-0001' }).first().getByRole('button', { name: 'Open bill' }).click();
  await page.fill('#peRef', 'LM/7');
  await page.keyboard.press('Control+s');
  await expect(page.locator('#toast')).toContainText('GST return for Sep 2026 is filed');
  await page.goto(APP + '/gst-check');
  await page.click('#gckReopen');
  await page.click('#gckYes');
  await expect(page.locator('#gckMsg')).toContainText('to fix for Sep 2026');
});

test('GSTR-1: tables, Excel file, and the quarter', async ({ browser, request }) => {
  test.setTimeout(150_000);
  const who = await freshShop(request);
  const { post } = await signedApi(request, who);
  const bottle = await post('/items', { name: 'Steel bottle 1 L', hsn: '7323', sale: '250', purchase: '150', gstRate: 18, openingQty: '500' }) as { id: string };
  const rice = await post('/items', { name: 'Loose rice', hsn: '1006', unit: 'KG', sale: '50', gstRate: 0, taxClass: 'exempt', openingQty: '500' }) as { id: string };
  const cust = await post('/parties', { name: 'Gupta Traders', gstin: gstin('09AAACK1234L1Z') }) as { id: string };
  const far = await post('/parties', { name: 'Pune Retail Store', state: '27' }) as { id: string };
  const line = (it: { id: string }, name: string, qty: string, price: string, gstRate = '18') => ({ itemId: it.id, name, qty, price, discPct: '0', gstRate });
  const sale = (date: string, body: object) => post('/sales', { date, pricesInclTax: false, roundOff: false, ...body }) as Promise<{ id: string; number: string }>;
  const s1 = await sale('2026-09-10', { partyId: cust.id, lines: [line(bottle, 'Steel bottle 1 L', '10', '250'), line(rice, 'Loose rice', '5', '50', '0')] });
  await sale('2026-09-12', { partyId: far.id, placeOfSupply: '27', lines: [line(bottle, 'Steel bottle 1 L', '400', '250')] });
  await sale('2026-09-14', { mode: 'cash', cashName: 'Counter sale', lines: [line(bottle, 'Steel bottle 1 L', '2', '250')], payments: [] });
  await post('/credit-notes', { partyId: cust.id, date: '2026-09-20', settle: 'adjust', reason: 'Damaged goods', lines: [{ itemId: bottle.id, qty: '1', price: '295', gstRate: '18', invoiceId: s1.id }] });
  await sale('2026-08-03', { partyId: cust.id, lines: [line(bottle, 'Steel bottle 1 L', '1', '250')] });

  const page = await newPage(browser, 1366);
  await signInAs(page, who);
  await page.click('.grp[data-g="GST"] > .ni');
  await page.click('.grp[data-g="GST"] a:has-text("GSTR-1")');
  await expect(page.locator('#gr1Month option:checked')).toHaveText('Sep 2026');
  await expect(page.locator('#gr1Rows [data-t="b2b"]')).toContainText('1 bill');
  await expect(page.locator('#gr1Rows [data-t="b2cl"]')).toContainText('18,000.00');
  await expect(page.locator('#gr1Rows [data-t="cdnr"]')).toContainText('−250.00');
  // 2,500 + 250 + 1,00,000 + 500 − 250
  await expect(page.locator('#gr1Sum')).toContainText('1,03,000.00');
  expect(await page.locator('#vGr1 .tw').evaluate((e) => e.scrollWidth - e.clientWidth)).toBe(0);
  await shot(page, '#vGr1', 'gstr1');

  await page.click('#gr1Rows [data-t="b2b"]');
  await expect(page.locator('#gr1Detail')).toContainText('Gupta Traders');
  expect(await page.locator('#vGr1 .tw').evaluate((e) => e.scrollWidth - e.clientWidth)).toBe(0);
  await shot(page, '#vGr1', 'gstr1-b2b');
  await page.click('#gr1Back');

  const [file] = await Promise.all([page.waitForEvent('download'), page.click('#gr1Xls')]);
  expect(file.suggestedFilename()).toMatch(/^GSTR-1 Sep 2026.*\.xlsx$/);
  if (process.env.GST_SHOTS) await file.saveAs(`${process.env.GST_SHOTS}/gstr1.xlsx`);

  // every quarter: GSTR-1 and GST Check show the quarter, and the due dates follow
  await page.goto(APP + '/settings');
  await page.click('[data-settab="tax"]');
  await page.selectOption('#sPeriod', 'quarter');
  await expect(page.locator('#toast')).toHaveText('GST returns saved');
  await page.locator('#sPeriod').scrollIntoViewIfNeeded();
  await shot(page, '#cGst', 'gstr1-settings');
  await page.goto(APP + '/gstr-1');
  await expect(page.locator('#gr1Month option:checked')).toHaveText('Jul to Sep 2026');
  await expect(page.locator('#gr1Rows [data-t="b2b"]')).toContainText('2 bills');
  await page.click('#bellBtn');
  await expect(page.locator('#bellPop')).toContainText('GSTR-1 due on 13 Jan');
  await page.goto(APP + '/gst-check');
  await page.click('#gckFile');
  await expect(page.locator('#gckAskT')).toHaveText('Mark Jul to Sep 2026 as filed?');
  await page.click('#gckYes');
  await expect(page.locator('#gckMsg')).toContainText('Jul to Sep 2026 is filed.');

  // above ₹5 crore: monthly only
  await page.goto(APP + '/settings');
  await page.click('[data-settab="tax"]');
  await page.selectOption('#sTurn', 'above5');
  await expect(page.locator('#sPeriod')).toBeDisabled();
  await expect(page.locator('#sPeriod')).toHaveValue('month');
});

test('GSTR-3B: tax, credit and what to pay', async ({ browser, request }) => {
  test.setTimeout(120_000);
  const who = await freshShop(request);
  const { post } = await signedApi(request, who);
  const bottle = await post('/items', { name: 'Steel bottle 1 L', hsn: '7323', sale: '250', purchase: '150', gstRate: 18, openingQty: '500' }) as { id: string };
  const cust = await post('/parties', { name: 'Gupta Traders', gstin: gstin('09AAACK1234L1Z') }) as { id: string };
  const sup = await post('/parties', { name: 'Kanpur Steel', kind: 'supplier', gstin: gstin('09AAACS1234L1Z') }) as { id: string };
  const local = await post('/parties', { name: 'Local Maker', kind: 'supplier' }) as { id: string };
  await post('/sales', { date: '2026-09-10', partyId: cust.id, pricesInclTax: false, roundOff: false, lines: [{ itemId: bottle.id, name: 'Steel bottle 1 L', qty: '40', price: '250', discPct: '0', gstRate: '18' }] });
  const buy = (partyId: string, qty: string, more = {}) => post('/purchases', { kind: 'bill', partyId, date: '2026-09-12', lines: [{ itemId: bottle.id, name: 'Steel bottle 1 L', qty, rate: '100', gstRate: '18' }], ...more });
  await buy(sup.id, '50', { supplierRef: 'KS/1', supplierDate: '2026-09-11' });
  await buy(sup.id, '10', { supplierRef: 'KS/2', supplierDate: '2026-09-11', reverseCharge: true });
  await buy(local.id, '5');

  const page = await newPage(browser, 1366);
  await signInAs(page, who);
  await page.click('.grp[data-g="GST"] > .ni');
  await page.click('.grp[data-g="GST"] a:has-text("GSTR-3B")');
  // CGST 900 − (450 + 90) + 90 reverse charge = 450, and the same SGST
  await expect(page.locator('#gr3Pay [data-cash="cgst"]')).toHaveText('450.00');
  await expect(page.locator('#gr3Sum')).toContainText('900.00');
  await expect(page.locator('#gr3Rows [data-t="noGstin"]')).toContainText('45.00');
  for (const t of await page.locator('#vGr3 .tw').all()) expect(await t.evaluate((e) => e.scrollWidth - e.clientWidth)).toBe(0);
  await shot(page, '#vGr3', 'gstr3b');
  await page.fill('#gr3Had-igst', '100');
  await expect(page.locator('#gr3Pay [data-cash="cgst"]')).toHaveText('350.00');
  await page.fill('#gr3Had-igst', '');

  await page.locator('#gr3Rows').scrollIntoViewIfNeeded();
  if (process.env.GST_SHOTS) await page.locator('#vGr3').screenshot({ path: `${process.env.GST_SHOTS}/gstr3b-full.png` });
  const [file] = await Promise.all([page.waitForEvent('download'), page.click('#gr3Xls')]);
  expect(file.suggestedFilename()).toMatch(/^GSTR-3B Sep 2026.*\.xlsx$/);
  if (process.env.GST_SHOTS) await file.saveAs(`${process.env.GST_SHOTS}/gstr3b.xlsx`);
  await page.click('#gr3Rows [data-t="other"]');
  await expect(page.locator('#gr3Detail')).toContainText('Kanpur Steel');
  await shot(page, '#vGr3', 'gstr3b-credit');
  await page.locator('#gr3Detail tr').first().click();
  await expect(page).toHaveURL(/purchases\/new\?edit=/);
});
