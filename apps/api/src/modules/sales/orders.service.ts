import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { can, listPrice, loosePrice, money, saleExtraSchema, toDb, type PriceRule, type SaleOrderInput } from '@billing/shared';
import { DbService, type Tx } from '../../common/db.service';
import type { RequestContext } from '../../common/context';
import { linePackSize, SalesService } from './sales.service';

/**
 * Sale orders: what a customer asked for. They change neither stock nor dues; the invoice made from
 * one does. Saved by the same code as a bill, so an order's total is exactly what its bill will say.
 */
@Injectable()
export class OrdersService {
  constructor(
    private readonly db: DbService,
    private readonly sales: SalesService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  /** Someone who doesn't see the shop's sales (a salesman) sees only the orders they took. */
  private onlyMine(ctx: RequestContext) {
    return can(ctx.permissions, 'sales.view') ? {} : { createdBy: ctx.userId };
  }

  async list(ctx: RequestContext) {
    return this.sales.list(ctx, 'order', this.onlyMine(ctx));
  }

  async get(ctx: RequestContext, id: string) {
    await this.db.scoped(this.scope(ctx), async (tx) => {
      if (!(await tx.salesDocument.findFirst({ where: { id, kind: 'order', deletedAt: null, ...this.onlyMine(ctx) }, select: { id: true } }))) throw new NotFoundException({ message: 'That sale order was not found.' });
    });
    return this.sales.get(ctx, id);
  }

  save(ctx: RequestContext, input: SaleOrderInput, id?: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const party = await tx.party.findFirst({ where: { id: input.partyId, kind: { not: 'supplier' }, deletedAt: null } });
      if (!party) throw new BadRequestException({ message: 'Choose the customer.', field: 'partyId' });
      const rows = input.lines.filter((l) => money(l.qty).gt(0));
      if (!rows.length) throw new BadRequestException({ message: 'Add at least one item with a quantity.', field: 'lines' });
      const items = new Map((await tx.item.findMany({ where: { id: { in: rows.map((l) => l.itemId) } }, include: { unit: true, packUnit: true } })).map((i) => [i.id, i]));
      // an edited order keeps the rates it was taken at; a new line gets today's
      const old = id ? await tx.salesDocumentLine.findMany({ where: { documentId: id } }) : [];
      const rate = await this.rates(tx, party.groupId);
      const lines = rows.map((l) => {
        const it = items.get(l.itemId);
        if (!it) throw new BadRequestException({ message: 'One of those items was not found.', field: 'lines' });
        const packSize = linePackSize(it, l.unit);
        const unit = packSize ? it.packUnit!.code : it.unit?.code ?? '';
        const was = old.find((o) => o.itemId === it.id && o.unit === unit);
        const full = rate(it);
        return {
          itemId: it.id, name: it.name, hsn: it.hsn, qty: l.qty, unit, discPct: was?.discPct.toString() ?? '0', gstRate: was?.gstRate.toString() ?? it.gstRate.toString(), basePrice: null,
          price: was?.price.toString() ?? (it.packSize && !packSize ? loosePrice(full, it.packSize.toString()).toFixed(2) : full),
        };
      });
      return this.sales.saveIn(tx, ctx, {
        kind: 'order', number: '', date: input.date, mode: 'credit', partyId: party.id, cashName: '', cashPhone: '', billName: '', placeOfSupply: '', pricesInclTax: true, roundOff: true,
        billDiscPct: null, billDiscAmt: null, transport: '0', labour: '0', bankCharge: '0', lines, payments: [], notes: input.note, extra: saleExtraSchema.parse({}), referrerId: null,
        fromQuotationIds: [], fromChallanId: null, fromOrderId: null, confirmOverLimit: false,
      }, id);
    });
  }

  /** An item's price for one customer group, as the sale editor picks it: the group's price list, else the default one, else the sale price. */
  private async rates(tx: Tx, groupId: string | null) {
    const lists = await tx.priceList.findMany({ where: { archivedAt: null, active: true }, include: { rules: true }, orderBy: [{ isDefault: 'desc' }, { createdAt: 'asc' }] });
    const list = lists.find((l) => !l.isDefault && groupId && l.rules.some((r) => r.partyGroupId === groupId)) ?? lists.find((l) => l.isDefault);
    const fixed = new Map(list ? (await tx.itemPrice.findMany({ where: { priceListId: list.id } })).map((p) => [p.itemId, p.price.toString()]) : []);
    return (it: { id: string; salePrice: { toString(): string }; purchasePrice: { toString(): string } }): string =>
      toDb(list ? listPrice(list.rule as PriceRule, list.value.toString(), list.roundTo.toString(), { sale: it.salePrice.toString(), purchase: it.purchasePrice.toString() }, fixed.get(it.id)) : it.salePrice.toString());
  }
}
