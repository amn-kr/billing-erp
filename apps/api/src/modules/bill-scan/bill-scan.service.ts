import { BadRequestException, ForbiddenException, Injectable, Logger, ServiceUnavailableException } from '@nestjs/common';
import { scannedBill, type ScanReply, type ScanStatus } from '@billing/shared';
import { config, planToday } from '../../config';
import type { RequestContext } from '../../common/context';
import { DbService, type Tx } from '../../common/db.service';
import { isDemoLogin } from '../auth/demo';
import { mostCost, readBill, type ScanFile } from './claude';

const iso = (d: Date) => d.toISOString().slice(0, 10);

/** Bills a shop may read in a month: its own limit from the owner panel, else the usual one; none once its plan has ended. */
export function scanLimit(b: { planStatus: string; trialEndsOn: Date; paidUntil: Date | null; billScanLimit: number | null }): number {
  const paid = b.planStatus === 'paid' && !!b.paidUntil;
  if (iso(paid ? b.paidUntil! : b.trialEndsOn) < planToday()) return 0;
  return b.billScanLimit ?? (paid ? config().BILL_SCAN_PAID_LIMIT : config().BILL_SCAN_TRIAL_LIMIT);
}

/**
 * Fill a purchase bill from a photo or PDF. The bill is counted and its highest cost set aside before Claude is
 * asked, so many readings at once can't pass a limit; afterwards the real cost replaces it. The files are only
 * passed on: they are not stored or logged, and nothing is saved in the shop's books.
 */
@Injectable()
export class BillScanService {
  private readonly log = new Logger('BillScan');
  constructor(private readonly db: DbService) {}

  private scoped<T>(ctx: RequestContext, fn: (tx: Tx) => Promise<T>) {
    return this.db.scoped({ businessId: ctx.businessId, userId: ctx.userId, email: ctx.email }, fn);
  }
  private month = () => planToday().slice(0, 7);
  /** the demo shop is open to everyone, so it can't spend the owner's money */
  private on = (ctx: RequestContext) => !!config().BILL_SCAN_API_KEY && !isDemoLogin(ctx.email);

  async status(ctx: RequestContext): Promise<ScanStatus> {
    if (!this.on(ctx)) return { available: false, used: 0, limit: 0 };
    return this.scoped(ctx, async (tx) => {
      const b = await tx.business.findUniqueOrThrow({ where: { id: ctx.businessId! } });
      const n = await tx.billScanCount.findUnique({ where: { businessId_month: { businessId: b.id, month: this.month() } } });
      return { available: true, used: n?.used ?? 0, limit: scanLimit(b) };
    });
  }

  async read(ctx: RequestContext, files: ScanFile[], better: boolean): Promise<ScanReply> {
    if (!config().BILL_SCAN_API_KEY) throw new ServiceUnavailableException({ message: 'Reading bills isn’t set up on this server.', code: 'scan_off' });
    if (!this.on(ctx)) throw new ForbiddenException({ message: 'The demo shop can’t read bills. Try it in your own shop.', code: 'scan_demo' });
    const month = this.month();
    const aside = mostCost(better);
    const { used, limit } = await this.take(ctx, month, aside);

    const giveBack = (microUsd: number, counted: boolean) => this.scoped(ctx, async (tx) => {
      await tx.billScanSpend.update({ where: { month }, data: { microUsd: { decrement: aside - microUsd } } });
      if (!counted) await tx.billScanCount.update({ where: { businessId_month: { businessId: ctx.businessId!, month } }, data: { used: { decrement: 1 } } });
    });

    const r = await readBill(files, better).catch(async (e: unknown) => { await giveBack(aside, false); throw e; });
    await giveBack(r.microUsd, r.ok);
    if (!r.ok) {
      this.log.warn(`${better ? 'better' : 'quick'} reading failed: ${r.why} (${r.log})`);
      if (r.why === 'too_long') throw new BadRequestException({ message: 'This PDF has too many pages. Send only the pages of one bill.', code: 'scan_too_long' });
      if (r.why === 'unreadable') throw new BadRequestException({ message: 'This bill couldn’t be read. Try a clearer photo, or type it in.', code: 'scan_unreadable' });
      throw new ServiceUnavailableException({ message: 'Bills can’t be read right now. Try again in a while, or type it in.', code: 'scan_down' });
    }
    if (!r.answer.isBill) throw new BadRequestException({ message: 'This doesn’t look like a bill. Choose a photo or PDF of the supplier’s bill.', code: 'scan_not_bill' });

    return this.scoped(ctx, async (tx) => {
      const live = { archivedAt: null, deletedAt: null };
      const [b, items, parties] = await Promise.all([
        tx.business.findUniqueOrThrow({ where: { id: ctx.businessId! }, select: { gstin: true } }),
        tx.item.findMany({ where: live, select: { id: true, name: true, code: true } }),
        tx.party.findMany({ where: { ...live, kind: 'supplier' }, select: { id: true, name: true, gstin: true, phone: true } }),
      ]);
      return { bill: scannedBill(r.answer, { gstin: b.gstin, today: planToday(), items, parties }), better, used, limit };
    });
  }

  /** Counts this reading and sets its highest cost aside, or refuses. Both or neither. */
  private take(ctx: RequestContext, month: string, aside: number) {
    const cap = Math.round(config().BILL_SCAN_MONTHLY_USD * 1_000_000);
    return this.scoped(ctx, async (tx) => {
      const b = await tx.business.findUniqueOrThrow({ where: { id: ctx.businessId! } });
      const limit = scanLimit(b);
      await tx.$executeRaw`INSERT INTO bill_scan_counts (business_id, month) VALUES (${b.id}::uuid, ${month}) ON CONFLICT DO NOTHING`;
      const [n] = await tx.$queryRaw<{ used: number }[]>`UPDATE bill_scan_counts SET used = used + 1 WHERE business_id = ${b.id}::uuid AND month = ${month} AND used < ${limit} RETURNING used`;
      if (!n) throw new ForbiddenException({ message: limit ? `You have read all ${limit} bills of this month. Type this one in.` : 'Reading bills isn’t part of your plan now.', code: 'scan_limit' });
      await tx.$executeRaw`INSERT INTO bill_scan_spend (month) VALUES (${month}) ON CONFLICT DO NOTHING`;
      const ok = await tx.$executeRaw`UPDATE bill_scan_spend SET micro_usd = micro_usd + ${aside} WHERE month = ${month} AND micro_usd + ${aside} <= ${cap}`;
      if (!ok) {
        this.log.warn(`the monthly spending limit (${config().BILL_SCAN_MONTHLY_USD} USD) is reached`);
        throw new ServiceUnavailableException({ message: 'Bills can’t be read any more this month. Type this one in.', code: 'scan_cap' });
      }
      return { used: n.used, limit };
    });
  }
}
