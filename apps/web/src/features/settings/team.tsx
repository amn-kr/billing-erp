/** Settings › Team: the Details window of one person (owner, 19 Dec 2026): role, from and to, and what happened when. */
import type { ReactNode } from 'react';
import { ROLE_LABELS, todayIst, type RoleKey, type TeamEvent } from '@billing/shared';
import { dmy } from '../../lib/format';
import type { SlModalProps } from '../sales/SlModal';
import { ui } from '../../styles/uiSize';

export interface TeamPerson { name: string; email: string; role: RoleKey; status: 'working' | 'removed' | 'waiting' | 'cancelled' | 'expired'; history: TeamEvent[] }

export const STATUS: Record<TeamPerson['status'], { t: string; c: string }> = {
  working: { t: 'Working', c: 'g' }, removed: { t: 'Removed', c: 'r' }, waiting: { t: 'Not joined yet', c: 'a' }, cancelled: { t: 'Cancelled', c: 'r' }, expired: { t: 'Expired', c: 'x' },
};
/** A moment as its day in India. */
export const dayOf = (iso: string) => dmy(todayIst(new Date(iso)));

/** From when to when a person worked here; someone who came back has more than one period. */
export function periods(h: TeamEvent[]): { from: string; to: string | null }[] {
  const out: { from: string; to: string | null }[] = [];
  for (const e of h) {
    const last = out[out.length - 1];
    if (e.what === 'joined' && (!last || last.to)) out.push({ from: e.at, to: null });
    if (e.what === 'removed' && last && !last.to) last.to = e.at;
  }
  return out;
}
/** "19/12/2026 to today", or when the invite was sent and cancelled. */
export function span(p: TeamPerson): string {
  const w = periods(p.history);
  if (w.length) return w.map((x) => (x.to ? `${dayOf(x.from)} to ${dayOf(x.to)}` : `since ${dayOf(x.from)}`)).join(', ');
  const last = (what: TeamEvent['what']) => p.history.filter((e) => e.what === what).pop();
  const sent = last('invited'), end = last('cancelled') ?? last('expired');
  return `invited ${sent ? dayOf(sent.at) : ''}${p.status === 'cancelled' && end ? ` · cancelled ${dayOf(end.at)}` : p.status === 'expired' && end ? ` · expired ${dayOf(end.at)}` : ''}`;
}

const SAY: Record<TeamEvent['what'], (e: TeamEvent) => string> = {
  invited: (e) => `Invited as ${ROLE_LABELS[e.role]}`,
  cancelled: () => 'Invite cancelled',
  expired: () => 'Invite expired, not used',
  joined: (e) => `Joined as ${ROLE_LABELS[e.role]}`,
  role: (e) => `Role changed${e.from ? ` from ${ROLE_LABELS[e.from]}` : ''} to ${ROLE_LABELS[e.role]}`,
  removed: () => 'Removed from the shop',
};

export function detailsModal(p: TeamPerson): SlModalProps {
  const box = (l: string, v: ReactNode) => <div><span>{l}</span><b>{v}</b></div>;
  const w = periods(p.history), first = w[0], last = w[w.length - 1];
  return {
    title: p.name || p.email, sub: p.email,
    body: (
      <div id="tmDetails">
        <div className="rcv">
          {box('Role', ROLE_LABELS[p.role])}
          {box('Status', <span className={`stt ${STATUS[p.status].c}`}>{STATUS[p.status].t}</span>)}
          {first ? <>{box('Worked from', dayOf(first.from))}{box('Worked till', last!.to ? dayOf(last!.to) : 'Still working')}</> : null}
        </div>
        <div className="tw" style={{ margin: ui.sp('14px 0 0') }}><table className="slht"><thead><tr><th>Date</th><th>What happened</th></tr></thead>
          <tbody>{p.history.map((e, i) => <tr key={i}><td>{dayOf(e.at)}</td><td>{SAY[e.what](e)}</td></tr>)}</tbody></table></div>
      </div>
    ),
  };
}
