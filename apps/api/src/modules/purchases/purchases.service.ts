import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { Prisma, type Payment, type PurchaseDocument } from '@prisma/client';
import { PURCHASE_KIND, billTotalTooLow, formatInr2, isInterState, looseCost, money, payPartsUpTo, purchaseTotals, stockQtyOf, taxClassOf, toDb, todayIst, type BatchRow, type Money, type PaymentOutInput, type PurchaseInput } from '@billing/shared';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import { NumberingService } from '../../common/numbering.service';
import { LedgerService, type PostLine } from '../../common/ledger.service';
import type { RequestContext } from '../../common/context';
import { day, isoOf } from '../../common/lookups';
import { refuseIfFiled } from '../../common/gst-lock';
import { booksOf, linePackSize } from '../sales/sales.service';
import { refuseIfSoldSince, reverseStock } from '../sales/stock-back';
import { cancelPayment, cancelPendingCheques, cashBankFor } from '../sales/money-in';
import { reconciledIn, reconciledMessage, refuseIfReconciled, refuseTypedNumber, repostPayment } from '../../common/editing';
import { billBalances, settledElsewhere, usedOut } from './dues';
import { refreshPurchasePrices } from '../stock/stock-value';
import { batchesOn, batchRows, mrpOn, refuseIfBatchShort, refuseOverBatch, resolveBatch } from '../stock/batches';
import { ALREADY_DELETED, deleteMark } from '../../common/deleting';

const DOC_TYPE = { bill: 'bill', order: 'purchase_order', debit_note: 'debit_note' } as const;
const d2 = (v: { toString(): string } | null | undefined) => (v === null || v === undefined ? null : toDb(v.toString()));
const q3 = (v: { toString(): string }) => money(v.toString()).toDecimalPlaces(3).toFixed(3);
type PKind = keyof typeof PURCHASE_KIND;
/** A saved bill, order or debit note being edited, with what payments out and debit notes settle on it. */
type Before = Prisma.PurchaseDocumentGetPayload<{ include: { lines: true; party: { select: { name: true } } } }> & { settled: { amount: Money; numbers: string[] } };
const fmt = (v: Money) => v.toDecimalPlaces(3).toNumber().toLocaleString('en-IN', { maximumFractionDigits: 3 });


/** A payment's cheque already cleared or bounced (its own entry stays, so the payment can't change), or null. */
async function chequeDone(tx: Tx, paymentId: string) {
  return tx.cheque.findFirst({ where: { paymentId, status: { in: ['cleared', 'bounced'] } } });
}

/**
 * Purchases (prototype savePE / puApply / pySave): bills bring stock in and add to what you owe
 * the supplier; orders change nothing until converted; debit notes send stock back and reduce a
 * bill; payments made settle bills (the rest is an advance). Nothing is erased: a delete is a cancel
 * that also hides the record from the lists (common/deleting.ts).
 */
@Injectable()
export class PurchasesService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
    private readonly numbers: NumberingService,
    private readonly ledger: LedgerService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  nextNumber(ctx: RequestContext, kind: string, date?: string) {
    const docType = kind === 'payment' ? 'payment' : DOC_TYPE[kind as keyof typeof DOC_TYPE];
    if (!docType) throw new BadRequestException({ message: 'Unknown document type.' });
    return this.db.scoped(this.scope(ctx), async (tx) => ({ number: await this.numbers.peek(tx, ctx.businessId!, ctx.userId, docType, date ?? todayIst()) }));
  }

  /* ───────── bills, orders, debit notes ───────── */

  save(ctx: RequestContext, input: PurchaseInput) {
    return this.db.scoped(this.scope(ctx), (tx) => this.saveIn(tx, ctx, input));
  }

  /**
   * Save inside a transaction. `legacy` is for documents brought from the old app's backup: the
   * number is kept as its old id, an order keeps its status, and a return is not refused for stock
   * (the old app already allowed it).
   */
  saveIn(tx: Tx, ctx: RequestContext, input: PurchaseInput, legacy?: { status?: 'open' | 'received' | 'cancelled' }) {
    return this.writeDoc(tx, ctx, input, legacy, null);
  }

  /**
   * Edit a bill, order or debit note: its effects are undone the way Cancel undoes them (stock goes
   * back, its entry in the books and what a debit note set against a bill stop counting), then it is
   * written again with the same code as a new one, under the same number. Money paid with a bill is
   * written again too, under the same payment numbers. All or nothing.
   */
  edit(ctx: RequestContext, id: string, input: PurchaseInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.purchaseDocument.findFirst({ where: { id }, include: { lines: { orderBy: { position: 'asc' } }, party: { select: { name: true } } } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      const what = PURCHASE_KIND[d.kind as PKind].toLowerCase();
      if (input.kind !== d.kind) throw new BadRequestException({ message: `${d.number} is a ${what}. It can’t be changed into another kind of document.` });
      const why = await this.docLock(tx, d);
      if (why) throw new BadRequestException({ message: why });
      // a saved document keeps its number for good; the supplier's own bill number can change
      if (input.number.trim() && input.number.trim() !== d.number)
        throw new BadRequestException({ message: `The number of a saved ${what} can’t be changed. It stays ${d.number}.`, field: 'number' });
      const settled = d.kind === 'bill' ? await settledElsewhere(tx, d.id) : { amount: money(0), numbers: [] };
      if (d.kind === 'bill' && input.partyId !== d.partyId) {
        const dn = await tx.purchaseDocument.findFirst({ where: { kind: 'debit_note', sourceId: d.id, cancelledAt: null }, select: { number: true } });
        const linked = [...new Set([...settled.numbers, ...(dn ? [dn.number] : [])])];
        if (linked.length)
          throw new BadRequestException({ message: `${linked.join(', ')} ${linked.length > 1 ? 'are' : 'is'} set against ${d.number} for ${d.party.name}. The supplier of this bill can’t be changed.`, field: 'partyId' });
      }
      if (d.kind !== 'order') await reverseStock(tx, { businessId: ctx.businessId!, userId: ctx.userId }, d.id, isoOf(d.date)!, `Edited ${d.number}`, 'purchase_document');
      if (d.kind === 'debit_note') await tx.paymentAllocation.deleteMany({ where: { noteId: d.id } });
      await tx.purchaseDocumentLine.deleteMany({ where: { documentId: d.id } });
      const out = await this.writeDoc(tx, ctx, input, undefined, { ...d, settled });
      if (d.kind === 'bill') await refuseIfBatchShort(tx, d.lines.map((l) => l.batchId), d.number);
      return out;
    });
  }

  /**
   * Why a bill, order or debit note can't be edited, or '' when it can: a cancelled one stays as it
   * was, and an order already turned into a bill is changed on the bill.
   */
  private async docLock(tx: Tx, d: { id: string; kind: string; number: string; status: string; cancelledAt: Date | null }) {
    if (d.cancelledAt) return `${d.number} is cancelled. It can’t be changed.`;
    if (d.kind === 'order') {
      const b = await tx.purchaseDocument.findFirst({ where: { kind: 'bill', sourceId: d.id, cancelledAt: null }, select: { number: true } });
      if (b || d.status === 'received') return `${d.number} is already turned into ${b ? 'bill ' + b.number : 'a bill'}. Edit the bill instead.`;
    }
    return '';
  }

  /** A new bill, order or debit note, or an edited one (`before`: its old stock, lines and debit-note settlement are already undone). */
  private async writeDoc(tx: Tx, ctx: RequestContext, input: PurchaseInput, legacy: { status?: 'open' | 'received' | 'cancelled' } | undefined, before: Before | null) {
    const businessId = ctx.businessId!;
    const k = input.kind;
    // an edit may keep a supplier archived since
    const party = await tx.party.findFirst({ where: { id: input.partyId, ...(before?.partyId !== input.partyId && { archivedAt: null }) }, include: { addresses: { where: { kind: 'billing' } } } });
    if (!party) throw new BadRequestException({ message: 'Choose the supplier.', field: 'partyId' });
    if (!input.lines.length) throw new BadRequestException({ message: 'Add at least one item.' });
    const items = new Map((await tx.item.findMany({ where: { id: { in: input.lines.map((l) => l.itemId) } }, include: { unit: { select: { code: true } }, packUnit: { select: { code: true } } } })).map((i) => [i.id, { ...i, unitCode: i.unit?.code ?? '' }]));
    // Settings › Items › MRP and Pack: a line in the item's pack unit moves that many packs' worth of stock
    const packOf = (l: (typeof input.lines)[number]) => linePackSize(items.get(l.itemId)!, l.unit);
    const stockOf = (l: (typeof input.lines)[number]) => stockQtyOf(l.qty, packOf(l));
    const unknown = input.lines.find((l) => !items.has(l.itemId));
    if (unknown) throw new BadRequestException({ message: `“${unknown.name}” isn’t in your items. Pick it from the list or add it as a new item.` });
    const bad = input.lines.find((l) => !money(l.qty).gt(0));
    if (bad) throw new BadRequestException({ message: `Enter a quantity for “${bad.name || items.get(bad.itemId)!.name}”.` });
    if (k !== 'order' && input.lines.some((l) => !money(l.rate).gt(0))) throw new BadRequestException({ message: 'Enter a rate for every item.' });
    const docType = DOC_TYPE[k];
    // a new document's number always comes from the series (owner, 18 Nov 2026); old-data imports keep theirs
    if (!before && !legacy) refuseTypedNumber(input.number);
    let number = before?.number ?? input.number.trim();
    if (!before && number && (await tx.purchaseDocument.findFirst({ where: { kind: k, number } }))) throw new BadRequestException({ message: `Number ${number} is already used.`, field: 'number' });
    // returning goods: no more than is in stock (prototype); an edited note's own goods are already back
    if (k === 'debit_note' && !legacy) {
      const st = new Map((await tx.stockMovement.groupBy({ by: ['itemId'], where: { itemId: { in: input.lines.map((l) => l.itemId) } }, _sum: { qty: true } })).map((r) => [r.itemId, money(r._sum.qty?.toString() ?? 0)]));
      for (const l of input.lines) {
        const it = items.get(l.itemId)!;
        if (it.kind === 'service') continue;
        const s = st.get(it.id) ?? money(0);
        if (s.lt(stockOf(l))) throw new BadRequestException({ message: `Only ${fmt(s)} ${it.unitCode} of “${it.name}” in stock to return.` });
      }
    }
    /* batch and expiry (Settings › Items › Batch No.): a tracked item's batch on a bill, and what a debit note takes out of */
    const lineBatch = new Map<number, string | null>();
    if (k !== 'order' && !legacy && (await batchesOn(tx, businessId))) {
      const showMrp = await mrpOn(tx, businessId);
      const billLines = k === 'debit_note' && input.againstId ? await tx.purchaseDocumentLine.findMany({ where: { documentId: input.againstId, batchId: { not: null } }, select: { itemId: true, batchId: true } }) : [];
      const rows = new Map<string, BatchRow[]>();
      const taken = new Map<string, Money>();
      for (const [i, l] of input.lines.entries()) {
        const it = items.get(l.itemId)!;
        if (it.kind === 'service' || !it.trackBatch) continue;
        if (k === 'bill') {
          if (!l.batchNo) throw new BadRequestException({ message: `Enter the batch no. for “${it.name}”.`, field: 'batchNo' });
          lineBatch.set(i, await resolveBatch(tx, { businessId, userId: ctx.userId, ip: ctx.ip }, this.audit, it, { batchNo: l.batchNo, mfg: l.mfg, expiry: l.expiry, mrp: showMrp ? l.batchMrp : null }));
          continue;
        }
        const id = l.batchId ?? billLines.find((b) => b.itemId === it.id)?.batchId ?? null;
        if (!rows.has(it.id)) rows.set(it.id, (await batchRows(tx, it)).rows);
        const key = `${it.id}|${id}`;
        const want = (taken.get(key) ?? money(0)).plus(stockOf(l));
        taken.set(key, want);
        refuseOverBatch(rows.get(it.id)!, id, want, it.name, 'in stock to return');
        lineBatch.set(i, id);
      }
    }
    const books = await booksOf(tx, businessId);
    if (k !== 'order' && !legacy) await refuseIfFiled(tx, businessId, [input.date, before?.date]);
    const supState = party.gstin && /^\d{2}/.test(party.gstin) ? party.gstin.slice(0, 2) : party.stateCode || books.state;
    const inter = books.mode === 'gst' && isInterState(books.state, supState, party.gstType);
    const against = k === 'debit_note' && input.againstId ? await tx.purchaseDocument.findFirst({ where: { id: input.againstId, kind: 'bill', partyId: party.id, cancelledAt: null } }) : null;
    // an edit that doesn't send these keeps what was saved; goods returned follow their bill
    const gstOn = books.mode === 'gst';
    const chargeGst = gstOn && (input.chargeGst ?? before?.chargeGst ?? false);
    const reverseCharge = gstOn && (k === 'debit_note' ? (against ? against.reverseCharge : before?.reverseCharge ?? false) : (input.reverseCharge ?? before?.reverseCharge ?? false));
    const t = purchaseTotals({
      mode: books.mode, incl: input.pricesInclTax, inter, chGst: chargeGst, rcm: reverseCharge,
      lines: input.lines.map((l) => ({ qty: l.qty, price: l.rate, disc: l.discPct, gst: books.mode === 'gst' ? l.gstRate : 0 })),
      bdiscP: input.billDiscPct, bdisc: input.billDiscPct ? null : input.billDiscAmt, chTr: input.transport, chLab: input.labour, roundOff: input.roundOff,
    });
    if (before?.kind === 'bill' && billTotalTooLow(t.total, before.settled.amount))
      throw new BadRequestException({ message: `₹${formatInr2(before.settled.amount)} is already paid on ${before.number} (${before.settled.numbers.join(', ')}). The bill total can’t be less than that. Change those payments or debit notes first.` });
    if (!before) {
      if (!number) number = await this.numbers.next(tx, businessId, ctx.userId, docType, input.date);
      else await this.numbers.claim(tx, businessId, ctx.userId, docType, input.date, number);
    }
    if (k === 'debit_note' && input.againstId && !against && !legacy)
      throw new BadRequestException({ message: 'That bill is cancelled or is from another supplier. Choose the bill again.', field: 'againstId' });
    const head = {
      supplierRef: input.supplierRef, supplierDate: k === 'bill' ? (input.supplierDate === undefined ? before?.supplierDate ?? null : input.supplierDate ? day(input.supplierDate) : null) : null, date: day(input.date),
      dueDate: k === 'debit_note' ? null : day(input.dueDate ?? input.date), partyId: party.id, taxMode: books.mode, pricesInclTax: input.pricesInclTax, interState: inter, partyGstin: party.gstin, partyGstType: party.gstType, chargeGst, reverseCharge, roundOff: input.roundOff,
      billDiscPct: d2(input.billDiscPct), billDiscAmt: input.billDiscPct ? null : d2(input.billDiscAmt), transport: toDb(input.transport), labour: toDb(input.labour),
      itemsTotal: t.items.toFixed(2), billDiscount: t.bdisc.toFixed(2), taxable: t.taxable.toFixed(2), tax: t.tax.toFixed(2), cgst: t.cgst.toFixed(2), sgst: t.sgst.toFixed(2), igst: t.igst.toFixed(2),
      roundAmount: t.round.toFixed(2), total: t.total.toFixed(2), notes: input.notes, reason: k === 'debit_note' ? input.reason : '',
      // an edited bill stays linked to the order it came from
      sourceId: k === 'bill' ? (before ? before.sourceId : input.fromOrderId ?? null) : k === 'debit_note' ? against?.id ?? null : null,
    };
    const doc = before
      ? await tx.purchaseDocument.update({ where: { id: before.id }, data: head })
      : await tx.purchaseDocument.create({
        data: {
          ...head, businessId, createdBy: ctx.userId, kind: k, number, status: 'open',
          ...(legacy && { legacyId: number, ...(k === 'order' && legacy.status && { status: legacy.status, ...(legacy.status === 'cancelled' && { cancelledAt: new Date(), cancelledBy: ctx.userId, cancelReason: 'Cancelled in the old app' }) }) }),
        },
      });
    await tx.purchaseDocumentLine.createMany({
      data: input.lines.map((l, i) => ({
        businessId, documentId: doc.id, position: i, itemId: l.itemId, name: l.name || items.get(l.itemId)!.name, hsn: l.hsn, qty: l.qty, unit: l.unit || items.get(l.itemId)!.unitCode, packSize: packOf(l),
        rate: toDb(l.rate), discPct: l.discPct, gstRate: books.mode === 'gst' ? l.gstRate : '0', taxClass: gstOn ? taxClassOf(l.gstRate, items.get(l.itemId)!.taxClass) : null, taxable: t.rows[i]!.tv.toFixed(2), tax: t.rows[i]!.tx.toFixed(2), amount: t.rows[i]!.amt.toFixed(2),
        againstId: against?.id ?? null, batchId: lineBatch.get(i) ?? null,
      })),
    });

    let priceChanges = 0;
    const paidWith: { mode: string; amount: string; ref: string }[] = [];
    if (k !== 'order') {
      /* stock: in on a bill (at the taxable value per unit), out on a debit note */
      const godown = await tx.godown.findFirstOrThrow({ where: { isDefault: true, archivedAt: null } });
      const goods = input.lines.map((l, i) => ({ l, i, it: items.get(l.itemId)! })).filter((x) => x.it.kind !== 'service');
      if (goods.length)
        await tx.stockMovement.createMany({
          data: goods.map(({ l, i, it }) => ({
            businessId, createdBy: ctx.userId, sourceType: 'purchase_document', sourceId: doc.id, itemId: it.id, godownId: godown.id, date: day(input.date),
            qty: (k === 'bill' ? stockOf(l) : stockOf(l).neg()).toFixed(3), rate: t.rows[i]!.tv.div(stockOf(l)).toDecimalPlaces(2).toFixed(2), ...(packOf(l) && { unitCost: looseCost(t.rows[i]!.tv, stockOf(l)).toFixed(6) }), kind: k === 'bill' ? 'purchase' : 'purchase_return', note: number, batchId: lineBatch.get(i) ?? null,
          })),
        });
      /* the books (an edit replaces the old entry) */
      const charges = money(input.transport).plus(money(input.labour));
      const sign = k === 'bill' ? 1 : -1;
      const lines: PostLine[] = [
        { account: 'payable', partyId: party.id, credit: k === 'bill' ? t.total : undefined, debit: k === 'bill' ? undefined : t.total },
        { account: k === 'bill' ? 'purchases' : 'purchase_returns', ...(sign > 0 ? { debit: t.taxable } : { credit: t.taxable }) },
        { account: 'input_cgst', ...(sign > 0 ? { debit: t.cgst } : { credit: t.cgst }) },
        { account: 'input_sgst', ...(sign > 0 ? { debit: t.sgst } : { credit: t.sgst }) },
        { account: 'input_igst', ...(sign > 0 ? { debit: t.igst } : { credit: t.igst }) },
        // reverse charge: the shop owes this GST to the government, and claims it as input credit above
        ...(reverseCharge ? [{ account: 'rcm_payable', ...(sign > 0 ? { credit: t.tax } : { debit: t.tax }) }] : []),
        { account: 'charges_expense', ...(sign > 0 ? { debit: charges } : { credit: charges }) },
        { account: 'round_off', ...(sign > 0 ? { debit: t.round } : { credit: t.round }) },
      ];
      await this.ledger.repost(tx, { businessId, userId: ctx.userId }, { date: input.date, sourceType: 'purchase_document', sourceId: doc.id, number, narration: `${k === 'bill' ? 'Purchase' : 'Debit note'} ${number} · ${party.name}`, lines });

      if (k === 'bill') {
        /* paid with the bill: one payment made per part (prototype savePE); an edit reuses the old payments and their numbers */
        const parts = payPartsUpTo(input.payments, t.total.minus(before?.settled.amount ?? 0));
        const old = before ? await tx.payment.findMany({ where: { direction: 'out', atSale: true, sourceId: doc.id, cancelledAt: null }, orderBy: [{ createdAt: 'asc' }, { number: 'asc' }] }) : [];
        for (const [i, p] of parts.entries()) {
          await this.payOutIn(tx, ctx, { partyId: party.id, partyName: party.name, date: input.date, amount: p.amt, mode: p.mode, accountId: p.accountId, ref: p.ref, notes: '', alloc: [{ billId: doc.id, amount: p.amt }], atBill: doc.id, prev: old[i] });
          paidWith.push({ mode: p.mode, amount: p.amt.toFixed(2), ref: p.ref });
        }
        for (const p of old.slice(parts.length)) {
          const c = await chequeDone(tx, p.id);
          if (c) throw new BadRequestException({ message: `Cheque ${c.chequeNo} paid with ${number} is already ${c.status}. Undo it on the Cheques page first.` });
          await refuseIfReconciled(tx, p.id);
          await cancelPayment(tx, this.ledger, { id: p.id, userId: ctx.userId, date: todayIst() });
          await this.audit.log(tx, { businessId, userId: ctx.userId, action: 'cancel', entity: 'payment', entityId: p.id, before: p, after: { reason: `Removed when ${number} was edited` }, ip: ctx.ip });
        }
        /* the items' purchase prices are automatic: the newest bill's rate (owner's rule, Oct 2026), with history */
        priceChanges = await refreshPurchasePrices(tx, { businessId, userId: ctx.userId }, [...input.lines.map((l) => l.itemId), ...(before?.lines.map((l) => l.itemId) ?? [])], `Purchase bill ${number}${before ? ' (edited)' : ''}`, { history: !legacy });
        if (input.fromOrderId && !before) await tx.purchaseDocument.updateMany({ where: { id: input.fromOrderId, kind: 'order', status: 'open' }, data: { status: 'received' } });
      }
      /* a debit note against a bill reduces what is owed on it; the rest is credit with the supplier */
      if (k === 'debit_note' && against) {
        const bal = (await billBalances(tx, [against.id])).get(against.id) ?? money(0);
        const use = bal.lt(t.total) ? bal : t.total;
        if (use.gt(0)) await tx.paymentAllocation.create({ data: { businessId, kind: 'document', partyId: party.id, noteId: doc.id, purchaseDocumentId: against.id, amount: use.toFixed(2) } });
      }
    }
    if (before) {
      const { settled: _s, party: _p, ...was } = before;
      const after = await tx.purchaseDocument.findUniqueOrThrow({ where: { id: doc.id }, include: { lines: { orderBy: { position: 'asc' } } } });
      await this.audit.log(tx, { businessId, userId: ctx.userId, action: 'update', entity: 'purchase_document', entityId: doc.id, before: was, after: { ...after, ...(k === 'bill' && { paidWith }) }, ip: ctx.ip });
    } else await this.audit.log(tx, { businessId, userId: ctx.userId, action: 'create', entity: 'purchase_document', entityId: doc.id, after: { ...doc, lines: input.lines }, ip: ctx.ip });
    return { id: doc.id, number, kind: k, total: t.total.toFixed(2), priceChanges };
  }

  /** Cancel a bill, order or debit note: the record stays; stock and the books are put back. */
  cancel(ctx: RequestContext, id: string, reason: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.purchaseDocument.findFirst({ where: { id } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      if (d.deletedAt) throw new BadRequestException({ message: ALREADY_DELETED });
      if (d.cancelledAt) throw new BadRequestException({ message: 'Already cancelled' });
      return this.cancelIn(tx, ctx, d, reason, new Date());
    });
  }

  /**
   * Undoes a document's effects and marks it cancelled; a delete runs the same steps first. A bill
   * whose goods were sold since is refused. Money paid on a bill stays with the supplier as an
   * advance (its settlements no longer count): `movedToAdvance` says how much.
   */
  private async cancelIn(tx: Tx, ctx: RequestContext, d: PurchaseDocument, reason: string, at: Date) {
    const today = todayIst();
    let movedToAdvance = money(0);
    if (d.kind !== 'order') await refuseIfFiled(tx, d.businessId, [d.date]);
    if (d.kind === 'bill') {
      await refuseIfSoldSince(tx, d.id, d.number, 'purchase_document');
      movedToAdvance = money(d.total.toString()).minus((await billBalances(tx, [d.id])).get(d.id) ?? 0);
    }
    if (d.kind !== 'order') {
      await this.ledger.cancel(tx, 'purchase_document', d.id);
      await reverseStock(tx, { businessId: ctx.businessId!, userId: ctx.userId }, d.id, today, `Cancelled ${d.number}`, 'purchase_document');
      if (d.kind === 'bill') await refuseIfBatchShort(tx, (await tx.purchaseDocumentLine.findMany({ where: { documentId: d.id }, select: { batchId: true } })).map((l) => l.batchId), d.number);
    }
    // money paid against a cancelled bill stays with the supplier as an advance (its allocations no longer count)
    await tx.purchaseDocument.update({ where: { id: d.id }, data: { cancelledAt: at, cancelledBy: ctx.userId, cancelReason: reason, ...(d.kind === 'order' && { status: 'cancelled' }) } });
    if (d.kind === 'bill') {
      const lines = await tx.purchaseDocumentLine.findMany({ where: { documentId: d.id }, select: { itemId: true } });
      await refreshPurchasePrices(tx, { businessId: ctx.businessId!, userId: ctx.userId }, lines.map((l) => l.itemId), `Purchase bill ${d.number} cancelled`);
    }
    await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'cancel', entity: 'purchase_document', entityId: d.id, before: d, after: { reason, movedToAdvance: movedToAdvance.toFixed(2) }, ip: ctx.ip });
    return { id: d.id, number: d.number, movedToAdvance: movedToAdvance.toFixed(2) };
  }

  /**
   * Delete a bill or debit note (common/deleting.ts): the same steps as cancel, then hidden from the
   * lists and kept for good. One cancelled earlier has nothing left to undo: it is only marked deleted.
   */
  delete(ctx: RequestContext, id: string, reason: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.purchaseDocument.findFirst({ where: { id } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      if (d.kind === 'order') throw new BadRequestException({ message: 'A purchase order is cancelled, not deleted.' });
      if (d.deletedAt) throw new BadRequestException({ message: ALREADY_DELETED });
      // a cancelled one too: the return also counts cancelled numbers
      await refuseIfFiled(tx, d.businessId, [d.date]);
      const at = new Date();
      const r = d.cancelledAt ? { movedToAdvance: '0.00' } : await this.cancelIn(tx, ctx, d, reason, at);
      await tx.purchaseDocument.update({ where: { id }, data: deleteMark(ctx, reason, at) });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'delete', entity: 'purchase_document', entityId: id, before: d, after: { reason, wasCancelled: !!d.cancelledAt, movedToAdvance: r.movedToAdvance }, ip: ctx.ip });
      return { id, number: d.number, movedToAdvance: r.movedToAdvance };
    });
  }

  /* ───────── payments made ───────── */

  payOut(ctx: RequestContext, input: PaymentOutInput) {
    return this.db.scoped(this.scope(ctx), (tx) => this.writePayOut(tx, ctx, input, null));
  }

  /**
   * Edit a payment made: what it settled and its cheque (if still waiting) are undone, then it is
   * written again with the same code as a new one, under the same number. All or nothing.
   */
  editPayOut(ctx: RequestContext, id: string, input: PaymentOutInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const p = await tx.payment.findFirst({ where: { id, direction: 'out' } });
      if (!p) throw new NotFoundException({ message: 'That payment was not found.' });
      if (p.deletedAt) throw new BadRequestException({ message: `${p.number} is deleted. It can’t be changed.` });
      if (p.cancelledAt) throw new BadRequestException({ message: `${p.number} is cancelled. It can’t be changed.` });
      const why = await this.payOutLock(tx, p, 'edit');
      if (why) throw new BadRequestException({ message: why });
      return this.writePayOut(tx, ctx, input, p);
    });
  }

  /**
   * Delete a payment made (common/deleting.ts, as a payment received): cancelled, then hidden from
   * the lists and kept for good. What it settled is owed again; a cheque still waiting is cancelled.
   */
  deletePayOut(ctx: RequestContext, id: string, reason: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const p = await tx.payment.findFirst({ where: { id, direction: 'out' } });
      if (!p) throw new NotFoundException({ message: 'That payment was not found.' });
      if (p.deletedAt) throw new BadRequestException({ message: ALREADY_DELETED });
      const why = await this.payOutLock(tx, p, 'delete');
      if (why) throw new BadRequestException({ message: why });
      const at = new Date();
      if (!p.cancelledAt) await cancelPayment(tx, this.ledger, { id, userId: ctx.userId, date: todayIst(), at });
      await tx.payment.update({ where: { id }, data: deleteMark(ctx, reason, at) });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'delete', entity: 'payment', entityId: id, before: p, after: { reason, wasCancelled: !!p.cancelledAt }, ip: ctx.ip });
      return { id, number: p.number, amount: toDb(p.amount.toString()) };
    });
  }

  /** A payment made for the edit window: what it settled, and why it can't be edited (if so). */
  payment(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const p = await tx.payment.findFirst({ where: { id, direction: 'out', deletedAt: null }, include: { allocations: true } });
      if (!p) throw new NotFoundException({ message: 'That payment was not found.' });
      return {
        id: p.id, number: p.number, date: isoOf(p.date), partyId: p.partyId, amount: toDb(p.amount.toString()), mode: p.mode, accountId: p.accountId, ref: p.reference, notes: p.notes, cancelled: !!p.cancelledAt,
        allocations: p.allocations.flatMap((a) => (a.purchaseDocumentId ? [{ to: a.purchaseDocumentId, amount: toDb(a.amount.toString()) }] : [])),
        locked: p.cancelledAt ? `${p.number} is cancelled. It can’t be changed.` : await this.payOutLock(tx, p, 'edit'),
      };
    });
  }

  /**
   * Why a payment made can't be edited or deleted here, or '' when it can: money paid with a bill belongs to that bill
   * (once the bill is cancelled or deleted it is an advance like any other), a cleared or bounced cheque has its own
   * entry, and an entry ticked in Reconciliation must stay as it is.
   */
  private async payOutLock(tx: Tx, p: { id: string; atSale: boolean; sourceId: string | null }, verb: 'edit' | 'delete') {
    const b = p.atSale && p.sourceId ? await tx.purchaseDocument.findFirst({ where: { id: p.sourceId }, select: { number: true, cancelledAt: true } }) : null;
    if (p.atSale && !b?.cancelledAt) return `This payment was made with ${b?.number ?? 'a purchase bill'}. ${verb === 'edit' ? 'Edit the bill instead.' : 'Delete the bill instead.'}`;
    const c = await chequeDone(tx, p.id);
    if (c) return `Cheque ${c.chequeNo} on this payment is already ${c.status}. Undo it on the Cheques page first.`;
    const bank = await reconciledIn(tx, 'payment', p.id);
    return bank ? reconciledMessage(bank) : '';
  }

  /** A new payment made, or an edited one (`prev`). */
  private async writePayOut(tx: Tx, ctx: RequestContext, input: PaymentOutInput, prev: Payment | null) {
    const party = await tx.party.findFirst({ where: { id: input.partyId, ...(prev?.partyId !== input.partyId && { archivedAt: null }) } });
    if (!party) throw new BadRequestException({ message: 'Choose the supplier.', field: 'partyId' });
    const amt = money(input.amount);
    if (!amt.gt(0)) throw new BadRequestException({ message: 'Enter the amount paid.', field: 'amount' });
    if (input.mode === 'Cheque' && !input.ref.trim()) throw new BadRequestException({ message: 'Enter the cheque number.', field: 'ref' });
    const ids = input.allocations.filter((a) => money(a.amount).gt(0)).map((a) => a.to);
    // an edited payment's own settlements don't count against the bills it pays again
    const bal = await billBalances(tx, ids, prev?.id);
    const bills = new Map((await tx.purchaseDocument.findMany({ where: { id: { in: ids }, kind: 'bill', partyId: party.id, cancelledAt: null } })).map((b) => [b.id, b]));
    const alloc = input.allocations
      .filter((a) => money(a.amount).gt(0) && bills.has(a.to))
      .map((a) => { const b = bal.get(a.to) ?? money(0); const v = money(a.amount); return { billId: a.to, amount: v.lt(b) ? v : b }; })
      .filter((a) => a.amount.gt(0));
    if (alloc.reduce((s, a) => s.plus(a.amount), money(0)).gt(amt.plus(0.009))) throw new BadRequestException({ message: 'The bill amounts add up to more than the payment.' });
    return this.payOutIn(tx, ctx, { partyId: party.id, partyName: party.name, date: input.date, amount: amt, mode: input.mode, accountId: input.accountId, ref: input.ref.trim(), notes: input.notes, alloc, atBill: null, prev: prev ?? undefined });
  }

  /**
   * Record a payment made inside a transaction; `legacyNo` keeps the old app's number (import).
   * `prev` writes an existing payment again under its own number (an edit): what it settled is
   * replaced and a cheque still waiting is replaced. A cleared or bounced cheque stays, so such a
   * payment can only be written again unchanged.
   */
  async payOutIn(tx: Tx, ctx: RequestContext, o: { partyId: string; partyName: string; date: string; amount: Money; mode: string; accountId?: string | null; ref: string; notes: string; alloc: { billId: string; amount: Money }[]; atBill: string | null; legacyNo?: string; prev?: Payment }) {
    const businessId = ctx.businessId!;
    const prev = o.prev ?? null;
    const number = prev?.number ?? o.legacyNo ?? (await this.numbers.next(tx, businessId, ctx.userId, 'payment', o.date));
    if (o.legacyNo && !prev) await this.numbers.claim(tx, businessId, ctx.userId, 'payment', o.date, o.legacyNo);
    let keepCheque = false;
    let was: unknown;
    if (prev) {
      const c = await chequeDone(tx, prev.id);
      if (c) {
        const same = prev.mode === o.mode && prev.reference === o.ref && prev.partyId === o.partyId && money(prev.amount.toString()).eq(o.amount);
        if (!same) throw new BadRequestException({ message: `Cheque ${c.chequeNo} on ${prev.number} is already ${c.status}. Undo it on the Cheques page first.` });
        keepCheque = true;
      } else await cancelPendingCheques(tx, prev.id, todayIst(), `Replaced when ${prev.number} was edited`);
      const old = await tx.paymentAllocation.findMany({ where: { paymentId: prev.id } });
      was = { ...prev, alloc: old.map((a) => ({ billId: a.purchaseDocumentId, amount: toDb(a.amount.toString()) })) };
      await tx.paymentAllocation.deleteMany({ where: { paymentId: prev.id } });
    }
    const accountId = await cashBankFor(tx, o.mode, o.accountId);
    const data = {
      date: day(o.date), partyId: o.partyId, amount: o.amount.toFixed(2), mode: o.mode, accountId, reference: o.ref, notes: o.notes,
      splits: [{ mode: o.mode, amount: o.amount.toFixed(2), ref: o.ref, accountId }] as Prisma.InputJsonValue,
    };
    const p = prev
      ? await tx.payment.update({ where: { id: prev.id }, data })
      : await tx.payment.create({ data: { ...data, businessId, createdBy: ctx.userId, direction: 'out', number, atSale: !!o.atBill, sourceId: o.atBill, ...(o.legacyNo && { legacyId: o.legacyNo }) } });
    if (o.alloc.length) await tx.paymentAllocation.createMany({ data: o.alloc.map((a) => ({ businessId, kind: 'document', partyId: o.partyId, paymentId: p.id, purchaseDocumentId: a.billId, amount: a.amount.toFixed(2) })) });
    if (o.mode === 'Cheque' && !keepCheque) await tx.cheque.create({ data: { businessId, createdBy: ctx.userId, direction: 'issued', chequeNo: o.ref, chequeDate: day(o.date), amount: o.amount.toFixed(2), partyId: o.partyId, paymentId: p.id } });
    await repostPayment(tx, this.ledger, { businessId, userId: ctx.userId }, {
      date: o.date, sourceType: 'payment', sourceId: p.id, number, narration: `Paid ${o.partyName}`,
      lines: [{ account: 'payable', partyId: o.partyId, debit: o.amount }, { account: accountId ? 'cb:' + accountId : 'cheques_issued', credit: o.amount, memo: `${o.mode}${o.ref ? ' · ' + o.ref : ''}` }],
    });
    const after = { ...p, alloc: o.alloc.map((a) => ({ billId: a.billId, amount: a.amount.toFixed(2) })) };
    await this.audit.log(tx, { businessId, userId: ctx.userId, action: prev ? 'update' : 'create', entity: 'payment', entityId: p.id, ...(prev && { before: was }), after, ip: ctx.ip });
    return { id: p.id, number, amount: o.amount.toFixed(2) };
  }

  /* ───────── reading ───────── */

  list(ctx: RequestContext, kind: 'bill' | 'order' | 'debit_note') {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const docs = await tx.purchaseDocument.findMany({
        where: { kind, deletedAt: null }, include: { party: { select: { id: true, name: true, gstin: true } }, lines: { select: { qty: true, packSize: true } } },
        orderBy: [{ date: 'desc' }, { number: 'desc' }],
      });
      const bal = kind === 'bill' ? await billBalances(tx, docs.map((d) => d.id)) : new Map<string, Money>();
      // a debit note's credit not set against a bill (prototype: the note's own balance)
      const noteUsed = kind === 'debit_note' ? await usedOut(tx, 'note', docs.map((d) => d.id)) : new Map<string, Money>();
      const refs = new Map((await tx.purchaseDocument.findMany({ where: { id: { in: docs.flatMap((d) => (d.sourceId ? [d.sourceId] : [])) } }, select: { id: true, number: true } })).map((x) => [x.id, x.number]));
      const billsFromOrders = kind === 'order' ? new Map((await tx.purchaseDocument.findMany({ where: { kind: 'bill', sourceId: { in: docs.map((d) => d.id) }, cancelledAt: null }, select: { sourceId: true, number: true } })).map((b) => [b.sourceId!, b.number])) : new Map<string, string>();
      return docs.map((d) => {
        const total = money(d.total.toString());
        const b = kind === 'bill' ? (bal.get(d.id) ?? money(0)) : kind === 'debit_note' && !d.cancelledAt ? total.minus(noteUsed.get(d.id) ?? 0) : money(0);
        return {
          id: d.id, kind: d.kind, number: d.number, supplierRef: d.supplierRef, date: isoOf(d.date), dueDate: isoOf(d.dueDate), party: d.party, partyName: d.party.name,
          total: total.toFixed(2), paid: kind === 'bill' && !d.cancelledAt ? total.minus(b).toFixed(2) : '0.00', balance: b.toFixed(2),
          items: d.lines.length, qty: q3(d.lines.reduce((a, l) => a.plus(stockQtyOf(l.qty.toString(), l.packSize?.toString())), money(0))),
          status: d.status, cancelled: !!d.cancelledAt, reason: d.reason, against: d.sourceId && kind === 'debit_note' ? refs.get(d.sourceId) ?? '' : '',
          fromOrder: d.sourceId && kind === 'bill' ? refs.get(d.sourceId) ?? '' : '', bill: billsFromOrders.get(d.id) ?? '', reverseCharge: d.reverseCharge, legacy: !!d.legacyId,
        };
      });
    });
  }

  get(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const d = await tx.purchaseDocument.findFirst({ where: { id }, include: { party: true, lines: { orderBy: { position: 'asc' } } } });
      if (!d) throw new NotFoundException({ message: 'That document was not found.' });
      const bal = d.kind === 'bill' ? (await billBalances(tx, [d.id])).get(d.id) ?? money(0) : money(0);
      const allocs = await tx.paymentAllocation.findMany({ where: { purchaseDocumentId: d.id }, include: { payment: true } });
      const notes = new Map((await tx.purchaseDocument.findMany({ where: { id: { in: allocs.flatMap((a) => (a.noteId ? [a.noteId] : [])) } } })).map((n) => [n.id, n]));
      const src = d.sourceId ? await tx.purchaseDocument.findFirst({ where: { id: d.sourceId }, select: { number: true } }) : null;
      const settled = d.kind === 'bill' ? await settledElsewhere(tx, d.id) : null;
      const lineBatches = new Map((await tx.batch.findMany({ where: { id: { in: d.lines.flatMap((l) => (l.batchId ? [l.batchId] : [])) } } })).map((b) => [b.id, b]));
      const batchOf = (id: string | null) => { const b = id ? lineBatches.get(id) : undefined; return { batchId: id, batchNo: b?.batchNo ?? '', mfg: isoOf(b?.mfgDate ?? null), expiry: isoOf(b?.expiryDate ?? null), batchMrp: b?.mrp ? b.mrp.toFixed(2) : null }; };
      return {
        id: d.id, kind: d.kind, number: d.number, supplierRef: d.supplierRef, supplierDate: isoOf(d.supplierDate), chargeGst: d.chargeGst, reverseCharge: d.reverseCharge, date: isoOf(d.date), dueDate: isoOf(d.dueDate),
        party: { id: d.party.id, name: d.party.name, gstin: d.party.gstin, gstType: d.party.gstType, phone: d.party.phone }, taxMode: d.taxMode, pricesInclTax: d.pricesInclTax, interState: d.interState, roundOff: d.roundOff,
        billDiscPct: d2(d.billDiscPct), billDiscAmt: d2(d.billDiscAmt), transport: d2(d.transport), labour: d2(d.labour),
        itemsTotal: d2(d.itemsTotal), billDiscount: d2(d.billDiscount), taxable: d2(d.taxable), tax: d2(d.tax), cgst: d2(d.cgst), sgst: d2(d.sgst), igst: d2(d.igst), roundAmount: d2(d.roundAmount), total: d2(d.total),
        balance: bal.toFixed(2), status: d.status, notes: d.notes, reason: d.reason, cancelled: !!d.cancelledAt, source: src?.number ?? '', sourceId: d.sourceId,
        // for the edit window: why it can't be edited, and what the total can't go below
        locked: await this.docLock(tx, d), settledElsewhere: settled ? settled.amount.toFixed(2) : '0.00',
        lines: d.lines.map((l) => ({ ...batchOf(l.batchId), id: l.id, itemId: l.itemId, name: l.name, hsn: l.hsn, qty: q3(l.qty), unit: l.unit, packSize: l.packSize ? q3(l.packSize) : null, rate: d2(l.rate), discPct: l.discPct.toString(), gstRate: l.gstRate.toString(), taxable: d2(l.taxable), tax: d2(l.tax), amount: d2(l.amount) })),
        settlements: allocs
          .filter((a) => (a.payment ? !a.payment.cancelledAt : !notes.get(a.noteId!)?.cancelledAt))
          .map((a) => ({
            kind: a.payment ? 'payment' : 'debit_note', number: a.payment?.number ?? notes.get(a.noteId!)?.number ?? '', date: isoOf(a.payment?.date ?? notes.get(a.noteId!)?.date ?? null), mode: a.payment?.mode ?? '', amount: d2(a.amount),
            ref: a.payment?.reference ?? '', accountId: a.payment?.accountId ?? null, atBill: !!a.payment && a.payment.atSale && a.payment.sourceId === d.id,
          })),
      };
    });
  }

  payments(ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const pays = await tx.payment.findMany({ where: { direction: 'out', deletedAt: null }, include: { party: { select: { id: true, name: true } }, allocations: true }, orderBy: [{ date: 'desc' }, { number: 'desc' }] });
      const used = await usedOut(tx, 'payment', pays.map((p) => p.id));
      const bills = new Map((await tx.purchaseDocument.findMany({ where: { id: { in: pays.flatMap((p) => [...p.allocations.flatMap((a) => (a.purchaseDocumentId ? [a.purchaseDocumentId] : [])), ...(p.atSale && p.sourceId ? [p.sourceId] : [])]) } }, select: { id: true, number: true, cancelledAt: true } })).map((b) => [b.id, b]));
      return pays.map((p) => {
        const amt = money(p.amount.toString());
        return {
          id: p.id, number: p.number, date: isoOf(p.date), party: p.party, partyName: p.party?.name ?? '', mode: p.mode, ref: p.reference, amount: amt.toFixed(2), cancelled: !!p.cancelledAt,
          bills: p.allocations.flatMap((a) => { const b = a.purchaseDocumentId ? bills.get(a.purchaseDocumentId) : null; return b && !b.cancelledAt ? [{ number: b.number, amount: d2(a.amount) }] : []; }),
          unused: p.cancelledAt ? '0.00' : amt.minus(used.get(p.id) ?? 0).toFixed(2), legacy: !!p.legacyId,
          // paid with a bill still live (a cancelled or deleted bill's payment is an advance like any other)
          atBill: p.atSale && !!p.sourceId && !bills.get(p.sourceId)?.cancelledAt,
        };
      });
    });
  }

  /** The last rates this supplier billed an item at, newest first (prototype phHist 'Purchase'). */
  priceHistory(ctx: RequestContext, q: { itemId: string; partyId: string; exclude?: string }) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const rows = await tx.purchaseDocumentLine.findMany({
        where: { itemId: q.itemId, document: { kind: 'bill', partyId: q.partyId, cancelledAt: null, ...(q.exclude && { id: { not: q.exclude } }) } },
        include: { document: { select: { number: true, date: true } } },
        orderBy: [{ document: { date: 'desc' } }, { document: { createdAt: 'desc' } }],
        take: 5,
      });
      return rows.map((l) => ({ date: isoOf(l.document.date), number: l.document.number, qty: l.qty.toString(), price: l.rate.toFixed(2), discPct: l.discPct.toString() }));
    });
  }

  /** A supplier's unpaid bills, oldest first (prototype payBills); `skip`: as if that payment had not paid them (its edit window). */
  unpaid(ctx: RequestContext, partyId: string, skip?: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const docs = await tx.purchaseDocument.findMany({ where: { kind: 'bill', partyId, cancelledAt: null }, orderBy: [{ date: 'asc' }, { createdAt: 'asc' }] });
      const bal = await billBalances(tx, docs.map((d) => d.id), skip);
      return docs.flatMap((d) => { const b = bal.get(d.id) ?? money(0); return b.gt(0) ? [{ id: d.id, number: d.number, date: isoOf(d.date), dueDate: isoOf(d.dueDate), total: d2(d.total), balance: b.toFixed(2) }] : []; });
    });
  }
}
