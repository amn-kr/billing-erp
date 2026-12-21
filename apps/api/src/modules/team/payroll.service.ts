import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { BOOK_EXPENSE_CATEGORY, ROLE_LABELS, formatLongDate, money, monthEnd, monthStart, salaryFor, sum, todayIst, type AdvanceInput, type AttendanceInput, type AttendanceMonthRow, type AttendanceRow, type Mark, type PayrollRow, type RoleKey, type SalaryInput, type StaffInput, type StaffRow } from '@billing/shared';
import type { Prisma } from '@prisma/client';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import type { RequestContext } from '../../common/context';
import { day, isoOf } from '../../common/lookups';
import { ExpensesService } from '../expenses/expenses.service';

type Staff = Prisma.StaffGetPayload<object>;
type Pay = Prisma.StaffPaymentGetPayload<{ include: { expense: { select: { number: true; cancelledAt: true } } } }>;
const WITH = { expense: { select: { number: true, cancelledAt: true } } } as const;
const fix = (v: { toString(): string }) => money(v.toString()).toFixed(2);
/** Cancelled here, or its expense was cancelled on the Expenses page. */
const live = (p: Pay) => !p.cancelledAt && !p.expense?.cancelledAt;

/** The role of everyone with a login, by user id. */
export const rolesByUser = async (tx: Tx, businessId: string) =>
  new Map((await tx.membership.findMany({ where: { businessId, status: 'active' }, include: { role: true } })).map((m) => [m.userId, m.role.key as RoleKey]));

/**
 * Team setup › Payroll: attendance, salaries and advances. What is paid is saved as an expense under
 * "Salary & wages", so it comes out of the cash or bank book like any other.
 */
@Injectable()
export class PayrollService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
    private readonly expenses: ExpensesService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  private row(s: Staff, roles: Map<string, RoleKey>): StaffRow {
    return { id: s.id, name: s.name, phone: s.phone, job: s.job, role: (s.userId && roles.get(s.userId)) || null, login: !!s.userId, salary: fix(s.salary), target: fix(s.target), joinedOn: isoOf(s.joinedOn)!, leftOn: isoOf(s.leftOn) };
  }

  private async staff(tx: Tx, id: string, lock = false) {
    if (lock) await tx.$queryRaw`SELECT id FROM staff WHERE id = ${id}::uuid FOR UPDATE`;
    const s = await tx.staff.findFirst({ where: { id } });
    if (!s) throw new NotFoundException({ message: 'That person was not found.' });
    return s;
  }

  /** What was advanced and not yet cut from a salary. */
  private owed(ps: Pay[]) {
    const L = ps.filter(live);
    const left = sum(L.filter((p) => p.kind === 'advance').map((p) => p.amount.toString())).minus(sum(L.map((p) => p.advanceCut.toString())));
    return left.gt(0) ? left : money(0);
  }

  private async worked(tx: Tx, s: Staff, month: string) {
    const marks = await tx.attendance.findMany({ where: { staffId: s.id, date: { gte: day(monthStart(month)), lte: day(monthEnd(month)) } } });
    return salaryFor({ salary: s.salary.toString(), month, joinedOn: isoOf(s.joinedOn)!, leftOn: isoOf(s.leftOn), marks: marks.map((m) => ({ date: isoOf(m.date)!, mark: m.mark })) });
  }

  /** The month's salaries: everyone who worked in it, or still has an advance to return. */
  month(ctx: RequestContext, month: string): Promise<PayrollRow[]> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const roles = await rolesByUser(tx, ctx.businessId!);
      const out: PayrollRow[] = [];
      for (const s of await tx.staff.findMany({ orderBy: [{ name: 'asc' }] })) {
        const ps = await tx.staffPayment.findMany({ where: { staffId: s.id }, include: WITH, orderBy: [{ date: 'asc' }, { createdAt: 'asc' }] });
        const w = await this.worked(tx, s, month), advance = this.owed(ps);
        const paid = ps.find((p) => live(p) && p.kind === 'salary' && p.month === month);
        if (!w.onRoll && !paid && !advance.gt(0)) continue;
        out.push({
          ...this.row(s, roles), ...w, advance: advance.toFixed(2),
          paid: paid ? { id: paid.id, date: isoOf(paid.date)!, mode: paid.mode, amount: fix(paid.amount), bonus: fix(paid.bonus), advanceCut: fix(paid.advanceCut), number: paid.expense?.number ?? '', earned: fix(paid.earned) } : null,
          advances: ps.filter((p) => live(p) && p.kind === 'advance').reverse().map((p) => ({ id: p.id, date: isoOf(p.date)!, mode: p.mode, amount: fix(p.amount), note: p.note, number: p.expense?.number ?? '' })),
        });
      }
      return out;
    });
  }

  /** Someone new without a login, or a change to anyone. A login's name and last day come from the Team page. */
  saveStaff(ctx: RequestContext, input: StaffInput, id?: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const old = id ? await this.staff(tx, id, true) : null;
      const data = {
        phone: input.phone, job: input.job, salary: money(input.salary || 0).toFixed(2), target: money(input.target || 0).toFixed(2), joinedOn: day(input.joinedOn),
        ...(!old?.userId && { name: input.name, leftOn: input.leftOn ? day(input.leftOn) : null }),
      };
      const s = old ? await tx.staff.update({ where: { id: old.id }, data }) : await tx.staff.create({ data: { ...data, name: input.name, businessId: ctx.businessId!, createdBy: ctx.userId } });
      await this.log(tx, ctx, old ? 'update' : 'create', 'staff', s.id, old, s);
      return { id: s.id, name: s.name };
    });
  }

  private async salaryPaid(tx: Tx, staffId: string, month: string) {
    return (await tx.staffPayment.findMany({ where: { staffId, kind: 'salary', month }, include: WITH })).find(live);
  }

  attendance(ctx: RequestContext, date: string): Promise<AttendanceRow[]> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const roles = await rolesByUser(tx, ctx.businessId!), d = day(date);
      const all = await tx.staff.findMany({ where: { joinedOn: { lte: d }, OR: [{ leftOn: null }, { leftOn: { gte: d } }] }, orderBy: { name: 'asc' }, include: { days: { where: { date: d } }, payments: { where: { kind: 'salary', month: date.slice(0, 7) }, include: WITH } } });
      return all.map((s) => ({ staffId: s.id, name: s.name, job: jobOf(s, roles), mark: (s.days[0]?.mark ?? null) as Mark | null, startedAt: s.days[0]?.startedAt?.toISOString() ?? null, endedAt: s.days[0]?.endedAt?.toISOString() ?? null, locked: s.payments.some(live) }));
    });
  }

  /** Everybody's marks in a month; a day nobody marked is left out. */
  attendanceMonth(ctx: RequestContext, month: string): Promise<AttendanceMonthRow[]> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const roles = await rolesByUser(tx, ctx.businessId!), from = day(monthStart(month)), to = day(monthEnd(month));
      const all = await tx.staff.findMany({ where: { joinedOn: { lte: to }, OR: [{ leftOn: null }, { leftOn: { gte: from } }] }, orderBy: { name: 'asc' }, include: { days: { where: { date: { gte: from, lte: to }, mark: { not: null } }, orderBy: { date: 'asc' } } } });
      return all.map((s) => ({ staffId: s.id, name: s.name, job: jobOf(s, roles), joinedOn: isoOf(s.joinedOn)!, leftOn: isoOf(s.leftOn), marks: s.days.map((d) => ({ date: isoOf(d.date)!, mark: d.mark as Mark })) }));
    });
  }

  mark(ctx: RequestContext, input: AttendanceInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.staff(tx, input.staffId, true);
      if (input.date > todayIst()) throw new BadRequestException({ message: 'That day has not come yet.' });
      if (input.date < isoOf(s.joinedOn)! || (s.leftOn && input.date > isoOf(s.leftOn)!)) throw new BadRequestException({ message: `${s.name} was not working here on that day.` });
      if (await this.salaryPaid(tx, s.id, input.date.slice(0, 7))) throw new BadRequestException({ message: `${s.name}’s salary for this month is paid. Cancel it first to change attendance.` });
      const key = { staffId_date: { staffId: s.id, date: day(input.date) } };
      const old = await tx.attendance.findUnique({ where: key });
      const a = await tx.attendance.upsert({ where: key, update: { mark: input.mark }, create: { businessId: ctx.businessId!, staffId: s.id, date: day(input.date), mark: input.mark, createdBy: ctx.userId } });
      await this.log(tx, ctx, old ? 'update' : 'create', 'attendance', a.id, old, a);
      return { mark: a.mark };
    });
  }

  private async asExpense(tx: Tx, ctx: RequestContext, p: { date: string; mode: AdvanceInput['mode']; note: string }, payee: string, what: string, amount: string) {
    const name = BOOK_EXPENSE_CATEGORY.Salary!;
    const cat = (await tx.expenseCategory.findFirst({ where: { name, archivedAt: null } })) ?? (await tx.expenseCategory.create({ data: { businessId: ctx.businessId!, createdBy: ctx.userId, name } }));
    return this.expenses.saveIn(tx, ctx, { categoryId: cat.id, date: p.date, payee, reference: '', notes: p.note, mode: p.mode, accountId: null, lines: [{ name: what, qty: '1', rate: amount, gst: '', amt: amount }] });
  }

  advance(ctx: RequestContext, input: AdvanceInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.staff(tx, input.staffId, true), amount = money(input.amount).toFixed(2);
      if (input.date > todayIst()) throw new BadRequestException({ message: 'The date can’t be in the future.' });
      const x = await this.asExpense(tx, ctx, input, s.name, 'Advance', amount);
      const p = await tx.staffPayment.create({ data: { businessId: ctx.businessId!, staffId: s.id, kind: 'advance', date: day(input.date), mode: input.mode, amount, note: input.note, expenseId: x.id, createdBy: ctx.userId } });
      await this.log(tx, ctx, 'create', 'staff_payment', p.id, null, p);
      return { id: p.id, number: x.number, amount };
    });
  }

  /** Pays a whole month: what was earned, plus any bonus, less the advance being returned. */
  pay(ctx: RequestContext, input: SalaryInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.staff(tx, input.staffId, true);
      if (input.month > todayIst().slice(0, 7)) throw new BadRequestException({ message: 'That month has not started yet.' });
      if (input.date > todayIst()) throw new BadRequestException({ message: 'The date can’t be in the future.' });
      if (await this.salaryPaid(tx, s.id, input.month)) throw new BadRequestException({ message: `${s.name}’s salary for this month is already paid.` });
      const w = await this.worked(tx, s, input.month), bonus = money(input.bonus || 0), cut = money(input.advanceCut || 0);
      const owed = this.owed(await tx.staffPayment.findMany({ where: { staffId: s.id }, include: WITH }));
      if (cut.gt(owed)) throw new BadRequestException({ message: `Only ₹${owed.toFixed(2)} of advance is left to cut.`, field: 'advanceCut' });
      const due = money(w.earned).plus(bonus), net = due.minus(cut);
      if (!due.gt(0)) throw new BadRequestException({ message: 'There is no salary to pay. Enter the monthly salary first.' });
      if (net.lt(0)) throw new BadRequestException({ message: 'The advance is more than the salary. Cut less of it this month.', field: 'advanceCut' });
      if (!net.eq(money(input.net || 0))) throw new BadRequestException({ message: 'The attendance or salary changed meanwhile. Close this window and open it again.' });
      const label = formatLongDate(monthStart(input.month)).replace(/^1 /, '');
      const x = net.gt(0) ? await this.asExpense(tx, ctx, input, s.name, `Salary ${label}`, net.toFixed(2)) : null;
      const p = await tx.staffPayment.create({
        data: { businessId: ctx.businessId!, staffId: s.id, kind: 'salary', month: input.month, date: day(input.date), mode: input.mode, earned: w.earned, bonus: bonus.toFixed(2), advanceCut: cut.toFixed(2), amount: net.toFixed(2), note: input.note, expenseId: x?.id ?? null, createdBy: ctx.userId },
      });
      await this.log(tx, ctx, 'create', 'staff_payment', p.id, null, p);
      return { id: p.id, number: x?.number ?? '', amount: net.toFixed(2) };
    });
  }

  cancel(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const at = await tx.staffPayment.findFirst({ where: { id } });
      if (!at) throw new NotFoundException({ message: 'That payment was not found.' });
      await this.staff(tx, at.staffId, true);
      const ps = await tx.staffPayment.findMany({ where: { staffId: at.staffId }, include: WITH }), p = ps.find((x) => x.id === id)!;
      if (!live(p)) throw new BadRequestException({ message: 'Already cancelled' });
      if (p.kind === 'advance' && money(p.amount.toString()).gt(this.owed(ps))) throw new BadRequestException({ message: 'This advance was already cut from a salary. Cancel that salary first.' });
      if (p.expenseId) await this.expenses.cancelIn(tx, ctx, p.expenseId);
      const after = await tx.staffPayment.update({ where: { id }, data: { cancelledAt: new Date() } });
      await this.log(tx, ctx, 'cancel', 'staff_payment', id, at, after);
      return { id };
    });
  }

  private log(tx: Tx, ctx: RequestContext, action: 'create' | 'update' | 'cancel', entity: string, entityId: string, before: unknown, after: unknown) {
    return this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action, entity, entityId, before: before ?? undefined, after, ip: ctx.ip });
  }
}

/** What a person does: the role of their login, else what the owner typed. */
export const jobOf = (s: { userId: string | null; job: string }, roles: Map<string, RoleKey>) => s.job || (s.userId && ROLE_LABELS[roles.get(s.userId)!]) || '';

