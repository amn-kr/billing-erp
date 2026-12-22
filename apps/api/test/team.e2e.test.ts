import type { INestApplication } from '@nestjs/common';
import { addDays, todayIst, weekdayOf } from '@billing/shared';
import { PrismaClient } from '@prisma/client';
import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { TEST_MIGRATE_DB } from './env';
import { auth, member, owner, startApp, type Session } from './helpers';

let app: INestApplication, o: Session, s: Session & { membershipId: string }, b: Session;
const T = todayIst(), M = T.slice(0, 7);
const http = () => request(app.getHttpServer());
const get = async (who: { token: string }, path: string, status = 200) => (await http().get('/api' + path).set(auth(who)).expect(status)).body;
const send = async (who: { token: string }, method: 'post' | 'put', path: string, body: object, status = method === 'post' ? 201 : 200) => {
  const r = await http()[method]('/api' + path).set(auth(who)).send(body);
  if (r.status !== status) throw new Error(`${path}: ${r.status} ${JSON.stringify(r.body)}`);
  return r.body;
};
const person = async (name: string) => (await get(o, `/team/payroll?month=${M}`)).find((x: { name: string }) => x.name === name);
const overview = (from = T, to = T) => get(o, `/team/overview?from=${from}&to=${to}`);
let item: string, p1: string, p2: string;

beforeAll(async () => {
  app = await startApp();
  o = await owner(app);
  s = await member(app, o, 'field_salesman');
  b = await member(app, o, 'billing_staff');
  item = (await send(o, 'post', '/items', { name: 'Fan', sale: '100' })).id;
  p1 = (await send(o, 'post', '/parties', { name: 'Mehta', kind: 'customer' })).id;
  p2 = (await send(o, 'post', '/parties', { name: 'Anand', kind: 'customer' })).id;
});
afterAll(async () => { await app.close(); });

describe('who may use it', () => {
  it('payroll is for the owner only; staff see neither the overview nor salaries', async () => {
    const mgr = await member(app, o, 'manager');
    await get(mgr, `/team/payroll?month=${M}`, 403);
    await get(mgr, `/team/overview?from=${T}&to=${T}`);
    for (const who of [s, b]) { await get(who, `/team/payroll?month=${M}`, 403); await get(who, `/team/attendance/month?month=${M}`, 403); await get(who, `/team/overview?from=${T}&to=${T}`, 403); }
    await get(b, '/my-beat', 403);
    const other = await owner(app);
    expect(await get(other, `/team/payroll?month=${M}`)).toEqual([]);
    const mine = await person('Staff field_salesman');
    await send(other, 'put', '/team/attendance', { staffId: mine.id, date: T, mark: 'absent' }, 404);
  });
});

describe('payroll', () => {
  it('attendance cuts the salary, an advance is cut back, and what is paid is an expense', async () => {
    const start = `${M}-01`;
    const h = await send(o, 'post', '/team/staff', { name: 'Raju Helper', job: 'Helper', salary: '31000', joinedOn: '2026-01-01' });
    await send(o, 'put', '/team/attendance', { staffId: h.id, date: start, mark: 'absent' });
    expect((await get(o, `/team/attendance/month?month=${M}`)).find((a: { staffId: string }) => a.staffId === h.id)).toMatchObject({ joinedOn: '2026-01-01', leftOn: null, marks: [{ date: start, mark: 'absent' }] });
    const adv = await send(o, 'post', '/team/advances', { staffId: h.id, date: T, amount: '2000' });
    let r = await person('Raju Helper');
    const earned = Number(r.earned);
    expect(earned).toBe(Math.round((31000 * (r.days - 1)) / r.days));
    expect(r).toMatchObject({ absent: 1, advance: '2000.00', paid: null, login: false });

    const pay = { staffId: h.id, month: M, date: T, bonus: '500', advanceCut: '2000', net: String(earned - 1500) };
    await send(o, 'post', '/team/salaries', { ...pay, net: '1' }, 400); // not what the screen would show
    await send(o, 'post', '/team/salaries', { ...pay, advanceCut: '2001' }, 400);
    const paid = await send(o, 'post', '/team/salaries', pay);
    await send(o, 'post', '/team/salaries', pay, 400); // once a month
    const ex = await get(o, '/expenses');
    const row = ex.find((x: { number: string }) => x.number === paid.number);
    expect(row).toMatchObject({ category: 'Salary & wages', payee: 'Raju Helper', total: (earned - 1500).toFixed(2) });
    expect(row.locked).toContain('Payroll');
    r = await person('Raju Helper');
    expect(r).toMatchObject({ advance: '0.00', paid: { amount: (earned - 1500).toFixed(2), bonus: '500.00' } });

    // a paid month is closed, and the advance in it can't be taken back first
    await send(o, 'put', '/team/attendance', { staffId: h.id, date: start, mark: 'present' }, 400);
    await send(o, 'post', `/team/payments/${adv.id}/cancel`, {}, 400);
    await send(o, 'post', `/team/payments/${paid.id}/cancel`, {}, 200);
    expect((await get(o, '/expenses')).some((x: { number: string }) => x.number === paid.number)).toBe(false);
    expect(await person('Raju Helper')).toMatchObject({ advance: '2000.00', paid: null });
    await send(o, 'put', '/team/attendance', { staffId: h.id, date: start, mark: 'present' });
    expect((await person('Raju Helper')).earned).toBe('31000.00');
  });

  it('a salary cancelled on the Expenses page is unpaid again; two people paying at once pay once', async () => {
    const h = await send(o, 'post', '/team/staff', { name: 'Mohan Driver', salary: '9000', joinedOn: '2026-01-01' });
    const pay = { staffId: h.id, month: M, date: T, net: '9000' };
    const both = await Promise.all([1, 2].map(() => http().post('/api/team/salaries').set(auth(o)).send(pay)));
    expect(both.map((r) => r.status).sort()).toEqual([201, 400]);
    const no = both.find((r) => r.status === 201)!.body.number;
    const ex = (await get(o, '/expenses')).find((x: { number: string }) => x.number === no);
    await send(o, 'post', `/expenses/${ex.id}/cancel`, {}, 201);
    expect((await person('Mohan Driver')).paid).toBeNull();
  });

  it('someone removed from the team stops being paid from the next day', async () => {
    const x = await member(app, o, 'billing_staff');
    const id = (await get(o, `/team/attendance?from=${T}&to=${T}`)).map((a: { staffId: string }) => a.staffId);
    await send(o, 'post', `/members/${x.membershipId}/remove`, {}, 204);
    const gone = (await get(o, `/team/payroll?month=${M}`)).filter((r: { leftOn: string | null }) => r.leftOn === T);
    expect(gone).toHaveLength(1);
    expect(id).toContain(gone[0].id);
  });
});

describe('beats', () => {
  it('counts orders, payments and noted visits once each, against the plan', async () => {
    const me = await person('Staff field_salesman');
    await send(o, 'put', `/team/staff/${me.id}`, { name: me.name, salary: '12000', target: '1000', joinedOn: me.joinedOn });
    const body = { name: 'Station Road', staffId: me.id, days: [weekdayOf(T)], partyIds: [p1, p2] };
    const beat = await send(o, 'post', '/team/beats', body);
    await send(o, 'post', '/team/beats', { ...body, name: 'station road' }, 400);
    expect(await get(s, '/my-beat')).toMatchObject({ startedAt: null, beats: [{ name: 'Station Road', customers: [{ id: p1, done: null }, { id: p2, done: null }] }] });

    await send(s, 'post', '/my-beat/end', {}, 400);
    await send(s, 'post', '/my-beat/start', {}, 200);
    expect((await get(o, `/team/attendance?from=${T}&to=${T}`)).find((a: { staffId: string }) => a.staffId === me.id)).toMatchObject({ mark: 'present' });

    await send(s, 'post', '/my-beat/visits', { partyId: p1, reason: 'Because' }, 400);
    await send(s, 'post', '/my-beat/visits', { partyId: p1, reason: 'Shop closed' });
    await send(s, 'post', '/my-beat/visits', { partyId: p2, reason: 'Has enough stock' });
    // later the same day the first one ordered: one visit, with an order
    await send(s, 'post', '/sale-orders', { date: T, partyId: p1, lines: [{ itemId: item, qty: '4' }] });
    await send(s, 'post', '/receipt-requests', { date: T, partyId: p1, amount: '150', mode: 'Cash' });

    const v = await overview(), row = v.staff.find((x: { id: string }) => x.id === me.id);
    expect(row).toMatchObject({ planned: 2, plannedDone: 2, coverage: 100, visits: 2, productive: 1, strike: 50, orders: 1, ordersValue: '400.00', collected: '150.00', achieved: '400.00', achievedPct: 40, beatsToday: ['Station Road'] });
    expect(v.beats).toMatchObject([{ name: 'Station Road', planned: 2, done: 2, visits: 2, ordersValue: '400.00', customers: [{ name: 'Mehta', orders: 1, lastVisit: T }, { name: 'Anand', reason: 'Has enough stock' }] }]);
    expect(v.reasons).toEqual([{ reason: 'Has enough stock', count: 1 }]);
    expect((await get(s, '/my-beat')).beats[0].customers.map((c: { done: string }) => c.done)).toEqual(['order', 'no_order']);
    expect(await get(s, '/my-beat')).toMatchObject({ staff: { ordersToday: '400.00', collectedToday: '150.00' }, beats: [{ customers: [{ amount: '400.00' }, { amount: '0.00' }] }] });

    // the phone's visit and beat cards: the day, both shops, and why there was no order
    const h = await get(s, '/my-beat/history');
    expect(h.days).toEqual([{ date: T, beats: ['Station Road'], partyIds: [p1, p2] }]);
    expect(h.visits).toHaveLength(2);
    expect(h.visits.find((x: { partyId: string }) => x.partyId === p2)).toMatchObject({ date: T, reason: 'Has enough stock' });
    // only the person's own; not for a role without a beat, and nothing for someone else on the team
    await get(b, '/my-beat/history', 403);
    expect(await get(o, '/my-beat/history')).toMatchObject({ days: [], visits: [] });
    expect((await get(s, '/sale-orders'))[0].at).toMatch(/^\d{4}-\d\d-\d\dT/);

    // approved, the payment still counts once
    const asked = await get(o, '/receipt-requests');
    await send(o, 'post', `/receipt-requests/${asked[0].id}/approve`, {}, 200);
    expect((await overview()).staff.find((x: { id: string }) => x.id === me.id).collected).toBe('150.00');

    // a beat started today plans nothing for the days before; removed, it is off the list
    expect((await overview(addDays(T, -14), addDays(T, -1))).beats[0].planned).toBe(0);
    await send(o, 'post', `/team/beats/${beat.id}/remove`, {}, 200);
    expect((await overview()).beats).toEqual([]);
    expect((await get(s, '/my-beat')).beats).toEqual([]);
  });

  it('keeps the days of a beat that was changed or removed in the history', async () => {
    const me = await person('Staff field_salesman');
    const beat = await send(o, 'post', '/team/beats', { name: 'Old Road', staffId: me.id, days: [weekdayOf(T)], partyIds: [p2] });
    // as if it had started two weeks ago
    const db = new PrismaClient({ datasourceUrl: TEST_MIGRATE_DB });
    await db.$transaction([
      db.$executeRawUnsafe('ALTER TABLE beat_plans NO FORCE ROW LEVEL SECURITY'), db.$executeRawUnsafe('ALTER TABLE change_log NO FORCE ROW LEVEL SECURITY'),
      db.$executeRaw`UPDATE beat_plans SET from_date = from_date - 14 WHERE beat_id = ${beat.id}::uuid`,
      db.$executeRawUnsafe('ALTER TABLE beat_plans FORCE ROW LEVEL SECURITY'), db.$executeRawUnsafe('ALTER TABLE change_log FORCE ROW LEVEL SECURITY'),
    ]);
    await db.$disconnect();
    await send(o, 'post', `/team/beats/${beat.id}/remove`, {}, 200);
    const h = await get(s, '/my-beat/history');
    expect(h.days.filter((d: { beats: string[] }) => d.beats.includes('Old Road'))).toEqual([-7, -14].map((n) => ({ date: addDays(T, n), beats: ['Old Road'], partyIds: [p2] })));
  });

  it('a customer moves to another beat only after the owner approves, from tomorrow', async () => {
    const me = await person('Staff field_salesman'), wd = weekdayOf(T);
    const mk = async (name: string, kind = 'customer') => (await send(o, 'post', '/parties', { name, kind })).id as string;
    const a1 = await mk('Shift One'), a2 = await mk('Shift Two'), b1 = await mk('Shift Three');
    const A = await send(o, 'post', '/team/beats', { name: 'Lal Road', staffId: me.id, days: [wd], partyIds: [a1, a2] });
    const B2 = await send(o, 'post', '/team/beats', { name: 'Civil Lines', staffId: me.id, days: [(wd + 1) % 7], partyIds: [b1] });
    const alien = await send(o, 'post', '/team/beats', { name: 'Not Mine', staffId: null, days: [1], partyIds: [p1] });
    const row = async (name: string) => (await get(s, '/my-beat/all')).beats.find((x: { name: string }) => x.name === name);
    expect(await row('Lal Road')).toMatchObject({ days: [wd], partyIds: [a1, a2], month: { planned: 2, done: 0, orders: 0, ordersValue: '0.00', before: '0.00' } });
    expect(await row('Not Mine')).toBeUndefined();

    const ask = { partyIds: [a1, a2], fromBeatId: A.id, toBeatId: B2.id, reason: 'Shop is nearer to that beat' };
    await send(s, 'post', '/my-beat/shifts', { ...ask, toBeatId: A.id }, 400);
    await send(s, 'post', '/my-beat/shifts', { ...ask, toBeatId: alien.id }, 400);
    await send(s, 'post', '/my-beat/shifts', { ...ask, partyIds: [b1] }, 400); // not on that beat
    await send(s, 'post', '/my-beat/shifts', { ...ask, reason: 'Other reason' }, 400); // needs a note
    await send(b, 'post', '/my-beat/shifts', ask, 403);
    await send(s, 'post', '/my-beat/shifts', ask);
    await send(s, 'post', '/my-beat/shifts', { ...ask, partyIds: [a1] }, 400); // one at a time
    let mine = await get(s, '/my-beat/shifts');
    expect(mine).toHaveLength(2);
    const one = mine.find((x: { party: { id: string } }) => x.party.id === a1), two = mine.find((x: { party: { id: string } }) => x.party.id === a2);
    expect(one).toMatchObject({ date: T, status: 'pending', from: { name: 'Lal Road', days: [wd] }, to: { name: 'Civil Lines', customers: 1 }, balance: '0.00' });
    expect((await row('Lal Road')).partyIds).toEqual([a1, a2]); // asking changes nothing

    // only the owner or a manager of this shop decides
    await get(s, '/team/shifts', 403);
    await send(s, 'post', `/team/shifts/${one.id}/approve`, {}, 403);
    await send(await owner(app), 'post', `/team/shifts/${one.id}/approve`, {}, 404);
    expect(await get(o, '/team/shifts')).toHaveLength(2);
    // two clicks at once move the customer once
    const both = await Promise.all([1, 2].map(() => http().post(`/api/team/shifts/${one.id}/approve`).set(auth(o)).send({})));
    expect(both.map((r) => r.status).sort()).toEqual([200, 400]);
    await send(o, 'post', `/team/shifts/${two.id}/reject`, { note: 'Not now' }, 200);

    // both were on the beat this month, also the one that goes tomorrow; the new beat gets it tomorrow
    expect(await row('Lal Road')).toMatchObject({ partyIds: [a2], month: { shops: 2 } });
    expect(await row('Civil Lines')).toMatchObject({ partyIds: [b1, a1], month: { shops: 1 } });
    // today's route and what was planned until today stay as they were
    expect((await get(s, '/my-beat')).beats.find((x: { name: string }) => x.name === 'Lal Road').customers).toHaveLength(2);
    const v = await overview();
    expect(v.beats.find((x: { name: string }) => x.name === 'Lal Road')).toMatchObject({ planned: 2 });
    expect(v.staff.find((x: { id: string }) => x.id === me.id).beatsToday).toContain('Lal Road');
    mine = await get(s, '/my-beat/shifts');
    expect(mine.find((x: { id: string }) => x.id === one.id)).toMatchObject({ status: 'approved', startsOn: addDays(T, 1) });
    expect(mine.find((x: { id: string }) => x.id === two.id)).toMatchObject({ status: 'rejected', decideNote: 'Not now' });

    // asked again, and taken back
    await send(s, 'post', '/my-beat/shifts', { ...ask, partyIds: [a2] });
    const again = (await get(s, '/my-beat/shifts')).find((x: { status: string }) => x.status === 'pending');
    await send(s, 'post', `/my-beat/shifts/${again.id}/withdraw`, {}, 200);
    await send(o, 'post', `/team/shifts/${again.id}/approve`, {}, 400);
    expect((await get(s, '/my-beat/shifts')).some((x: { id: string }) => x.id === again.id)).toBe(false);

    // the owner changes the beat the same day: it counts from today, in one plan
    await send(o, 'put', `/team/beats/${B2.id}`, { name: 'Civil Lines', staffId: me.id, days: [wd], partyIds: [b1, a1] });
    expect((await get(s, '/my-beat')).beats.find((x: { name: string }) => x.name === 'Civil Lines').customers).toHaveLength(2);
    expect((await overview()).beats.find((x: { name: string }) => x.name === 'Civil Lines')).toMatchObject({ planned: 2 });
    await send(o, 'post', `/team/beats/${A.id}/remove`, {}, 200);
    expect((await get(s, '/my-beat')).beats.map((x: { name: string }) => x.name)).toEqual(['Civil Lines']);
  });

  it('why there was no payment is kept, but is not a visit; a split payment is saved whole or not at all', async () => {
    const id = (await send(o, 'post', '/parties', { name: 'Split Shop', kind: 'customer' })).id;
    const before = (await overview()).staff.find((x: { name: string }) => x.name === 'Staff field_salesman').visits;
    await send(s, 'post', '/my-beat/no-payments', { partyId: id, reason: 'Because' }, 400);
    await send(s, 'post', '/my-beat/no-payments', { partyId: id, reason: 'Money problem' });
    await send(s, 'post', '/my-beat/no-payments', { partyId: id, reason: 'Will pay online', note: 'By evening' });
    expect((await get(s, '/my-beat/history')).noPayments.filter((x: { partyId: string }) => x.partyId === id)).toMatchObject([{ date: T, reason: 'Will pay online', note: 'By evening' }]);
    expect((await overview()).staff.find((x: { name: string }) => x.name === 'Staff field_salesman').visits).toBe(before);

    const part = (mode: string, amount: string, ref = '') => ({ date: T, partyId: id, amount, mode, ref });
    const asked = async () => (await get(s, '/receipt-requests')).filter((x: { party: { id: string } }) => x.party.id === id);
    await send(s, 'post', '/receipt-requests/split', { payments: [part('Cash', '100')] }, 400);
    await send(s, 'post', '/receipt-requests/split', { payments: [part('Cash', '100'), part('Cheque', '50')] }, 400); // no cheque number
    expect(await asked()).toEqual([]);
    const r = await send(s, 'post', '/receipt-requests/split', { payments: [part('Cash', '100'), part('Cheque', '50', '123456')] });
    expect(new Set(r.payments.map((x: { number: string }) => x.number)).size).toBe(2);
    expect((await asked()).map((x: { amount: string }) => x.amount).sort()).toEqual(['100.00', '50.00']);
  });

  it('refuses a supplier or another shop’s customer on a beat', async () => {
    const sup = (await send(o, 'post', '/parties', { name: 'Maker', kind: 'supplier' })).id;
    const other = await owner(app), theirs = (await send(other, 'post', '/parties', { name: 'X', kind: 'customer' })).id;
    for (const id of [sup, theirs]) await send(o, 'post', '/team/beats', { name: 'Bad', days: [1], partyIds: [id] }, 400);
  });
});
