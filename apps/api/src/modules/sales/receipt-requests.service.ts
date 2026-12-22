import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { can, money, toDb, todayIst, type ReceiptInput, type SplitReceiptInput } from '@billing/shared';
import { Prisma } from '@prisma/client';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import { LedgerService } from '../../common/ledger.service';
import { NumberingService } from '../../common/numbering.service';
import type { RequestContext } from '../../common/context';
import { day, isoOf } from '../../common/lookups';
import { cancelPayment, cashBankFor } from './money-in';
import { ReceiptsService } from './receipts.service';

type Row = Prisma.ReceiptRequestGetPayload<{ include: { party: true; payment: true } }>;
type Alloc = { to: string; amount: string };

/**
 * Payments a salesman took (receipts.request): each gets its receipt number at once and waits here,
 * outside payments and the books, until the owner or a manager approves it. Approving writes it with
 * the same code as any payment received, under the same number.
 */
@Injectable()
export class ReceiptRequestsService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
    private readonly numbers: NumberingService,
    private readonly ledger: LedgerService,
    private readonly receipts: ReceiptsService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  /** Newest first. The owner and managers see everyone's; a salesman only their own. */
  list(ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const rows = await tx.receiptRequest.findMany({ where: can(ctx.permissions, 'receipts.manage') ? {} : { createdBy: ctx.userId }, include: { party: true, payment: true }, orderBy: [{ date: 'desc' }, { createdAt: 'desc' }] });
      const people = new Map((await tx.user.findMany({ where: { id: { in: [...new Set(rows.flatMap((r) => [r.createdBy, ...(r.decidedBy ? [r.decidedBy] : [])]))] } }, select: { id: true, name: true, email: true } })).map((u) => [u.id, u.name || u.email]));
      const bills = new Map((await tx.salesDocument.findMany({ where: { id: { in: [...new Set(rows.flatMap((r) => (r.allocations as unknown as Alloc[]).map((a) => a.to)).filter((id) => id !== 'opening'))] } }, select: { id: true, number: true } })).map((d) => [d.id, d.number]));
      return rows.map((r) => {
        // approved: what the books say now, if the owner changed or deleted it there
        const p = r.status === 'approved' && r.payment ? r.payment : r;
        return {
          id: r.id, number: r.number, date: isoOf(p.date), party: { id: r.party.id, name: r.party.name, phone: r.party.phone }, amount: toDb(p.amount.toString()), mode: p.mode, reference: p.reference, notes: p.notes,
          allocations: (r.allocations as unknown as Alloc[]).map((a) => ({ ...a, number: bills.get(a.to) ?? '' })), paymentId: r.paymentId, status: r.payment?.deletedAt && r.status === 'approved' ? 'deleted' : r.status, editAllowed: r.editAllowed, note: r.decideNote,
          by: people.get(r.createdBy) ?? '', mine: r.createdBy === ctx.userId, decidedBy: r.decidedBy ? people.get(r.decidedBy) ?? '' : '', decidedAt: r.decidedAt, createdAt: r.createdAt,
        };
      });
    });
  }

  private async checked(tx: Tx, input: ReceiptInput) {
    const party = await tx.party.findFirst({ where: { id: input.partyId, kind: { not: 'supplier' }, deletedAt: null } });
    if (!party) throw new BadRequestException({ message: 'Choose the customer.', field: 'partyId' });
    const amount = money(input.amount);
    if (!amount.gt(0)) throw new BadRequestException({ message: 'Enter the amount received.', field: 'amount' });
    if (input.mode === 'Cheque' && !input.ref.trim()) throw new BadRequestException({ message: 'Enter the cheque number.', field: 'ref' });
    const alloc = input.allocations.filter((a) => money(a.amount).gt(0));
    if (alloc.reduce((s, a) => s.plus(money(a.amount)), money(0)).gt(amount)) throw new BadRequestException({ message: 'The invoice amounts add up to more than the payment.' });
    return {
      party,
      data: {
        date: day(input.date), partyId: party.id, amount: amount.toFixed(2), mode: input.mode, accountId: await cashBankFor(tx, input.mode, input.accountId), reference: input.ref, notes: input.notes,
        allocations: alloc.map((a) => ({ to: a.to, amount: money(a.amount).toFixed(2) })) as Prisma.InputJsonValue,
      },
    };
  }

  create(ctx: RequestContext, input: ReceiptInput) {
    return this.db.scoped(this.scope(ctx), (tx) => this.add(tx, ctx, input));
  }

  /** Paid in two or three ways: one payment for each, all of them or none. */
  createSplit(ctx: RequestContext, input: SplitReceiptInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const payments = [];
      for (const p of input.payments) payments.push(await this.add(tx, ctx, p));
      return { payments };
    });
  }

  private async add(tx: Tx, ctx: RequestContext, input: ReceiptInput) {
    const { party, data } = await this.checked(tx, input);
    const number = await this.numbers.next(tx, ctx.businessId!, ctx.userId, 'receipt', input.date);
    const r = await tx.receiptRequest.create({ data: { ...data, businessId: ctx.businessId!, createdBy: ctx.userId, number } });
    await this.log(tx, ctx, 'create', r.id, undefined, r);
    return { id: r.id, number, amount: data.amount, partyName: party.name, pending: true };
  }

  /** One edit, only by the person who took it and only after "Allow edit". An approved one leaves the books until it is approved again. */
  edit(ctx: RequestContext, id: string, input: ReceiptInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.locked(tx, id);
      if (r.createdBy !== ctx.userId) throw new NotFoundException({ message: 'That payment was not found.' });
      if (!r.editAllowed) throw new BadRequestException({ message: `${r.number} can’t be changed. Ask the shop owner to allow it.` });
      const { party, data } = await this.checked(tx, input);
      if (r.status === 'approved' && r.payment) {
        const at = new Date();
        const why = await this.receipts.receiptLock(tx, r.payment, 'edit');
        if (why) throw new BadRequestException({ message: why });
        await cancelPayment(tx, this.ledger, { id: r.payment.id, userId: ctx.userId, date: todayIst(), at });
        await tx.payment.update({ where: { id: r.payment.id }, data: { deletedAt: at, deletedBy: ctx.userId, deleteReason: 'Changed by the salesman, waiting for approval' } });
      }
      const after = await tx.receiptRequest.update({ where: { id }, data: { ...data, status: 'pending', editAllowed: false, decidedAt: null, decidedBy: null, decideNote: '' } });
      await this.log(tx, ctx, 'update', id, r, after);
      return { id, number: r.number, amount: data.amount, partyName: party.name, pending: true };
    });
  }

  approve(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.locked(tx, id);
      if (r.status !== 'pending') throw new BadRequestException({ message: `${r.number} is already ${r.status}.` });
      const before = r.paymentId ? await tx.payment.findUniqueOrThrow({ where: { id: r.paymentId }, include: { allocations: true } }) : null;
      if (before) await tx.paymentAllocation.deleteMany({ where: { paymentId: before.id } });
      const out = await this.receipts.writeReceipt(tx, ctx, {
        partyId: r.partyId, date: isoOf(r.date)!, amount: r.amount.toString(), mode: r.mode as ReceiptInput['mode'], accountId: r.accountId, ref: r.reference, notes: r.notes, allocations: r.allocations as unknown as Alloc[],
      }, before, { number: r.number, createdBy: r.createdBy });
      const after = await tx.receiptRequest.update({ where: { id }, data: { status: 'approved', paymentId: out.id, editAllowed: false, decidedBy: ctx.userId, decidedAt: new Date(), decideNote: '' } });
      await this.log(tx, ctx, 'approve', id, r, after);
      return { id, number: r.number, status: 'approved' };
    });
  }

  reject(ctx: RequestContext, id: string, note: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.locked(tx, id);
      if (r.status !== 'pending') throw new BadRequestException({ message: `${r.number} is already ${r.status}.` });
      const after = await tx.receiptRequest.update({ where: { id }, data: { status: 'rejected', editAllowed: false, decidedBy: ctx.userId, decidedAt: new Date(), decideNote: note } });
      await this.log(tx, ctx, 'reject', id, r, after);
      return { id, number: r.number, status: 'rejected' };
    });
  }

  allowEdit(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.locked(tx, id);
      if (r.status === 'approved' && r.payment) {
        if (r.payment.deletedAt || r.payment.cancelledAt) throw new BadRequestException({ message: `${r.number} is deleted. It can’t be changed.` });
        const why = await this.receipts.receiptLock(tx, r.payment, 'edit');
        if (why) throw new BadRequestException({ message: why });
      }
      const after = await tx.receiptRequest.update({ where: { id }, data: { editAllowed: true } });
      await this.log(tx, ctx, 'allow_edit', id, r, after);
      return { id, number: r.number, editAllowed: true };
    });
  }

  /** The request, held until this change is saved: two people pressing Approve together write one payment. */
  private async locked(tx: Tx, id: string): Promise<Row> {
    await tx.$queryRaw`SELECT id FROM receipt_requests WHERE id = ${id}::uuid FOR UPDATE`;
    const r = await tx.receiptRequest.findFirst({ where: { id }, include: { party: true, payment: true } });
    if (!r) throw new NotFoundException({ message: 'That payment was not found.' });
    return r;
  }

  private log(tx: Tx, ctx: RequestContext, action: 'create' | 'update' | 'approve' | 'reject' | 'allow_edit', entityId: string, before: unknown, after: unknown) {
    return this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action, entity: 'receipt_request', entityId, before, after, ip: ctx.ip });
  }
}
