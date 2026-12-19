/** Team setup (owner, 19 Dec 2026): what its screens share. Built from the app's own tables, cards and small window. */
import type { ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { addDays, MARKS, monthEnd, monthStart, weekdayOf, type BeatRow, type Mark, type TeamOverview } from '@billing/shared';
import { api } from '../../lib/api';
import { dmy, inr, inr2f } from '../../lib/format';
import { today } from '../../lib/time';
import type { SlModalProps } from '../sales/SlModal';
import { ui } from '../../styles/uiSize';

export type Period = 'today' | 'week' | 'month' | 'last';
export const PERIODS: [Period, string][] = [['today', 'Today'], ['week', 'This week'], ['month', 'This month'], ['last', 'Last month']];
/** A period up to today; the week starts on Monday. */
export function rangeOf(p: Period): { from: string; to: string } {
  const T = today(), m = T.slice(0, 7);
  if (p === 'today') return { from: T, to: T };
  if (p === 'week') return { from: addDays(T, -((weekdayOf(T) + 6) % 7)), to: T };
  if (p === 'month') return { from: monthStart(m), to: T };
  const last = addDays(monthStart(m), -1).slice(0, 7);
  return { from: monthStart(last), to: monthEnd(last) };
}
export const TEAM_KEY = 'team-overview';
/** Orders and visits come in from the road: looked up again every half minute. */
export const useOverview = (p: Period) => {
  const r = rangeOf(p);
  return useQuery({ queryKey: [TEAM_KEY, r.from, r.to], queryFn: () => api<TeamOverview>(`/team/overview?from=${r.from}&to=${r.to}`), refetchInterval: 30_000 });
};

export const MARK_CLASS: Record<Mark, string> = { present: 'g', half: 'a', absent: 'r', leave: 'b' };
export const MarkText = ({ mark }: { mark: Mark | null }) => (mark ? <span className={`stt ${MARK_CLASS[mark]}`}>{MARKS.find((m) => m.key === mark)!.label}</span> : <span className="mu">Not marked</span>);
export const clock = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' }) : '');
/** A share with the theme's thin bar under it. */
export const Share = ({ pct, sub }: { pct: number | null; sub?: ReactNode }) => (pct === null ? <span className="mu">—</span> : <div style={{ minWidth: 92, padding: ui.sp('3px 0') }}><b>{pct}%</b>{sub ? <small className="mu" style={{ display: 'inline' }}> {sub}</small> : null}<div className="bar" style={{ marginTop: ui.sp(4) }}><i style={{ display: 'block', height: '100%', background: 'var(--ac)', width: `${Math.min(100, pct)}%` }}></i></div></div>);
export const Tile = ({ label, value, sub }: { label: string; value: ReactNode; sub?: ReactNode }) => <div><small>{label}</small><b>{value}</b>{sub ? <small>{sub}</small> : null}</div>;
export const Seg = <K extends string>({ id, of, on, pick }: { id: string; of: [K, string][]; on: K; pick: (k: K) => void }) => (
  <div className="seg2 sm" id={id}>{of.map(([k, l]) => <button type="button" data-k={k} className={on === k ? 'on' : ''} aria-pressed={on === k} key={k} onClick={() => pick(k)}>{l}</button>)}</div>
);
export const val = (id: string) => (document.getElementById(id) as HTMLInputElement | HTMLSelectElement | null)?.value ?? '';
export const setErr = (id: string, m: string) => { const e = document.getElementById(id); if (e) e.textContent = m; };

/** A beat's customers, the one waiting longest first. */
export function beatModal(b: BeatRow, period: string): SlModalProps {
  const L = [...b.customers].sort((x, y) => (x.lastVisit ?? '').localeCompare(y.lastVisit ?? ''));
  return {
    title: b.name, wide: 1, sub: `${b.staffName || 'Nobody on it'} · ${period} · ${b.done} of ${b.planned} planned visits done`,
    body: <div className="tw" style={{ margin: 0, maxHeight: '55vh', overflow: 'auto' }} id="btCust"><table className="ptt2 pyt"><thead><tr><th>Customer</th><th>Last visit</th><th className="n">Visits</th><th className="n">Orders</th><th className="n">Order value</th><th className="n">Collected</th><th>No order because</th></tr></thead>
      <tbody>{L.map((c) => <tr key={c.id}><td><b>{c.name}</b>{c.phone ? <small className="mu" style={{ display: 'block' }}>{c.phone}</small> : null}</td><td>{c.lastVisit ? dmy(c.lastVisit) : <span className="neg">Never</span>}</td><td className="n">{c.visits}</td><td className="n">{c.orders}</td><td className="n">{inr2f(c.ordersValue)}</td><td className="n">{inr2f(c.collected)}</td><td>{c.reason || '—'}</td></tr>)}</tbody></table></div>,
  };
}
export const Empty = ({ t, s, children }: { t: string; s: string; children?: ReactNode }) => <div className="ptempty pue"><b>{t}</b><span>{s}</span>{children}</div>;
export const PAD = { padding: ui.sp('12px 16px'), alignItems: 'center' } as const;
export { inr, inr2f };
