/** The Team pages (owner, 19 Dec 2026; new layout 20 Dec 2026): what they share. The look is in team.css. */
import type { ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { addDays, MARKS, monthEnd, monthStart, weekdayOf, type BeatRow, type Mark, type TeamOverview } from '@billing/shared';
import { api } from '../../lib/api';
import { dmy, fmtD, inr, inr2f } from '../../lib/format';
import { useStyles } from '../../lib/useStyles';
import { Icon } from '../../components/Icon';
import type { IconName } from '../../components/icon-paths';
import css from './team.css?inline';
import { today } from '../../lib/time';
import type { Party } from '../parties/PartiesPage';
import type { SlModalProps } from '../sales/SlModal';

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
export const clock = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' }) : '');
/** One Team page. */
export function Page({ id, children }: { id: string; children?: ReactNode }) {
  useStyles([css], 'team');
  return <section id={id} className="tms">{children}</section>;
}
export const Head = ({ t, s, children }: { t: string; s: ReactNode; children?: ReactNode }) => <div className="tmh"><div><h1>{t}</h1><p>{s}</p></div>{children}</div>;
export const Title = ({ t, s }: { t: string; s?: ReactNode }) => <div className="tmt2"><h2>{t}</h2>{s ? <p>{s}</p> : null}</div>;
const initials = (n: string) => { const w = n.trim().split(/\s+/); return ((w[0]?.[0] ?? '') + (w.length > 1 ? w[w.length - 1]![0] : '')).toUpperCase(); };
/** A person (or a customer, with `mark` in the circle): the name, and a line under it. */
export const Who = ({ n, s, off, mark, cls }: { n: ReactNode; s?: ReactNode; off?: boolean; mark?: ReactNode; cls?: string }) => <div className="tmwho"><span className={`tmav ${cls ?? (off ? 'gone' : '')}`} aria-hidden="true">{mark ?? initials(String(n))}</span><div><b>{n}</b>{s ? <small>{s}</small> : null}</div></div>;
export const Pill = ({ c = '', dot, children }: { c?: string; dot?: boolean; children: ReactNode }) => <span className={`tmpill ${c}${dot ? ' dot' : ''}`}>{children}</span>;
export const MarkPill = ({ mark }: { mark: Mark | null }) => (mark ? <Pill dot c={MARK_CLASS[mark]}>{MARKS.find((m) => m.key === mark)!.label}</Pill> : <Pill dot c="x">Not marked</Pill>);
export const Bar = ({ pct, low, cls = '' }: { pct: number; low?: boolean; cls?: string }) => <div className={`tmbar ${cls}${low ? ' low' : ''}`}><i style={{ width: `${Math.max(0, Math.min(100, pct))}%` }}></i></div>;
/** A share of planned visits under this is shown in amber, and of visits with an order. */
export const LOW = { coverage: 60, strike: 45 };
export const Seg = <K extends string>({ id, of, on, pick }: { id: string; of: [K, string, IconName?][]; on: K; pick: (k: K) => void }) => (
  <div className="tmseg" id={id}>{of.map(([k, l, i]) => <button type="button" data-k={k} className={on === k ? 'on' : ''} aria-pressed={on === k} key={k} onClick={() => pick(k)}>{i ? <Icon name={i} /> : null}{l}</button>)}</div>
);
/** One month or day back and forward. */
export const Step = ({ id, text, what, back, next }: { id: string; text: string; what: string; back: (() => void) | null; next: (() => void) | null }) => (
  <div className="tmstep" id={id}><button type="button" aria-label={`Earlier ${what}`} disabled={!back} onClick={back ?? undefined}><Icon name="cr" /></button><b aria-live="polite">{text}</b><button type="button" aria-label={`Later ${what}`} disabled={!next} onClick={next ?? undefined}><Icon name="cr" /></button></div>
);
export const plural = (n: number, one: string, more = `${one}s`) => `${n} ${n === 1 ? one : more}`;
/** "1 Dec to 19 Dec 2026" */
export const spanText = (a: string, b: string) => (a === b ? fmtD(a) : `${a.slice(0, 4) === b.slice(0, 4) ? fmtD(a).replace(/ \d{4}$/, '') : fmtD(a)} to ${fmtD(b)}`);
export const daysBetween = (a: string, b: string) => Math.round((Date.parse(b) - Date.parse(a)) / 864e5);
/** Opens on a click or Enter, but not when a button inside is used. */
export const opens = (f: () => void) => ({ tabIndex: 0, onClick: (e: React.MouseEvent) => { if (!(e.target as HTMLElement).closest('button')) f(); }, onKeyDown: (e: React.KeyboardEvent) => { if (e.key === 'Enter' && e.target === e.currentTarget) f(); } });
/** Customers no beat visits. */
export function useLoose(beats: BeatRow[] | undefined) {
  const parties = useQuery({ queryKey: ['parties'], queryFn: () => api<Party[]>('/parties') });
  const customers = (parties.data ?? []).filter((p) => p.kind !== 'supplier'), on = new Set((beats ?? []).flatMap((b) => b.customers.map((c) => c.id)));
  return { customers, loose: beats?.length ? customers.filter((p) => !on.has(p.id)) : [] };
}
export const LooseNote = ({ L, children }: { L: Party[]; children: ReactNode }) => <div className="tmnote" id="btLoose"><Icon name="alert" /><div><b>{plural(L.length, 'customer is', 'customers are')} on no beat</b><span>{L.slice(0, 3).map((p) => p.name).join(', ')}{L.length > 3 ? ` and ${L.length - 3} more` : ''}</span></div>{children}</div>;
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
export { dmy, fmtD, inr, inr2f };
