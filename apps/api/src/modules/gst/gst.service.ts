import { BadRequestException, ForbiddenException, Injectable, NotFoundException } from '@nestjs/common';
import { gstChoices, gstPeriod, gstinProblem, gstr1, gstr3b, hsnDigits, hsnFor, isInterState, money, round2, taxClassOf, taxModeOf, todayIst, uqcOf, type Gstr1Doc, type Gstr3bDoc, type GstPeriod } from '@billing/shared';
import type { Business, BusinessSettings } from '@prisma/client';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import type { RequestContext } from '../../common/context';
import { day, isoOf } from '../../common/lookups';
import { ASK_OWNER } from '../../common/access';

/** fix: the return would be wrong or refused. look: may be right, worth a look. */
export interface GstProblem {
  level: 'fix' | 'look';
  area: 'Shop' | 'Sales' | 'Purchases' | 'Expenses' | 'Items' | 'Units';
  title: string;
  detail: string;
  /** what to open (an expense by its key on the Expenses page, EX:number) */
  ref: { type: 'settings' | 'sale' | 'credit_note' | 'purchase' | 'debit_note' | 'expense' | 'item' | 'unit'; id: string };
}
/** Rule 46: up to 16 characters, letters, digits, "-" and "/" only. */
const GST_NUMBER = /^[A-Za-z0-9/-]{1,16}$/;
const REGISTERED = /^Registered business|^SEZ$/;

/** GST › GST Check: what has to be put right before a month's return, and marking the month as filed. */
@Injectable()
export class GstService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  /** The shop, its GST choices, and the return period `month` falls in (its quarter when returns are quarterly). */
  private async shop(tx: Tx, ctx: RequestContext, month: string) {
    const b = await tx.business.findUniqueOrThrow({ where: { id: ctx.businessId! }, include: { settings: true } });
    const data = b.settings?.data as Record<string, unknown> | undefined;
    const choices = gstChoices(data);
    const p = gstPeriod(month, choices.quarterly);
    return { b, choices, p, mode: taxModeOf(!!b.settings?.gstEnabled, data?.reg as string | undefined), head: this.head(b, p, choices.quarterly) };
  }
  private head(b: Business & { settings: BusinessSettings | null }, p: GstPeriod, quarterly: boolean) {
    const filedTill = isoOf(b.settings?.gstFiledTill ?? null);
    return { month: p.from, name: p.name, start: p.start, end: p.end, quarterly, filedTill, filed: !!filedTill && filedTill >= p.end, ended: p.end < todayIst() };
  }

  /** GST › GSTR-1: the period's sales in the return's tables. */
  gstr1(ctx: RequestContext, month: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const { b, choices, p, mode, head } = await this.shop(tx, ctx, month);
      const state = b.stateCode || '09';
      const base = { ...head, gstin: b.gstin ?? '', state };
      return mode === 'gst' ? { ...base, gst: true, ...(await this.salesTables(tx, state, p, choices.above5cr)) } : { ...base, gst: false, ...gstr1(state, [], []) };
    });
  }

  /** GST › GSTR-3B: GSTR-1's totals, with the period's input credit and reverse charge. */
  gstr3b(ctx: RequestContext, month: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const { b, choices, p, mode, head } = await this.shop(tx, ctx, month);
      const state = b.stateCode || '09';
      const base = { ...head, gstin: b.gstin ?? '', state };
      if (mode !== 'gst') return { ...base, gst: false, ...gstr3b(state, gstr1(state, [], []), []) };
      const range = { gte: day(p.start), lte: day(p.end) };
      const buys = await tx.purchaseDocument.findMany({ where: { kind: { in: ['bill', 'debit_note'] }, cancelledAt: null, taxMode: 'gst', date: range }, include: { party: { select: { name: true, gstin: true, gstType: true } }, lines: { orderBy: { position: 'asc' } } } });
      const items = new Map((await tx.item.findMany({ where: { id: { in: [...new Set(buys.flatMap((d) => d.lines.flatMap((l) => (l.itemId ? [l.itemId] : []))))] } }, select: { id: true, taxClass: true } })).map((i) => [i.id, i.taxClass]));
      const spent = await tx.expense.findMany({ where: { cancelledAt: null, date: range, tax: { gt: 0 } }, include: { lines: { orderBy: { position: 'asc' } } } });
      const docs = buys.map((d): Gstr3bDoc => ({
        id: d.id, kind: d.kind as 'bill' | 'debit_note', number: d.number, date: isoOf(d.date)!, name: d.party.name, gstin: d.partyGstin ?? d.party.gstin ?? '', gstType: d.partyGstType ?? d.party.gstType ?? '',
        inter: d.interState, reverseCharge: d.reverseCharge, taxable: d.taxable.toString(), tax: d.tax.toString(), cgst: d.cgst.toString(), sgst: d.sgst.toString(), igst: d.igst.toString(),
        transport: d.transport.toString(), labour: d.labour.toString(), chargeGst: d.chargeGst,
        lines: d.lines.map((l) => ({ taxClass: (l.taxClass as ReturnType<typeof taxClassOf> | null) ?? taxClassOf(l.gstRate.toString(), l.itemId ? items.get(l.itemId) : null), taxable: l.taxable.toString(), tax: l.tax.toString() })),
      }));
      for (const x of spent) {
        // split like the expense's own entry in the books
        const tax = money(x.tax.toString()), half = round2(tax.div(2));
        docs.push({
          id: x.id, kind: 'expense', number: x.number, date: isoOf(x.date)!, name: x.payee, gstin: x.supplierGstin, gstType: '', inter: x.interState, reverseCharge: x.reverseCharge,
          taxable: x.taxable.toString(), tax: tax.toString(), cgst: x.interState ? 0 : half, sgst: x.interState ? 0 : tax.minus(half), igst: x.interState ? tax : 0,
          lines: x.lines.map((l) => ({ taxClass: taxClassOf(l.gstRate.toString()), taxable: x.reverseCharge ? l.amount.toString() : money(l.amount.toString()).minus(l.tax.toString()), tax: l.tax.toString() })),
        });
      }
      return { ...base, gst: true, ...gstr3b(state, await this.salesTables(tx, state, p, choices.above5cr), docs) };
    });
  }

  private async salesTables(tx: Tx, state: string, p: GstPeriod, above5cr: boolean) {
    const range = { gte: day(p.start), lte: day(p.end) };
    const kinds = { in: ['invoice', 'credit_note'] };
    const docs = await tx.salesDocument.findMany({ where: { kind: kinds, cancelledAt: null, taxMode: 'gst', date: range }, include: { party: { select: { name: true, gstin: true, gstType: true } }, lines: { orderBy: { position: 'asc' } } } });
    const numbers = await tx.salesDocument.findMany({ where: { kind: kinds, date: range }, select: { kind: true, number: true, cancelledAt: true } });
    const ids = (k: (string | null)[]) => [...new Set(k.filter((x): x is string => !!x))];
    const items = new Map((await tx.item.findMany({ where: { id: { in: ids(docs.flatMap((d) => d.lines.map((l) => l.itemId))) } }, select: { id: true, kind: true, hsn: true, taxClass: true } })).map((i) => [i.id, i]));
    const units = new Map((await tx.unit.findMany()).map((u) => [u.code, u.uqc]));
    const invoices = new Map((await tx.salesDocument.findMany({ where: { id: { in: ids(docs.map((d) => (d.kind === 'credit_note' ? d.sourceId : null))) } }, select: { id: true, date: true, total: true } })).map((d) => [d.id, d]));
    const digits = hsnDigits(above5cr);
    const rows = docs.map((d): Gstr1Doc => {
      const inv = d.kind === 'credit_note' && d.sourceId ? invoices.get(d.sourceId) : undefined;
      return {
        id: d.id, kind: d.kind as Gstr1Doc['kind'], number: d.number, date: isoOf(d.date)!, name: d.party?.name ?? d.cashName,
        // what the bill was saved with; older bills take it from the party
        gstin: d.partyGstin ?? d.party?.gstin ?? '', gstType: d.partyGstType ?? d.party?.gstType ?? '', pos: d.placeOfSupply,
        taxable: d.taxable.toString(), tax: d.tax.toString(), cgst: d.cgst.toString(), sgst: d.sgst.toString(), igst: d.igst.toString(), total: d.total.toString(),
        transport: d.transport.toString(), labour: d.labour.toString(), chargeGst: d.chargeGst,
        against: inv ? { date: isoOf(inv.date)!, total: inv.total.toString() } : null,
        lines: d.lines.map((l) => {
          const it = l.itemId ? items.get(l.itemId) : undefined;
          const hsn = hsnFor(l.hsn, it?.hsn, digits);
          return {
            // services (SAC codes start with 99) have no quantity unit
            hsn, uqc: it?.kind === 'service' || hsn.startsWith('99') ? 'NA' : uqcOf(l.unit, units.get(l.unit)) || 'OTH', qty: l.qty.toString(), gstRate: l.gstRate.toString(),
            taxClass: (l.taxClass as ReturnType<typeof taxClassOf> | null) ?? taxClassOf(l.gstRate.toString(), it?.taxClass), taxable: l.taxable.toString(), tax: l.tax.toString(),
          };
        }),
      };
    });
    return gstr1(state, rows, numbers.map((n) => ({ kind: n.kind as Gstr1Doc['kind'], number: n.number, cancelled: !!n.cancelledAt })));
  }

  check(ctx: RequestContext, month: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const { b, choices, p, mode, head } = await this.shop(tx, ctx, month);
      const out: GstProblem[] = [];
      if (mode !== 'gst') return { ...head, gst: false, counts: { sales: 0, creditNotes: 0, purchases: 0, debitNotes: 0, expenses: 0 }, problems: out };

      const range = { gte: day(p.start), lte: day(p.end) };
      const party = { select: { name: true, gstin: true, gstType: true } } as const;
      const line = { select: { itemId: true, name: true, hsn: true, unit: true, gstRate: true, taxClass: true } } as const;
      const sales = await tx.salesDocument.findMany({ where: { kind: { in: ['invoice', 'credit_note'] }, cancelledAt: null, taxMode: 'gst', date: range }, include: { party, lines: line }, orderBy: [{ date: 'asc' }, { number: 'asc' }] });
      const buys = await tx.purchaseDocument.findMany({ where: { kind: { in: ['bill', 'debit_note'] }, cancelledAt: null, taxMode: 'gst', date: range }, include: { party }, orderBy: [{ date: 'asc' }, { number: 'asc' }] });
      const spent = await tx.expense.findMany({ where: { cancelledAt: null, date: range, tax: { gt: 0 } }, orderBy: [{ date: 'asc' }, { number: 'asc' }] });

      const state = b.stateCode || '09';
      const own = !b.gstin ? 'Your GSTIN is not entered.' : gstinProblem(b.gstin) ?? (b.gstin.slice(0, 2) !== state ? 'Your GSTIN is of another state than the one chosen.' : null);
      if (own) out.push({ level: 'fix', area: 'Shop', title: 'Your business', detail: own, ref: { type: 'settings', id: '' } });

      /* sales and credit notes */
      const items = new Map((await tx.item.findMany({ where: { id: { in: [...new Set(sales.flatMap((d) => d.lines.flatMap((l) => (l.itemId ? [l.itemId] : []))))] } }, select: { id: true, kind: true, hsn: true, taxClass: true } })).map((i) => [i.id, i]));
      const noHsn = new Map<string, { name: string; id: string; bills: Set<string> }>();
      const digits = hsnDigits(choices.above5cr);
      const shortHsn = new Map<string, { name: string; id: string; hsn: string; b2b: boolean; bills: Set<string> }>();
      const units = new Map<string, Set<string>>();
      for (const d of sales) {
        const ref = { type: d.kind === 'invoice' ? ('sale' as const) : ('credit_note' as const), id: d.id };
        const who = d.party?.name ?? d.cashName;
        const add = (level: GstProblem['level'], detail: string) => out.push({ level, area: 'Sales', title: `${d.number} · ${who}`, detail, ref });
        // what the bill was saved with; older bills take it from the party
        const gstin = d.partyGstin ?? d.party?.gstin ?? '';
        const type = d.partyGstType ?? d.party?.gstType ?? '';
        const bad = gstin ? gstinProblem(gstin) : null;
        if (bad) add('fix', `${bad} Correct it on the party, then open this bill and save it again.`);
        else if (!gstin && REGISTERED.test(type)) add('fix', 'This party is marked as registered but has no GSTIN. Add it on the party, then open this bill and save it again.');
        if (!GST_NUMBER.test(d.number)) add('fix', 'The GST portal takes numbers of up to 16 characters: letters, digits, - and / only. Change the prefix in Settings › Transactions.');
        if (money(d.tax.toString()).gt(0) && isInterState(state, d.placeOfSupply || state, type) !== money(d.igst.toString()).gt(0))
          add('fix', money(d.igst.toString()).gt(0) ? 'This bill has IGST, but it should have CGST and SGST.' : 'This bill has CGST and SGST, but it should have IGST.');
        if (d.kind === 'invoice' && !d.chargeGst && money(d.transport.toString()).plus(d.labour.toString()).gt(0)) add('look', 'Transport or labour is charged without GST. Ask your CA if GST applies (Settings › Taxes & GST).');
        for (const l of d.lines) {
          const it = l.itemId ? items.get(l.itemId) : undefined;
          const cls = l.taxClass ?? taxClassOf(l.gstRate.toString(), it?.taxClass);
          if (cls === 'nongst') continue;
          if (l.itemId && !l.hsn && !it?.hsn) {
            const n = noHsn.get(l.itemId) ?? { name: l.name, id: l.itemId, bills: new Set<string>() };
            n.bills.add(d.number);
            noHsn.set(l.itemId, n);
          }
          const hsn = hsnFor(l.hsn, it?.hsn, digits);
          if (l.itemId && hsn && hsn.length < digits) {
            const n = shortHsn.get(l.itemId) ?? { name: l.name, id: l.itemId, hsn, b2b: false, bills: new Set<string>() };
            n.b2b ||= !!gstin;
            n.bills.add(d.number);
            shortHsn.set(l.itemId, n);
          }
          if (l.unit && it?.kind !== 'service') (units.get(l.unit) ?? units.set(l.unit, new Set()).get(l.unit)!).add(d.number);
        }
      }
      const bills = (s: Set<string>) => (s.size === 1 ? [...s][0]! : `${s.size} bills`);
      for (const n of noHsn.values()) out.push({ level: 'fix', area: 'Items', title: n.name, detail: `No HSN / SAC code. Sold on ${bills(n.bills)}.`, ref: { type: 'item', id: n.id } });
      // up to ₹5 crore, the 4 digits are a must only on sales to parties with a GSTIN
      for (const n of shortHsn.values()) out.push({ level: n.b2b || choices.above5cr ? 'fix' : 'look', area: 'Items', title: n.name, detail: `HSN / SAC code ${n.hsn} is too short: your return needs at least ${digits} digits. Sold on ${bills(n.bills)}.`, ref: { type: 'item', id: n.id } });
      for (const u of await tx.unit.findMany({ where: { code: { in: [...units.keys()] } } }))
        if (!uqcOf(u.code, u.uqc)) out.push({ level: 'fix', area: 'Units', title: u.name ? `${u.code} (${u.name})` : u.code, detail: `Choose the GST portal’s unit for it. Used on ${bills(units.get(u.code)!)}.`, ref: { type: 'unit', id: u.id } });

      /* purchases: what input credit needs */
      const fyStart = `${Number(p.from.slice(5)) >= 4 ? p.from.slice(0, 4) : Number(p.from.slice(0, 4)) - 1}-04-01`;
      const refs = buys.filter((d) => d.kind === 'bill' && d.supplierRef).map((d) => d.supplierRef);
      const same = refs.length ? await tx.purchaseDocument.findMany({ where: { kind: 'bill', cancelledAt: null, supplierRef: { in: refs }, date: { gte: day(fyStart), lte: day(p.end) } }, select: { id: true, partyId: true, supplierRef: true, number: true } }) : [];
      for (const d of buys) {
        const isBill = d.kind === 'bill';
        const ref = { type: isBill ? ('purchase' as const) : ('debit_note' as const), id: d.id };
        const add = (level: GstProblem['level'], detail: string) => out.push({ level, area: 'Purchases', title: `${d.number} · ${d.party.name}`, detail, ref });
        const taxed = money(d.tax.toString()).gt(0);
        const gstin = d.partyGstin ?? d.party.gstin;
        const bad = gstin ? gstinProblem(gstin) : null;
        if (bad) add('fix', `${bad} Correct it on the supplier, then open this bill and save it again.`);
        else if (!gstin && taxed && !d.reverseCharge) add('fix', 'GST is claimed on this bill, but the supplier has no GSTIN. An unregistered supplier can’t charge GST.');
        if (!isBill || !taxed || d.reverseCharge) continue;
        if (!d.supplierRef) add('fix', 'The supplier’s bill no. is not entered. It is needed to match your input credit.');
        if (!d.supplierDate) add('fix', 'The supplier’s bill date is not entered. It is needed to match your input credit.');
        const twin = same.find((x) => x.id !== d.id && x.partyId === d.partyId && x.supplierRef === d.supplierRef);
        if (twin) add('look', `The supplier’s bill no. ${d.supplierRef} is also on ${twin.number}. Check it is not entered twice.`);
      }

      for (const x of spent) {
        const add = (detail: string) => out.push({ level: 'fix', area: 'Expenses', title: [x.number, x.payee].filter(Boolean).join(' · '), detail, ref: { type: 'expense', id: 'EX:' + x.number } });
        if (x.reverseCharge) continue;
        const bad = x.supplierGstin ? gstinProblem(x.supplierGstin) : 'GST is claimed on this expense, but the supplier’s GSTIN is not entered.';
        if (bad) add(bad);
        if (!x.reference) add('The bill no. is not entered. It is needed to match your input credit.');
      }

      const n = (A: { kind: string }[], k: string) => A.filter((d) => d.kind === k).length;
      return {
        ...head, gst: true,
        counts: { sales: n(sales, 'invoice'), creditNotes: n(sales, 'credit_note'), purchases: n(buys, 'bill'), debitNotes: n(buys, 'debit_note'), expenses: spent.length },
        problems: [...out.filter((p) => p.level === 'fix'), ...out.filter((p) => p.level === 'look')],
      };
    });
  }

  /** Returns are filed up to the end of `month` or its quarter (null = none): documents dated till then are locked. Owner only. */
  setFiled(ctx: RequestContext, month: string | null) {
    if (ctx.role !== 'owner') throw new ForbiddenException({ message: 'Only the shop owner can mark a GST return as filed or reopen it.', code: ASK_OWNER });
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const before = await tx.businessSettings.findUniqueOrThrow({ where: { businessId: ctx.businessId! } });
      // quarterly returns: the whole quarter the month is in
      const p = month ? gstPeriod(month, gstChoices(before.data as Record<string, unknown>).quarterly) : null;
      const till = p?.end ?? null;
      if (p && p.end >= todayIst()) throw new BadRequestException({ message: `${p.name} is not over yet.` });
      await tx.businessSettings.update({ where: { businessId: ctx.businessId! }, data: { gstFiledTill: till ? day(till) : null } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'update', entity: 'gst_filed', before: { filedTill: isoOf(before.gstFiledTill) }, after: { filedTill: till }, ip: ctx.ip });
      return { filedTill: till };
    });
  }

  /** The GST portal's unit for one of the shop's units. */
  setUnit(ctx: RequestContext, id: string, uqc: string) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const u = await tx.unit.findFirst({ where: { id } });
      if (!u) throw new NotFoundException({ message: 'That unit was not found.' });
      await tx.unit.update({ where: { id }, data: { uqc } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'update', entity: 'unit', entityId: id, before: { uqc: u.uqc }, after: { uqc }, ip: ctx.ip });
      return { id, code: u.code, uqc };
    });
  }
}
