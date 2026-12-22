/**
 * Team setup (owner, 19 Dec 2026): staff, attendance, payroll, beats and how each person is doing.
 * The sums live here so the server and every app work them out the same way.
 */
import { z } from 'zod';
import { money, type Money } from './money.js';
import { addDays } from './dates.js';
import { monthEnd } from './gst.js';
import { XP_MODES } from './expenses.js';
import type { RoleKey } from './permissions.js';

const isoDate = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, 'Choose a date.');
const amount = z.union([z.string(), z.number()]).optional().default('')
  .transform((v) => String(v).replace(/[,₹\s]/g, ''))
  .refine((v) => v === '' || (/^\d+(\.\d+)?$/.test(v) && Number(v) < 1e10), 'Enter the amount in figures.');
const month = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, 'Choose a month.');

/* ───────── attendance and salary ───────── */

export const MARKS = [
  { key: 'present', label: 'Present' }, { key: 'half', label: 'Half day' }, { key: 'absent', label: 'Absent' }, { key: 'leave', label: 'Paid leave' },
] as const;
export type Mark = (typeof MARKS)[number]['key'];

export const monthDays = (m: string): number => new Date(Date.UTC(+m.slice(0, 4), +m.slice(5, 7), 0)).getUTCDate();
export const monthStart = (m: string): string => `${m}-01`;

export interface SalaryIn { salary: string; month: string; joinedOn: string; leftOn: string | null; marks: { date: string; mark: string | null }[] }
/**
 * A month's salary: the monthly amount ÷ the days in that month, for each day worked. Only absent
 * and half days cut it: a day nobody marked, a paid leave and a weekly off are paid.
 */
export function salaryFor(p: SalaryIn) {
  const days = monthDays(p.month), start = monthStart(p.month), end = monthEnd(p.month);
  const from = p.joinedOn > start ? p.joinedOn : start, to = p.leftOn && p.leftOn < end ? p.leftOn : end;
  const onRoll = from > to ? 0 : +to.slice(8) - +from.slice(8) + 1;
  const inside = p.marks.filter((m) => m.date >= from && m.date <= to);
  const absent = inside.filter((m) => m.mark === 'absent').length, half = inside.filter((m) => m.mark === 'half').length;
  const leave = inside.filter((m) => m.mark === 'leave').length;
  const paidDays = onRoll - absent - half / 2;
  // whole rupees: that is what is handed over
  const earned: Money = money(p.salary || 0).times(paidDays).div(days).toDecimalPlaces(0);
  return { days, onRoll, absent, half, leave, paidDays, earned: earned.toFixed(2) };
}

/* ───────── beats ───────── */

/** 0 = Sunday, as JavaScript counts. Shown Monday first. */
export const WEEKDAYS = [[1, 'Mon'], [2, 'Tue'], [3, 'Wed'], [4, 'Thu'], [5, 'Fri'], [6, 'Sat'], [0, 'Sun']] as const;
export const weekdayOf = (iso: string): number => new Date(iso + 'T00:00:00Z').getUTCDay();
export const daysText = (d: readonly number[]): string => (d.length === 7 ? 'Every day' : WEEKDAYS.filter(([k]) => d.includes(k)).map(([, l]) => l).join(', '));

export const NO_ORDER_REASONS = ['Shop closed', 'Owner not there', 'Has enough stock', 'Money problem', 'Buys from someone else', 'Rate is high', 'Come later'] as const;

/** Why a shop gave no money (owner, 22 Dec 2026). Kept apart from visits: it alone does not finish a shop. */
export const NO_PAYMENT_REASONS = ['Owner not there', 'Will pay next visit', 'Will pay online', 'Money problem', 'Bill does not match', 'Shop closed'] as const;
/** Why a salesman asks to move a customer to another beat. The last one needs a note. */
export const SHIFT_REASONS = ['Shop is nearer to that beat', 'Shop is closed on this day', 'Customer asked for that day', 'This beat has too many shops', 'Shop has moved', 'Other reason'] as const;

export interface BeatPlan { beatId: string; staffId: string | null; from: string; to: string | null; days: number[]; partyIds: string[] }
/** Every customer visit planned in a period: one for each customer, on each of the beat's days. */
export function plannedVisits(plans: BeatPlan[], from: string, to: string): { date: string; beatId: string; staffId: string | null; partyId: string }[] {
  const out: { date: string; beatId: string; staffId: string | null; partyId: string }[] = [];
  for (const p of plans) {
    const a = p.from > from ? p.from : from, b = p.to && p.to < to ? p.to : to;
    for (let d = a; d <= b; d = addDays(d, 1)) if (p.days.includes(weekdayOf(d))) for (const partyId of p.partyIds) out.push({ date: d, beatId: p.beatId, staffId: p.staffId, partyId });
  }
  return out;
}
/** The same day a month earlier, or that month's last day: 31 Mar gives 28 Feb. */
export function monthBefore(iso: string): string {
  const m = addDays(monthStart(iso.slice(0, 7)), -1).slice(0, 7);
  return `${m}-${String(Math.min(+iso.slice(8), monthDays(m))).padStart(2, '0')}`;
}
/** A share as a whole number, or null when there is nothing to take it of. */
export const share = (part: number, whole: number): number | null => (whole > 0 ? Math.round((part / whole) * 100) : null);

/* ───────── what the screens send ───────── */

export const staffSchema = z.object({
  name: z.string().trim().min(1, 'Enter the name.').max(120),
  phone: z.string().trim().max(20).default('').transform((v) => v.replace(/\D/g, '')).refine((v) => !v || v.length === 10, 'Mobile should be 10 digits.'),
  job: z.string().trim().max(60).default(''),
  salary: amount, target: amount,
  joinedOn: isoDate, leftOn: isoDate.nullable().default(null),
}).refine((s) => !s.leftOn || s.leftOn >= s.joinedOn, { message: 'The last day can’t be before the joining day.', path: ['leftOn'] });
export type StaffInput = z.infer<typeof staffSchema>;

export const attendanceSchema = z.object({ staffId: z.string().uuid(), date: isoDate, mark: z.enum(['present', 'half', 'absent', 'leave']).nullable() });
export type AttendanceInput = z.infer<typeof attendanceSchema>;

const pay = { staffId: z.string().uuid(), date: isoDate, mode: z.enum(XP_MODES).exclude(['Cheque']).default('Cash'), note: z.string().trim().max(200).default('') };
export const advanceSchema = z.object({ ...pay, amount: amount.refine((v) => Number(v) > 0, 'Enter the amount.') });
export type AdvanceInput = z.infer<typeof advanceSchema>;
export const salarySchema = z.object({ ...pay, month, bonus: amount, advanceCut: amount, /** what the screen showed; refused if it changed meanwhile */ net: amount });
export type SalaryInput = z.infer<typeof salarySchema>;

export const beatSchema = z.object({
  name: z.string().trim().min(1, 'Enter the beat’s name.').max(80),
  staffId: z.string().uuid().nullable().default(null),
  days: z.array(z.number().int().min(0).max(6)).min(1, 'Choose at least one day.').transform((d) => [...new Set(d)].sort()),
  partyIds: z.array(z.string().uuid()).min(1, 'Choose at least one customer.').max(500).transform((p) => [...new Set(p)]),
});
export type BeatInput = z.infer<typeof beatSchema>;

export const visitSchema = z.object({ partyId: z.string().uuid(), reason: z.enum(NO_ORDER_REASONS, { errorMap: () => ({ message: 'Choose why there was no order.' }) }), note: z.string().trim().max(200).default('') });
export type VisitInput = z.infer<typeof visitSchema>;
export const noPaymentSchema = z.object({ partyId: z.string().uuid(), reason: z.enum(NO_PAYMENT_REASONS, { errorMap: () => ({ message: 'Choose why there was no payment.' }) }), note: z.string().trim().max(200).default('') });
export type NoPaymentInput = z.infer<typeof noPaymentSchema>;
export const shiftSchema = z.object({
  partyIds: z.array(z.string().uuid()).min(1, 'Choose at least one customer.').max(100).transform((p) => [...new Set(p)]),
  fromBeatId: z.string().uuid(), toBeatId: z.string().uuid(),
  reason: z.enum(SHIFT_REASONS, { errorMap: () => ({ message: 'Choose a reason.' }) }), note: z.string().trim().max(200).default(''),
}).refine((s) => s.fromBeatId !== s.toBeatId, { message: 'Choose another beat to move to.', path: ['toBeatId'] })
  .refine((s) => s.reason !== 'Other reason' || s.note, { message: 'Write the reason in the note.', path: ['note'] });
export type ShiftInput = z.infer<typeof shiftSchema>;
export const shiftRejectSchema = z.object({ note: z.string().trim().max(200).default('') });
export const rangeSchema = z.object({ from: isoDate, to: isoDate }).refine((r) => r.from <= r.to, 'The first date is after the last one.');
export const monthQuerySchema = z.object({ month });

/* ───────── what the server answers ───────── */

export interface StaffRow {
  id: string; name: string; phone: string; job: string; role: RoleKey | null; login: boolean;
  salary: string; target: string; joinedOn: string; leftOn: string | null;
}
export interface PayrollRow extends StaffRow {
  days: number; onRoll: number; absent: number; half: number; leave: number; paidDays: number; earned: string;
  /** advance given and not yet cut from a salary */
  advance: string;
  paid: { id: string; date: string; mode: string; amount: string; bonus: string; advanceCut: string; number: string; earned: string } | null;
  advances: { id: string; date: string; mode: string; amount: string; note: string; number: string }[];
}
export interface AttendanceRow { staffId: string; name: string; job: string; mark: Mark | null; startedAt: string | null; endedAt: string | null; locked: boolean }
/** One person's month, for the day by day list. */
export interface AttendanceMonthRow { staffId: string; name: string; job: string; joinedOn: string; leftOn: string | null; marks: { date: string; mark: Mark }[] }
export interface OverviewStaff {
  id: string; name: string; job: string; role: RoleKey | null; leftOn: string | null; today: Mark | null; startedAt: string | null; endedAt: string | null;
  orders: number; ordersValue: string; bills: number; billsValue: string; collected: string;
  planned: number; plannedDone: number; visits: number; productive: number; strike: number | null; coverage: number | null;
  /** this month, against the monthly target */
  target: string; achieved: string; achievedPct: number | null;
  beatsToday: string[];
}
export interface BeatCustomer { id: string; name: string; phone: string; lastVisit: string | null; visits: number; orders: number; ordersValue: string; collected: string; reason: string }
export interface BeatRow {
  id: string; name: string; staffId: string | null; staffName: string; days: number[]; customers: BeatCustomer[];
  planned: number; done: number; coverage: number | null; visits: number; productive: number; strike: number | null; ordersValue: string; collected: string;
}
export interface TeamOverview { staff: OverviewStaff[]; beats: BeatRow[]; reasons: { reason: string; count: number }[] }
export interface MyBeat {
  staff: { id: string; name: string; target: string; achieved: string; achievedPct: number | null; /** today's orders and payments, from any customer */ ordersToday: string; collectedToday: string } | null;
  startedAt: string | null; endedAt: string | null;
  beats: { id: string; name: string; customers: { id: string; done: 'order' | 'payment' | 'no_order' | null; reason: string; /** today's order, or payment when there was no order */ amount: string }[] }[];
}

/**
 * A salesman's own past, for the phone's visit and beat cards: the beat days planned for them (newest
 * first, all of a day's beats together) and the visits noted without an order. Their orders and
 * payments come from their own lists.
 */
export interface MyBeatHistory {
  from: string;
  days: { date: string; beats: string[]; partyIds: string[] }[];
  visits: { partyId: string; date: string; reason: string; note: string; at: string }[];
  /** why there was no payment, where the salesman noted it */
  noPayments: { partyId: string; date: string; reason: string; note: string; at: string }[];
}

/** One of the salesman's beats, with this month up to today at the customers that were on it. */
export interface MyBeatRow {
  id: string; name: string; days: number[]; partyIds: string[];
  month: {
    planned: number; done: number; orders: number; ordersValue: string; payments: number; collected: string;
    /** customers on the beat this month (one moved away still counts), those who ordered, and visits that brought no order */
    shops: number; ordered: number; noOrder: number;
    /** orders of the month before, up to the same day */
    before: string;
  };
}
export interface MyBeats { today: string; before: string; beats: MyBeatRow[] }

/** A salesman's wish to move a customer to another beat; the owner or a manager decides. */
export interface BeatShift {
  id: string; date: string; party: { id: string; name: string }; from: { id: string; name: string; days: number[] }; to: { id: string; name: string; days: number[]; customers: number };
  reason: string; note: string; status: 'pending' | 'approved' | 'rejected'; /** the first day on the new beat */ startsOn: string | null;
  by: string; balance: string; decidedBy: string; decideNote: string; decidedAt: string | null;
}
