/** My beat: a salesman's day. Start the day, go through today's customers, and note a visit that brought no order. */
import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { NO_ORDER_REASONS, type MyBeat } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useShell } from '../shell/store';
import type { Party } from '../parties/PartiesPage';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { clock, Empty, inr, inr2f, PAD, setErr, Tile, val } from './model';
import { ui } from '../../styles/uiSize';

const DONE = { order: { t: 'Order taken', c: 'g' }, payment: { t: 'Payment taken', c: 'g' }, no_order: { t: 'No order', c: 'a' } } as const;

export function MyBeatPage() {
  const qc = useQueryClient(), nav = useNavigate();
  const { showToast } = useShell();
  const q = useQuery({ queryKey: ['my-beat'], queryFn: () => api<MyBeat>('/my-beat'), refetchOnMount: 'always' }), parties = useQuery({ queryKey: ['parties'], queryFn: () => api<Party[]>('/parties') });
  const [modal, setModal] = useState<SlModalProps | null>(null);
  if (!q.data || !parties.data) return <section id="vMyBeat"></section>;
  const D = q.data, P = new Map(parties.data.map((p) => [p.id, p])), all = D.beats.flatMap((b) => b.customers);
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
  return (
    <section id="vMyBeat">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>My beat</h1><span className="pttot">{D.beats.length ? `Today: ${D.beats.map((b) => b.name).join(', ')}` : 'Today’s customers'}</span><div className="sp"></div>
        {D.staff ? D.startedAt && !D.endedAt ? <button className="btn" id="mbEnd" onClick={() => void day('end')}>End day</button> : !D.startedAt ? <button className="btn p" id="mbStart" onClick={() => void day('start')}>Start day</button> : <button className="btn" id="mbStart" onClick={() => void day('start')}>Start again</button> : null}</div>
      <div className="sumrow" id="mbSum">
        <Tile label="Day started" value={clock(D.startedAt) || '—'} sub={D.endedAt ? `Ended ${clock(D.endedAt)}` : undefined} />
        <Tile label="Customers done" value={`${all.filter((c) => c.done).length} of ${all.length}`} />
        <Tile label="My orders this month" value={inr(D.staff?.achieved ?? 0)} />
        <Tile label="Target" value={Number(D.staff?.target) ? inr(D.staff!.target) : '—'} sub={D.staff?.achievedPct != null ? `${D.staff.achievedPct}% done` : undefined} />
      </div>
      {D.beats.length ? D.beats.map((b) => (
        <div className="card ptxc" key={b.id} style={{ marginBottom: ui.sp(14) }}><div className="ptfil" style={PAD}><b>{b.name}</b></div>
          <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Customer</th><th className="n">Dues</th><th>Today</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
            <tbody>{b.customers.map((c) => {
              const p = P.get(c.id);
              return p ? (
                <tr key={c.id}><td><b>{p.name}</b><small className="mu" style={{ display: 'block' }}>{[p.phone, p.billing?.line, p.billing?.city].filter(Boolean).join(' · ')}</small></td><td className="n">{Number(p.balance) > 0 ? inr2f(p.balance) : <span className="mu">—</span>}</td>
                  <td>{c.done ? <span className={`stt ${DONE[c.done].c}`}>{DONE[c.done].t}</span> : <span className="mu">To visit</span>}{c.done === 'no_order' ? <small className="mu" style={{ display: 'block' }}>{c.reason}</small> : null}</td>
                  <td className="n"><button className="btn p sm" data-mbo={p.name} onClick={() => nav(`/sale-orders?new=1&party=${p.id}`)}>Take order</button> <button className="btn sm" data-mbp={p.name} onClick={() => nav(`/payments-received?party=${p.id}`)}>Take payment</button> <button className="btn sm" data-mbn={p.name} disabled={c.done === 'order'} onClick={() => noOrder(p)}>No order</button></td></tr>
              ) : null;
            })}</tbody></table></div></div>
      )) : <div className="card"><Empty t="No beat today" s="The shop owner sets which customers you visit on which days. You can still take orders and payments from any customer." /></div>}
      <SlModal m={modal} onClose={() => setModal(null)} />
    </section>
  );
}
