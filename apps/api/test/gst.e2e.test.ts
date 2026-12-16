import type { INestApplication } from '@nestjs/common';
import { gstinCheckChar, todayIst } from '@billing/shared';
import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { DbService, type Tx } from '../src/common/db.service';
import { auth, member, owner, SHOP, startApp } from './helpers';

/** What GST returns need from the documents: charges, SEZ, reverse charge, exempt goods, the filed lock and GST Check. */
let app: INestApplication;
const http = () => request(app.getHttpServer());
const gstin = (first14: string) => first14 + gstinCheckChar(first14);
const UP = gstin('09AAACK1234L1Z'), MH = gstin('27AAACK1234L1Z');

beforeAll(async () => { app = await startApp(); });
afterAll(async () => { await app.close(); });

type S = Awaited<ReturnType<typeof owner>>;
type B = Record<string, any>;
const post = async (o: { token: string }, url: string, body: object, want = 201) => (await http().post('/api' + url).set(auth(o)).send(body).expect(want)).body as B;
const put = async (o: S, url: string, body: object, want = 200) => (await http().put('/api' + url).set(auth(o)).send(body).expect(want)).body as B;
const get = async (o: { token: string }, url: string, want = 200) => (await http().get('/api' + url).set(auth(o)).expect(want)).body as B;
const set = (o: S, data: object) => http().patch('/api/settings').set(auth(o)).send({ data }).expect(200);

async function shop() {
  const o = await owner(app, { ...SHOP, gstin: gstin('09ABCPS4821K1Z') });
  const bulb = await post(o, '/items', { name: 'Steel bottle 1 L', hsn: '7323', sale: '100', purchase: '60', gstRate: 18, openingQty: '100' });
  const rice = await post(o, '/items', { name: 'Loose rice', hsn: '1006', unit: 'KG', sale: '50', purchase: '40', gstRate: 0, taxClass: 'exempt', openingQty: '100' });
  const cust = await post(o, '/parties', { name: 'Gupta Traders', gstin: UP, gstType: 'Registered business – regular' });
  const sup = await post(o, '/parties', { name: 'Kanpur Steel', kind: 'supplier', gstin: UP });
  return { o, bulb, rice, cust, sup };
}
const line = (it: B, qty: string, price: string, gstRate = '18') => ({ itemId: it.id, name: it.name, qty, price, discPct: '0', gstRate });
const buyLine = (it: B, qty: string, rate: string, gstRate = '18') => ({ itemId: it.id, name: it.name, qty, rate, discPct: '0', gstRate });
const D = '2026-11-10';
const sale = (o: S, body: object, want = 201) => post(o, '/sales', { date: D, pricesInclTax: false, roundOff: false, ...body }, want);
const bill = (o: S, body: object, want = 201) => post(o, '/purchases', { kind: 'bill', date: D, ...body }, want);
const inDb = async <T,>(o: S, f: (tx: Tx) => Promise<T>) => app.get(DbService).scoped({ businessId: o.businessId, userId: (await get(o, '/me')).user.id, email: o.email }, f);
/** the live entry of a document: account → debit minus credit */
async function books(o: S, id: string) {
  const L = await inDb(o, (tx) => tx.journalLine.findMany({ where: { entry: { sourceId: id, cancelledAt: null } }, include: { account: true } }));
  return Object.fromEntries(L.map((l) => [l.account.key.startsWith('cb:') ? 'cash' : l.account.key, Number(l.debit) - Number(l.credit)]));
}

describe('GST on transport and labour', () => {
  it('is off by default, follows the setting on new bills, and an edited bill keeps its own', async () => {
    const { o, bulb, cust } = await shop();
    const body = { partyId: cust.id, lines: [line(bulb, '10', '100')], transport: '100', labour: '50' };
    const a = await sale(o, body);
    expect(a.total).toBe('1330.00');
    await set(o, { chGst: true });
    const b = await sale(o, body);
    expect(b.total).toBe('1357.00');
    expect(await get(o, `/sales/${b.id}`)).toMatchObject({ taxable: '1000.00', tax: '207.00', cgst: '103.50', chargeGst: true });
    expect(await books(o, b.id)).toEqual({ receivable: 1357, sales: -1000, output_cgst: -103.5, output_sgst: -103.5, charges_income: -150 });
    expect((await put(o, `/sales/${a.id}`, { date: D, pricesInclTax: false, roundOff: false, ...body })).total).toBe('1330.00');
    await set(o, { chGst: false });
    expect((await put(o, `/sales/${b.id}`, { date: D, pricesInclTax: false, roundOff: false, ...body })).total).toBe('1357.00');
  });

  it('is chosen per purchase bill, and an edit that leaves it out keeps it', async () => {
    const { o, bulb, sup } = await shop();
    const body = { partyId: sup.id, supplierRef: 'K/1', supplierDate: '2026-11-08', lines: [buyLine(bulb, '10', '60')], transport: '100', roundOff: false };
    expect((await bill(o, body)).total).toBe('808.00');
    const b = await bill(o, { ...body, supplierRef: 'K/2', chargeGst: true });
    expect(b.total).toBe('826.00');
    const { supplierDate: _, ...old } = body;
    expect((await put(o, `/purchases/${b.id}`, { kind: 'bill', date: D, ...old })).total).toBe('826.00');
    expect(await get(o, `/purchases/${b.id}`)).toMatchObject({ chargeGst: true, supplierDate: '2026-11-08' });
  });
});

describe('IGST', () => {
  it('a SEZ party of the same state pays IGST, and the return reverses IGST', async () => {
    const { o, bulb } = await shop();
    const sez = await post(o, '/parties', { name: 'SEZ Unit', gstin: UP, gstType: 'SEZ' });
    const s = await sale(o, { partyId: sez.id, lines: [line(bulb, '1', '100')] });
    expect(await get(o, `/sales/${s.id}`)).toMatchObject({ igst: '18.00', cgst: '0.00' });
    const cn = await post(o, '/credit-notes', { partyId: sez.id, date: D, settle: 'adjust', reason: 'Damaged goods', lines: [{ itemId: bulb.id, qty: '1', price: '118', gstRate: '18', invoiceId: s.id }] });
    expect(await get(o, `/sales/${cn.id}`)).toMatchObject({ igst: '18.00', cgst: '0.00' });
  });

  it('keeps the party’s GSTIN as it was on the bill', async () => {
    const { o, bulb, cust } = await shop();
    const s = await sale(o, { partyId: cust.id, lines: [line(bulb, '1', '100')] });
    await http().patch(`/api/parties/${cust.id}`).set(auth(o)).send({ gstin: MH }).expect(200);
    expect(await inDb(o, (tx) => tx.salesDocument.findUnique({ where: { id: s.id } }))).toMatchObject({ partyGstin: UP, partyGstType: 'Registered business – regular' });
  });
});

describe('reverse charge', () => {
  it('a bill: the supplier is owed the value only; the GST is owed to the government and claimed', async () => {
    const { o, bulb, sup } = await shop();
    const b = await bill(o, { partyId: sup.id, lines: [buyLine(bulb, '10', '60', '5')], reverseCharge: true });
    expect(b.total).toBe('600.00');
    expect(await books(o, b.id)).toEqual({ payable: -600, purchases: 600, input_cgst: 15, input_sgst: 15, rcm_payable: -30 });
    const dn = await bill(o, { kind: 'debit_note', partyId: sup.id, againstId: b.id, lines: [buyLine(bulb, '5', '60', '5')] });
    expect(dn.total).toBe('300.00');
    expect(await books(o, dn.id)).toEqual({ payable: 300, purchase_returns: -300, input_cgst: -7.5, input_sgst: -7.5, rcm_payable: 15 });
  });

  it('an expense: GST on top of what was paid', async () => {
    const { o } = await shop();
    const cat = ((await get(o, '/expense-categories')) as unknown as B[]).find((c) => c.name === 'Transport & freight')!;
    const x = await post(o, '/expenses', { categoryId: cat.id, date: D, payee: 'Fast Transport', reverseCharge: true, lines: [{ name: 'Freight', qty: '1', rate: '1000', gst: '5', amt: '1000' }] });
    expect(x.total).toBe('1000.00');
    expect(await books(o, x.id)).toEqual({ expenses: 1000, input_cgst: 25, input_sgst: 25, rcm_payable: -50, cash: -1000 });
  });
});

describe('expense from a supplier of another state', () => {
  it('claims IGST, and an edit from an older app keeps the GSTIN', async () => {
    const { o } = await shop();
    const cat = ((await get(o, '/expense-categories')) as unknown as B[])[0]!;
    const body = { categoryId: cat.id, date: D, payee: 'Mumbai Software', reference: 'INV-9', lines: [{ name: 'Software', qty: '1', rate: '1180', gst: '18', amt: '1180' }] };
    const x = await post(o, '/expenses', { ...body, supplierGstin: MH });
    expect(await books(o, x.id)).toEqual({ expenses: 1000, input_igst: 180, cash: -1180 });
    await put(o, `/expenses/${x.id}`, body);
    expect(await books(o, x.id)).toEqual({ expenses: 1000, input_igst: 180, cash: -1180 });
    await post(o, '/expenses', { ...body, supplierGstin: 'WRONG' }, 400);
  });
});

describe('filed months', () => {
  it('locks every kind of entry dated in them, and only the owner files or reopens', async () => {
    const { o, bulb, cust, sup } = await shop();
    const acc = await member(app, o, 'manager');
    const L = [line(bulb, '1', '100')];
    const s = await sale(o, { partyId: cust.id, lines: L });
    const s2 = await sale(o, { partyId: cust.id, lines: L });
    const b = await bill(o, { partyId: sup.id, lines: [buyLine(bulb, '1', '60')] });
    const cat = ((await get(o, '/expense-categories')) as unknown as B[])[0]!;
    const xp = (gst: string) => ({ categoryId: cat.id, date: D, lines: [{ name: 'x', qty: '1', rate: '100', gst, amt: '100' }] });
    const x = await post(o, '/expenses', xp('18'));
    await post(acc, '/gst/filed', { month: '2026-11' }, 403);
    await post(o, '/gst/filed', { month: todayIst().slice(0, 7) }, 400);
    expect(await post(o, '/gst/filed', { month: '2026-11' }, 200)).toEqual({ filedTill: '2026-11-30' });

    const said = (r: B) => expect(r.message).toContain('GST return for Nov 2026 is filed');
    said(await sale(o, { partyId: cust.id, lines: L }, 400));
    said(await put(o, `/sales/${s.id}`, { date: '2026-12-02', partyId: cust.id, lines: L }, 400));
    said(await post(o, `/sales/${s.id}/cancel`, { reason: 'Wrong' }, 400));
    said(await post(o, `/sales/${s2.id}/delete`, { reason: 'Wrong' }, 400));
    const back = { partyId: cust.id, settle: 'adjust', reason: 'Damaged goods', lines: [{ itemId: bulb.id, qty: '1', price: '118', gstRate: '18', invoiceId: s.id }] };
    said(await post(o, '/credit-notes', { ...back, date: D }, 400));
    said(await bill(o, { partyId: sup.id, lines: [buyLine(bulb, '1', '60')] }, 400));
    said(await post(o, `/purchases/${b.id}/cancel`, { reason: 'Wrong' }, 400));
    said(await put(o, `/expenses/${x.id}`, xp('0'), 400));
    said(await post(o, `/expenses/${x.id}/cancel`, {}, 400));
    // not part of a return, and the month after: allowed
    await post(o, '/expenses', xp('0'));
    await post(o, '/credit-notes', { ...back, date: '2026-12-02' });
    await sale(o, { kind: 'quotation', partyId: cust.id, lines: L });

    await post(o, '/gst/filed', { month: null }, 200);
    await post(o, `/sales/${s2.id}/cancel`, { reason: 'Wrong' }, 200);
    await post(o, '/gst/filed', { month: '2026-11' }, 200);
    said(await post(o, `/sales/${s2.id}/delete`, { reason: 'Wrong' }, 400));
  });
});

describe('GST Check', () => {
  it('a clean month has no problems', async () => {
    const { o, bulb, rice, cust, sup } = await shop();
    await sale(o, { partyId: cust.id, lines: [line(bulb, '1', '100'), line(rice, '2', '50', '0')] });
    await bill(o, { partyId: sup.id, supplierRef: 'K/1', supplierDate: '2026-11-08', lines: [buyLine(bulb, '1', '60')] });
    const r = await get(o, '/gst/check?month=2026-11');
    expect(r.problems).toEqual([]);
    expect(r).toMatchObject({ name: 'Nov 2026', gst: true, filed: false, ended: true, counts: { sales: 1, creditNotes: 0, purchases: 1, debitNotes: 0, expenses: 0 } });
    const saved = await inDb(o, (tx) => tx.salesDocumentLine.findMany({ orderBy: { position: 'asc' } }));
    expect(saved.map((l) => l.taxClass)).toEqual(['taxable', 'exempt']);
  });

  it('lists what is missing, and fixing the item or unit clears it', async () => {
    const { o, bulb, cust } = await shop();
    const coil = await post(o, '/items', { name: 'Garden pipe', unit: 'COIL', sale: '500', gstRate: 18, openingQty: '5' });
    const kaccha = await post(o, '/parties', { name: 'Local Maker', kind: 'supplier' });
    await sale(o, { partyId: cust.id, lines: [line(coil, '1', '500')], transport: '40' });
    await bill(o, { partyId: kaccha.id, lines: [buyLine(bulb, '1', '60')] });
    const P = (await get(o, '/gst/check?month=2026-11')).problems as B[];
    expect(P.map((p) => [p.level, p.area, p.title])).toEqual([
      ['fix', 'Items', 'Garden pipe'], ['fix', 'Units', expect.stringContaining('COIL')],
      ['fix', 'Purchases', 'PB-0001 · Local Maker'], ['fix', 'Purchases', 'PB-0001 · Local Maker'], ['fix', 'Purchases', 'PB-0001 · Local Maker'],
      ['look', 'Sales', expect.stringContaining('Gupta Traders')],
    ]);
    await http().patch(`/api/items/${coil.id}`).set(auth(o)).send({ hsn: '3917' }).expect(200);
    await http().patch(`/api/gst/units/${P[1]!.ref.id}`).set(auth(o)).send({ uqc: 'XYZ' }).expect(400);
    await http().patch(`/api/gst/units/${P[1]!.ref.id}`).set(auth(o)).send({ uqc: 'ROL' }).expect(200);
    expect(((await get(o, '/gst/check?month=2026-11')).problems as B[]).some((p) => p.area === 'Items' || p.area === 'Units')).toBe(false);
  });
});

describe('GSTR-1', () => {
  const R = (o: S, m = '2026-11') => get(o, `/gst/gstr1?month=${m}`);
  it('puts the month’s sales in the return’s tables, and they match the books', async () => {
    const { o, bulb, rice, cust } = await shop();
    const far = await post(o, '/parties', { name: 'Pune Retail', state: '27' });
    const a = await sale(o, { partyId: cust.id, lines: [line(bulb, '2', '100'), line(rice, '2', '50', '0')] });
    await sale(o, { partyId: far.id, placeOfSupply: '27', lines: [line(bulb, '20', '6000')] });
    await sale(o, { mode: 'cash', cashName: 'Counter sale', lines: [line(bulb, '1', '100')], payments: [] });
    const gone = await sale(o, { partyId: cust.id, lines: [line(bulb, '1', '100')] });
    await post(o, `/sales/${gone.id}/cancel`, { reason: 'Wrong' }, 200);
    await post(o, '/credit-notes', { partyId: cust.id, date: D, settle: 'adjust', reason: 'Damaged goods', lines: [{ itemId: bulb.id, qty: '1', price: '118', gstRate: '18', invoiceId: a.id }] });
    await sale(o, { date: '2026-10-31', partyId: cust.id, lines: [line(bulb, '1', '100')] });
    const r = await R(o);
    expect(r).toMatchObject({ name: 'Nov 2026', gst: true, quarterly: false });
    expect(r.b2b).toMatchObject([{ number: a.number, gstin: UP, rate: '18', taxable: '200.00', cgst: '18.00', sgst: '18.00', value: '336.00' }]);
    expect(r.b2cl).toMatchObject([{ pos: '27', taxable: '120000.00', igst: '21600.00' }]);
    expect(r.b2cs).toEqual([{ pos: '09', rate: '18', taxable: '100.00', igst: '0.00', cgst: '9.00', sgst: '9.00' }]);
    expect(r.exemp).toEqual([{ key: 'intraReg', nil: '0.00', exempt: '100.00', nongst: '0.00' }]);
    expect(r.cdnr).toMatchObject([{ taxable: '100.00', cgst: '9.00' }]);
    expect(r.hsnB2b).toMatchObject([{ hsn: '1006', uqc: 'KGS', qty: '2.00' }, { hsn: '7323', uqc: 'PCS', qty: '1.00', taxable: '100.00' }]);
    expect(r.docs).toMatchObject([{ kind: 'invoice', total: 4, cancelled: 1, net: 3 }, { kind: 'credit_note', total: 1 }]);
    // the ledger says the same (October's bill has CGST 9)
    const L = await inDb(o, (tx) => tx.journalLine.findMany({ where: { entry: { cancelledAt: null }, account: { key: { in: ['output_cgst', 'output_igst'] } } }, include: { account: true } }));
    const bal = (k: string) => L.filter((l) => l.account.key === k).reduce((x, l) => x + Number(l.credit) - Number(l.debit), 0);
    expect([Number(r.net.cgst) + 9, Number(r.net.igst)]).toEqual([bal('output_cgst'), bal('output_igst')]);
  });

  it('quarterly: the whole quarter, in GSTR-1, GST Check and filing; never above ₹5 crore', async () => {
    const { o, bulb, cust } = await shop();
    const S = (date: string) => sale(o, { date, partyId: cust.id, lines: [line(bulb, '1', '100')] });
    await S('2026-07-05'); await S('2026-09-30'); await S('2026-10-01');
    expect((await R(o, '2026-09')).b2b).toHaveLength(1);
    await set(o, { gstPeriod: 'quarter' });
    expect(await R(o, '2026-08')).toMatchObject({ month: '2026-07', name: 'Jul to Sep 2026', quarterly: true, b2b: [{}, {}] });
    expect(await get(o, '/gst/check?month=2026-08')).toMatchObject({ name: 'Jul to Sep 2026', counts: { sales: 2 } });
    expect((await post(o, '/gst/filed', { month: '2026-07' }, 200)).filedTill).toBe('2026-09-30');
    expect(await R(o, '2026-09')).toMatchObject({ filed: true });
    await post(o, '/gst/filed', { month: todayIst().slice(0, 7) }, 400);
    await set(o, { gstTurnover: 'above5' });
    expect(await R(o, '2026-09')).toMatchObject({ name: 'Sep 2026', quarterly: false });
  });

  it('a Composition shop has none; another shop’s bills never show', async () => {
    const a = await shop(), b = await shop();
    await sale(a.o, { partyId: a.cust.id, lines: [line(a.bulb, '1', '100')] });
    expect(await R(b.o)).toMatchObject({ gst: true, b2b: [], docs: [] });
    await set(a.o, { reg: 'composition' });
    expect(await R(a.o)).toMatchObject({ gst: false, b2b: [] });
    await get(a.o, '/gst/gstr1?month=2026-13', 400);
  });

  it('HSN codes: 4 digits, or 6 above ₹5 crore; the item’s longer code is used once corrected', async () => {
    const { o, bulb, cust } = await shop();
    await sale(o, { partyId: cust.id, lines: [line(bulb, '1', '100')] });
    expect((await get(o, '/gst/check?month=2026-11')).problems).toEqual([]);
    await set(o, { gstTurnover: 'above5' });
    expect((await get(o, '/gst/check?month=2026-11')).problems).toMatchObject([{ level: 'fix', area: 'Items', detail: expect.stringContaining('at least 6 digits') }]);
    await http().patch(`/api/items/${bulb.id}`).set(auth(o)).send({ hsn: '732393' }).expect(200);
    expect((await get(o, '/gst/check?month=2026-11')).problems).toEqual([]);
    expect((await R(o)).hsnB2b).toMatchObject([{ hsn: '732393' }]);
  });
});

describe('GSTR-3B', () => {
  const R = (o: S, m = '2026-11') => get(o, `/gst/gstr3b?month=${m}`);
  it('agrees with GSTR-1 and the ledger; credit without a supplier’s GSTIN is left out', async () => {
    const { o, bulb, rice, cust, sup } = await shop();
    const far = await post(o, '/parties', { name: 'Pune Retail', state: '27' });
    const local = await post(o, '/parties', { name: 'Local Maker', kind: 'supplier' });
    await sale(o, { partyId: cust.id, lines: [line(bulb, '10', '100'), line(rice, '2', '50', '0')] });
    await sale(o, { partyId: far.id, placeOfSupply: '27', lines: [line(bulb, '5', '100')] });
    const b = await bill(o, { partyId: sup.id, supplierRef: 'K/1', supplierDate: '2026-11-08', lines: [buyLine(bulb, '10', '60'), buyLine(rice, '1', '40', '0')] });
    await bill(o, { kind: 'debit_note', partyId: sup.id, againstId: b.id, lines: [buyLine(bulb, '1', '60')] });
    await bill(o, { partyId: local.id, lines: [buyLine(bulb, '1', '100')] });
    const cat = ((await get(o, '/expense-categories')) as unknown as B[])[0]!;
    const xp = (body: object) => post(o, '/expenses', { categoryId: cat.id, date: D, ...body });
    await xp({ payee: 'Mumbai Software', supplierGstin: MH, reference: 'S/1', lines: [{ name: 'Software', qty: '1', rate: '118', gst: '18', amt: '118' }] });
    await xp({ payee: 'Fast Transport', reverseCharge: true, lines: [{ name: 'Freight', qty: '1', rate: '1000', gst: '5', amt: '1000' }] });

    const r = await R(o), g = await get(o, '/gst/gstr1?month=2026-11');
    expect(r).toMatchObject({
      name: 'Nov 2026', gst: true,
      sales: { taxable: '1500.00', igst: '90.00', cgst: '90.00', sgst: '90.00' }, exempt: { taxable: '100.00' }, reverse: { taxable: '1000.00', cgst: '25.00', sgst: '25.00' },
      interState: [{ pos: '27', to: 'unregistered', taxable: '500.00', igst: '90.00' }],
      credit: { other: { taxable: '640.00', igst: '18.00', cgst: '48.60', sgst: '48.60' }, reverse: { cgst: '25.00' }, noGstin: { taxable: '100.00', cgst: '9.00', sgst: '9.00' } },
      netCredit: { igst: '18.00', cgst: '73.60', sgst: '73.60' }, inward: { exempt: { intra: '40.00', inter: '0.00' } },
    });
    expect(r.rows).toHaveLength(5);
    expect([r.sales.igst, r.sales.cgst]).toEqual([g.net.igst, g.net.cgst]);
    const L = await inDb(o, (tx) => tx.journalLine.findMany({ where: { entry: { cancelledAt: null } }, include: { account: true } }));
    const bal = (k: string) => L.filter((l) => l.account.key === k).reduce((x, l) => x + Math.round(Number(l.debit) * 100) - Math.round(Number(l.credit) * 100), 0) / 100;
    expect(bal('input_cgst')).toBe(Number(r.netCredit.cgst) + Number(r.credit.noGstin.cgst));
    expect(bal('input_igst')).toBe(Number(r.netCredit.igst));
    expect(-bal('output_cgst')).toBe(Number(r.sales.cgst));
    expect(-bal('rcm_payable')).toBe(Number(r.reverse.cgst) + Number(r.reverse.sgst));
  });

  it('follows the quarter, leaves out cancelled bills and other shops; none for Composition', async () => {
    const a = await shop(), b = await shop();
    const S = (date: string) => bill(a.o, { date, partyId: a.sup.id, lines: [buyLine(a.bulb, '1', '100')] });
    await S('2026-07-05'); await S('2026-09-05');
    await post(a.o, `/purchases/${(await S('2026-09-06')).id}/cancel`, { reason: 'Wrong' });
    expect((await R(a.o, '2026-09')).netCredit.cgst).toBe('9.00');
    await set(a.o, { gstPeriod: 'quarter' });
    expect(await R(a.o, '2026-09')).toMatchObject({ name: 'Jul to Sep 2026', netCredit: { cgst: '18.00' } });
    expect((await R(b.o, '2026-09')).rows).toEqual([]);
    await set(a.o, { reg: 'composition' });
    expect(await R(a.o, '2026-09')).toMatchObject({ gst: false, rows: [] });
  });
});
