/** Beat setup › Beat change requests (owner, 22 Dec 2026): a salesman asks on the phone, the owner approves or rejects on the web. */
import { expect, request as playwrightRequest, test } from '@playwright/test';
import { APP, freshShop, newPage, signInAs } from './setup';
import { addStaff } from './staff-reset.data';

test('the owner approves and rejects a salesman’s beat change requests', async ({ browser, request }) => {
  test.setTimeout(90_000);
  const owner = await freshShop(request, 'bank-shop', { includeSample: true });
  const sunil = await addStaff(owner, 'Sunil Yadav', { role: 'field_salesman' });
  const api = await playwrightRequest.newContext();
  const as = async (who: { email: string; password: string }) => {
    const token = (await (await api.post(APP + '/api/auth/login', { data: who })).json()).accessToken as string, headers = { Authorization: `Bearer ${token}` };
    const ok = async (r: Awaited<ReturnType<typeof api.get>>) => { if (!r.ok()) throw new Error(`${r.url()}: ${r.status()} ${await r.text()}`); return r.json(); };
    return { get: async (p: string) => ok(await api.get(APP + '/api' + p, { headers })), post: async (p: string, data: object) => ok(await api.post(APP + '/api' + p, { headers, data })) };
  };
  const boss = await as(owner), man = await as(sunil);
  const day = new Date().toISOString().slice(0, 10);
  const staff = (await boss.get(`/team/overview?from=${day}&to=${day}`)).staff.find((x: { name: string }) => x.name === 'Sunil Yadav').id;
  const P: string[] = [];
  for (const name of ['Asha Stores', 'Balaji Traders', 'Chawla Hardware', 'Deep Lights']) P.push((await boss.post('/parties', { name, kind: 'customer', openingBalance: '0' })).id);
  const a = (await boss.post('/team/beats', { name: 'Station Road', staffId: staff, days: [2], partyIds: P.slice(0, 3) })).id;
  const b = (await boss.post('/team/beats', { name: 'Civil Lines', staffId: staff, days: [4, 5], partyIds: P.slice(3) })).id;

  const o = await newPage(browser, 1366);
  await signInAs(o, owner);
  const setup = o.locator('aside').getByText('Beat setup', { exact: true });
  await o.locator('aside').getByText('Team', { exact: true }).click().catch(() => undefined);
  await o.goto(APP + '/beat-setup');
  await expect(setup).toBeVisible();
  await expect(o.locator('#btRows')).toContainText('Station Road');
  await expect(o.locator('#shCard')).toHaveCount(0); // nothing asked: no empty card

  await man.post('/my-beat/shifts', { partyIds: [P[0]], fromBeatId: a, toBeatId: b, reason: 'Shop is nearer to that beat' });
  await man.post('/my-beat/shifts', { partyIds: [P[1]], fromBeatId: a, toBeatId: b, reason: 'Other reason', note: 'Owner sits there only on Thursday' });
  await o.reload();
  await expect(o.locator('#shRows tr')).toHaveCount(2);
  await expect(o.locator('#shRows')).toContainText('will have 2 customers');
  if (process.env.SHOT) await o.screenshot({ path: `${process.env.SHOT}/web-shift-1.png` });
  // the bell leads here
  await o.locator('#bellBtn, [aria-label*="otification"]').first().click();
  await expect(o.locator('.bni', { hasText: '2 beat changes waiting for approval' })).toBeVisible();
  if (process.env.SHOT) await o.screenshot({ path: `${process.env.SHOT}/web-shift-2.png` });
  await o.locator('.bni', { hasText: 'beat changes waiting' }).click();

  await o.locator('[data-shno="Balaji Traders"]').click();
  await o.fill('#shWhy', 'Keep it for now');
  await o.click('#slmOk');
  await expect(o.locator('#shRows tr')).toHaveCount(1);
  await o.locator('[data-shok="Asha Stores"]').click();
  await expect(o.locator('#shRows')).toContainText('No requests are waiting.');
  await o.click('#shView [data-k="done"]');
  await expect(o.locator('#shRows tr', { hasText: 'Balaji Traders' })).toContainText('Keep it for now');
  await expect(o.locator('#shRows tr', { hasText: 'Asha Stores' })).toContainText('Approved');
  if (process.env.SHOT) await o.screenshot({ path: `${process.env.SHOT}/web-shift-3.png` });
  await expect(o.locator('#btRows .tmbeat', { hasText: 'Civil Lines' })).toContainText('Asha Stores');

  // several at once
  for (const p of [P[1], P[2]]) await man.post('/my-beat/shifts', { partyIds: [p], fromBeatId: a, toBeatId: b, reason: 'This beat has too many shops' });
  await o.reload();
  await o.click('#shAll');
  await o.click('#slmOk');
  await expect(o.locator('#shRows')).toContainText('No requests are waiting.');
  await expect(o.locator('#btRows .tmbeat', { hasText: 'Civil Lines' })).toContainText('4 customers');
  await api.dispose();
});
