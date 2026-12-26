import { BadRequestException, ConflictException, ForbiddenException, Injectable, NotFoundException } from '@nestjs/common';
import { Prisma, type SalesDocument } from '@prisma/client';
import {
  amountInWords, can, lineCommission, loosePrice, money, saleTotals, isInterState, stockQtyOf, taxClassOf, taxModeOf, toDb, todayIst, type CommRule, type Money, type SaleCostInput, type SaleInput, type TaxMode,
  type BatchAlloc,
} from '@billing/shared';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import { NumberingService } from '../../common/numbering.service';
import { LedgerService, type PostLine } from '../../common/ledger.service';
import type { RequestContext } from '../../common/context';
import { ASK_OWNER, refuseIfNotMine } from '../../common/access';
import { day, isoOf } from '../../common/lookups';
import { invoiceBalances, openDues, unusedAmounts } from './dues';
import { writeAtSale } from './at-sale';
import { cancelPayment } from './money-in';
import { refuseIfFiled } from '../../common/gst-lock';
import { ALREADY_DELETED, deleteMark } from '../../common/deleting';
import { reconciledIn, reconciledMessage, refuseIfReconciled, refuseTypedNumber } from '../../common/editing';
import { refuseIfSoldSince, reverseStock } from './stock-back';
import { draftSaleCosts } from '../stock/stock-value';
import { aboveMrpLines, allocateSale, allocsOf, batchesOn, mrpOn, refuseIfBatchShort, expiryOn } from '../stock/batches';

const q3 = (v: { toString(): string }) => money(v.toString()).toDecimalPlaces(3).toFixed(3);
const d2 = (v: { toString(): string } | null | undefined) => (v === null || v === undefined ? null : toDb(v.toString()));
const KIND_WORD = { invoice: 'Invoice', quotation: 'Quotation', order: 'Sale order' } as const;
/** A bill or quotation as the screens send it, or a sale order (orders.service.ts). */
export type SaveInput = Omit<SaleInput, 'kind'> & { kind: keyof typeof KIND_WORD };
const RULE_KIND: Record<string, CommRule['t']> = { none: 'n', percent: 'p', fixed: 'f' };

/** Settings › Items › MRP and Pack: the pack size of a line in this unit: only an item sold by the pack, only in its pack unit. */
export function linePackSize(it: { packSize: { toString(): string } | null; packUnit?: { code: string } | null }, unit: string | null | undefined): string | null {
  return it.packSize && it.packUnit && unit === it.packUnit.code ? it.packSize.toString() : null;
}

/** An item's prices for the printed invoice's optional columns and "You saved", per the line's unit. */
function perLine(it: { mrp: { toString(): string }; listPrice: { toString(): string }; wholesalePrice: { toString(): string }; packSize: { toString(): string } | null } | undefined, packSize: { toString(): string } | null) {
  const of = (v: { toString(): string } | undefined) => (v === undefined ? null : it?.packSize && !packSize ? loosePrice(v.toString(), it.packSize.toString()).toFixed(2) : d2(v));
  return { mrp: of(it?.mrp), listPrice: of(it?.listPrice), wholesalePrice: of(it?.wholesalePrice) };
}

/** The shop's tax set-up when a document is saved. */
export async function booksOf(tx: Tx, businessId: string): Promise<{ mode: TaxMode; state: string; tcsRate: Money | null; chargeGst: boolean; rcm: boolean }> {
  const b = await tx.business.findUniqueOrThrow({ where: { id: businessId }, include: { settings: true } });
  const data = (b.settings?.data ?? {}) as Record<string, unknown>;
  const mode = taxModeOf(!!b.settings?.gstEnabled, data.reg as string | undefined);
  let tcsRate: Money | null = null;
  if (mode === 'gst' && data.tcs && typeof data.tcsRate === 'string') {
    const t = await tx.taxRate.findFirst({ where: { id: data.tcsRate, active: true } });
    if (t) tcsRate = money(t.rate.toString());
  }
  return { mode, state: b.stateCode || '09', tcsRate, chargeGst: mode === 'gst' && data.chGst === true, rcm: mode === 'gst' && data.rcm === true };
}

/** Party balance (positive = to receive) from the books, leaving out one document's own entry. */
async function balanceWithout(tx: Tx, ledger: LedgerService, partyId: string, docId?: string) {
  const all = (await ledger.partyBalances(tx, [partyId])).get(partyId) ?? money(0);
  if (!docId) return all;
  const [r] = await tx.$queryRaw<{ s: string | null }[]>`
    SELECT sum(l.debit - l.credit)::text AS s FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id
    WHERE e.cancelled_at IS NULL AND e.source_id = ${docId}::uuid AND l.party_id = ${partyId}::uuid`;
  return all.minus(money(r?.s ?? 0));
}

@Injectable()
export class SalesService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
    private readonly numbers: NumberingService,
    private readonly ledger: LedgerService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  /** The cost of each line of a bill still on screen, from the purchase-rate lots it would use. */
  cost(ctx: RequestContext, d: SaleCostInput) {
    return this.db.scoped(this.scope(ctx), (tx) => draftSaleCosts(tx, d));
  }

  /** The number the editor shows for a new document. */
  /**
   * Prices this customer got before for an item (prototype phList): their invoices, newest first,
   * not cancelled, leaving out the bill being edited. A walk-in customer is matched by name.
   */
  priceHistory(ctx: RequestContext, q: { itemId: string; partyId?: string; cashName?: string; exclude?: string }) {
    const name = q.cashName?.trim();
    if (!q.partyId && !name) return [];
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const rows = await tx.salesDocumentLine.findMany({
        where: {
          itemId: q.itemId,
          document: {
            kind: 'invoice', cancelledAt: null, ...(q.exclude && { id: { not: q.exclude } }),
            ...(q.partyId ? { partyId: q.partyId } : { partyId: null, cashName: { equals: name, mode: 'insensitive' as const } }),
          },
        },
        include: { document: { select: { id: true, number: true, date: true, createdAt: true } } },
        orderBy: [{ document: { date: 'desc' } }, { document: { createdAt: 'desc' } }],
        take: 5,
      });
      return rows.map((l) => ({ date: isoOf(l.document.date), number: l.document.number, qty: l.qty.toString(), price: l.price.toFixed(2), discPct: l.discPct.toString() }));
    });
  }

  nextNumber(ctx: RequestContext, kind: string, date?: string) {
    const docType = { invoice: 'invoice', quotation: 'quotation', challan: 'challan', credit_note: 'credit_note', receipt: 'receipt', order: 'sale_order' }[kind];
    if (!docType) throw new BadRequestException({ message: 'Unknown document type.' });
    if (kind !== 'order' && kind !== 'receipt' && !can(ctx.permissions, 'sales.view')) throw new ForbiddenException({ message: 'Your role does not allow this.', code: ASK_OWNER });
    return this.db.scoped(this.scope(ctx), async (tx) => ({ number: await this.numbers.peek(tx, ctx.businessId!, ctx.userId, docType, date ?? todayIst()) }));
  }

  /* ───────── invoice / item-wise quotation ───────── */

  save(ctx: RequestContext, input: SaleInput, id?: string) {
    return this.db.scoped(this.scope(ctx), (tx) => this.saveIn(tx, ctx, input, id), { timeout: 30_000 });
  }

  async saveIn(tx: Tx, ctx: RequestContext, input: SaveInput, id?: string) {
    const businessId = ctx.businessId!;
    const kind = input.kind;
    const isInv = kind === 'invoice';
    const before = id ? await tx.salesDocument.findFirst({ where: { id, kind }, include: { lines: true } }) : null;
    if (id && !before) throw new NotFoundException({ message: `That ${KIND_WORD[kind].toLowerCase()} was not found.` });
    refuseIfNotMine(ctx, before?.createdBy);
    if (before?.deletedAt) throw new BadRequestException({ message: `${before.number} is deleted. It can’t be changed.` });
    if (before?.cancelledAt) throw new BadRequestException({ message: `${before.number} is cancelled. It can’t be changed.` });
    if ((before?.kind === 'quotation' && before.status === 'converted') || (before?.kind === 'order' && before.status === 'invoiced')) throw new BadRequestException({ message: linkedToInvoice(before) });
    if (before && isInv && !can(ctx.permissions, 'receipts.manage')) await refuseIfPaymentLess(tx, before.id, input.payments);
    const order = isInv && !before && input.fromOrderId ? await tx.salesDocument.findFirst({ where: { id: input.fromOrderId, kind: 'order' } }) : null;
    if (order?.status === 'invoiced') throw new BadRequestException({ message: linkedToInvoice(order) });
    if (order?.cancelledAt) throw new BadRequestException({ message: `${order.number} is cancelled. It can’t be billed.` });

    if (isInv) await refuseIfFiled(tx, businessId, [input.date, before?.date]);

    /* checks, in the prototype's order and words */
    const cash = input.mode === 'cash';
    if (!cash && !input.partyId)
      throw new BadRequestException({ message: isInv ? 'Choose who this bill is for. For a counter sale, switch to Cash.' : 'Choose the party, or switch to Walk-in and type a name.', field: 'partyId' });
    const party = !cash && input.partyId ? await tx.party.findFirst({ where: { id: input.partyId } }) : null;
    if (!cash && !party) throw new BadRequestException({ message: 'That party was not found.', field: 'partyId' });
    const rows = input.lines.filter((l) => l.itemId || l.name.trim());
    if (!rows.length) throw new BadRequestException({ message: 'Add at least one item.', field: 'lines' });
    const items = new Map((await tx.item.findMany({ where: { id: { in: rows.flatMap((l) => (l.itemId ? [l.itemId] : [])) } }, include: { unit: true, packUnit: true, category: true } })).map((i) => [i.id, i]));
    const qtyBad = rows.find((l) => !money(l.qty).gt(0));
    const unknown = rows.find((l) => !l.itemId || !items.has(l.itemId));
    const qtyMsg = (l: (typeof rows)[number]) => `Enter a quantity for “${l.name || items.get(l.itemId!)?.name || ''}”.`;
    const unknownMsg = (l: (typeof rows)[number]) => `“${l.name}” isn’t in your items. Pick it from the list or add it as a new item.`;
    if (isInv) {
      if (qtyBad) throw new BadRequestException({ message: qtyMsg(qtyBad), field: 'lines' });
      if (unknown) throw new BadRequestException({ message: unknownMsg(unknown), field: 'lines' });
    } else {
      if (unknown) throw new BadRequestException({ message: unknownMsg(unknown), field: 'lines' });
      if (qtyBad) throw new BadRequestException({ message: qtyMsg(qtyBad), field: 'lines' });
    }
    const docType = kind === 'order' ? 'sale_order' : kind;
    // a saved document keeps its number for good: an edit sent without one keeps it, a different one is refused
    if (before && input.number.trim() && input.number.trim() !== before.number)
      throw new BadRequestException({ message: `The number of a saved ${KIND_WORD[kind].toLowerCase()} can’t be changed. It stays ${before.number}.`, field: 'number' });
    // a new document's number always comes from the series (owner, 18 Nov 2026)
    if (!before) refuseTypedNumber(input.number);
    let number = input.number.trim() || before?.number || '';
    if (number && number !== before?.number) {
      const used = await tx.salesDocument.findFirst({ where: { kind, number, ...(id && { id: { not: id } }) } });
      if (used) throw new BadRequestException({ message: `${KIND_WORD[kind]} number ${number} is already used.`, field: 'number' });
    }

    /* totals, worked out here (never trusted from the browser) */
    const books = await booksOf(tx, businessId);
    const pos = books.mode === 'gst' ? input.placeOfSupply || (party ? partyState(party, books.state) : books.state) : books.state;
    const lines = rows.map((l) => {
      const it = items.get(l.itemId!)!;
      // Settings › Items › MRP and Pack: a line in the item's pack unit moves that many packs' worth of stock
      const packSize = linePackSize(it, l.unit);
      return { l, it, gst: books.mode === 'gst' ? l.gstRate : '0', packSize, stockQty: stockQtyOf(l.qty, packSize) };
    });
    // an edited bill keeps the choice it was made with, so its total never moves by itself
    const chargeGst = before ? before.chargeGst : books.chargeGst;
    const t = saleTotals({
      mode: books.mode, incl: input.pricesInclTax, inter: isInterState(books.state, pos, party?.gstType), chGst: chargeGst,
      lines: lines.map(({ l, gst }) => ({ qty: l.qty, price: l.price, disc: l.discPct, gst })),
      bdiscP: input.billDiscPct, bdisc: input.billDiscAmt, tcsRate: books.tcsRate, chTr: input.transport, chLab: input.labour, chBank: input.bankCharge, roundOff: input.roundOff,
    });
    const paid = isInv ? input.payments.reduce((a, p) => a.plus(money(p.amount)), money(0)) : money(0);
    const received = paid.lt(t.total) ? paid : t.total;

    /* credit limit: asked once, saved on the second press */
    if (isInv && !cash && party!.creditLimit && money(party!.creditLimit.toString()).gt(0) && !input.confirmOverLimit) {
      const newBal = (await balanceWithout(tx, this.ledger, party!.id, id)).plus(t.total.minus(received));
      if (newBal.gt(money(party!.creditLimit.toString())))
        throw new ConflictException({ code: 'over_credit_limit', message: 'This sale goes over the credit limit. Press Save again to save anyway.' });
    }

    /* batch and expiry (Settings › Items › Batch No.): which batches an invoice's tracked lines use */
    const batchOn = isInv && (await batchesOn(tx, businessId));
    const picked = batchOn
      ? await allocateSale(tx, { businessId, date: input.date, confirmExpired: input.confirmExpired, docId: id, savedLines: before?.lines, lines: lines.map(({ l, it, stockQty }) => ({ item: it, qty: stockQty, batches: l.batches })) })
      : { allocs: lines.map(() => null), expired: [] };

    /* MRP (Settings › Items › MRP and Pack): a rate above it needs "Save anyway", noted in the audit log */
    const overMrp = isInv && (await mrpOn(tx, businessId))
      ? await aboveMrpLines(tx, { savedLines: before?.lines, lines: lines.map(({ l, it, packSize, stockQty }, k) => ({ item: it, qty: l.qty, stockQty, inPacks: !!packSize, amount: t.rows[k]!.amt, allocs: picked.allocs[k] ?? null })) })
      : [];
    if (overMrp.length && !input.confirmAboveMrp)
      throw new ConflictException({ code: 'above_mrp', message: `${overMrp[0]!.item}: ${overMrp[0]!.rate} is above its MRP ${overMrp[0]!.mrp}. Press “Save anyway” to save it.`, overMrp });

    /* referral commission per line */
    const rules = input.referrerId ? await this.commissionRules(tx) : new Map<string, CommRule>();
    const byCat = input.extra.commByCategory ?? {};
    const inclGst = input.pricesInclTax && books.mode === 'gst';

    if (!number) number = await this.numbers.next(tx, businessId, ctx.userId, docType, input.date);
    else if (number !== before?.number) await this.numbers.claim(tx, businessId, ctx.userId, docType, input.date, number);
    // a new bill keeps its own copy of the party's billing name, so a later party edit never changes it
    let billName = input.billName;
    if (!before && !billName && party?.billingName) {
      const set = await tx.businessSettings.findUnique({ where: { businessId } });
      if ((set?.data as Record<string, unknown> | undefined)?.txnBillName) billName = party.billingName;
    }

    const head = {
      number, date: day(input.date), dueDate: isInv ? day(cash ? input.date : (input.dueDate ?? input.date)) : input.extra.validTill ? day(input.extra.validTill) : null,
      mode: input.mode, partyId: party?.id ?? null, cashName: cash ? input.cashName.trim() || 'Walk-in customer' : '', cashPhone: cash ? input.cashPhone : '', billName,
      taxMode: books.mode, pricesInclTax: input.pricesInclTax, placeOfSupply: pos, partyGstin: party?.gstin ?? '', partyGstType: party?.gstType ?? '', chargeGst, roundOff: input.roundOff,
      billDiscPct: input.billDiscPct, billDiscAmt: input.billDiscPct ? null : input.billDiscAmt,
      transport: toDb(input.transport), labour: toDb(input.labour), bankCharge: toDb(input.bankCharge), tcsRate: books.tcsRate ? books.tcsRate.toFixed(2) : null,
      itemsTotal: t.items.toFixed(2), billDiscount: t.bdisc.toFixed(2), taxable: t.taxable.toFixed(2), tax: t.tax.toFixed(2), cgst: t.cgst.toFixed(2), sgst: t.sgst.toFixed(2), igst: t.igst.toFixed(2),
      tcs: t.tcs.toFixed(2), roundAmount: t.round.toFixed(2), total: t.total.toFixed(2), notes: input.notes, referrerId: input.referrerId ?? null,
      extra: input.extra as Prisma.InputJsonValue,
    };
    const doc = before
      ? await tx.salesDocument.update({ where: { id: before.id }, data: head })
      : await tx.salesDocument.create({ data: { ...head, businessId, kind, createdBy: ctx.userId, status: 'open', sourceId: order?.id ?? input.fromChallanId ?? input.fromQuotationIds[0] ?? null } });
    if (before) await tx.salesDocumentLine.deleteMany({ where: { documentId: doc.id } });
    await tx.salesDocumentLine.createMany({
      data: lines.map(({ l, it, gst, packSize }, k) => {
        const r = t.rows[k]!;
        const rule: CommRule | null = !input.referrerId || l.basePrice === null ? null : (l.commOverride ?? byCat[it.category?.name ?? ''] ?? rules.get(it.categoryId ?? '') ?? { t: 'n', v: 0 });
        const comm = input.referrerId ? lineCommission({ qty: l.qty, discPct: l.discPct, price: l.price, basePrice: l.basePrice, gstRate: gst }, inclGst) : money(0);
        return {
          businessId, documentId: doc.id, position: k, itemId: it.id, name: l.name || it.name, hsn: l.hsn || it.hsn, qty: money(l.qty).toFixed(3), unit: packSize ? it.packUnit!.code : it.unit?.code ?? l.unit, packSize,
          price: toDb(l.price), discPct: money(l.discPct).toDecimalPlaces(8).toFixed(8), gstRate: money(gst).toFixed(2), taxClass: books.mode === 'gst' ? taxClassOf(gst, it.taxClass) : null, taxable: r.tv.toFixed(2), tax: r.tx.toFixed(2), amount: r.amt.toFixed(2),
          batchAlloc: picked.allocs[k] ? (picked.allocs[k] as unknown as Prisma.InputJsonValue) : Prisma.DbNull,
          basePrice: input.referrerId && l.basePrice !== null ? toDb(l.basePrice) : null, commOverride: l.commOverride ? (l.commOverride as Prisma.InputJsonValue) : Prisma.DbNull,
          commType: rule ? { n: 'none', p: 'p', f: 'f' }[rule.t] : 'none', commValue: rule ? money(rule.v).toFixed(2) : '0', commAmount: comm.toFixed(2),
        };
      }),
    });

    let settledOld = money(0);
    let advance = money(0);
    if (isInv) {
      await this.moveStock(tx, ctx, doc.id, number, input.date, lines.map(({ it, stockQty }, k) => ({ it, qty: stockQty, rate: t.rows[k]!.amt.div(stockQty), allocs: picked.allocs[k] })), !!before);
      if (overMrp.length) await this.audit.log(tx, { businessId, userId: ctx.userId, action: 'sold_above_mrp', entity: 'sales_document', entityId: doc.id, after: { number, lines: overMrp }, ip: ctx.ip });
      if (picked.expired.length) await this.audit.log(tx, { businessId, userId: ctx.userId, action: 'sold_expired', entity: 'sales_document', entityId: doc.id, after: { number, lines: picked.expired }, ip: ctx.ip });
      await this.ledger.repost(tx, { businessId, userId: ctx.userId }, {
        date: input.date, sourceType: 'sales_document', sourceId: doc.id, number, narration: `Sale ${number} · ${party?.name ?? head.cashName}`,
        lines: invoiceLines(t, party?.id ?? null),
      });
      const r = await writeAtSale(tx, { businessId, userId: ctx.userId, ledger: this.ledger, numbers: this.numbers }, {
        docId: doc.id, docNumber: number, date: input.date, partyId: party?.id ?? null, total: t.total,
        parts: input.payments.map((p) => ({ mode: p.mode as string, amount: money(p.amount), ref: p.ref, accountId: p.accountId })),
      });
      settledOld = r.settledOld;
      advance = r.advance;
      /* the quotations and challan it came from */
      if (input.fromQuotationIds.length)
        for (const qid of input.fromQuotationIds) {
          const q = await tx.salesDocument.findFirst({ where: { id: qid, kind: 'quotation' } });
          // the brand chosen for a brand-wise quotation travels with the invoice's quotation references
          const brand = (input.extra.quoteRefs as { no?: string; brand?: string }[] | undefined)?.find((r) => r.no === q?.number)?.brand ?? '';
          if (q) await tx.salesDocument.update({ where: { id: q.id }, data: { status: 'converted', extra: { ...(q.extra as object), invoiceNo: number, invoiceId: doc.id, ...(brand && { invoiceBrand: brand }) } } });
        }
      if (order) await tx.salesDocument.update({ where: { id: order.id }, data: { status: 'invoiced', extra: { ...(order.extra as object), invoiceNo: number, invoiceId: doc.id } } });
      if (input.fromChallanId) {
        const c = await tx.salesDocument.findFirst({ where: { id: input.fromChallanId, kind: 'challan' } });
        if (c && c.status === 'open') await tx.salesDocument.update({ where: { id: c.id }, data: { status: 'invoiced', extra: { ...(c.extra as object), invoiceNo: number, invoiceId: doc.id } } });
      }
    }

    const after = await tx.salesDocument.findUniqueOrThrow({ where: { id: doc.id }, include: { lines: { orderBy: { position: 'asc' } } } });
    await this.audit.log(tx, { businessId, userId: ctx.userId, action: before ? 'update' : 'create', entity: 'sales_document', entityId: doc.id, before: before ?? undefined, after: { ...after, received: received.toFixed(2) }, ip: ctx.ip });
    const balance = isInv ? ((await invoiceBalances(tx, [doc.id])).get(doc.id) ?? money(0)) : t.total;
    return {
      id: doc.id, number, total: t.total.toFixed(2), received: received.toFixed(2), balance: balance.toFixed(2),
      settledOld: settledOld.toFixed(2), advance: advance.toFixed(2), change: !party && paid.gt(t.total) ? paid.minus(t.total).toFixed(2) : '0.00',
    };
  }

  private async commissionRules(tx: Tx) {
    const rows = await tx.commissionRule.findMany();
    return new Map(rows.map((r) => [r.categoryId, { t: RULE_KIND[r.kind] ?? 'n', v: Number(r.value) } as CommRule]));
  }

  /** Items leave the default godown; an edit first puts the old quantities back. */
  private async moveStock(tx: Tx, ctx: RequestContext, docId: string, number: string, date: string, lines: { it: { id: string; kind: string }; qty: Money; rate: Money; allocs?: BatchAlloc[] | null }[], edited: boolean) {
    const base = { businessId: ctx.businessId!, createdBy: ctx.userId, sourceType: 'sales_document', sourceId: docId };
    if (edited) await this.reverseStock(tx, ctx, docId, date, `Edited ${number}`);
    const godown = await tx.godown.findFirstOrThrow({ where: { isDefault: true, archivedAt: null } });
    const goods = lines.filter((l) => l.it.kind !== 'service');
    if (goods.length)
      await tx.stockMovement.createMany({
        data: goods.flatMap((l) => (l.allocs?.length ? l.allocs : [{ batchId: null, qty: l.qty.toFixed(3) }]).map((a) => ({ ...base, itemId: l.it.id, godownId: godown.id, date: day(date), qty: money(a.qty).neg().toFixed(3), rate: l.rate.toDecimalPlaces(2).toFixed(2), kind: 'sale', note: number, batchId: a.batchId }))),
      });
  }

  private reverseStock(tx: Tx, ctx: RequestContext, docId: string, date: string, note: string) {
    return reverseStock(tx, { businessId: ctx.businessId!, userId: ctx.userId }, docId, date, note);
  }

  /* ───────── cancel ───────── */

  cancel(ctx: RequestContext, id: string, reason: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.salesDocument.findFirst({ where: { id } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      if (d.deletedAt) throw new BadRequestException({ message: ALREADY_DELETED });
      if (d.cancelledAt) throw new BadRequestException({ message: 'Already cancelled' });
      return this.cancelIn(tx, ctx, d, reason, new Date());
    });
  }

  /** Undoes a document's effects and marks it cancelled; a delete runs the same steps first. */
  private async cancelIn(tx: Tx, ctx: RequestContext, d: SalesDocument, reason: string, at: Date) {
    const id = d.id;
    const today = todayIst();
    if (d.kind === 'invoice' || d.kind === 'credit_note') await refuseIfFiled(tx, d.businessId, [d.date]);
    let movedToAdvance = money(0);
    if (d.kind === 'invoice') {
      // its sale order can be billed again
      const order = d.sourceId ? await tx.salesDocument.findFirst({ where: { id: d.sourceId, kind: 'order', status: 'invoiced' } }) : null;
      if (order) await tx.salesDocument.update({ where: { id: order.id }, data: { status: 'open', extra: { ...(order.extra as object), invoiceNo: '', invoiceId: '' } } });
      const bal = (await invoiceBalances(tx, [d.id])).get(d.id) ?? money(0);
      movedToAdvance = money(d.total.toString()).minus(bal);
      await this.ledger.cancel(tx, 'sales_document', d.id);
      await this.reverseStock(tx, ctx, d.id, today, `Cancelled ${d.number}`);
      if (!d.partyId) {
        // a walk-in has no account to keep an advance in: the money taken with it is refunded
        const pays = await tx.payment.findMany({ where: { sourceId: d.id, atSale: true, cancelledAt: null } });
        // a refund ticked in Reconciliation would no longer match the bank statement
        for (const p of pays) await refuseIfReconciled(tx, p.id);
        for (const p of pays) await cancelPayment(tx, this.ledger, { id: p.id, userId: ctx.userId, date: today, at });
        movedToAdvance = money(0);
      }
    } else if (d.kind === 'credit_note') {
      // a refund ticked in Reconciliation would no longer match the bank statement
      const bank = await reconciledIn(tx, 'sales_document', d.id);
      if (bank) throw new BadRequestException({ message: reconciledMessage(bank) });
      await refuseIfSoldSince(tx, d.id, d.number, 'sales_document');
      // the returned goods go out of stock again and its entry (credit or refund) no longer counts
      await this.ledger.cancel(tx, 'sales_document', d.id);
      await this.reverseStock(tx, ctx, d.id, today, `Cancelled ${d.number}`);
      await refuseIfBatchShort(tx, (await tx.salesDocumentLine.findMany({ where: { documentId: d.id }, select: { batchAlloc: true } })).flatMap((l) => allocsOf(l.batchAlloc).map((a) => a.batchId)), d.number);
    }
    await tx.salesDocument.update({ where: { id }, data: { cancelledAt: at, cancelledBy: ctx.userId, cancelReason: reason, ...((d.kind === 'challan' || d.kind === 'order') && { status: 'cancelled' }) } });
    await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'cancel', entity: 'sales_document', entityId: id, before: d, after: { reason, movedToAdvance: movedToAdvance.toFixed(2) }, ip: ctx.ip });
    return { id, number: d.number, movedToAdvance: movedToAdvance.toFixed(2) };
  }

  /* ───────── delete ───────── */

  /**
   * Delete (common/deleting.ts): the same steps as cancel, then hidden from the lists and kept for
   * good. A document cancelled earlier has nothing left to undo: it is only marked deleted.
   */
  delete(ctx: RequestContext, id: string, reason: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.salesDocument.findFirst({ where: { id } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      if (d.deletedAt) throw new BadRequestException({ message: ALREADY_DELETED });
      // a cancelled one too: the return also counts cancelled numbers
      if (d.kind === 'invoice' || d.kind === 'credit_note') await refuseIfFiled(tx, d.businessId, [d.date]);
      const at = new Date();
      const r = d.cancelledAt ? { movedToAdvance: '0.00' } : await this.cancelIn(tx, ctx, d, reason, at);
      await tx.salesDocument.update({ where: { id }, data: deleteMark(ctx, reason, at) });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'delete', entity: 'sales_document', entityId: id, before: d, after: { reason, wasCancelled: !!d.cancelledAt, movedToAdvance: r.movedToAdvance }, ip: ctx.ip });
      return { id, number: d.number, movedToAdvance: r.movedToAdvance };
    });
  }

  /* ───────── reading ───────── */

  list(ctx: RequestContext, kind: string, only: { createdBy?: string } = {}) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const docs = await tx.salesDocument.findMany({
        where: { kind, deletedAt: null, ...only }, include: { party: { select: { id: true, name: true, gstin: true, addresses: { where: { kind: 'billing' }, select: { city: true } } } }, lines: { select: { qty: true, packSize: true, name: true, itemId: true } } },
        orderBy: [{ date: 'desc' }, { number: 'desc' }],
      });
      const bal = kind === 'invoice' ? await invoiceBalances(tx, docs.map((d) => d.id)) : new Map<string, Money>();
      const by = new Map(kind === 'order' ? (await tx.user.findMany({ where: { id: { in: [...new Set(docs.map((d) => d.createdBy))] } }, select: { id: true, name: true, email: true } })).map((u) => [u.id, u.name || u.email]) : []);
      return docs.map((d) => {
        const total = money(d.total.toString());
        const b = bal.get(d.id) ?? (kind === 'invoice' ? money(0) : total);
        const x = d.extra as Record<string, unknown>;
        return {
          id: d.id, number: d.number, date: isoOf(d.date), dueDate: isoOf(d.dueDate), mode: d.mode,
          party: d.party ? { id: d.party.id, name: d.party.name, city: d.party.addresses[0]?.city ?? '', gstin: d.party.gstin } : null,
          partyName: d.party?.name ?? d.cashName, phone: d.cashPhone,
          total: total.toFixed(2), received: d.cancelledAt ? '0.00' : total.minus(b).toFixed(2), balance: d.cancelledAt ? '0.00' : b.toFixed(2),
          cancelled: !!d.cancelledAt, status: d.status,
          // a brand-wise quotation has no lines: its counts were kept when it was saved
          items: x.type === 'brand' ? Number(x.items ?? 0) : d.lines.length,
          qty: x.type === 'brand' ? q3(String(x.pcs ?? 0)) : q3(d.lines.reduce((a, l) => a.plus(stockQtyOf(l.qty.toString(), l.packSize?.toString())), money(0))),
          lineNames: d.lines.slice(0, 3).map((l) => l.name), transport: (x.transport as string) ?? '', vehicle: (x.vehicle as string) ?? '', note: d.notes,
          invoiceNo: (x.invoiceNo as string) ?? '', legacy: !!d.legacyId, referrerId: d.referrerId, mine: d.createdBy === ctx.userId, ...(kind === 'order' && { by: by.get(d.createdBy) ?? '', at: d.createdAt, itemIds: d.lines.flatMap((l) => (l.itemId ? [l.itemId] : [])) }),
          ...(kind === 'quotation' && { qtype: x.type === 'brand' ? 'brand' : 'items', invoiceBrand: (x.invoiceBrand as string) ?? '', brandQuote: x.type === 'brand' ? { cust: x.cust ?? '', priceListId: x.priceListId ?? null, disc: x.disc ?? 0, sel: x.sel ?? [], qty: x.qty ?? {}, low: x.low ?? null } : null }),
        };
      });
    });
  }

  get(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.salesDocument.findFirst({
        where: { id },
        include: { party: { include: { addresses: true } }, lines: { orderBy: { position: 'asc' } } },
      });
      if (!d || d.deletedAt) throw new NotFoundException({ message: 'That document was not found.' });
      const items = new Map((await tx.item.findMany({ where: { id: { in: d.lines.flatMap((l) => (l.itemId ? [l.itemId] : [])) } }, include: { unit: true, brand: true, category: true, itemGroup: true } })).map((i) => [i.id, i]));
      const useExp = await expiryOn(tx, d.businessId);
      const lineBatches = new Map((await tx.batch.findMany({ where: { id: { in: d.lines.flatMap((l) => allocsOf(l.batchAlloc).flatMap((a) => (a.batchId ? [a.batchId] : []))) } } })).map((b) => [b.id, b]));
      const bal = d.kind === 'invoice' ? ((await invoiceBalances(tx, [d.id])).get(d.id) ?? money(0)) : money(d.total.toString());
      const allocs = await tx.paymentAllocation.findMany({ where: { OR: [{ salesDocumentId: d.id }, { noteId: d.id }] }, include: { payment: true }, orderBy: { createdAt: 'asc' } });
      const notes = await tx.salesDocument.findMany({ where: { id: { in: allocs.flatMap((a) => (a.noteId && a.noteId !== d.id ? [a.noteId] : [])) } }, select: { id: true, number: true, date: true, cancelledAt: true } });
      const atSale = await tx.payment.findFirst({ where: { sourceId: d.id, atSale: true, cancelledAt: null } });
      const history = await tx.auditLog.findMany({ where: { entityId: d.id }, orderBy: { createdAt: 'asc' }, select: { action: true, createdAt: true, after: true } });
      const total = money(d.total.toString());
      return {
        id: d.id, kind: d.kind, number: d.number, date: isoOf(d.date), dueDate: isoOf(d.dueDate), mode: d.mode, status: d.status,
        party: d.party ? (() => {
          const b = d.party.addresses.find((a) => a.kind === 'billing');
          const sh = d.party.addresses.find((a) => a.kind === 'shipping');
          // address, pin and shipping: printed in full by the Tally layout (Bill to, Ship to)
          return { id: d.party.id, name: d.party.name, phone: d.party.phone, gstin: d.party.gstin, city: b?.city ?? '', address: b?.line ?? '', pin: b?.pin ?? '', shipping: sh?.line ?? '', state: d.party.stateCode, gstType: d.party.gstType };
        })() : null,
        partyName: d.party?.name ?? d.cashName, cashName: d.cashName, cashPhone: d.cashPhone, billName: d.billName,
        taxMode: d.taxMode, chargeGst: d.chargeGst, pricesInclTax: d.pricesInclTax, placeOfSupply: d.placeOfSupply, roundOff: d.roundOff,
        billDiscPct: d2(d.billDiscPct), billDiscAmt: d2(d.billDiscAmt), transport: d2(d.transport), labour: d2(d.labour), bankCharge: d2(d.bankCharge), tcsRate: d2(d.tcsRate),
        itemsTotal: d2(d.itemsTotal), billDiscount: d2(d.billDiscount), taxable: d2(d.taxable), tax: d2(d.tax), cgst: d2(d.cgst), sgst: d2(d.sgst), igst: d2(d.igst), tcs: d2(d.tcs),
        roundAmount: d2(d.roundAmount), total: total.toFixed(2), words: amountInWords(total),
        received: d.cancelledAt ? (atSale ? toDb(atSale.amount.toString()) : '0.00') : total.minus(bal).toFixed(2), balance: d.cancelledAt ? '0.00' : bal.toFixed(2),
        notes: d.notes, reason: d.reason, extra: d.extra, referrerId: d.referrerId, cancelled: !!d.cancelledAt, cancelledAt: d.cancelledAt, legacy: !!d.legacyId, savedAt: d.createdAt,
        lines: d.lines.map((l) => {
          const it = l.itemId ? items.get(l.itemId) : undefined;
          return {
            id: l.id, itemId: l.itemId, name: l.name, hsn: l.hsn, qty: q3(l.qty), unit: l.unit, packSize: l.packSize ? q3(l.packSize) : null, /* an item sold by the pack: its loose unit, its batches are counted in it; a line sold loose: its pack size, for the batches' MRP */ batchUnit: it?.packSize ? it.unit?.code ?? '' : '', looseOf: it?.packSize && !l.packSize ? q3(it.packSize) : null, price: d2(l.price), discPct: l.discPct.toString(), gstRate: l.gstRate.toString(),
            taxable: d2(l.taxable), tax: d2(l.tax), amount: d2(l.amount), basePrice: d2(l.basePrice), commOverride: l.commOverride, commType: l.commType, commValue: d2(l.commValue), commAmount: d2(l.commAmount),
            batches: allocsOf(l.batchAlloc).map((a) => { const b = a.batchId ? lineBatches.get(a.batchId) : undefined; return { batchId: a.batchId, no: b?.batchNo ?? 'No batch', expiry: useExp ? isoOf(b?.expiryDate ?? null) : null, qty: a.qty, mrp: b?.mrp ? b.mrp.toFixed(2) : null }; }),
            againstId: l.againstId, code: it?.code ?? '', brand: it?.brand?.name ?? '', series: it?.series ?? '', group: it?.itemGroup?.name ?? '', category: it?.category?.name ?? '', categoryId: it?.categoryId ?? null,
            // today's item prices, for the optional MRP / list / wholesale columns and "You saved" on the printed invoice
            // per the line's unit: an item's prices are per pack, so a line sold loose shows the pack's ÷ its size (Settings › Items › MRP and Pack)
            ...perLine(it, l.packSize),
          };
        }),
        payment: atSale ? { id: atSale.id, number: atSale.number, amount: d2(atSale.amount), mode: atSale.mode, reference: atSale.reference, splits: atSale.splits } : null,
        settlements: allocs.map((a) => {
          const n = a.noteId ? notes.find((x) => x.id === a.noteId) : null;
          return {
            amount: d2(a.amount), kind: a.paymentId ? 'payment' : 'credit_note', number: a.payment?.number ?? n?.number ?? '', date: isoOf(a.payment?.date ?? n?.date ?? null),
            mode: a.payment?.mode ?? '', atSale: !!a.payment?.atSale, cancelled: !!(a.payment?.cancelledAt ?? n?.cancelledAt),
          };
        }),
        history: history.map((h) => ({ action: h.action, at: h.createdAt })),
      };
    });
  }

  /** A customer's unpaid dues (Receive payment, footer "Pre. Dues"). */
  dues(ctx: RequestContext, partyId: string, except?: string, skip?: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const L = await openDues(tx, partyId, { except, skip });
      return L.map((d) => ({ ...d, total: d.total.toFixed(2), balance: d.balance.toFixed(2) }));
    });
  }

  /** Advance (unused money) per receipt. */
  unused(tx: Tx, ids: string[]) {
    return unusedAmounts(tx, 'payment', ids);
  }
}

/**
 * Someone who may not change payments edits a bill's items only: the money already taken with it
 * must still be there, each mode for at least as much. Adding more is taking a payment, which they may.
 */
async function refuseIfPaymentLess(tx: Tx, docId: string, sent: { mode: string; amount: string }[]) {
  const old = await tx.payment.findMany({ where: { sourceId: docId, atSale: true, cancelledAt: null }, select: { splits: true } });
  const sum = (rows: { mode: string; amount: string }[], mode: string) => rows.filter((r) => r.mode === mode).reduce((a, r) => a.plus(money(r.amount)), money(0));
  const was = old.flatMap((p) => (Array.isArray(p.splits) ? (p.splits as { mode: string; amount: string }[]) : []));
  if (was.some((w) => sum(sent, w.mode).lt(sum(was, w.mode)))) throw new ForbiddenException({ message: 'The payment already taken on this bill can’t be changed. Ask the shop owner.', code: ASK_OWNER });
}

/** Why a quotation or challan already turned into an invoice can't be edited, and what to do instead. */
export function linkedToInvoice(d: { number: string; extra: unknown }) {
  const no = (d.extra as { invoiceNo?: string } | null)?.invoiceNo;
  return `${d.number} is already turned into ${no ? 'invoice ' + no : 'an invoice'}. Edit the invoice instead.`;
}

/** A party's state for place of supply: from the GSTIN, else the party's state. */
export function partyState(p: { gstin: string; stateCode: string }, fallback: string) {
  if (p.gstin && /^\d{2}/.test(p.gstin)) return p.gstin.slice(0, 2);
  return p.stateCode || fallback;
}

/** The invoice's journal lines; round off takes up any paisa so the entry always balances. */
export function invoiceLines(t: ReturnType<typeof saleTotals>, partyId: string | null): PostLine[] {
  const charges = t.chTr.plus(t.chLab).plus(t.chBank);
  const round = t.total.minus(t.taxable).minus(t.tax).minus(t.tcs).minus(charges);
  return [
    { account: 'receivable', partyId, debit: t.total },
    { account: 'sales', credit: t.taxable },
    { account: 'output_cgst', credit: t.cgst },
    { account: 'output_sgst', credit: t.sgst },
    { account: 'output_igst', credit: t.igst },
    { account: 'tcs_payable', credit: t.tcs },
    { account: 'charges_income', credit: charges },
    { account: 'round_off', credit: round },
  ];
}
