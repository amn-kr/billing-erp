/** My beat: a salesman's day. Start the day, go through today's customers, and note a visit that brought no order. */
import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { NO_ORDER_REASONS, type MyBeat } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useShell } from '../shell/store';
import type { Party } from '../parties/PartiesPage';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { today } from '../../lib/time';
import { Bar, clock, Empty, fmtD, Head, inr, Page, Pill, plural, setErr, Title, val, Who } from './model';
import { Icon } from '../../components/Icon';

export function MyBeatPage() {
  const qc = useQueryClient(), nav = useNavigate();
  const { showToast } = useShell();
  const q = useQuery({ queryKey: ['my-beat'], queryFn: () => api<MyBeat>('/my-beat'), refetchOnMount: 'always' }), parties = useQuery({ queryKey: ['parties'], queryFn: () => api<Party[]>('/parties') });
  const [modal, setModal] = useState<SlModalProps | null>(null);
  if (!q.data || !parties.data) return <Page id="vMyBeat" />;
  const D = q.data, P = new Map(parties.data.map((p) => [p.id, p])), all = D.beats.flatMap((b) => b.customers).filter((c, i, L) => P.has(c.id) && L.findIndex((x) => x.id === c.id) === i);
  const refresh = () => qc.invalidateQueries({ queryKey: ['my-beat'] });
  const day = async (what: 'start' | 'end') => {
    try { await api(`/my-beat/${what}`, { method: 'POST', body: {} }); await refresh(); showToast(what === 'start' ? 'Day started' : 'Day ended'); }
    catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not save. Try again.'); }
  };
  const noOrder = (p: Party) => setModal({
    title: `No order from ${p.name}`, sub: 'The shop owner sees the reason.', ok: 'Save visit', cancel: 'Cancel',
    body: <><label className="fl" htmlFor="mbR">Why<select className="fi" id="mbR" defaultValue=""><option value="">Choose a reason</option>{NO_ORDER_REASONS.map((r) => <option key={r}>{r}</option>)}</select></label>
      <label className="fl" htmlFor="mbN">Note<input className="fi" id="mbN" autoComplete="off" placeholder="Optional" maxLength={200} /></label><div className="msg bad" id="mbErr" role="alert"></div></>,
    onOk: async () => {
      if (!val('mbR')) return setErr('mbErr', 'Choose why there was no order.');
      try { await api('/my-beat/visits', { body: { partyId: p.id, reason: val('mbR'), note: val('mbN') } }); setModal(null); await refresh(); showToast(`Visit to ${p.name} saved`); }
      catch (e) { setErr('mbErr', e instanceof ApiError ? e.message : 'Could not save the visit.'); }
    },
  });
  const list = all.map((c, i) => ({ c, p: P.get(c.id)!, no: i + 1 })), todo = list.filter((x) => !x.c.done), done = list.filter((x) => x.c.done);
  const Stop = ({ x, next }: { x: (typeof list)[number]; next?: boolean }) => {
    const { c, p, no } = x, due = Number(p.balance) > 0;
    return (
      <div className={`tmc tmstop${next ? ' next' : ''}`} data-mb={p.name}><Who n={p.name} s={[p.phone, p.billing?.line, p.billing?.city].filter(Boolean).join(' · ')} cls={c.done || next ? 'full' : 'no'} mark={c.done ? <Icon name="check" /> : no} />
        <div className="tmdue"><small>Dues</small><b className={due ? '' : 'mu'}>{due ? inr(p.balance) : 'None'}</b></div>
        <div className="tmacts">
          {c.done === 'order' ? <Pill c="g" dot>Order {inr(c.amount)}</Pill> : c.done === 'payment' ? <Pill c="g" dot>Payment {inr(c.amount)}</Pill> : null}
          {c.done !== 'order' && c.reason ? <Pill c="a" dot>{c.reason}</Pill> : null}
          {c.done !== 'order' && !c.reason ? <button className="btn md" data-mbn={p.name} onClick={() => noOrder(p)}>No order</button> : null}
          {c.done !== 'payment' ? <button className="btn md" data-mbp={p.name} onClick={() => nav(`/payments-received?party=${p.id}`)}>Take payment</button> : null}
          {c.done !== 'order' ? <button className={`btn md${c.done ? '' : ' p'}`} data-mbo={p.name} onClick={() => nav(`/sale-orders?new=1&party=${p.id}`)}>Take order</button> : null}</div></div>
    );
  };
  const started = D.startedAt ? `started ${clock(D.startedAt)}${D.endedAt ? `, ended ${clock(D.endedAt)}` : ''}` : 'day not started';
  return (
    <Page id="vMyBeat">
      <Head t="My beat" s={fmtD(today())}>{D.staff ? D.startedAt && !D.endedAt ? <button className="btn tmbig" id="mbEnd" onClick={() => void day('end')}>End day</button> : !D.startedAt ? <button className="btn p tmbig" id="mbStart" onClick={() => void day('start')}>Start day</button> : <button className="btn tmbig" id="mbStart" onClick={() => void day('start')}>Start again</button> : null}</Head>
      <div className="tmgo" id="mbSum">{D.beats.length ? <div><span>Today’s beat: <b>{D.beats.map((b) => b.name).join(', ')}</b> · {started}</span><strong>{done.length} of {plural(all.length, 'customer')} done</strong><Bar pct={all.length ? (done.length / all.length) * 100 : 0} /></div> : <div><span>{started[0]!.toUpperCase() + started.slice(1)}</span><strong style={{ marginBottom: 0 }}>No beat today</strong></div>}
        <div><small>Orders today</small><b>{inr(D.staff?.ordersToday ?? 0)}</b></div><div><small>Collected today</small><b>{inr(D.staff?.collectedToday ?? 0)}</b></div>
        <div><small>{Number(D.staff?.target) ? 'This month’s target' : 'Orders this month'}</small><b>{D.staff?.achievedPct != null ? `${D.staff.achievedPct}% done` : inr(D.staff?.achieved ?? 0)}</b>{Number(D.staff?.target) ? <small>{inr(D.staff!.achieved)} of {inr(D.staff!.target)}</small> : null}</div></div>
      {todo[0] ? <div className="tmlist"><Title t="Next customer" /><Stop x={todo[0]} next /></div> : null}
      {todo.length > 1 ? <div className="tmlist"><Title t="Still to visit" s={plural(todo.length - 1, 'customer')} />{todo.slice(1).map((x) => <Stop x={x} key={x.c.id} />)}</div> : null}
      {done.length ? <div className="tmlist" id="mbDone"><Title t="Done today" s={plural(done.length, 'customer')} />{done.map((x) => <Stop x={x} key={x.c.id} />)}</div> : null}
      {D.beats.length ? null : <div className="tmc"><Empty t="No beat today" s="The shop owner sets which customers you visit on which days. You can still take orders and payments from any customer." /></div>}
      <SlModal m={modal} onClose={() => setModal(null)} />
    </Page>
  );
}
