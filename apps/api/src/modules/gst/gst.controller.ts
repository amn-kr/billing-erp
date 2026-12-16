import { Body, Controller, Get, HttpCode, Param, ParseUUIDPipe, Patch, Post, Query } from '@nestjs/common';
import { UQC_CODES } from '@billing/shared';
import { z } from 'zod';
import { Ctx, RequirePermission } from '../../common/decorators';
import { ZodPipe } from '../../common/zod.pipe';
import type { RequestContext } from '../../common/context';
import { GstService } from './gst.service';

const month = z.string().regex(/^20\d{2}-(0[1-9]|1[0-2])$/, 'Choose a month.');
const filedSchema = z.object({ month: month.nullable() });
const unitSchema = z.object({ uqc: z.string().refine((v) => UQC_CODES.includes(v), 'Choose a unit from the list.') });

@Controller('gst')
export class GstController {
  constructor(private readonly gst: GstService) {}

  @RequirePermission('reports.view')
  @Get('check')
  check(@Ctx() ctx: RequestContext, @Query('month', new ZodPipe(month)) m: string) {
    return this.gst.check(ctx, m);
  }

  @RequirePermission('reports.view')
  @Get('gstr1')
  gstr1(@Ctx() ctx: RequestContext, @Query('month', new ZodPipe(month)) m: string) {
    return this.gst.gstr1(ctx, m);
  }

  @RequirePermission('reports.view')
  @Get('gstr3b')
  gstr3b(@Ctx() ctx: RequestContext, @Query('month', new ZodPipe(month)) m: string) {
    return this.gst.gstr3b(ctx, m);
  }

  @RequirePermission('settings.manage')
  @HttpCode(200)
  @Post('filed')
  filed(@Ctx() ctx: RequestContext, @Body(new ZodPipe(filedSchema)) body: z.infer<typeof filedSchema>) {
    return this.gst.setFiled(ctx, body.month);
  }

  @RequirePermission('masters.manage')
  @Patch('units/:id')
  unit(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(unitSchema)) body: z.infer<typeof unitSchema>) {
    return this.gst.setUnit(ctx, id, body.uqc);
  }
}
