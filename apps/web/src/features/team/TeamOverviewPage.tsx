/**
 * Team setup › Team overview: how each person and each beat is doing. Every figure is counted from sale
 * orders, bills, payments taken and visits noted; nobody types a result in.
 */
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { daysText, sum, type OverviewStaff } from '@billing/shared';
import { useCan } from '../../lib/access';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { beatModal, clock, Empty, inr, inr2f, MarkText, PAD, PERIODS, Seg, Share, Tile, useOverview, type Period } from './model';
import { ui } from '../../styles/uiSize';

/** A value with how many made it, or a dash. */
const count = (v: string, n: number, what: string) => (n ? <><b>{inr2f(v)}</b><small className="mu" style={{ display: 'block' }}>{n} {what}{n === 1 ? '' : 's'}</small></> : <span className="mu">—</span>);

export function TeamOverviewPage() {
  const nav = useNavigate(), can = useCan();
  const [per, setPer] = useState<Period>('today');
  const [modal, setModal] = useState<SlModalProps | null>(null);
  const q = useOverview(per), label = PERIODS.find(([k]) => k === per)![1];
  if (q.isError) return <section id="vTov"><div className="card"><Empty t="Couldn’t load the team" s="Check the connection and open this page again." /></div></section>;
  const S = q.data?.staff ?? [], B = q.data?.beats ?? [], R = q.data?.reasons ?? [];
  const n = (k: 'visits' | 'productive' | 'planned' | 'plannedDone' | 'orders') => S.reduce((a, s) => a + s[k], 0);
  const now = S.filter((s) => !s.leftOn), here = now.filter((s) => s.today === 'present' || s.today === 'half').length;

  const view = (s: OverviewStaff) => {
    const box = (l: string, v: React.ReactNode) => <div><span>{l}</span><b>{v}</b></div>;
    const field = s.role === 'field_salesman' || s.visits > 0 || s.planned > 0;
    setModal({
      title: s.name, sub: [s.job, label].filter(Boolean).join(' · '),
      body: <div className="rcv" id="tvStaff">
        {box('Today', <MarkText mark={s.today} />)}{box('Day started', s.startedAt ? `${clock(s.startedAt)}${s.endedAt ? ` to ${clock(s.endedAt)}` : ''}` : '—')}
        {field ? <>{box('Planned visits done', `${s.plannedDone} of ${s.planned}`)}{box('Customers visited', s.visits)}{box('Visits with an order', `${s.productive}${s.strike === null ? '' : ` (${s.strike}%)`}`)}{box('Sale orders', `${s.orders} · ${inr2f(s.ordersValue)}`)}</> : box('Bills made', `${s.bills} · ${inr2f(s.billsValue)}`)}
        {box('Payments collected', inr2f(s.collected))}{box('This month', Number(s.target) ? `${inr(s.achieved)} of ${inr(s.target)} (${s.achievedPct}%)` : `${inr(s.achieved)} · no target`)}
      </div>,
    });
  };

  return (
    <section id="vTov">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>Team overview</h1><span className="pttot">How your staff and beats are doing</span><div className="sp"></div><Seg id="tvPer" of={PERIODS} on={per} pick={setPer} /></div>
      <div className="sumrow" id="tvSum">
        <Tile label="Present today" value={`${here} of ${now.length}`} />
        <Tile label="Sale orders" value={inr(sum(S.map((s) => s.ordersValue)).toFixed(2))} sub={`${n('orders')} ${n('orders') === 1 ? 'order' : 'orders'}`} />
        <Tile label="Payments collected" value={inr(sum(S.map((s) => s.collected)).toFixed(2))} />
        <Tile label="Visits with an order" value={n('visits') ? `${n('productive')} of ${n('visits')}` : '—'} sub={n('planned') ? `${n('plannedDone')} of ${n('planned')} planned visits done` : undefined} />
      </div>
      <div className="card ptxc" style={{ marginBottom: ui.sp(14) }}><div className="ptfil" style={PAD}><b>Staff</b></div>
        <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Name</th><th>Today</th><th>Planned visits</th><th>Visits with an order</th><th className="n">Sale orders</th><th className="n">Bills made</th><th className="n">Collected</th><th>Target this month</th></tr></thead>
          <tbody id="tvStaffRows">{S.length ? S.map((s) => (
            <tr tabIndex={0} key={s.id} onClick={() => view(s)} onKeyDown={(e) => { if (e.key === 'Enter') view(s); }}>
              <td><b>{s.name}</b><small className="mu" style={{ display: 'block' }}>{[s.job, ...s.beatsToday].filter(Boolean).join(' · ')}</small></td>
              <td>{s.leftOn ? <span className="mu">Left</span> : <MarkText mark={s.today} />}{s.startedAt ? <small className="mu" style={{ display: 'block' }}>{clock(s.startedAt)}{s.endedAt ? ` to ${clock(s.endedAt)}` : ''}</small> : null}</td>
              <td><Share pct={s.coverage} sub={`${s.plannedDone} of ${s.planned}`} /></td><td><Share pct={s.strike} sub={`${s.productive} of ${s.visits}`} /></td>
              <td className="n">{count(s.ordersValue, s.orders, 'order')}</td><td className="n">{count(s.billsValue, s.bills, 'bill')}</td>
              <td className="n">{Number(s.collected) ? inr2f(s.collected) : '—'}</td><td>{Number(s.target) ? <Share pct={s.achievedPct} sub={`of ${inr(s.target)}`} /> : <span className="mu">No target</span>}</td></tr>
          )) : q.data ? <tr><td colSpan={8}><Empty t="No staff yet" s="Invite billing staff and salesmen, or add helpers in Payroll."><button className="btn p sm" onClick={() => nav('/team')}>Open Team</button></Empty></td></tr> : null}</tbody></table></div></div>
      <div className="card ptxc" style={{ marginBottom: ui.sp(14) }}><div className="ptfil" style={PAD}><b>Beats</b></div>
        <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Beat</th><th>Salesman</th><th className="n">Customers</th><th>Planned visits</th><th>Visits with an order</th><th className="n">Sale orders</th><th className="n">Collected</th></tr></thead>
          <tbody id="tvBeatRows">{B.length ? B.map((b) => (
            <tr tabIndex={0} key={b.id} onClick={() => setModal(beatModal(b, label))} onKeyDown={(e) => { if (e.key === 'Enter') setModal(beatModal(b, label)); }}>
              <td><b>{b.name}</b><small className="mu" style={{ display: 'block' }}>{daysText(b.days)}</small></td><td>{b.staffName || <span className="neg">Nobody</span>}</td><td className="n">{b.customers.length}</td>
              <td><Share pct={b.coverage} sub={`${b.done} of ${b.planned}`} /></td><td><Share pct={b.strike} sub={`${b.productive} of ${b.visits}`} /></td><td className="n"><b>{inr2f(b.ordersValue)}</b></td><td className="n">{inr2f(b.collected)}</td></tr>
          )) : q.data ? <tr><td colSpan={7}><Empty t="No beats yet" s="A beat is a round of customers a salesman visits on fixed days.">{can('team.view') ? <button className="btn p sm" onClick={() => nav('/beat-setup')}>Open Beat setup</button> : null}</Empty></td></tr> : null}</tbody></table></div></div>
      {R.length ? <div className="card" id="tvWhy"><h3 style={{ margin: ui.sp('0 0 10px') }}>Why there was no order</h3><div className="rcv">{R.map((r) => <div key={r.reason}><span>{r.reason}</span><b>{r.count} {r.count === 1 ? 'visit' : 'visits'}</b></div>)}</div></div> : null}
      <SlModal m={modal} onClose={() => setModal(null)} />
    </section>
  );
}
