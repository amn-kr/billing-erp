import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { addDays, money, monthBefore, monthStart, plannedVisits, share, sum, todayIst, weekdayOf, type BeatInput, type BeatPlan, type BeatRow, type BeatShift, type Mark, type MyBeat, type MyBeatHistory, type MyBeats, type NoPaymentInput, type RoleKey, type ShiftInput, type TeamOverview, type VisitInput } from '@billing/shared';
import type { Prisma } from '@prisma/client';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import type { RequestContext } from '../../common/context';
import { LedgerService } from '../../common/ledger.service';
import { day, isoOf } from '../../common/lookups';
import { jobOf, rolesByUser } from './payroll.service';

type Staff = Prisma.StaffGetPayload<object>;
/** One thing a person did at a customer's shop on one day. */
interface Act { staffId: string; partyId: string; date: string; order?: string; paid?: string; reason?: string }
/** How far back the phone's visit and beat cards go. */
const HISTORY_DAYS = 180;
const total = (v: (string | undefined)[]) => sum(v.map((x) => x ?? 0)).toFixed(2);
const at = (a: { date: string; partyId: string }) => `${a.date}|${a.partyId}`;

/**
 * Team setup › Overview and Beat setup, and a salesman's own "My beat". A visit is counted once for a
 * customer on a day: an order or a payment taken there is a visit by itself, and a visit without an
 * order is noted with its reason. "Productive" is a visit that brought an order.
 */
@Injectable()
export class BeatsService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
    private readonly ledger: LedgerService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  private async plans(tx: Tx, where: Prisma.BeatPlanRowWhereInput = {}): Promise<BeatPlan[]> {
    return (await tx.beatPlanRow.findMany({ where, orderBy: { createdAt: 'asc' } })).map((p) => ({ beatId: p.beatId, staffId: p.staffId, from: isoOf(p.fromDate)!, to: isoOf(p.toDate), days: p.days as number[], partyIds: p.partyIds as string[] }));
  }

  /** What people did at customers, from sale orders, payments taken and visits noted. */
  private async acts(tx: Tx, staff: Staff[], from: string, to: string): Promise<Act[]> {
    const by = new Map(staff.filter((s) => s.userId).map((s) => [s.userId!, s.id])), users = [...by.keys()], date = { gte: day(from), lte: day(to) };
    const orders = await tx.salesDocument.findMany({ where: { kind: 'order', cancelledAt: null, date, createdBy: { in: users }, partyId: { not: null } }, select: { partyId: true, date: true, total: true, createdBy: true } });
    const asked = await tx.receiptRequest.findMany({ where: { status: { in: ['pending', 'approved'] }, date, createdBy: { in: users } }, include: { payment: { select: { deletedAt: true, cancelledAt: true } } } });
    const direct = await tx.payment.findMany({ where: { direction: 'in', cancelledAt: null, deletedAt: null, atSale: false, date, createdBy: { in: users }, partyId: { not: null }, request: null }, select: { partyId: true, date: true, amount: true, createdBy: true } });
    const noted = await tx.beatVisit.findMany({ where: { date, staffId: { in: staff.map((s) => s.id) } } });
    return [
      ...orders.map((o) => ({ staffId: by.get(o.createdBy)!, partyId: o.partyId!, date: isoOf(o.date)!, order: o.total.toString() })),
      ...asked.filter((r) => !(r.status === 'approved' && (r.payment?.deletedAt || r.payment?.cancelledAt))).map((r) => ({ staffId: by.get(r.createdBy)!, partyId: r.partyId, date: isoOf(r.date)!, paid: r.amount.toString() })),
      ...direct.map((p) => ({ staffId: by.get(p.createdBy)!, partyId: p.partyId!, date: isoOf(p.date)!, paid: p.amount.toString() })),
      ...noted.map((v) => ({ staffId: v.staffId, partyId: v.partyId, date: isoOf(v.date)!, reason: v.reason })),
    ];
  }

  private counts(acts: Act[]) {
    const all = new Set(acts.map(at)), good = new Set(acts.filter((a) => a.order !== undefined).map(at));
    return { visits: all.size, productive: good.size, strike: share(good.size, all.size) };
  }

  overview(ctx: RequestContext, from: string, to: string): Promise<TeamOverview> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const T = todayIst(), end = to < T ? to : T, mon = monthStart(end.slice(0, 7)), first = from < mon ? from : mon;
      const roles = await rolesByUser(tx, ctx.businessId!);
      const everyone = await tx.staff.findMany({ orderBy: { name: 'asc' }, include: { days: { where: { date: day(T) } } } });
      const staff = everyone.filter((s) => !s.leftOn || isoOf(s.leftOn)! >= from);
      const left = new Map(everyone.filter((s) => s.leftOn).map((s) => [s.id, isoOf(s.leftOn)!]));
      const beats = await tx.beat.findMany({ where: { archivedAt: null }, orderBy: { name: 'asc' } });
      const plans = await this.plans(tx);
      // deleted customers are no longer anyone's visit
      const ids = [...new Set(plans.flatMap((p) => p.partyIds))];
      const parties = new Map((await tx.party.findMany({ where: { id: { in: ids }, deletedAt: null, archivedAt: null }, select: { id: true, name: true, phone: true } })).map((p) => [p.id, p]));
      for (const p of plans) p.partyIds = p.partyIds.filter((id) => parties.has(id));
      // somebody who left has nothing planned after their last day
      const planned = plannedVisits(plans, from, end).map((v) => (v.staffId && left.has(v.staffId) && v.date > left.get(v.staffId)! ? { ...v, staffId: null } : v));

      const longer = await this.acts(tx, everyone, first, end), acts = longer.filter((a) => a.date >= from);
      const bills = await tx.salesDocument.findMany({ where: { kind: 'invoice', cancelledAt: null, date: { gte: day(first), lte: day(end) }, createdBy: { in: staff.flatMap((s) => s.userId ?? []) } }, select: { total: true, date: true, createdBy: true } });
      const done = new Set(acts.map((a) => `${a.staffId}|${at(a)}`));

      const people = staff.map((s) => {
        const mine = acts.filter((a) => a.staffId === s.id), orders = mine.filter((a) => a.order !== undefined);
        const inv = bills.filter((b) => b.createdBy === s.userId), here = inv.filter((b) => isoOf(b.date)! >= from);
        const role = (s.userId && roles.get(s.userId)) || null, onBeat = plans.some((p) => p.staffId === s.id);
        // a salesman is judged by the orders taken, anyone else by the bills made
        const sold = role === 'field_salesman' || onBeat ? longer.filter((a) => a.staffId === s.id && a.date >= mon).map((a) => a.order) : inv.filter((b) => isoOf(b.date)! >= mon).map((b) => b.total.toString());
        const pl = [...new Map(planned.filter((v) => v.staffId === s.id).map((v) => [at(v), v])).values()], plDone = pl.filter((v) => done.has(`${s.id}|${at(v)}`)).length;
        const achieved = total(sold), target = money(s.target.toString()), c = role === 'field_salesman' || onBeat ? this.counts(mine) : { visits: 0, productive: 0, strike: null };
        return {
          id: s.id, name: s.name, job: jobOf(s, roles), role, leftOn: isoOf(s.leftOn), today: (s.days[0]?.mark ?? null) as Mark | null, startedAt: s.days[0]?.startedAt?.toISOString() ?? null, endedAt: s.days[0]?.endedAt?.toISOString() ?? null,
          orders: orders.length, ordersValue: total(orders.map((a) => a.order)), bills: here.length, billsValue: total(here.map((b) => b.total.toString())), collected: total(mine.map((a) => a.paid)),
          planned: pl.length, plannedDone: plDone, coverage: share(plDone, pl.length), ...c,
          target: target.toFixed(2), achieved, achievedPct: share(Number(achieved), target.toNumber()),
          beatsToday: beats.filter((b) => plans.some((p) => p.beatId === b.id && p.staffId === s.id && p.from <= T && (!p.to || p.to >= T) && p.days.includes(weekdayOf(T)))).map((b) => b.name),
        };
      });

      const name = new Map(everyone.map((s) => [s.id, s.name]));
      const rows = beats.flatMap((b): BeatRow[] => {
        const mine = plans.filter((p) => p.beatId === b.id), now = mine.find((p) => !p.to);
        if (!now) return [];
        // counted for the beat: what the person on it did at its customers while it was theirs
        const on = (a: Act) => mine.some((p) => p.staffId === a.staffId && p.partyIds.includes(a.partyId) && a.date >= p.from && (!p.to || a.date <= p.to));
        const A = acts.filter(on), pl = planned.filter((v) => v.beatId === b.id), plDone = pl.filter((v) => v.staffId && done.has(`${v.staffId}|${at(v)}`)).length;
        const who = now.staffId && !left.has(now.staffId) ? now.staffId : null;
        return [{
          id: b.id, name: b.name, staffId: who, staffName: who ? name.get(who)! : '', days: now.days, planned: pl.length, done: plDone, coverage: share(plDone, pl.length), ...this.counts(A), ordersValue: total(A.map((a) => a.order)), collected: total(A.map((a) => a.paid)),
          customers: now.partyIds.map((id) => {
            const p = parties.get(id)!, V = A.filter((a) => a.partyId === id), last = longer.filter((a) => a.partyId === id).map((a) => a.date).sort().pop() ?? null;
            return { id, name: p.name, phone: p.phone, lastVisit: last, visits: new Set(V.map((a) => a.date)).size, orders: V.filter((a) => a.order !== undefined).length, ordersValue: total(V.map((a) => a.order)), collected: total(V.map((a) => a.paid)), reason: V.filter((a) => a.reason).sort((x, y) => x.date.localeCompare(y.date)).pop()?.reason ?? '' };
          }),
        }];
      });
      // the last visit to any customer on a beat, however long ago
      const old = new Map<string, string>();
      for (const a of await this.acts(tx, everyone, '2000-01-01', addDays(first, -1))) if (parties.has(a.partyId) && a.date > (old.get(a.partyId) ?? '')) old.set(a.partyId, a.date);
      for (const r of rows) for (const c of r.customers) c.lastVisit ??= old.get(c.id) ?? null;

      const why = new Map<string, number>(), sold = new Set(acts.filter((a) => a.order !== undefined).map((a) => `${a.staffId}|${at(a)}`));
      for (const a of acts) if (a.reason && !sold.has(`${a.staffId}|${at(a)}`)) why.set(a.reason, (why.get(a.reason) ?? 0) + 1);
      return { staff: people, beats: rows, reasons: [...why].map(([reason, count]) => ({ reason, count })).sort((a, b) => b.count - a.count) };
    });
  }

  saveBeat(ctx: RequestContext, input: BeatInput, id?: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      if (id) await tx.$queryRaw`SELECT id FROM beats WHERE id = ${id}::uuid FOR UPDATE`;
      const old = id ? await tx.beat.findFirst({ where: { id, archivedAt: null } }) : null;
      if (id && !old) throw new NotFoundException({ message: 'That beat was not found.' });
      const same = await tx.beat.findFirst({ where: { name: { equals: input.name, mode: 'insensitive' }, archivedAt: null, ...(id && { id: { not: id } }) } });
      if (same) throw new BadRequestException({ message: `${same.name} already exists.`, field: 'name' });
      if (input.staffId && !(await tx.staff.findFirst({ where: { id: input.staffId, leftOn: null } }))) throw new BadRequestException({ message: 'Choose who goes on this beat.', field: 'staffId' });
      const found = await tx.party.count({ where: { id: { in: input.partyIds }, kind: { not: 'supplier' }, deletedAt: null } });
      if (found !== input.partyIds.length) throw new BadRequestException({ message: 'One of these customers is no longer in your list. Choose again.' });
      const plan = { staffId: input.staffId, days: input.days, partyIds: input.partyIds };
      const b = old ? await tx.beat.update({ where: { id: old.id }, data: { name: input.name } }) : await tx.beat.create({ data: { businessId: ctx.businessId!, name: input.name, createdBy: ctx.userId } });
      const now = await tx.beatPlanRow.findFirst({ where: { beatId: b.id, toDate: null } });
      if (!now || JSON.stringify([now.staffId, now.days, now.partyIds]) !== JSON.stringify([plan.staffId, plan.days, plan.partyIds])) await this.replan(tx, ctx, b.id, todayIst(), plan);
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: old ? 'update' : 'create', entity: 'beat', entityId: b.id, before: old ? { ...old, plan: now } : undefined, after: { ...b, plan }, ip: ctx.ip });
      return { id: b.id, name: b.name };
    });
  }

  /**
   * The beat's plan from a day on; the days before keep the plan they had. The newest plan has no last
   * day, and starts tomorrow at the latest (a customer moved to another beat starts there tomorrow).
   */
  private async replan(tx: Tx, ctx: RequestContext, beatId: string, from: string, plan: { staffId: string | null; days: number[]; partyIds: string[] }) {
    const now = await tx.beatPlanRow.findFirst({ where: { beatId, toDate: null } });
    // what was still planned for that day and later ends the day before
    await tx.beatPlanRow.updateMany({ where: { beatId, toDate: { gte: day(from) } }, data: { toDate: day(addDays(from, -1)) } });
    if (now && isoOf(now.fromDate)! >= from) await tx.beatPlanRow.update({ where: { id: now.id }, data: { ...plan, fromDate: day(from) } });
    else {
      if (now) await tx.beatPlanRow.update({ where: { id: now.id }, data: { toDate: day(addDays(from, -1)) } });
      await tx.beatPlanRow.create({ data: { ...plan, businessId: ctx.businessId!, beatId, fromDate: day(from), createdBy: ctx.userId } });
    }
  }

  /** Off the list from today; its past figures are kept. */
  removeBeat(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const b = await tx.beat.findFirst({ where: { id, archivedAt: null } });
      if (!b) throw new NotFoundException({ message: 'That beat was not found.' });
      await tx.beatPlanRow.updateMany({ where: { beatId: id, OR: [{ toDate: null }, { toDate: { gte: day(todayIst()) } }] }, data: { toDate: day(addDays(todayIst(), -1)) } });
      await tx.beat.update({ where: { id }, data: { archivedAt: new Date() } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'update', entity: 'beat', entityId: id, before: b, after: { removed: true }, ip: ctx.ip });
      return { id };
    });
  }

  /* ───────── the salesman's own day ───────── */

  private async me(tx: Tx, ctx: RequestContext) {
    const s = await tx.staff.findFirst({ where: { userId: ctx.userId, leftOn: null } });
    if (!s) throw new BadRequestException({ message: 'Only staff have a beat.' });
    return s;
  }

  mine(ctx: RequestContext): Promise<MyBeat> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await tx.staff.findFirst({ where: { userId: ctx.userId, leftOn: null } });
      if (!s) return { staff: null, startedAt: null, endedAt: null, beats: [] };
      const T = todayIst(), a = await tx.attendance.findFirst({ where: { staffId: s.id, date: day(T) } });
      const acts = await this.acts(tx, [s], monthStart(T.slice(0, 7)), T), now = acts.filter((x) => x.date === T);
      const plans = (await this.plans(tx, { staffId: s.id, fromDate: { lte: day(T) }, OR: [{ toDate: null }, { toDate: { gte: day(T) } }] })).filter((p) => p.days.includes(weekdayOf(T)));
      const names = new Map((await tx.beat.findMany({ where: { id: { in: plans.map((p) => p.beatId) } } })).map((b) => [b.id, b.name]));
      const ok = new Set((await tx.party.findMany({ where: { id: { in: plans.flatMap((p) => p.partyIds) }, deletedAt: null, archivedAt: null }, select: { id: true } })).map((p) => p.id));
      const achieved = total(acts.map((x) => x.order)), target = money(s.target.toString());
      return {
        staff: { id: s.id, name: s.name, target: target.toFixed(2), achieved, achievedPct: share(Number(achieved), target.toNumber()), ordersToday: total(now.map((x) => x.order)), collectedToday: total(now.map((x) => x.paid)) },
        startedAt: a?.startedAt?.toISOString() ?? null, endedAt: a?.endedAt?.toISOString() ?? null,
        beats: plans.map((p) => ({
          id: p.beatId, name: names.get(p.beatId) ?? '',
          customers: p.partyIds.filter((id) => ok.has(id)).map((id) => {
            const V = now.filter((x) => x.partyId === id);
            return { id, done: V.some((x) => x.order !== undefined) ? 'order' as const : V.some((x) => x.paid !== undefined) ? 'payment' as const : V.length ? 'no_order' as const : null, reason: V.find((x) => x.reason)?.reason ?? '', amount: total(V.some((x) => x.order !== undefined) ? V.map((x) => x.order) : V.map((x) => x.paid)) };
          }),
        })),
      };
    });
  }

  /** The salesman's own beat days and noted visits of the last [HISTORY_DAYS] days, today included. */
  history(ctx: RequestContext): Promise<MyBeatHistory> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const T = todayIst(), from = addDays(T, -HISTORY_DAYS);
      const s = await tx.staff.findFirst({ where: { userId: ctx.userId, leftOn: null } });
      if (!s) return { from, days: [], visits: [], noPayments: [] };
      const plans = await this.plans(tx, { staffId: s.id });
      const names = new Map((await tx.beat.findMany({ where: { id: { in: plans.map((p) => p.beatId) } } })).map((b) => [b.id, b.name]));
      const here = new Set((await tx.party.findMany({ where: { id: { in: plans.flatMap((p) => p.partyIds) }, deletedAt: null, archivedAt: null }, select: { id: true } })).map((p) => p.id));
      const days = new Map<string, { beats: Set<string>; partyIds: Set<string> }>();
      for (const v of plannedVisits(plans, from, T)) {
        if (!here.has(v.partyId)) continue;
        const d = days.get(v.date) ?? { beats: new Set<string>(), partyIds: new Set<string>() };
        d.beats.add(names.get(v.beatId) ?? ''); d.partyIds.add(v.partyId); days.set(v.date, d);
      }
      const mine = { where: { staffId: s.id, date: { gte: day(from), lte: day(T) } }, orderBy: [{ date: 'desc' as const }, { createdAt: 'desc' as const }] };
      const noted = await tx.beatVisit.findMany(mine), unpaid = await tx.beatNoPayment.findMany(mine);
      const row = (v: (typeof noted)[number] | (typeof unpaid)[number]) => ({ partyId: v.partyId, date: isoOf(v.date)!, reason: v.reason, note: v.note, at: v.createdAt.toISOString() });
      return {
        from,
        days: [...days].map(([date, d]) => ({ date, beats: [...d.beats], partyIds: [...d.partyIds] })).sort((a, b) => b.date.localeCompare(a.date)),
        visits: noted.map(row), noPayments: unpaid.map(row),
      };
    });
  }

  /** Start day marks the person present, unless the owner already marked the day. */
  clock(ctx: RequestContext, what: 'start' | 'end') {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.me(tx, ctx), date = day(todayIst()), key = { staffId_date: { staffId: s.id, date } }, now = new Date();
      const old = await tx.attendance.findUnique({ where: key });
      if (what === 'end' && !old?.startedAt) throw new BadRequestException({ message: 'Start the day first.' });
      const a = await tx.attendance.upsert({
        where: key, update: what === 'start' ? { startedAt: old?.startedAt ?? now, endedAt: null, mark: old?.mark ?? 'present' } : { endedAt: now },
        create: { businessId: ctx.businessId!, staffId: s.id, date, startedAt: now, mark: 'present', createdBy: ctx.userId },
      });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'update', entity: 'attendance', entityId: a.id, before: old ?? undefined, after: a, ip: ctx.ip });
      return { startedAt: a.startedAt, endedAt: a.endedAt };
    });
  }

  visit(ctx: RequestContext, input: VisitInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.me(tx, ctx), date = day(todayIst());
      const p = await tx.party.findFirst({ where: { id: input.partyId, kind: { not: 'supplier' }, deletedAt: null } });
      if (!p) throw new BadRequestException({ message: 'Choose the customer.' });
      const v = await tx.beatVisit.upsert({
        where: { staffId_partyId_date: { staffId: s.id, partyId: p.id, date } }, update: { reason: input.reason, note: input.note },
        create: { businessId: ctx.businessId!, staffId: s.id, partyId: p.id, date, reason: input.reason, note: input.note, createdBy: ctx.userId },
      });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'create', entity: 'beat_visit', entityId: v.id, after: v, ip: ctx.ip });
      return { id: v.id, name: p.name };
    });
  }

  /** Why there was no payment today. It does not finish the shop: an order may still come. */
  noPayment(ctx: RequestContext, input: NoPaymentInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.me(tx, ctx), date = day(todayIst());
      const p = await tx.party.findFirst({ where: { id: input.partyId, kind: { not: 'supplier' }, deletedAt: null } });
      if (!p) throw new BadRequestException({ message: 'Choose the customer.' });
      const v = await tx.beatNoPayment.upsert({
        where: { staffId_partyId_date: { staffId: s.id, partyId: p.id, date } }, update: { reason: input.reason, note: input.note },
        create: { businessId: ctx.businessId!, staffId: s.id, partyId: p.id, date, reason: input.reason, note: input.note, createdBy: ctx.userId },
      });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'create', entity: 'beat_no_payment', entityId: v.id, after: v, ip: ctx.ip });
      return { id: v.id, name: p.name };
    });
  }

  /** Every beat of the salesman with its customers, and this month up to today next to the month before. */
  all(ctx: RequestContext): Promise<MyBeats> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const T = todayIst(), mon = monthStart(T.slice(0, 7)), before = monthBefore(T), first = monthStart(before.slice(0, 7));
      const s = await tx.staff.findFirst({ where: { userId: ctx.userId, leftOn: null } });
      if (!s) return { today: T, before, beats: [] };
      const plans = await this.plans(tx, { staffId: s.id }), now = plans.filter((p) => !p.to);
      const beats = await tx.beat.findMany({ where: { id: { in: now.map((p) => p.beatId) }, archivedAt: null }, orderBy: { name: 'asc' } });
      const here = new Set((await tx.party.findMany({ where: { id: { in: plans.flatMap((p) => p.partyIds) }, deletedAt: null, archivedAt: null }, select: { id: true } })).map((p) => p.id));
      for (const p of plans) p.partyIds = p.partyIds.filter((id) => here.has(id));
      const acts = await this.acts(tx, [s], first, T), done = new Set(acts.map(at)), planned = plannedVisits(plans, mon, T);
      return {
        today: T, before,
        beats: beats.map((b) => {
          const p = now.find((x) => x.beatId === b.id)!, mine = plans.filter((x) => x.beatId === b.id);
          // counted for the beat while the customer was on it, as on the owner's overview
          const A = acts.filter((a) => mine.some((x) => x.partyIds.includes(a.partyId) && a.date >= x.from && (!x.to || a.date <= x.to)));
          const M = A.filter((a) => a.date >= mon), orders = M.filter((a) => a.order !== undefined), paid = M.filter((a) => a.paid !== undefined);
          const pl = planned.filter((v) => v.beatId === b.id), c = this.counts(M);
          return {
            id: b.id, name: b.name, days: p.days, partyIds: p.partyIds,
            month: {
              planned: pl.length, done: pl.filter((v) => done.has(at(v))).length, orders: orders.length, ordersValue: total(orders.map((a) => a.order)), payments: paid.length, collected: total(paid.map((a) => a.paid)),
              shops: new Set(mine.filter((x) => x.from <= T && (!x.to || x.to >= mon)).flatMap((x) => x.partyIds)).size, ordered: new Set(orders.map((a) => a.partyId)).size, noOrder: c.visits - c.productive, before: total(A.filter((a) => a.date <= before).map((a) => a.order)),
            },
          };
        }),
      };
    });
  }

  /* ───────── moving a customer to another beat: the salesman asks, the owner decides ───────── */

  private async shiftRows(tx: Tx, where: Prisma.BeatShiftWhereInput, take: number): Promise<BeatShift[]> {
    const rows = await tx.beatShift.findMany({ where, include: { party: true, staff: true, from: true, to: true }, orderBy: { createdAt: 'desc' }, take });
    const plans = new Map((await this.plans(tx, { toDate: null, beatId: { in: rows.flatMap((r) => [r.fromBeatId, r.toBeatId]) } })).map((p) => [p.beatId, p]));
    const people = new Map((await tx.user.findMany({ where: { id: { in: rows.flatMap((r) => r.decidedBy ?? []) } }, select: { id: true, name: true, email: true } })).map((u) => [u.id, u.name || u.email]));
    const owes = await this.ledger.partyBalances(tx, rows.map((r) => r.partyId));
    return rows.map((r) => ({
      id: r.id, date: todayIst(r.createdAt), party: { id: r.party.id, name: r.party.name },
      from: { id: r.from.id, name: r.from.name, days: plans.get(r.fromBeatId)?.days ?? [] }, to: { id: r.to.id, name: r.to.name, days: plans.get(r.toBeatId)?.days ?? [], customers: plans.get(r.toBeatId)?.partyIds.length ?? 0 },
      reason: r.reason, note: r.note, status: r.status as BeatShift['status'], startsOn: isoOf(r.startsOn), by: r.staff.name, balance: (owes.get(r.partyId) ?? money(0)).toFixed(2),
      decidedBy: r.decidedBy ? people.get(r.decidedBy) ?? '' : '', decideNote: r.decideNote, decidedAt: r.decidedAt?.toISOString() ?? null,
    }));
  }

  /** The salesman's own requests, newest first; one taken back is not shown. */
  myShifts(ctx: RequestContext): Promise<BeatShift[]> {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await tx.staff.findFirst({ where: { userId: ctx.userId, leftOn: null } });
      return s ? this.shiftRows(tx, { staffId: s.id, status: { not: 'withdrawn' } }, 100) : [];
    });
  }

  /** For the owner and managers: everything waiting, then the last ones decided. */
  shifts(ctx: RequestContext): Promise<BeatShift[]> {
    return this.db.scoped(this.scope(ctx), async (tx) => [...(await this.shiftRows(tx, { status: 'pending' }, 500)), ...(await this.shiftRows(tx, { status: { in: ['approved', 'rejected'] } }, 30))]);
  }

  /** One request for each customer, between two of the salesman's own beats. */
  askShift(ctx: RequestContext, input: ShiftInput) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.me(tx, ctx);
      await this.lockBeats(tx, [input.fromBeatId, input.toBeatId]);
      const plans = await this.plans(tx, { staffId: s.id, toDate: null, beat: { archivedAt: null } }), from = plans.find((p) => p.beatId === input.fromBeatId);
      if (!from || !plans.some((p) => p.beatId === input.toBeatId)) throw new BadRequestException({ message: 'Choose two of your own beats.' });
      const found = await tx.party.findMany({ where: { id: { in: input.partyIds }, deletedAt: null } });
      if (found.length !== input.partyIds.length || input.partyIds.some((id) => !from.partyIds.includes(id))) throw new BadRequestException({ message: 'One of these customers is no longer on this beat. Choose again.' });
      const waiting = await tx.beatShift.findFirst({ where: { partyId: { in: input.partyIds }, status: 'pending' }, include: { party: true } });
      if (waiting) throw new BadRequestException({ message: `A request for ${waiting.party.name} is already waiting for the owner.` });
      for (const partyId of input.partyIds) {
        const r = await tx.beatShift.create({ data: { businessId: ctx.businessId!, staffId: s.id, partyId, fromBeatId: input.fromBeatId, toBeatId: input.toBeatId, reason: input.reason, note: input.note, createdBy: ctx.userId } });
        await this.logShift(tx, ctx, 'create', undefined, r);
      }
      return { count: input.partyIds.length };
    });
  }

  withdrawShift(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const s = await this.me(tx, ctx), r = await this.pendingShift(tx, id, s.id);
      await this.logShift(tx, ctx, 'update', r, await tx.beatShift.update({ where: { id }, data: { status: 'withdrawn' } }));
      return { id };
    });
  }

  /** The customer is on the new beat from tomorrow: today's route stays as it is. */
  approveShift(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.pendingShift(tx, id);
      await this.lockBeats(tx, [r.fromBeatId, r.toBeatId]);
      const plans = await this.plans(tx, { toDate: null, beatId: { in: [r.fromBeatId, r.toBeatId] }, beat: { archivedAt: null } });
      const from = plans.find((p) => p.beatId === r.fromBeatId), to = plans.find((p) => p.beatId === r.toBeatId);
      if (r.party.deletedAt) throw new BadRequestException({ message: `${r.party.name} is deleted. Reject this request.` });
      if (!to) throw new BadRequestException({ message: `${r.to.name} was removed. Reject this request.` });
      if (!from?.partyIds.includes(r.partyId)) throw new BadRequestException({ message: `${r.party.name} is no longer on ${r.from.name}. Reject this request.` });
      const start = addDays(todayIst(), 1);
      await this.replan(tx, ctx, from.beatId, start, { staffId: from.staffId, days: from.days, partyIds: from.partyIds.filter((p) => p !== r.partyId) });
      await this.replan(tx, ctx, to.beatId, start, { staffId: to.staffId, days: to.days, partyIds: [...to.partyIds.filter((p) => p !== r.partyId), r.partyId] });
      await this.logShift(tx, ctx, 'approve', r, await tx.beatShift.update({ where: { id }, data: { status: 'approved', startsOn: day(start), decidedBy: ctx.userId, decidedAt: new Date() } }));
      return { id, name: r.party.name, beat: r.to.name, startsOn: start };
    });
  }

  rejectShift(ctx: RequestContext, id: string, note: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const r = await this.pendingShift(tx, id);
      await this.logShift(tx, ctx, 'reject', r, await tx.beatShift.update({ where: { id }, data: { status: 'rejected', decidedBy: ctx.userId, decidedAt: new Date(), decideNote: note } }));
      return { id, name: r.party.name };
    });
  }

  /** Always in the same order, so two changes at once wait for each other instead of locking up. */
  private async lockBeats(tx: Tx, ids: string[]) {
    for (const id of [...ids].sort()) await tx.$queryRaw`SELECT id FROM beats WHERE id = ${id}::uuid FOR UPDATE`;
  }

  private async pendingShift(tx: Tx, id: string, staffId?: string) {
    await tx.$queryRaw`SELECT id FROM beat_shifts WHERE id = ${id}::uuid FOR UPDATE`;
    const r = await tx.beatShift.findFirst({ where: { id, ...(staffId && { staffId }) }, include: { party: true, from: true, to: true } });
    if (!r) throw new NotFoundException({ message: 'That request was not found.' });
    if (r.status !== 'pending') throw new BadRequestException({ message: `This request is already ${r.status === 'withdrawn' ? 'taken back' : r.status}.` });
    return r;
  }

  private logShift(tx: Tx, ctx: RequestContext, action: 'create' | 'update' | 'approve' | 'reject', before: object | undefined, after: { id: string }) {
    return this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action, entity: 'beat_shift', entityId: after.id, before, after, ip: ctx.ip });
  }
}
