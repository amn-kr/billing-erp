import { Body, Controller, Get, HttpCode, Param, ParseUUIDPipe, Post, Put, Query } from '@nestjs/common';
import { advanceSchema, attendanceSchema, beatSchema, monthQuerySchema, noPaymentSchema, rangeSchema, salarySchema, shiftRejectSchema, shiftSchema, staffSchema, visitSchema, type AdvanceInput, type AttendanceInput, type BeatInput, type NoPaymentInput, type SalaryInput, type ShiftInput, type StaffInput, type VisitInput } from '@billing/shared';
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

  /* ───────── customers a salesman asks to move to another beat ───────── */

  @RequirePermission('team.view')
  @Get('team/shifts')
  shifts(@Ctx() ctx: RequestContext) {
    return this.beats.shifts(ctx);
  }

  @RequirePermission('team.view')
  @HttpCode(200)
  @Post('team/shifts/:id/approve')
  approveShift(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.beats.approveShift(ctx, id);
  }

  @RequirePermission('team.view')
  @HttpCode(200)
  @Post('team/shifts/:id/reject')
  rejectShift(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string, @Body(new ZodPipe(shiftRejectSchema)) body: { note: string }) {
    return this.beats.rejectShift(ctx, id, body.note);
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

  @RequirePermission('beats.work')
  @Post('my-beat/no-payments')
  noPayment(@Ctx() ctx: RequestContext, @Body(new ZodPipe(noPaymentSchema)) body: NoPaymentInput) {
    return this.beats.noPayment(ctx, body);
  }

  @RequirePermission('beats.work')
  @Get('my-beat/all')
  all(@Ctx() ctx: RequestContext) {
    return this.beats.all(ctx);
  }

  @RequirePermission('beats.work')
  @Get('my-beat/shifts')
  myShifts(@Ctx() ctx: RequestContext) {
    return this.beats.myShifts(ctx);
  }

  @RequirePermission('beats.work')
  @Post('my-beat/shifts')
  askShift(@Ctx() ctx: RequestContext, @Body(new ZodPipe(shiftSchema)) body: ShiftInput) {
    return this.beats.askShift(ctx, body);
  }

  @RequirePermission('beats.work')
  @HttpCode(200)
  @Post('my-beat/shifts/:id/withdraw')
  withdrawShift(@Ctx() ctx: RequestContext, @Param('id', ParseUUIDPipe) id: string) {
    return this.beats.withdrawShift(ctx, id);
  }
}
