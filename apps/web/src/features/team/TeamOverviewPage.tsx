/**
 * Team › Team overview: how each person and each beat is doing. Every figure is counted from sale
 * orders, bills, payments taken and visits noted; nobody types a result in.
 */
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { daysText, monthDays, share, sum, type BeatRow, type OverviewStaff } from '@billing/shared';
import { Icon } from '../../components/Icon';
import type { IconName } from '../../components/icon-paths';
import { today } from '../../lib/time';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { Bar, beatModal, clock, Empty, Head, inr, inr2f, LOW, LooseNote, MarkPill, opens, Page, PERIODS, Pill, plural, rangeOf, Seg, spanText, Title, useLoose, useOverview, Who, type Period } from './model';

const Figure = ({ i, t, v, s, pct }: { i: IconName; t: string; v: string; s: string; pct?: number | null }) => <div className="tmc tmfig"><div><span className="tmico sm"><Icon name={i} /></span>{t}</div><strong>{v}</strong><small>{s}</small>{pct == null ? null : <Bar pct={pct} />}</div>;
/** "88%  142 of 161" over a bar */
const Share = ({ t, pct, of, low }: { t?: string; pct: number | null; of: string; low: number }) => <div>
  <div className="tmkv">{t ? <span>{t}</span> : null}{pct === null ? <span>{t ? 'None planned yet' : '—'}</span> : <span><b>{pct}%</b> {of}</span>}</div>{pct === null ? null : <Bar pct={pct} low={pct < low} />}</div>;
const Arc = ({ pct, low }: { pct: number | null; low: boolean }) => <div className={`tmarc${low ? ' low' : ''}`}><svg viewBox="0 0 74 74" aria-hidden="true"><circle cx="37" cy="37" r="31" />{pct ? <circle cx="37" cy="37" r="31" pathLength="100" strokeDasharray={`${Math.min(100, pct)} 200`} /> : null}</svg><span>{pct === null ? '—' : `${pct}%`}</span></div>;
const isField = (s: OverviewStaff) => s.role === 'field_salesman' || s.visits > 0 || s.planned > 0;

export function TeamOverviewPage() {
  const nav = useNavigate();
  const [per, setPer] = useState<Period>('month');
  const [modal, setModal] = useState<SlModalProps | null>(null);
  const q = useOverview(per), label = PERIODS.find(([k]) => k === per)![1], r = rangeOf(per), T = today();
  const { loose } = useLoose(q.data?.beats);
  if (q.isError) return <Page id="vTov"><div className="tmc"><Empty t="Couldn’t load the team" s="Check the connection and open this page again." /></div></Page>;
  const S = q.data?.staff ?? [], B = q.data?.beats ?? [], R = q.data?.reasons ?? [];
  const n = (k: 'visits' | 'productive' | 'planned' | 'plannedDone' | 'orders') => S.reduce((a, s) => a + s[k], 0);
  const now = S.filter((s) => !s.leftOn), here = now.filter((s) => s.today === 'present' || s.today === 'half').length;
  const men = S.filter(isField).sort((a, b) => (b.achievedPct ?? -1) - (a.achievedPct ?? -1) || Number(b.achieved) - Number(a.achieved)), shop = S.filter((s) => !isField(s));
  const sold = sum(S.map((s) => s.ordersValue)), goal = sum(men.map((s) => s.target)), hit = per === 'month' ? share(sold.toNumber(), goal.toNumber()) : null;
  // a target is behind when it trails the part of the month that is over
  const gone = per === 'last' ? 100 : (Number(T.slice(8)) / monthDays(T.slice(0, 7))) * 100, behind = (p: number | null) => p !== null && p < gone * 0.6;
  const month = per === 'last' ? 'last month' : 'this month';
  const away = now.filter((s) => s.today === 'absent').map((s) => { const mine = B.filter((b) => b.staffId === s.id && s.beatsToday.includes(b.name)); return { s, mine, c: new Set(mine.flatMap((b) => b.customers.map((c) => c.id))).size }; }).filter((x) => x.c);
  const why = R.reduce((a, x) => a + x.count, 0), most = Math.max(1, ...R.map((x) => x.count));
  const beatsOf = (s: OverviewStaff) => B.filter((b) => b.staffId === s.id).map((b) => b.name).join(', ');
  const showBeat = (b: BeatRow) => setModal(beatModal(b, label));

  const view = (s: OverviewStaff) => {
    const box = (l: string, v: React.ReactNode) => <div><span>{l}</span><b>{v}</b></div>;
    const field = isField(s);
    setModal({
      title: s.name, sub: [s.job, label].filter(Boolean).join(' · '),
      body: <div className="rcv" id="tvStaff">
        {box('Today', <MarkPill mark={s.today} />)}{box('Day started', s.startedAt ? `${clock(s.startedAt)}${s.endedAt ? ` to ${clock(s.endedAt)}` : ''}` : '—')}
        {field ? <>{box('Planned visits done', `${s.plannedDone} of ${s.planned}`)}{box('Customers visited', s.visits)}{box('Visits with an order', `${s.productive}${s.strike === null ? '' : ` (${s.strike}%)`}`)}{box('Sale orders', `${s.orders} · ${inr2f(s.ordersValue)}`)}</> : box('Bills made', `${s.bills} · ${inr2f(s.billsValue)}`)}
        {box('Payments collected', inr2f(s.collected))}{box(per === 'last' ? 'Last month' : 'This month', Number(s.target) ? `${inr(s.achieved)} of ${inr(s.target)} (${s.achievedPct}%)` : `${inr(s.achieved)} · no target`)}
      </div>,
    });
  };

  return (
    <Page id="vTov">
      <Head t="Team overview" s={`${spanText(r.from, r.to)}${q.data && now.length ? ` · ${here} of ${now.length} people present today` : ''}`}><Seg id="tvPer" of={PERIODS} on={per} pick={setPer} /></Head>
      <div className="tmgrid" id="tvSum">
        <Figure i="receipt" t="Sale orders" v={inr(sold.toFixed(2))} s={hit === null ? plural(n('orders'), 'order') : `${hit}% of ${inr(goal.toFixed(2))} target`} pct={hit} />
        <Figure i="cash" t="Payments collected" v={inr(sum(S.map((s) => s.collected)).toFixed(2))} s="Taken by your team" />
        <Figure i="truck" t="Planned visits done" v={`${n('plannedDone')} of ${n('planned')}`} s={n('planned') ? `${share(n('plannedDone'), n('planned'))}% of the plan` : 'No visits planned'} pct={share(n('plannedDone'), n('planned'))} />
        <Figure i="check" t="Visits with an order" v={`${n('productive')} of ${n('visits')}`} s={n('visits') ? `${share(n('productive'), n('visits'))}% brought an order` : 'No visits yet'} pct={share(n('productive'), n('visits'))} />
      </div>
      {away.length || loose.length ? <div className="tmgrid two">
        {away.map(({ s, mine, c }) => <div className="tmnote r" key={s.id}><Icon name="alert" /><div><b>{s.name} is absent today</b><span>{plural(c, 'customer')} of {mine.map((b) => b.name).join(', ')} {c === 1 ? 'has' : 'have'} no visit</span></div><button className="btn md" onClick={() => nav('/beat-setup')}>Change beat</button></div>)}
        {loose.length ? <LooseNote L={loose}><button className="btn md" onClick={() => nav('/beat-setup')}>Add to a beat</button></LooseNote> : null}</div> : null}
      {q.data && !S.length ? <div className="tmc"><Empty t="No staff yet" s="Invite billing staff and salesmen, or add helpers in Payroll."><button className="btn p sm" onClick={() => nav('/team')}>Open Team</button></Empty></div> : null}
      {men.length ? <><Title t="Salesmen" s="Best result first. Click a person for the full detail." />
        <div className="tmgrid three" id="tvStaffRows">{men.map((s) => (
          <div className="tmc tmman" role="button" aria-label={`Details of ${s.name}`} key={s.id} {...opens(() => view(s))}>
            <div className="tmtop"><Who n={s.name} s={beatsOf(s) || 'On no beat'} />{s.leftOn ? <Pill c="x">Left</Pill> : <MarkPill mark={s.today} />}</div>
            <div className="tmring"><Arc pct={s.achievedPct} low={behind(s.achievedPct)} /><div><small>Sales {month}</small><strong>{inr(s.achieved)}</strong><small>{Number(s.target) ? `of ${inr(s.target)} target` : 'No target set'}</small></div></div>
            <Share t="Planned visits done" pct={s.coverage} of={`${s.plannedDone} of ${s.planned}`} low={LOW.coverage} />
            <Share t="Visits with an order" pct={s.strike} of={`${s.productive} of ${s.visits}`} low={LOW.strike} />
            <div className="tmfoot">{per === 'today' || per === 'week' ? <div className="tmkv"><span>Sale orders {label.toLowerCase()}</span><b>{inr(s.ordersValue)}</b></div> : null}<div className="tmkv"><span>Payments collected</span><b>{inr(s.collected)}</b></div></div>
          </div>
        ))}</div></> : null}
      <div className="tmc clip"><div className="tmch"><Title t="Beats" s="Which area is doing well and which needs a push" /></div>
        <div className="tw" style={{ margin: 0 }}><table className="tmt"><thead><tr><th>Beat</th><th>Salesman</th><th>Customers</th><th>Planned visits done</th><th>Visits with an order</th><th className="n">Sale orders</th></tr></thead>
          <tbody id="tvBeatRows">{B.length ? [...B].sort((x, y) => Number(y.ordersValue) - Number(x.ordersValue)).map((b) => (
            <tr key={b.id} {...opens(() => showBeat(b))}><td><b>{b.name}</b><small>{daysText(b.days)}</small></td><td>{b.staffName || <span className="neg">Nobody</span>}</td><td><b>{b.customers.length}</b></td>
              <td><div className="tmcell"><Share pct={b.coverage} of={`${b.done} of ${b.planned}`} low={LOW.coverage} /></div></td><td><div className="tmcell"><Share pct={b.strike} of={`${b.productive} of ${b.visits}`} low={LOW.strike} /></div></td><td className="n"><b>{inr(b.ordersValue)}</b></td></tr>
          )) : q.data ? <tr><td colSpan={6}><Empty t="No beats yet" s="A beat is a round of customers a salesman visits on fixed days."><button className="btn p sm" onClick={() => nav('/beat-setup')}>Open Beat setup</button></Empty></td></tr> : null}</tbody></table></div></div>
      {R.length || shop.length ? <div className="tmgrid two">
        {R.length ? <div className="tmc pad" id="tvWhy"><Title t="Why there was no order" s={`${plural(why, 'visit')} without an order`} /><div className="tmwhy">{R.map((x) => <div key={x.reason}><div className="tmkv"><span style={{ color: 'var(--t1)' }}>{x.reason}</span><span><b>{x.count}</b> {x.count === 1 ? 'visit' : 'visits'}</span></div><Bar pct={(x.count / most) * 100} cls="calm" /></div>)}</div></div> : null}
        {shop.length ? <div className="tmc pad" id="tvShop"><Title t="Shop staff" s={`Today and ${label.toLowerCase()}`} /><div style={{ marginTop: 16 }}>{shop.map((s) => <div className="tmrowl" key={s.id} style={{ cursor: 'pointer' }} role="button" aria-label={`Details of ${s.name}`} {...opens(() => view(s))}><Who n={s.name} s={s.job} />{s.leftOn ? <Pill c="x">Left</Pill> : <MarkPill mark={s.today} />}{s.bills ? <div><b>{inr(s.billsValue)}</b><small>{plural(s.bills, 'bill')}{s.achievedPct === null ? '' : ` · ${s.achievedPct}% of target`}</small></div> : null}</div>)}</div></div> : null}
      </div> : null}
      <SlModal m={modal} onClose={() => setModal(null)} />
    </Page>
  );
}
