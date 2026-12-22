/** Beat setup › customers a salesman asks to move to another beat (owner, 22 Dec 2026). Nothing moves until it is approved here. */
import { useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { daysText, type BeatShift } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useCan } from '../../lib/access';
import { useShell } from '../shell/store';
import { SlModal } from '../sales/SlModal';
import { dmy, inr2f, Pill, plural, Seg, TEAM_KEY, Title } from './model';
import { ui } from '../../styles/uiSize';

const SHIFT_KEY = 'beat-shifts';
/** Asked again every half minute, like the payments waiting for approval. */
export function useShifts() {
  const can = useCan();
  return useQuery({ queryKey: [SHIFT_KEY], queryFn: () => api<BeatShift[]>('/team/shifts'), enabled: can('team.view'), refetchInterval: 30_000 });
}
/** For the bell. */
export const useWaitingShifts = () => (useShifts().data ?? []).filter((r) => r.status === 'pending').length;

const Two = ({ b, s }: { b: ReactNode; s?: ReactNode }) => <><b style={{ fontWeight: 600 }}>{b}</b>{s ? <small className="mu" style={{ display: 'block' }}>{s}</small> : null}</>;

export function ShiftRequests() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const all = useShifts().data ?? [];
  const [view, setView] = useState<'pending' | 'done'>('pending');
  const [rejecting, setRejecting] = useState<BeatShift | null>(null);
  const [everyone, setEveryone] = useState(false);
  const [why, setWhy] = useState('');
  const [busy, setBusy] = useState(false);
  if (!all.length) return null;
  const wait = all.filter((r) => r.status === 'pending'), L = view === 'pending' ? wait : all.filter((r) => r.status !== 'pending');
  const refresh = () => Promise.all([SHIFT_KEY, TEAM_KEY].map((k) => qc.invalidateQueries({ queryKey: [k] })));
  const send = async (rows: BeatShift[], what: 'approve' | 'reject', body: object, done: string) => {
    setBusy(true);
    let n = 0;
    try {
      for (const r of rows) { await api(`/team/shifts/${r.id}/${what}`, { method: 'POST', body }); n++; }
      showToast(done);
    } catch (e) { showToast(`${n ? `${n} approved. ` : ''}${e instanceof ApiError ? e.message : 'Could not save. Please try again.'}`); } finally { await refresh(); setBusy(false); }
  };
  return (
    <div className="tmc clip" id="shCard">
      <div className="tmch"><Title t="Beat change requests" s="Customers your salesmen ask to move. Approved, they are on the new beat from the next day." />
        {view === 'pending' && wait.length > 1 ? <button className="btn md" id="shAll" disabled={busy} onClick={() => setEveryone(true)}>Approve all</button> : null}
        <Seg id="shView" of={[['pending', `Waiting (${wait.length})`], ['done', 'Decided']]} on={view} pick={setView} /></div>
      <div className="tw" style={{ margin: 0 }}><table className="tmt"><thead><tr><th>Customer</th><th>Asked by</th><th>From beat</th><th>To beat</th><th>Reason</th><th className="n">{view === 'pending' ? <span className="vh">Actions</span> : 'Answer'}</th></tr></thead>
        <tbody id="shRows">{L.length ? L.map((r) => (
          <tr key={r.id}>
            <td><Two b={r.party.name} s={Number(r.balance) > 0 ? `₹${inr2f(r.balance)} to receive` : 'No dues'} /></td>
            <td><Two b={r.by} s={dmy(r.date)} /></td>
            <td><Two b={r.from.name} s={r.from.days.length ? daysText(r.from.days) : 'Removed'} /></td>
            <td><Two b={r.to.name} s={r.to.days.length ? `${daysText(r.to.days)}${r.status === 'pending' ? ` · will have ${plural(r.to.customers + 1, 'customer')}` : ''}` : 'Removed'} /></td>
            <td><Two b={r.reason} s={r.note} /></td>
            <td className="n" style={{ whiteSpace: 'nowrap' }}>{r.status === 'pending'
              ? <span className="tmacts"><button className="btn p sm" data-shok={r.party.name} disabled={busy} onClick={() => void send([r], 'approve', {}, `${r.party.name} is on ${r.to.name} from tomorrow`)}>Approve</button><button className="btn sm" data-shno={r.party.name} disabled={busy} onClick={() => { setWhy(''); setRejecting(r); }}>Reject</button></span>
              : <><Pill dot c={r.status === 'approved' ? 'g' : 'r'}>{r.status === 'approved' ? 'Approved' : 'Rejected'}</Pill><small className="mu" style={{ display: 'block', marginTop: ui.sp(4) }}>{r.status === 'approved' && r.startsOn ? `From ${dmy(r.startsOn)}` : r.decideNote}</small></>}</td>
          </tr>
        )) : <tr><td colSpan={6} className="ptempty">{view === 'pending' ? 'No requests are waiting.' : 'Nothing approved or rejected yet.'}</td></tr>}</tbody></table></div>
      <SlModal m={rejecting ? {
        title: `Reject the move of ${rejecting.party.name}?`, sub: `${rejecting.from.name} to ${rejecting.to.name} · asked by ${rejecting.by}`, ok: 'Reject request', cancel: 'Cancel', danger: true,
        body: <><p style={{ margin: 0 }}>The customer stays on {rejecting.from.name}. {rejecting.by} sees your answer in the phone app.</p><label className="fl" htmlFor="shWhy" style={{ marginTop: ui.sp(12) }}>Reason for the salesman (optional)<input className="fi" id="shWhy" autoComplete="off" maxLength={200} value={why} onChange={(e) => setWhy(e.target.value)} /></label></>,
        onOk: () => { const r = rejecting; setRejecting(null); void send([r], 'reject', { note: why.trim() }, `Request for ${r.party.name} rejected`); },
      } : everyone ? {
        title: `Approve all ${wait.length} requests?`, ok: 'Approve all', cancel: 'Cancel',
        body: <p style={{ margin: 0 }}>These customers are on their new beats from tomorrow. Today’s routes, dues and old records stay as they are.</p>,
        onOk: () => { setEveryone(false); void send([...wait].reverse(), 'approve', {}, `${plural(wait.length, 'request')} approved`); },
      } : null} onClose={() => { setRejecting(null); setEveryone(false); }} />
    </div>
  );
}
