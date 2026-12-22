import { describe, expect, it } from 'vitest';
import { daysText, monthBefore, plannedVisits, salaryFor, share } from '../src/team';

const base = { salary: '15500', month: '2026-12', joinedOn: '2026-04-01', leftOn: null, marks: [] };
describe('salaryFor', () => {
  it('pays the whole month when nothing cuts it, also for unmarked days and paid leave', () => {
    expect(salaryFor({ ...base, marks: [{ date: '2026-12-03', mark: 'leave' }, { date: '2026-12-04', mark: 'present' }, { date: '2026-12-05', mark: null }] })).toMatchObject({ days: 31, paidDays: 31, leave: 1, earned: '15500.00' });
  });
  it('cuts a day for an absence and half for a half day', () => {
    expect(salaryFor({ ...base, marks: [{ date: '2026-12-03', mark: 'absent' }, { date: '2026-12-04', mark: 'half' }] })).toMatchObject({ absent: 1, half: 1, paidDays: 29.5, earned: '14750.00' });
  });
  it('counts only the days between joining and leaving, and only marks inside them', () => {
    expect(salaryFor({ ...base, joinedOn: '2026-12-22', marks: [{ date: '2026-12-01', mark: 'absent' }] })).toMatchObject({ onRoll: 10, absent: 0, earned: '5000.00' });
    expect(salaryFor({ ...base, leftOn: '2026-12-10' })).toMatchObject({ onRoll: 10, earned: '5000.00' });
    expect(salaryFor({ ...base, joinedOn: '2027-01-01' })).toMatchObject({ onRoll: 0, earned: '0.00' });
  });
  it('rounds to whole rupees and knows February', () => {
    expect(salaryFor({ ...base, salary: '10000', marks: [{ date: '2026-12-03', mark: 'absent' }] }).earned).toBe('9677.00');
    expect(salaryFor({ ...base, month: '2027-02' }).days).toBe(28);
    expect(salaryFor({ ...base, month: '2028-02' }).days).toBe(29);
  });
});

describe('plannedVisits', () => {
  const plan = { beatId: 'b', staffId: 's', from: '2026-12-01', to: null, days: [1, 4], partyIds: ['p', 'q'] };
  it('plans each customer on each of the beat’s days', () => {
    // 14 Dec 2026 is a Monday, 17 a Thursday
    expect(plannedVisits([plan], '2026-12-14', '2026-12-20').map((v) => v.date + v.partyId)).toEqual(['2026-12-14p', '2026-12-14q', '2026-12-17p', '2026-12-17q']);
  });
  it('keeps to the days a plan was in force; one closed on its first day plans nothing', () => {
    expect(plannedVisits([{ ...plan, to: '2026-12-16' }], '2026-12-14', '2026-12-20')).toHaveLength(2);
    expect(plannedVisits([{ ...plan, from: '2026-12-17' }], '2026-12-14', '2026-12-20')).toHaveLength(2);
    expect(plannedVisits([{ ...plan, from: '2026-12-17', to: '2026-12-16' }], '2026-12-14', '2026-12-20')).toEqual([]);
  });
  it('says the days and shares plainly', () => {
    expect(daysText([0, 1, 4])).toBe('Mon, Thu, Sun');
    expect(share(1, 3)).toBe(33);
    expect(share(0, 0)).toBeNull();
  });
});

describe('the same day a month earlier', () => {
  it('stops at the end of a shorter month', () => {
    expect(monthBefore('2026-12-22')).toBe('2026-11-22');
    expect(monthBefore('2026-03-31')).toBe('2026-02-28');
    expect(monthBefore('2026-01-05')).toBe('2025-12-05');
  });
});
