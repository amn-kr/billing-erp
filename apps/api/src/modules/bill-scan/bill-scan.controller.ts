import { Body, Controller, Get, HttpCode, Post } from '@nestjs/common';
import { Throttle } from '@nestjs/throttler';
import { billScanSchema, type ScanReply, type ScanStatus } from '@billing/shared';
import type { z } from 'zod';
import type { RequestContext } from '../../common/context';
import { Ctx, RequirePermission } from '../../common/decorators';
import { ZodPipe } from '../../common/zod.pipe';
import { BillScanService } from './bill-scan.service';

/** Fill a purchase bill from a photo or PDF. Reads only: the bill is saved by POST /purchases, after a person checked it. */
@RequirePermission('purchases.manage')
@Controller('bill-scans')
export class BillScanController {
  constructor(private readonly scans: BillScanService) {}

  /** Whether this shop can read bills, and how many it has read this month. */
  @Get()
  status(@Ctx() ctx: RequestContext): Promise<ScanStatus> {
    return this.scans.status(ctx);
  }

  @Throttle({ default: { limit: 10, ttl: 60_000 } })
  @HttpCode(200)
  @Post()
  read(@Ctx() ctx: RequestContext, @Body(new ZodPipe(billScanSchema)) body: z.output<typeof billScanSchema>): Promise<ScanReply> {
    return this.scans.read(ctx, body.files, body.better);
  }
}
