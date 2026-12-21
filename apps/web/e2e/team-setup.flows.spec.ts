/** The Team pages (owner, 19 Dec 2026): a beat is set up, the salesman works it, the overview counts it, and payroll pays him. */
import { expect, test, type Browser } from '@playwright/test';
import { APP, freshShop, newPage as frozenPage, signInAs } from './setup';
import { addStaff } from './staff-reset.data';

/** Attendance and visits are kept on the server's own day, so the page runs on today's date, not the frozen one. */
async function newPage(browser: Browser, width: number) {
  const page = await frozenPage(browser, width);
  await page.clock.setFixedTime(new Date());
  return page;
}

test('beat, salesman’s day, overview and payroll', async ({ browser, request }) => {
  test.setTimeout(120_000);
  const owner = await freshShop(request, 'bank-shop', { includeSample: true });
  const sunil = await addStaff(owner, 'Sunil Yadav', { role: 'field_salesman' });
  const o = await newPage(browser, 1366);
  await signInAs(o, owner);

  // the menu: Team in place of Apps
  const side = o.locator('aside');
  for (const gone of ['Apps', 'Payment links', 'WhatsApp reminders', 'My beat']) await expect(side.getByText(gone, { exact: true })).toHaveCount(0);
  await expect(side.locator('.nl', { hasText: /^Team$/ })).toBeVisible();
  for (const row of ['Team overview', 'Payroll', 'Beat setup']) await expect(side.getByText(row, { exact: true })).toBeVisible();
  await side.locator('.ni', { hasText: /^Team$/ }).click();
  await expect(o.locator('#vTeam #tmList')).toContainText('Sunil Yadav');
  // three lists; the row's ⋮ has the role, the password and Remove
  const man = o.locator('#tmList tr', { hasText: 'Sunil Yadav' });
  await expect(man).toContainText('Field Salesman');
  await man.locator('[data-slm]').click();
  await o.click('#tmMenu [data-sla="edit"]');
  await o.selectOption('#tmRl', 'billing_staff');
  await o.click('#slmOk');
  await expect(o.locator('#slmT')).toHaveText('Make Sunil Yadav Billing Staff?');
  await o.click('#slmCancel');
  await o.fill('#tmName', 'Neha Gupta');
  await o.fill('#tmEmail', 'neha.new@team.example.com');
  await o.selectOption('#tmRole', 'billing_staff');
  await o.click('#tmInvite');
  await o.click('#tmTabs [data-k="invited"]');
  await o.locator('#tmList tr', { hasText: 'Neha Gupta' }).locator('[data-slm]').click();
  await o.click('#tmMenu [data-sla="cancel"]');
  await o.click('#slmOk');
  await o.click('#tmTabs [data-k="past"]');
  await expect(o.locator('#tmList tr', { hasText: 'Neha Gupta' })).toContainText('Invite cancelled');
  await o.reload();
  await expect(o.locator('#nav .ni.on')).toBeInViewport({ ratio: 1 });

  // a beat for every day, so today is on it
  await side.getByText('Beat setup', { exact: true }).click();
  await o.click('#btNew');
  await o.click('#slmOk');
  await expect(o.locator('#btErr')).toHaveText('Enter the beat’s name.');
  await o.fill('#btN', 'Station Road');
  await o.selectOption('#btS', { label: 'Sunil Yadav (Field Salesman)' });
  for (const b of await o.locator('#btD button').all()) await b.click();
  await o.fill('#btF', 'mehta');
  await o.locator('#btC input').first().check();
  await o.fill('#btF', 'raju');
  await o.locator('#btC input').first().check();
  await o.click('#slmOk');
  await expect(o.locator('#btWeek .tmslot')).toHaveCount(7);
  // a customer on no beat is put on one
  await o.click('#btAdd');
  await o.locator('#btToC input').first().check();
  await o.click('#slmOk');
  await expect(o.locator('#btRows')).toContainText('3 customers');

  // the salesman starts his day, notes one visit and takes one order
  const s = await newPage(browser, 1366);
  await signInAs(s, sunil);
  await expect(s.locator('aside').getByText('Team', { exact: true })).toHaveCount(0);
  await s.locator('aside').getByText('My beat', { exact: true }).click();
  await s.click('#mbStart');
  await expect(s.locator('#mbEnd')).toBeVisible();
  await s.locator('[data-mbn^="Raju"]').click();
  await s.click('#slmOk');
  await expect(s.locator('#mbErr')).toHaveText('Choose why there was no order.');
  await s.selectOption('#mbR', 'Has enough stock');
  await s.click('#slmOk');
  await expect(s.locator('#mbDone')).toContainText('Has enough stock');
  await s.click('[data-mbo="Mehta Electricals"]');
  await expect(s.locator('#soParty option:checked')).toHaveText(/Mehta Electricals/);
  await s.fill('#soAddI', 'LED bulb 9W');
  await s.fill('[data-soq]', '12');
  await s.click('#soSave');
  await expect(s.locator('#soRows tr').first()).toContainText('SO-0001');
  await s.locator('aside').getByText('My beat', { exact: true }).click();
  await expect(s.locator('#mbSum')).toContainText('2 of 3 customers done');
  await expect(s.locator('#mbSum')).toContainText('1,044');
  for (const no of ['/payroll', '/team-overview', '/beat-setup', '/team']) { await s.goto(APP + no); await expect(s).toHaveURL(APP + '/'); }

  // the overview counted it
  await side.getByText('Team overview', { exact: true }).click();
  const row = o.locator('#tvStaffRows .tmman', { hasText: 'Sunil Yadav' });
  await expect(row).toContainText('Present');
  await expect(row).toContainText('2 of 3');
  await expect(row).toContainText('1 of 2');
  await expect(row).toContainText('1,044');
  await expect(o.locator('#tvWhy')).toContainText('Has enough stock');
  await o.locator('#tvBeatRows tr').click();
  await expect(o.locator('#btCust')).toContainText('Raju Electrician');
  await o.click('#slmCancel');

  // payroll: a helper without a login, an absence, an advance, and the salary as an expense
  await side.getByText('Payroll', { exact: true }).click();
  await o.click('#pyNew');
  await o.fill('#pyN', 'Raju Helper');
  await o.fill('#pyS', '9000');
  await o.fill('#pyD', '2026-01-01');
  await o.click('#slmOk');
  await expect(o.locator('#pyRows')).toContainText('9,000');
  await o.click('#pyTab [data-k="attendance"]');
  await o.locator('#pyAtt .tmday', { hasText: 'Raju Helper' }).locator('[data-mk="absent"]').click();
  await expect(o.locator('#pyAtt .tmday', { hasText: 'Raju Helper' }).locator('.on')).toHaveText('Absent');
  await o.locator('#pyAtt .tmday', { hasText: 'Raju Helper' }).locator('[data-mk="absent"]').click();
  await expect(o.locator('#pyAtt .tmday', { hasText: 'Raju Helper' }).locator('.on')).toHaveCount(0);
  await o.click('#pyTab [data-k="salary"]');
  await o.click('[data-pyadv="Raju Helper"]');
  await o.fill('#pyA', '1500');
  await o.click('#slmOk');
  await expect(o.locator('#pyRows tr', { hasText: 'Raju Helper' })).toContainText('1,500');
  await o.click('[data-pypay="Raju Helper"]');
  await expect(o.locator('#pyNet')).toContainText('7,500.00');
  await o.fill('#pyB', '500');
  await expect(o.locator('#pyNet')).toContainText('8,000.00');
  await o.click('#slmOk');
  await expect(o.locator('#pyRows tr', { hasText: 'Raju Helper' })).toContainText('Paid');
  await o.goto(APP + '/expenses');
  await expect(o.locator('#exRows')).toContainText('8,000.00');
  await o.goto(APP + '/payroll');
  await o.locator('#pyRows tr', { hasText: 'Raju Helper' }).click();
  await o.click('#pyCx');
  await o.click('#slmOk');
  await expect(o.locator('#pyRows tr', { hasText: 'Raju Helper' }).locator('[data-pypay]')).toBeVisible();
});
