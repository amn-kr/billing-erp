/** Fill a purchase bill from a photo or PDF: the reading, the counts, the limits and what happens when it fails. Uses a pretend Claude. */
import type { INestApplication } from '@nestjs/common';
import { PrismaClient } from '@prisma/client';
import request from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { todayIst } from '@billing/shared';
import { TEST_DB } from './env';
import { ANSWER, startFakeClaude, type FakeClaude } from './fake-claude';
import { auth, member, owner, startApp, uniqueEmail } from './helpers';

const KEY = 'pretend-key-for-tests';
const PHOTO = { files: [{ type: 'image/jpeg', data: Buffer.from('a photo').toString('base64') }] };
const PDF = { files: [{ type: 'application/pdf', data: Buffer.from('%PDF-1.4').toString('base64') }] };
const month = todayIst().slice(0, 7);
let app: INestApplication;
let db: PrismaClient;
let claude: FakeClaude;
const http = () => request(app.getHttpServer());
const setEnv = async (v: Record<string, string>) => { Object.assign(process.env, v); (await import('../src/config')).resetConfig(); };
const scan = (s: { token: string }, body: object = PHOTO) => http().post('/api/bill-scans').set(auth(s)).send(body);
const status = async (s: { token: string }) => (await http().get('/api/bill-scans').set(auth(s)).expect(200)).body;
const spent = async () => Number((await db.billScanSpend.findUnique({ where: { month } }))?.microUsd ?? 0);

beforeAll(async () => {
  claude = await startFakeClaude();
  app = await startApp();
  db = new PrismaClient({ datasourceUrl: TEST_DB });
});
beforeEach(async () => {
  claude.calls.length = 0; claude.next = {}; claude.pdfTokens = 5000;
  await setEnv({ BILL_SCAN_API_KEY: KEY, BILL_SCAN_API_URL: claude.base, BILL_SCAN_MONTHLY_USD: '1000', BILL_SCAN_TRIAL_LIMIT: '10' });
});
afterAll(async () => {
  await setEnv({ BILL_SCAN_API_KEY: '' });
  await db.$disconnect(); await app.close(); await claude.close();
});

describe('reading a bill', () => {
  it('reads with Haiku, finds the shop’s own supplier and item, saves nothing', async () => {
    const o = await owner(app);
    const bulb = (await http().post('/api/items').set(auth(o)).send({ name: 'LED Bulb 9W', gstRate: 18, salePrice: '120', purchasePrice: '75' }).expect(201)).body;
    const verma = (await http().post('/api/parties').set(auth(o)).send({ name: 'Verma Traders', kind: 'supplier', gstin: '09AAACV1234F1Z5', state: '09' }).expect(201)).body;
    const before = await spent();
    const r = await scan(o).expect(200);
    expect(r.body).toMatchObject({ better: false, used: 1, limit: 10 });
    expect(r.body.bill).toMatchObject({
      supplier: { name: 'Verma Traders', partyId: verma.id }, billNo: 'VT/2026/118', billDate: '2026-09-28', total: '4142', transport: '100', check: [],
      lines: [{ itemId: bulb.id, qty: '10', rate: '80', gstRate: '18', check: [] }, { itemId: null, name: 'Copper Wire 1.5 sq mm', rate: '1450', discPct: '10', check: ['name', 'rate'] }],
    });
    expect(claude.calls).toHaveLength(1);
    expect(claude.calls[0]).toMatchObject({ path: '/v1/messages', key: KEY, body: { model: 'claude-haiku-5-5', output_config: { effort: 'medium', format: { type: 'json_schema' } } } });
    // nothing about the shop goes along with the photo
    expect(JSON.stringify(claude.calls[0]!.body)).not.toMatch(/Gupta|Ravi|LED Bulb|09ABCPS4821K1Z6/);
    // 7,000 in and 2,500 out on Haiku = 1,950 millionths of a dollar
    expect(await spent() - before).toBe(1950);
    expect((await http().get('/api/purchases?kind=bill').set(auth(o)).expect(200)).body).toEqual([]);
  });

  it('“Read again” uses Sonnet and counts as one more bill', async () => {
    const o = await owner(app);
    await scan(o).expect(200);
    const before = await spent();
    expect((await scan(o, { ...PHOTO, better: true }).expect(200)).body).toMatchObject({ better: true, used: 2 });
    expect(claude.calls[1]!.body.model).toBe('claude-sonnet-5-6');
    expect(await spent() - before).toBe(39_000);
  });

  it('a PDF is measured first; one with too many pages is refused without a charge', async () => {
    const o = await owner(app);
    await scan(o, PDF).expect(200);
    expect(claude.calls.map((c) => c.path)).toEqual(['/v1/messages/count_tokens', '/v1/messages']);
    claude.pdfTokens = 200_000;
    const before = await spent();
    expect((await scan(o, PDF).expect(400)).body.code).toBe('scan_too_long');
    expect(await spent()).toBe(before);
    expect(await status(o)).toEqual({ available: true, used: 1, limit: 10 });
  });

  it('refuses other files, no files, and too many pages', async () => {
    const o = await owner(app);
    await scan(o, { files: [{ type: 'text/html', data: 'YQ==' }] }).expect(400);
    await scan(o, { files: [{ type: 'image/png', data: 'not base64!' }] }).expect(400);
    await scan(o, { files: [] }).expect(400);
    await scan(o, { files: Array(6).fill(PHOTO.files[0]) }).expect(400);
    expect(claude.calls).toEqual([]);
  });
});

describe('when it fails', () => {
  it('a failed reading does not use up the shop’s count; its real cost is kept', async () => {
    const o = await owner(app);
    const before = await spent();
    claude.next = { stop: 'max_tokens' };
    expect((await scan(o).expect(400)).body.code).toBe('scan_unreadable');
    expect(await spent() - before).toBe(1950);
    claude.next = { answer: { hello: 'there' } };
    expect((await scan(o).expect(400)).body.code).toBe('scan_unreadable');
    claude.next = { status: 401 };
    const down = await scan(o).expect(503);
    expect(down.body.code).toBe('scan_down');
    expect(JSON.stringify(down.body)).not.toContain('pretend failure');
    expect(await spent() - before).toBe(3900);
    expect(await status(o)).toMatchObject({ used: 0 });
  });
  it('a broken connection keeps the highest cost counted, as it may have been charged', async () => {
    const o = await owner(app);
    const before = await spent();
    claude.next = { drop: true };
    await scan(o).expect(503);
    expect(await spent() - before).toBe(14_000);
    expect(await status(o)).toMatchObject({ used: 0 });
  });
  it('a picture that is not a bill is said so', async () => {
    const o = await owner(app);
    claude.next = { answer: { ...ANSWER, isBill: false, lines: [] } };
    expect((await scan(o).expect(400)).body.code).toBe('scan_not_bill');
  });
});

describe('limits', () => {
  it('stops at the shop’s monthly limit, also when many arrive together', async () => {
    await setEnv({ BILL_SCAN_TRIAL_LIMIT: '3' });
    const o = await owner(app);
    claude.next = { wait: 100 };
    const codes = (await Promise.all(Array.from({ length: 6 }, () => scan(o)))).map((r) => r.status).sort();
    expect(codes).toEqual([200, 200, 200, 403, 403, 403]);
    expect(claude.calls).toHaveLength(3);
    expect(await status(o)).toEqual({ available: true, used: 3, limit: 3 });
    // another shop has its own count
    await scan(await owner(app)).expect(200);
  });
  it('stops everyone at the monthly spending limit, before Claude is asked', async () => {
    const o = await owner(app);
    await setEnv({ BILL_SCAN_MONTHLY_USD: String((await spent() + 20_000) / 1_000_000) });
    await scan(o).expect(200);
    await setEnv({ BILL_SCAN_MONTHLY_USD: String((await spent() + 10_000) / 1_000_000) });
    claude.calls.length = 0;
    expect((await scan(o).expect(503)).body.code).toBe('scan_cap');
    expect(claude.calls).toEqual([]);
    expect(await status(o)).toMatchObject({ used: 1 });
  });
  it('the owner panel sets one shop’s limit, sees the count, and it is written down', async () => {
    const { hashPassword } = await import('../src/modules/auth/password');
    const a = await db.superAdmin.create({ data: { email: uniqueEmail('owner'), name: 'Panel Owner', passwordHash: await hashPassword('owner password 123') } });
    const p = { token: (await http().post('/api/auth/login').send({ email: a.email, password: 'owner password 123' }).expect(200)).body.accessToken as string };
    const o = await owner(app);
    await scan(o).expect(200);
    const url = `/api/owner/customers/${o.businessId}`;
    expect((await http().get(url).set(auth(p)).expect(200)).body.scans).toEqual({ used: 1, limit: 10, own: null });
    expect((await http().post(`${url}/bill-scan-limit`).set(auth(p)).send({ limit: 1 }).expect(200)).body.scans).toEqual({ used: 1, limit: 1, own: 1 });
    expect((await scan(o).expect(403)).body.code).toBe('scan_limit');
    await http().post(`${url}/bill-scan-limit`).set(auth(p)).send({ limit: -1 }).expect(400);
    await http().post(`${url}/bill-scan-limit`).set(auth(o)).send({ limit: 500 }).expect(401);
    expect((await http().post(`${url}/bill-scan-limit`).set(auth(p)).send({ limit: null }).expect(200)).body.scans.limit).toBe(10);
    expect((await db.ownerAuditLog.findMany({ where: { adminId: a.id, action: { not: 'sign_in' } } })).map((x) => x.action)).toEqual(['bill_scan_limit', 'bill_scan_limit']);
  });
});

describe('who can use it', () => {
  it('only people who may enter purchases', async () => {
    const o = await owner(app);
    const m = await member(app, o, 'billing_staff');
    await scan(m).expect(403);
    await http().get('/api/bill-scans').set(auth(m)).expect(403);
    await http().post('/api/bill-scans').send(PHOTO).expect(401);
  });
  it('without a key it is off', async () => {
    const o = await owner(app);
    await setEnv({ BILL_SCAN_API_KEY: '' });
    expect(await status(o)).toEqual({ available: false, used: 0, limit: 0 });
    expect((await scan(o).expect(503)).body.code).toBe('scan_off');
  });
  it('the demo shop can’t spend the owner’s money', async () => {
    const o = await owner(app);
    await setEnv({ DEMO_EMAIL: o.email });
    expect(await status(o)).toMatchObject({ available: false });
    expect((await scan(o).expect(403)).body.code).toBe('scan_demo');
    expect(claude.calls).toEqual([]);
    delete process.env.DEMO_EMAIL;
  });
});
