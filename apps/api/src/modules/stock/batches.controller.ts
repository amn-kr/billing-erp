import { BadRequestException, Body, ConflictException, Controller, Get, NotFoundException, Param, ParseUUIDPipe, Patch, Query } from '@nestjs/common';
import { batchEditSchema, todayIst, type BatchEditInput } from '@billing/shared';
import { Ctx, RequirePermission } from '../../common/decorators';
import { AuditService } from '../../common/audit.service';
import { DbService } from '../../common/db.service';
import type { RequestContext } from '../../common/context';
import { seesCost } from '../../common/access';
import { day } from '../../common/lookups';
import { ZodPipe } from '../../common/zod.pipe';
import { batchDates, batchesOn, batchMrp, batchRows, batchRowsOf, expiryOn, mfgOn, mrpOn } from './batches';
import { batchSales, expiryReport } from './expiry';

/** Settings › Items › Batch No.: an item's stock by batch, and correcting a batch's no. or dates. */
/** Each batch's purchase rate and value, only for someone who sees purchases. */
const noCost = (s: Awaited<ReturnType<typeof batchRows>>, ctx: RequestContext) => (seesCost(ctx) ? s : { ...s, rows: s.rows.map((r) => ({ ...r, rate: '0.00', value: '0.00' })) });

@Controller()
export class BatchesController {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  @RequirePermission('masters.view')
  @Get('items/:id/batches')
  list(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const item = await tx.item.findFirst({ where: { id }, select: { id: true, purchasePrice: true, packSize: true } });
      if (!item) throw new NotFoundException({ message: 'That item was not found.' });
      return (await batchesOn(tx, ctx.businessId!)) ? noCost(await batchRows(tx, item), ctx) : { rows: [], shortQty: '0.000' };
    });
  }

  /** The sale editor: every tracked item's stock by batch, by item id. */
  @RequirePermission('masters.view')
  @Get('batches')
  all(@Ctx() ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      if (!(await batchesOn(tx, ctx.businessId!))) return {};
      const items = await tx.item.findMany({ where: { trackBatch: true, archivedAt: null, kind: { not: 'service' } }, select: { id: true, purchasePrice: true, packSize: true } });
      return Object.fromEntries([...(await batchRowsOf(tx, items))].map(([id, s]) => [id, noCost(s, ctx).rows]));
    });
  }

  /** Reports › Expiry Report and the alert on Home. */
  @RequirePermission('reports.view')
  @Get('reports/expiry')
  expiry(@Ctx() ctx: RequestContext, @Query('today') today?: string) {
    const on = today && /^\d{4}-\d{2}-\d{2}$/.test(today) ? today : todayIst();
    return this.db.scoped(this.scope(ctx), async (tx) => ((await expiryOn(tx, ctx.businessId!)) ? expiryReport(tx, on) : { writtenOff: '0.00', rows: [] }));
  }

  /** Reports › Batch Wise Sales And Profit. */
  @RequirePermission('reports.view')
  @Get('reports/batch-sales')
  sales(@Ctx() ctx: RequestContext, @Query('from') from?: string, @Query('to') to?: string) {
    const iso = /^\d{4}-\d{2}-\d{2}$/;
    if (!from || !to || !iso.test(from) || !iso.test(to)) throw new BadRequestException({ message: 'Choose a period.' });
    return this.db.scoped(this.scope(ctx), async (tx) => ((await batchesOn(tx, ctx.businessId!)) ? batchSales(tx, from, to) : []));
  }

  /** Reports › Item Batch Report: every batch with stock, earliest expiry first; stock without a batch last. */
  @RequirePermission('reports.view')
  @Get('reports/batches')
  report(@Ctx() ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      if (!(await batchesOn(tx, ctx.businessId!))) return [];
      const items = await tx.item.findMany({ where: { kind: { not: 'service' }, deletedAt: null, OR: [{ trackBatch: true }, { batches: { some: {} } }] }, select: { id: true, name: true, code: true, purchasePrice: true, packSize: true, packUnit: { select: { code: true } }, unit: { select: { code: true } } } });
      const stock = await batchRowsOf(tx, items);
      const rows = items.flatMap((i) => stock.get(i.id)!.rows.map((r) => ({ ...r, itemId: i.id, item: i.name, code: i.code, unit: i.unit?.code ?? '', packUnit: i.packUnit?.code ?? '', packSize: i.packSize?.toFixed(3) ?? null })));
      const rank = (r: { id: string | null; expiry: string | null }) => (r.expiry ? 0 : r.id ? 1 : 2);
      return rows.sort((a, b) => rank(a) - rank(b) || (a.expiry ?? '').localeCompare(b.expiry ?? '') || a.item.localeCompare(b.item) || a.no.localeCompare(b.no));
    });
  }

  @RequirePermission('masters.manage')
  @Patch('batches/:id')
  edit(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(batchEditSchema)) body: BatchEditInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      if (!(await batchesOn(tx, ctx.businessId!))) throw new BadRequestException({ message: 'Batch No. is turned off for this shop.' });
      const before = await tx.batch.findFirst({ where: { id } });
      if (!before) throw new NotFoundException({ message: 'That batch was not found.' });
      // a date whose box is turned off isn't on the window: what is saved stays
      const useExp = await expiryOn(tx, ctx.businessId!), useMfg = await mfgOn(tx, ctx.businessId!);
      const { mfg, expiry } = batchDates({ ...body, ...(!useExp && { expiry: null }), ...(!useMfg && { mfg: null }) });
      const same = await tx.batch.findFirst({ where: { itemId: before.itemId, id: { not: id }, batchNo: { equals: body.batchNo, mode: 'insensitive' } } });
      if (same) throw new ConflictException({ message: `This item already has a batch ${same.batchNo}.`, field: 'batchNo' });
      const showMrp = await mrpOn(tx, ctx.businessId!);
      const after = await tx.batch.update({ where: { id }, data: { batchNo: body.batchNo, ...(useMfg && { mfgDate: mfg ? day(mfg) : null }), ...(useExp && { expiryDate: expiry ? day(expiry) : null }), ...(showMrp && body.mrp !== undefined && { mrp: batchMrp(body.mrp) }) } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'update', entity: 'batch', entityId: id, before, after, ip: ctx.ip });
      return { id };
    });
  }
}
