/**
 * Staff roles (owner, 18 Dec 2026): what Billing Staff and the Field Salesman see, a salesman's payment
 * waiting for the owner, a sale order turned into an invoice, and an invite for someone who has a shop.
 */
import { expect, test } from '@playwright/test';
import { APP, freshShop, newPage, signInAs } from './setup';
import { addStaff, inviteOnly } from './staff-reset.data';

test('salesman: sale order and payment; the owner approves; billing staff makes the invoice', async ({ browser, request }) => {
  test.setTimeout(120_000);
  const owner = await freshShop(request, 'bank-shop', { includeSample: true });
  const sunil = await addStaff(owner, 'Sunil Yadav', { role: 'field_salesman' });
  const pooja = await addStaff(owner, 'Pooja Singh');

  // the salesman's menu has only what he may use, and an address typed by hand goes Home
  const s = await newPage(browser, 1366);
  await signInAs(s, sunil);
  await s.goto(APP + '/sale-orders');
  await expect(s.locator('#soNew')).toBeVisible();
  for (const gone of ['Quotations', 'Sales invoices', 'Credit notes', 'Purchases', 'Reports', 'Settings']) await expect(s.locator('aside').getByText(gone, { exact: true })).toHaveCount(0);
  await s.goto(APP + '/purchase-bills');
  await expect(s).toHaveURL(APP + '/');

  // a sale order at the customer's wholesale rate
  await s.goto(APP + '/sale-orders');
  await s.click('#soNew');
  await s.selectOption('#soParty', { label: 'Mehta Electricals' });
  await s.fill('#soAddI', 'LED bulb 9W');
  await s.fill('[data-soq]', '12');
  await expect(s.locator('#soTotal')).toHaveText('1,044.00');
  await s.click('#soSave');
  await expect(s.locator('#soRows tr').first()).toContainText('SO-0001');
  await expect(s.locator('#soRows tr').first()).toContainText('1,044.00');

  // a payment: its receipt says Pending confirmation
  await s.goto(APP + '/payments-received?party=');
  const mehta = await s.locator('#rcParty option', { hasText: 'Mehta' }).getAttribute('value');
  await s.selectOption('#rcParty', mehta!);
  await s.fill('#rcAmt', '3000');
  await s.click('#rcSave');
  await expect(s.locator('#rqWa')).toHaveAttribute('href', /3%2C000\.00/);
  await expect(s.locator('#rqWa')).toHaveAttribute('href', /Pending(%20|\+)confirmation/);

  // the dues change only when the owner approves
  const o = await newPage(browser, 1366);
  await signInAs(o, owner);
  await o.goto(APP + '/parties');
  await expect(o.locator('#vParties')).toContainText('22,174.00');
  await o.goto(APP + '/payments-received');
  await expect(o.locator('#rqRows tr')).toHaveCount(1);
  await expect(o.locator('#rqRows')).toContainText('Sunil Yadav');
  await o.click('[data-rqok]');
  await expect(o.locator('#toast')).toContainText('approved');
  await o.goto(APP + '/parties');
  await expect(o.locator('#vParties')).toContainText('19,174.00');

  // billing staff: the order becomes an invoice with the customer's 30 days; other addresses go Home
  const b = await newPage(browser, 1366);
  await signInAs(b, pooja);
  await b.goto(APP + '/sale-orders');
  await b.click('[data-soconv]');
  await expect(b.locator('#siParty')).toHaveValue('Mehta Electricals');
  await expect(b.locator('#siTerms')).toHaveValue('30');
  await b.click('#siSave');
  await b.getByRole('button', { name: /^Checked/ }).click();
  await expect(b.locator('#toast')).toContainText('Invoice saved successfully');
  await b.goto(APP + '/sale-orders');
  await expect(b.locator('#soRows tr').first()).toContainText('Invoiced');
  await b.goto(APP + '/expenses');
  await expect(b).toHaveURL(APP + '/');
});

test('someone with their own shop sees a waiting invite, and can open their own shop instead', async ({ browser, request }) => {
  const owner = await freshShop(request), other = await freshShop(request);
  await inviteOnly(owner, 'kavita', other.email);
  const page = await newPage(browser, 1366);
  await page.goto(APP + '/login');
  await page.fill('#aEmail', other.email);
  await page.fill('#aPass', other.password);
  await page.click('#aGo');
  await expect(page.locator('#vJoin')).toBeVisible();
  await expect(page.locator('#vJoin')).toContainText('You were invited as Billing Staff.');
  await page.getByRole('button', { name: 'Not now, open my own shop' }).click();
  await page.waitForSelector('#app');
  await page.click('#avBtn');
  await expect(page.locator('#avPop .avh .st')).toContainText('Owner');
});
