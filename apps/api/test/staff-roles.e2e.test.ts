import type { INestApplication } from '@nestjs/common';
import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { auth, member, owner, startApp, uniqueEmail } from './helpers';

/** Billing Staff and Field Salesman (owner, 18 Dec 2026): what each sees and does, payment approval and sale orders. */
let app: INestApplication;
const http = () => request(app.getHttpServer());
const D = '2026-10-04';
beforeAll(async () => { app = await startApp(); });
afterAll(async () => { await app.close(); });

type S = { token: string };
async function shop() {
  const o = await owner(app);
  const post = async (path: string, body: object) => (await http().post(`/api${path}`).set(auth(o)).send(body).expect(201)).body;
  const fan = await post('/items', { name: 'Ceiling fan', sale: '1890', purchase: '1563.21', gstRate: 18, openingQty: '25', openingRate: '1541.37' });
  const supplier = await post('/parties', { name: 'Secret Supplier', kind: 'supplier' });
  const verma = await post('/parties', { name: 'Verma Traders', openingBalance: '1000', openingDate: D });
  await post('/purchases', { kind: 'bill', partyId: supplier.id, date: D, dueDate: D, lines: [{ itemId: fan.id, name: 'Ceiling fan', qty: '5', rate: '1577.77', gstRate: '18' }] });
  const inv = await post('/sales', { date: D, dueDate: D, partyId: verma.id, lines: [{ itemId: fan.id, name: 'Ceiling fan', qty: '1', price: '1890', gstRate: '18' }] });
  return { o, fan, supplier, verma, inv, billing: await member(app, o, 'billing_staff'), salesman: await member(app, o, 'field_salesman') };
}
const get = async (s: S, path: string, code = 200) => (await http().get(`/api${path}`).set(auth(s)).expect(code)).body;
const send = async (s: S, method: 'post' | 'put', path: string, body: object, code: number) => (await http()[method](`/api${path}`).set(auth(s)).send(body).expect(code)).body;
const balance = async (o: S, id: string) => (await get(o, `/parties/${id}`)).balance;
const saleBody = (x: Awaited<ReturnType<typeof shop>>, extra: object = {}) => ({ date: D, dueDate: D, partyId: x.verma.id, lines: [{ itemId: x.fan.id, name: 'Ceiling fan', qty: '2', price: '1890', gstRate: '18' }], ...extra });

describe('giving a role', () => {
  it('only Billing Staff and Field Salesman for now, and only by the owner', async () => {
    const o = await owner(app);
    for (const role of ['manager', 'accountant', 'stock_keeper']) await http().post('/api/members/invites').set(auth(o)).send({ email: uniqueEmail(), role }).expect(400);
    const mgr = await member(app, o, 'manager'), staff = await member(app, o, 'billing_staff');
    await http().patch(`/api/members/${staff.membershipId}/role`).set(auth(mgr)).send({ role: 'field_salesman' }).expect(403);
    await http().patch(`/api/members/${staff.membershipId}/role`).set(auth(o)).send({ role: 'manager' }).expect(400);
    await http().patch(`/api/members/${staff.membershipId}/role`).set(auth(o)).send({ role: 'field_salesman' }).expect(204);
  });
});

describe('what stays hidden', () => {
  it('neither role gets a purchase rate, a supplier or a profit from any screen it can open', async () => {
    const x = await shop();
    for (const s of [x.billing, x.salesman]) {
      const paths = ['/items', `/items/${x.fan.id}`, '/parties', '/prices', '/price-lists', '/brands', '/batches', `/items/${x.fan.id}/batches`, `/reports/party-tx/${x.verma.id}`, '/sale-orders', '/catalogue', '/settings', '/businesses/current'];
      const all = JSON.stringify(await Promise.all(paths.map((p) => get(s, p))));
      for (const secret of ['1563.21', '1541.37', '1577.77', 'Secret Supplier', x.supplier.id]) expect(all).not.toContain(secret);
      const item = await get(s, `/items/${x.fan.id}`);
      expect(item).toMatchObject({ sale: '1890.00', stock: '29.000', rateTable: null, movements: [], godowns: [] });
      for (const p of [`/parties/${x.supplier.id}`, `/reports/party-tx/${x.supplier.id}`]) await get(s, p, 404);
      for (const p of ['/purchases?kind=bill', `/parties/${x.supplier.id}/unpaid-bills`, '/banking/accounts', '/banking/cheques', '/expenses', '/reports/home', '/reports/all-parties', '/godowns', '/stock-transfers', '/stock-adjustments', '/prices/history', '/commission', '/gst/check', '/members', '/audit'])
        await get(s, p, 403);
      await send(s, 'post', '/sales/cost', { date: D, lines: [{ itemId: x.fan.id, qty: '1' }] }, 403);
    }
  });
});

describe('Billing Staff', () => {
  it('makes bills and takes payments straight into the books, adds customers only, and cannot cancel or touch payments', async () => {
    const x = await shop(), s = x.billing;
    const bill = await send(s, 'post', '/sales', saleBody(x), 201);
    await send(s, 'put', `/sales/${bill.id}`, saleBody(x, { notes: 'changed' }), 200);
    expect((await send(s, 'put', `/sales/${x.inv.id}`, saleBody(x), 403)).message).toContain('only what you made yourself');
    await send(s, 'post', `/sales/${bill.id}/cancel`, { reason: '' }, 403);
    await send(s, 'post', `/sales/${bill.id}/delete`, { reason: '' }, 403);
    await send(s, 'post', '/parties', { name: 'New customer' }, 201);
    await send(s, 'post', '/parties', { name: 'New supplier', kind: 'supplier' }, 403);
    const before = Number(await balance(x.o, x.verma.id));
    const pay = await send(s, 'post', '/receipts', { partyId: x.verma.id, date: D, amount: '500', mode: 'Cash' }, 201);
    expect(Number(await balance(x.o, x.verma.id))).toBe(before - 500);
    await send(s, 'put', `/receipts/${pay.id}`, { partyId: x.verma.id, date: D, amount: '5', mode: 'Cash' }, 403);
    await send(s, 'post', `/receipts/${pay.id}/delete`, { reason: '' }, 403);
    await get(s, `/reports/statement/${x.verma.id}`, 403);
  });
  it('cannot lower the payment already taken on its own bill', async () => {
    const x = await shop(), s = x.billing;
    const bill = await send(s, 'post', '/sales', saleBody(x, { payments: [{ mode: 'Cash', amount: '1000' }] }), 201);
    await send(s, 'put', `/sales/${bill.id}`, saleBody(x, { payments: [{ mode: 'Cash', amount: '10' }] }), 403);
    await send(s, 'put', `/sales/${bill.id}`, saleBody(x, { payments: [] }), 403);
    await send(s, 'put', `/sales/${bill.id}`, saleBody(x, { payments: [{ mode: 'Cash', amount: '1000' }] }), 200);
  });
});

describe('Field Salesman', () => {
  it('sees customers with their dues and statement, and cannot bill, add a party or put a payment in the books', async () => {
    const x = await shop(), s = x.salesman;
    const st = await get(s, `/reports/statement/${x.verma.id}?from=2026-04-01&to=2027-03-31`);
    expect(st.close).toBe(Number(await balance(x.o, x.verma.id)));
    expect((await get(s, `/parties/${x.verma.id}/dues`)).length).toBe(2);
    await get(s, `/reports/statement/${x.supplier.id}`, 404);
    await get(s, '/sales', 403);
    await get(s, '/receipts', 403);
    await get(s, '/sales/next-number?kind=invoice', 403);
    await send(s, 'post', '/sales', saleBody(x), 403);
    await send(s, 'post', '/parties', { name: 'X' }, 403);
    await send(s, 'post', '/receipts', { partyId: x.verma.id, date: D, amount: '5', mode: 'Cash' }, 403);
  });

  it('a payment counts only after approval, under the number it got at once', async () => {
    const x = await shop(), s = x.salesman;
    const before = Number(await balance(x.o, x.verma.id));
    const body = { partyId: x.verma.id, date: D, amount: '700', mode: 'Cash', allocations: [{ to: x.inv.id, amount: '700' }] };
    const r = await send(s, 'post', '/receipt-requests', body, 201);
    expect(r).toMatchObject({ number: 'PI-0001', pending: true });
    expect(Number(await balance(x.o, x.verma.id))).toBe(before);
    expect(await get(x.o, '/receipts')).toEqual([]);
    // the next receipt anyone makes does not reuse the number
    expect((await get(x.o, '/sales/next-number?kind=receipt')).number).toBe('PI-0002');
    await send(s, 'post', `/receipt-requests/${r.id}/approve`, {}, 403);
    await send(x.billing, 'post', `/receipt-requests/${r.id}/approve`, {}, 403);
    await send(x.o, 'post', `/receipt-requests/${r.id}/approve`, {}, 200);
    expect(Number(await balance(x.o, x.verma.id))).toBe(before - 700);
    expect(await get(x.o, '/receipts')).toMatchObject([{ number: 'PI-0001', amount: '700.00', unused: '0.00' }]);
    await send(x.o, 'post', `/receipt-requests/${r.id}/approve`, {}, 400);
  });

  it('two approvals at the same moment write one payment', async () => {
    const x = await shop();
    const r = await send(x.salesman, 'post', '/receipt-requests', { partyId: x.verma.id, date: D, amount: '700', mode: 'Cash' }, 201);
    const codes = await Promise.all([1, 2].map(async () => (await http().post(`/api/receipt-requests/${r.id}/approve`).set(auth(x.o)).send({})).status));
    expect(codes.sort()).toEqual([200, 400]);
    expect(await get(x.o, '/receipts')).toHaveLength(1);
  });

  it('a rejected payment keeps its number and never counts', async () => {
    const x = await shop(), s = x.salesman;
    const before = await balance(x.o, x.verma.id);
    const r = await send(s, 'post', '/receipt-requests', { partyId: x.verma.id, date: D, amount: '700', mode: 'Cash' }, 201);
    await send(x.o, 'post', `/receipt-requests/${r.id}/reject`, { note: 'No cash handed over' }, 200);
    expect(await balance(x.o, x.verma.id)).toBe(before);
    expect(await get(s, '/receipt-requests')).toMatchObject([{ number: 'PI-0001', status: 'rejected', note: 'No cash handed over' }]);
    expect((await send(x.o, 'post', '/receipts', { partyId: x.verma.id, date: D, amount: '1', mode: 'Cash' }, 201)).number).toBe('PI-0002');
  });

  it('edits only after "Allow edit", once, and an approved payment leaves the books until it is approved again', async () => {
    const x = await shop(), s = x.salesman;
    const before = Number(await balance(x.o, x.verma.id));
    const body = { partyId: x.verma.id, date: D, amount: '700', mode: 'Cash', allocations: [{ to: x.inv.id, amount: '700' }] };
    const r = await send(s, 'post', '/receipt-requests', body, 201);
    await send(s, 'put', `/receipt-requests/${r.id}`, body, 400);
    await send(x.o, 'post', `/receipt-requests/${r.id}/approve`, {}, 200);
    await send(x.o, 'post', `/receipt-requests/${r.id}/allow-edit`, {}, 200);
    const low = { ...body, amount: '400', allocations: [{ to: x.inv.id, amount: '400' }] };
    await send(s, 'put', `/receipt-requests/${r.id}`, low, 200);
    expect(Number(await balance(x.o, x.verma.id))).toBe(before);
    expect(await get(x.o, '/receipts')).toEqual([]);
    await send(s, 'put', `/receipt-requests/${r.id}`, low, 400);
    await send(x.o, 'post', `/receipt-requests/${r.id}/approve`, {}, 200);
    expect(Number(await balance(x.o, x.verma.id))).toBe(before - 400);
    expect(await get(x.o, '/receipts')).toMatchObject([{ number: 'PI-0001', amount: '400.00', unused: '0.00' }]);
  });

  it('sees only the payments they took', async () => {
    const x = await shop();
    const other = await member(app, x.o as Awaited<ReturnType<typeof owner>>, 'field_salesman');
    await send(x.salesman, 'post', '/receipt-requests', { partyId: x.verma.id, date: D, amount: '700', mode: 'Cash' }, 201);
    expect(await get(other, '/receipt-requests')).toEqual([]);
    expect(await get(x.o, '/receipt-requests')).toHaveLength(1);
    await get(x.billing, '/receipt-requests', 403);
  });
});

describe('sale orders', () => {
  it('change neither stock nor dues, take the rate from the shop, and become a bill once', async () => {
    const x = await shop(), s = x.salesman;
    const dues = await balance(x.o, x.verma.id);
    const r = await send(s, 'post', '/sale-orders', { partyId: x.verma.id, date: D, lines: [{ itemId: x.fan.id, qty: '2', price: '1' }], note: 'Deliver Monday' }, 201);
    expect(r).toMatchObject({ number: 'SO-0001', total: '3780.00' });
    expect(await balance(x.o, x.verma.id)).toBe(dues);
    expect((await get(x.o, `/items/${x.fan.id}`)).stock).toBe('29.000');
    await send(s, 'put', `/sale-orders/${r.id}`, { partyId: x.verma.id, date: D, lines: [{ itemId: x.fan.id, qty: '3' }] }, 200);
    const bill = await send(x.billing, 'post', '/sales', saleBody(x, { fromOrderId: r.id }), 201);
    expect(await get(s, '/sale-orders')).toMatchObject([{ number: 'SO-0001', status: 'invoiced', invoiceNo: bill.number }]);
    await send(x.billing, 'post', '/sales', saleBody(x, { fromOrderId: r.id }), 400);
    await send(s, 'put', `/sale-orders/${r.id}`, { partyId: x.verma.id, date: D, lines: [{ itemId: x.fan.id, qty: '9' }] }, 400);
    // the bill is cancelled: the order can be billed again
    await send(x.o, 'post', `/sales/${bill.id}/cancel`, { reason: '' }, 200);
    expect((await get(s, '/sale-orders'))[0].status).toBe('open');
  });
  it('a salesman cannot order for a supplier, change another’s order, or cancel one', async () => {
    const x = await shop(), s = x.salesman;
    await send(s, 'post', '/sale-orders', { partyId: x.supplier.id, date: D, lines: [{ itemId: x.fan.id, qty: '1' }] }, 400);
    const r = await send(x.billing, 'post', '/sale-orders', { partyId: x.verma.id, date: D, lines: [{ itemId: x.fan.id, qty: '1' }] }, 201);
    expect(await get(s, '/sale-orders')).toEqual([]);
    await get(s, `/sale-orders/${r.id}`, 404);
    await send(s, 'put', `/sale-orders/${r.id}`, { partyId: x.verma.id, date: D, lines: [{ itemId: x.fan.id, qty: '9' }] }, 403);
    await send(s, 'post', `/sales/${r.id}/cancel`, { reason: '' }, 403);
  });
});
