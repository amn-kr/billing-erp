import { Body, Controller, Get, HttpCode, Param, ParseUUIDPipe, Post, Put, Query } from '@nestjs/common';
import { advanceSchema, attendanceSchema, beatSchema, monthQuerySchema, rangeSchema, salarySchema, staffSchema, visitSchema, type AdvanceInput, type AttendanceInput, type BeatInput, type SalaryInput, type StaffInput, type VisitInput } from '@billing/shared';
import { Ctx, RequirePermission } from '../../common/decorators';
import { ZodPipe } from '../../common/zod.pipe';
import type { RequestContext } from '../../common/context';
import { NeedsPasscode } from '../settings/passcode.interceptor';
import { BeatsService } from './beats.service';
import { PayrollService } from './payroll.service';

/** Team setup: the overview, beats, attendance and payroll, and a salesman's own beat. */
@Controller()
export class TeamController {
  constructor(
    private readonly payroll: PayrollService,
    private readonly beats: BeatsService,
  ) {}

  @RequirePermission('team.view')
  @Get('team/overview')
  overview(@Ctx() ctx: RequestContext, @Query(new ZodPipe(rangeSchema)) q: { from: string; to: string }) {
    return this.beats.overview(ctx, q.from, q.to);
  }

  @RequirePermission('team.view')
  @Post('team/beats')
  addBeat(@Ctx() ctx: RequestContext, @Body(new ZodPipe(beatSchema)) body: BeatInput) {
    return this.beats.saveBeat(ctx, body);
  }

  @RequirePermission('team.view')
  @Put('team/beats/:id')
  editBeat(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(beatSchema)) body: BeatInput) {
    return this.beats.saveBeat(ctx, body, id);
  }

  @RequirePermission('team.view')
  @HttpCode(200)
  @Post('team/beats/:id/remove')
  removeBeat(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.beats.removeBeat(ctx, id);
  }

  @RequirePermission('payroll.manage')
  @Get('team/payroll')
  month(@Ctx() ctx: RequestContext, @Query(new ZodPipe(monthQuerySchema)) q: { month: string }) {
    return this.payroll.month(ctx, q.month);
  }

  @RequirePermission('payroll.manage')
  @Post('team/staff')
  addStaff(@Ctx() ctx: RequestContext, @Body(new ZodPipe(staffSchema)) body: StaffInput) {
    return this.payroll.saveStaff(ctx, body);
  }

  @RequirePermission('payroll.manage')
  @Put('team/staff/:id')
  editStaff(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(staffSchema)) body: StaffInput) {
    return this.payroll.saveStaff(ctx, body, id);
  }

  @RequirePermission('payroll.manage')
  @Get('team/attendance')
  attendance(@Ctx() ctx: RequestContext, @Query(new ZodPipe(rangeSchema)) q: { from: string; to: string }) {
    return this.payroll.attendance(ctx, q.from);
  }

  @RequirePermission('payroll.manage')
  @Get('team/attendance/month')
  attendanceMonth(@Ctx() ctx: RequestContext, @Query(new ZodPipe(monthQuerySchema)) q: { month: string }) {
    return this.payroll.attendanceMonth(ctx, q.month);
  }

  @RequirePermission('payroll.manage')
  @Put('team/attendance')
  mark(@Ctx() ctx: RequestContext, @Body(new ZodPipe(attendanceSchema)) body: AttendanceInput) {
    return this.payroll.mark(ctx, body);
  }

  @RequirePermission('payroll.manage')
  @Post('team/advances')
  advance(@Ctx() ctx: RequestContext, @Body(new ZodPipe(advanceSchema)) body: AdvanceInput) {
    return this.payroll.advance(ctx, body);
  }

  @RequirePermission('payroll.manage')
  @Post('team/salaries')
  pay(@Ctx() ctx: RequestContext, @Body(new ZodPipe(salarySchema)) body: SalaryInput) {
    return this.payroll.pay(ctx, body);
  }

  @RequirePermission('payroll.manage')
  @NeedsPasscode('cancel', 'staff_payment')
  @HttpCode(200)
  @Post('team/payments/:id/cancel')
  cancel(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.payroll.cancel(ctx, id);
  }

  @RequirePermission('beats.work')
  @Get('my-beat')
  mine(@Ctx() ctx: RequestContext) {
    return this.beats.mine(ctx);
  }

  @RequirePermission('beats.work')
  @Get('my-beat/history')
  history(@Ctx() ctx: RequestContext) {
    return this.beats.history(ctx);
  }

  @RequirePermission('beats.work')
  @HttpCode(200)
  @Post('my-beat/start')
  start(@Ctx() ctx: RequestContext) {
    return this.beats.clock(ctx, 'start');
  }

  @RequirePermission('beats.work')
  @HttpCode(200)
  @Post('my-beat/end')
  end(@Ctx() ctx: RequestContext) {
    return this.beats.clock(ctx, 'end');
  }

  @RequirePermission('beats.work')
  @Post('my-beat/visits')
  visit(@Ctx() ctx: RequestContext, @Body(new ZodPipe(visitSchema)) body: VisitInput) {
    return this.beats.visit(ctx, body);
  }
}
