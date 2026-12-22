import { Body, Controller, Get, HttpCode, Param, ParseUUIDPipe, Post, Put, Query } from '@nestjs/common';
import {
  cancelSchema, challanSchema, creditNoteSchema, receiptSchema, saleCostSchema, saleOrderSchema, saleSchema, splitReceiptSchema, decideSchema,
  type ChallanInput, type CreditNoteInput, type ReceiptInput, type SaleCostInput, type SaleInput, type SaleOrderInput, type SplitReceiptInput,
} from '@billing/shared';
import type { z } from 'zod';
import { Ctx, RequirePermission } from '../../common/decorators';
import { ZodPipe } from '../../common/zod.pipe';
import type { RequestContext } from '../../common/context';
import { SalesService } from './sales.service';
import { ReceiptsService } from './receipts.service';
import { OrdersService } from './orders.service';
import { ReceiptRequestsService } from './receipt-requests.service';
import { NeedsPasscode } from '../settings/passcode.interceptor';

/** A query value that is a uuid, else nothing. */
const uuid = (v?: string) => (v && /^[0-9a-f-]{36}$/i.test(v) ? v : undefined);

/** Sales: invoices, item-wise quotations, challans, sale orders, payments received, credit notes. */
@Controller()
export class SalesController {
  constructor(
    private readonly sales: SalesService,
    private readonly receipts: ReceiptsService,
    private readonly orders: OrdersService,
    private readonly requests: ReceiptRequestsService,
  ) {}

  @RequirePermission('sales.view')
  @Get('sales/price-history')
  priceHistory(@Ctx() ctx: RequestContext, @Query('item', ParseUUIDPipe) itemId: string, @Query('party') partyId?: string, @Query('name') cashName?: string, @Query('exclude') exclude?: string) {
    return this.sales.priceHistory(ctx, { itemId, partyId: uuid(partyId), cashName, exclude: uuid(exclude) });
  }

  @RequirePermission('sales.view', 'orders.create', 'receipts.request')
  @Get('sales/next-number')
  nextNumber(@Ctx() ctx: RequestContext, @Query('kind') kind = 'invoice', @Query('date') date?: string) {
    return this.sales.nextNumber(ctx, kind, date && /^\d{4}-\d{2}-\d{2}$/.test(date) ? date : undefined);
  }

  /** the cost of each line of the bill on screen, for its profit & loss pop-up (nothing is saved) */
  @RequirePermission('purchases.view')
  @Post('sales/cost')
  @HttpCode(200)
  cost(@Ctx() ctx: RequestContext, @Body(new ZodPipe(saleCostSchema)) body: SaleCostInput) {
    return this.sales.cost(ctx, body);
  }

  @RequirePermission('sales.view')
  @Get('sales')
  list(@Ctx() ctx: RequestContext, @Query('kind') kind = 'invoice') {
    return this.sales.list(ctx, ['invoice', 'quotation', 'challan'].includes(kind) ? kind : 'invoice');
  }

  @RequirePermission('sales.view')
  @Get('sales/:id')
  get(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.sales.get(ctx, id);
  }

  @RequirePermission('sales.view')
  @Get('sales/:id/returnable')
  returnable(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Query('except') except?: string) {
    return this.receipts.returnable(ctx, id, uuid(except));
  }

  @RequirePermission('sales.create')
  @Post('sales')
  create(@Ctx() ctx: RequestContext, @Body(new ZodPipe(saleSchema)) body: SaleInput) {
    return this.sales.save(ctx, body);
  }

  @RequirePermission('sales.create')
  @NeedsPasscode('edit', 'sale')
  @Put('sales/:id')
  update(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(saleSchema)) body: SaleInput) {
    return this.sales.save(ctx, body, id);
  }

  @RequirePermission('sales.cancel')
  @HttpCode(200)
  @NeedsPasscode('cancel', 'sale')
  @Post('sales/:id/cancel')
  cancel(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(cancelSchema)) body: z.infer<typeof cancelSchema>) {
    return this.sales.cancel(ctx, id, body.reason);
  }

  /** Delete an invoice, quotation, challan or credit note: undone like a cancel, then hidden from the lists (never erased). */
  @RequirePermission('sales.cancel')
  @HttpCode(200)
  @NeedsPasscode('delete', 'sale')
  @Post('sales/:id/delete')
  remove(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(cancelSchema)) body: z.infer<typeof cancelSchema>) {
    return this.sales.delete(ctx, id, body.reason);
  }

  @RequirePermission('sales.view', 'statement.view')
  @Get('parties/:id/dues')
  dues(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Query('except') except?: string, @Query('payment') payment?: string) {
    return this.sales.dues(ctx, id, uuid(except), uuid(payment));
  }

  @RequirePermission('sales.view')
  @Get('receipts')
  receiptList(@Ctx() ctx: RequestContext) {
    return this.receipts.receipts(ctx);
  }

  @RequirePermission('receipts.create')
  @Post('receipts')
  receive(@Ctx() ctx: RequestContext, @Body(new ZodPipe(receiptSchema)) body: ReceiptInput) {
    return this.receipts.receive(ctx, body);
  }

  @RequirePermission('sales.view')
  @Get('receipts/:id')
  receipt(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.receipts.receipt(ctx, id);
  }

  @RequirePermission('receipts.manage')
  @NeedsPasscode('edit', 'receipt')
  @Put('receipts/:id')
  editReceipt(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(receiptSchema)) body: ReceiptInput) {
    return this.receipts.editReceipt(ctx, id, body);
  }

  /** Delete a payment received: cancelled in the books, then hidden from the lists (never erased). */
  @RequirePermission('receipts.manage')
  @HttpCode(200)
  @NeedsPasscode('delete', 'receipt')
  @Post('receipts/:id/delete')
  removeReceipt(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(cancelSchema)) body: z.infer<typeof cancelSchema>) {
    return this.receipts.delete(ctx, id, body.reason);
  }

  @RequirePermission('sales.view')
  @Get('credit-notes')
  creditNotes(@Ctx() ctx: RequestContext) {
    return this.receipts.creditNotes(ctx);
  }

  @RequirePermission('sales.create')
  @Post('credit-notes')
  creditNote(@Ctx() ctx: RequestContext, @Body(new ZodPipe(creditNoteSchema)) body: CreditNoteInput) {
    return this.receipts.creditNote(ctx, body);
  }

  @RequirePermission('sales.view')
  @Get('credit-notes/:id')
  creditNoteDoc(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.receipts.creditNoteDoc(ctx, id);
  }

  @RequirePermission('sales.create')
  @NeedsPasscode('edit', 'credit_note')
  @Put('credit-notes/:id')
  editCreditNote(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(creditNoteSchema)) body: CreditNoteInput) {
    return this.receipts.editCreditNote(ctx, id, body);
  }

  @RequirePermission('sales.create')
  @Post('challans')
  challan(@Ctx() ctx: RequestContext, @Body(new ZodPipe(challanSchema)) body: ChallanInput) {
    return this.receipts.challan(ctx, body);
  }

  @RequirePermission('sales.create')
  @NeedsPasscode('edit', 'challan')
  @Put('challans/:id')
  editChallan(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(challanSchema)) body: ChallanInput) {
    return this.receipts.editChallan(ctx, id, body);
  }

  /* ───────── sale orders (no effect on stock or dues; cancel and delete go through sales/:id) ───────── */

  @RequirePermission('orders.view')
  @Get('sale-orders')
  orderList(@Ctx() ctx: RequestContext) {
    return this.orders.list(ctx);
  }

  @RequirePermission('orders.view')
  @Get('sale-orders/:id')
  order(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.orders.get(ctx, id);
  }

  @RequirePermission('orders.create')
  @Post('sale-orders')
  addOrder(@Ctx() ctx: RequestContext, @Body(new ZodPipe(saleOrderSchema)) body: SaleOrderInput) {
    return this.orders.save(ctx, body);
  }

  @RequirePermission('orders.create')
  @NeedsPasscode('edit', 'sale')
  @Put('sale-orders/:id')
  editOrder(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(saleOrderSchema)) body: SaleOrderInput) {
    return this.orders.save(ctx, body, id);
  }

  /* ───────── payments a salesman took, waiting for approval ───────── */

  @RequirePermission('receipts.manage', 'receipts.request')
  @Get('receipt-requests')
  requestList(@Ctx() ctx: RequestContext) {
    return this.requests.list(ctx);
  }

  @RequirePermission('receipts.request')
  @Post('receipt-requests')
  request(@Ctx() ctx: RequestContext, @Body(new ZodPipe(receiptSchema)) body: ReceiptInput) {
    return this.requests.create(ctx, body);
  }

  @RequirePermission('receipts.request')
  @Post('receipt-requests/split')
  requestSplit(@Ctx() ctx: RequestContext, @Body(new ZodPipe(splitReceiptSchema)) body: SplitReceiptInput) {
    return this.requests.createSplit(ctx, body);
  }

  /** Once, by the salesman who took it, after the owner allowed it */
  @RequirePermission('receipts.request')
  @Put('receipt-requests/:id')
  editRequest(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(receiptSchema)) body: ReceiptInput) {
    return this.requests.edit(ctx, id, body);
  }

  @RequirePermission('receipts.manage')
  @HttpCode(200)
  @Post('receipt-requests/:id/approve')
  approve(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.requests.approve(ctx, id);
  }

  @RequirePermission('receipts.manage')
  @HttpCode(200)
  @Post('receipt-requests/:id/reject')
  reject(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(decideSchema)) body: z.infer<typeof decideSchema>) {
    return this.requests.reject(ctx, id, body.note);
  }

  @RequirePermission('receipts.manage')
  @HttpCode(200)
  @Post('receipt-requests/:id/allow-edit')
  allowEdit(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.requests.allowEdit(ctx, id);
  }
}
