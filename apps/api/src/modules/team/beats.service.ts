import { BadRequestException, Injectable, NotFoundException } from '@nestjs/common';
import { addDays, money, monthStart, plannedVisits, share, sum, todayIst, weekdayOf, type BeatInput, type BeatPlan, type BeatRow, type Mark, type MyBeat, type MyBeatHistory, type RoleKey, type TeamOverview, type VisitInput } from '@billing/shared';
import type { Prisma } from '@prisma/client';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import type { RequestContext } from '../../common/context';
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
          beatsToday: beats.filter((b) => plans.some((p) => p.beatId === b.id && p.staffId === s.id && !p.to && p.days.includes(weekdayOf(T)))).map((b) => b.name),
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
      const T = todayIst(), plan = { staffId: input.staffId, days: input.days, partyIds: input.partyIds };
      const b = old ? await tx.beat.update({ where: { id: old.id }, data: { name: input.name } }) : await tx.beat.create({ data: { businessId: ctx.businessId!, name: input.name, createdBy: ctx.userId } });
      const now = await tx.beatPlanRow.findFirst({ where: { beatId: b.id, toDate: null } });
      if (now && isoOf(now.fromDate) === T) await tx.beatPlanRow.update({ where: { id: now.id }, data: plan });
      else if (!now || JSON.stringify([now.staffId, now.days, now.partyIds]) !== JSON.stringify([plan.staffId, plan.days, plan.partyIds])) {
        // from today on; the days before keep the plan they had
        if (now) await tx.beatPlanRow.update({ where: { id: now.id }, data: { toDate: day(addDays(T, -1)) } });
        await tx.beatPlanRow.create({ data: { ...plan, businessId: ctx.businessId!, beatId: b.id, fromDate: day(T), createdBy: ctx.userId } });
      }
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: old ? 'update' : 'create', entity: 'beat', entityId: b.id, before: old ? { ...old, plan: now } : undefined, after: { ...b, plan }, ip: ctx.ip });
      return { id: b.id, name: b.name };
    });
  }

  /** Off the list from today; its past figures are kept. */
  removeBeat(ctx: RequestContext, id: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const b = await tx.beat.findFirst({ where: { id, archivedAt: null } });
      if (!b) throw new NotFoundException({ message: 'That beat was not found.' });
      await tx.beatPlanRow.updateMany({ where: { beatId: id, toDate: null }, data: { toDate: day(addDays(todayIst(), -1)) } });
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
      const plans = (await this.plans(tx, { staffId: s.id, toDate: null })).filter((p) => p.days.includes(weekdayOf(T)));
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
      if (!s) return { from, days: [], visits: [] };
      const plans = await this.plans(tx, { staffId: s.id });
      const names = new Map((await tx.beat.findMany({ where: { id: { in: plans.map((p) => p.beatId) } } })).map((b) => [b.id, b.name]));
      const here = new Set((await tx.party.findMany({ where: { id: { in: plans.flatMap((p) => p.partyIds) }, deletedAt: null, archivedAt: null }, select: { id: true } })).map((p) => p.id));
      const days = new Map<string, { beats: Set<string>; partyIds: Set<string> }>();
      for (const v of plannedVisits(plans, from, T)) {
        if (!here.has(v.partyId)) continue;
        const d = days.get(v.date) ?? { beats: new Set<string>(), partyIds: new Set<string>() };
        d.beats.add(names.get(v.beatId) ?? ''); d.partyIds.add(v.partyId); days.set(v.date, d);
      }
      const noted = await tx.beatVisit.findMany({ where: { staffId: s.id, date: { gte: day(from), lte: day(T) } }, orderBy: [{ date: 'desc' }, { createdAt: 'desc' }] });
      return {
        from,
        days: [...days].map(([date, d]) => ({ date, beats: [...d.beats], partyIds: [...d.partyIds] })).sort((a, b) => b.date.localeCompare(a.date)),
        visits: noted.map((v) => ({ partyId: v.partyId, date: isoOf(v.date)!, reason: v.reason, note: v.note, at: v.createdAt.toISOString() })),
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
}
