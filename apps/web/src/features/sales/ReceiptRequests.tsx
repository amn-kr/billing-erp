/**
 * Payments a salesman took (owner, 18 Dec 2026). Each has its receipt number from the start but stays out
 * of the books until the owner or a manager approves it. The owner's side is a card above Payments
 * received; the salesman's side is the whole Payments received screen, with only their own.
 */
import { useState, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { money } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useCan } from '../../lib/access';
import { dmy, inr, inr2f } from '../../lib/format';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { SlModal, type SlModalProps } from './SlModal';
import { ui } from '../../styles/uiSize';

export interface ReceiptRequest {
  id: string; number: string; date: string; party: { id: string; name: string; phone: string }; amount: string; mode: string; reference: string; notes: string;
  allocations: { to: string; amount: string }[]; status: 'pending' | 'approved' | 'rejected' | 'deleted'; editAllowed: boolean; note: string;
  by: string; mine: boolean; decidedBy: string; decidedAt: string | null; createdAt: string;
}
export const REQ_KEY = ['receipt-requests'] as const;
/** what an approval changes in the books */
const BOOKS = ['receipt-requests', 'receipts', 'receipt', 'sales', 'sale', 'parties', 'party-tx', 'dues', 'reports', 'home', 'cheques', 'banking', 'bank-accounts', 'bank-book'];

/** Asked again every half minute, so a payment taken on the road, or its approval, shows by itself. */
export function useRequests() {
  const can = useCan();
  return useQuery({ queryKey: REQ_KEY, queryFn: () => api<ReceiptRequest[]>('/receipt-requests'), enabled: can('receipts.manage', 'receipts.request'), refetchInterval: 30_000 });
}
/** For the bell: what is waiting for this person to approve. */
export function useWaitingPayments(): { count: number; amount: string } {
  const can = useCan();
  const rows = (useRequests().data ?? []).filter((r) => r.status === 'pending');
  if (!can('receipts.manage')) return { count: 0, amount: '0' };
  return { count: rows.length, amount: rows.reduce((a, r) => a.plus(r.amount), money(0)).toFixed(2) };
}

const ST: Record<ReceiptRequest['status'], { t: string; c: string }> = {
  pending: { t: 'Pending confirmation', c: 'a' }, approved: { t: 'Approved', c: 'g' }, rejected: { t: 'Rejected', c: 'r' }, deleted: { t: 'Deleted', c: 'x' },
};
const Chip = ({ r }: { r: ReceiptRequest }) => (
  <><span className={`stt ${ST[r.status].c}`}>{ST[r.status].t}</span>{r.editAllowed ? <small className="mu" style={{ display: 'block' }}>Edit allowed</small> : r.note ? <small className="mu" style={{ display: 'block' }}>{r.note}</small> : null}</>
);

/** The receipt in the small window, to share on WhatsApp. While it waits, it says so. */
export function requestModal(r: Pick<ReceiptRequest, 'number' | 'date' | 'party' | 'amount' | 'mode' | 'reference' | 'status' | 'by' | 'note'>): SlModalProps {
  const wait = r.status === 'pending';
  const msg = `Dear ${r.party.name}, we have received ${inr2f(r.amount)} by ${r.mode}${r.reference ? ' (ref ' + r.reference + ')' : ''} on ${dmy(r.date)}. Receipt ${r.number}${wait ? ' (Pending confirmation)' : ''}. Thank you!`;
  const row = (l: string, v: ReactNode) => <div><span>{l}</span><b>{v}</b></div>;
  return {
    title: `Receipt ${r.number}`, sub: `${r.party.name} · ${dmy(r.date)}`,
    body: <><div className="rcv">{row('Amount', inr2f(r.amount))}{row('Mode', r.mode)}{row('Reference', <span className="mono">{r.reference || '—'}</span>)}{row('Taken by', r.by || '—')}{row('Status', <span className={`stt ${ST[r.status].c}`}>{ST[r.status].t}</span>)}{r.note ? row('Note', r.note) : null}</div>
      {r.party.phone && (wait || r.status === 'approved') ? <a className="btn sm" id="rqWa" style={{ marginTop: ui.sp(14), textDecoration: 'none' }} target="_blank" rel="noopener" href={`https://wa.me/91${r.party.phone}?text=${encodeURIComponent(msg)}`}><Icon name="chat" />Send receipt on WhatsApp</a> : null}</>,
  };
}

/** Above Payments received, for the owner and managers: approve, reject, or let the salesman change one. */
export function RequestsCard() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const all = useRequests().data ?? [];
  const [view, setView] = useState<'pending' | 'done'>('pending');
  const [modal, setModal] = useState<SlModalProps | null>(null);
  const [rejecting, setRejecting] = useState<ReceiptRequest | null>(null);
  const [why, setWhy] = useState('');
  const [busy, setBusy] = useState('');
  if (!all.length) return null;
  const wait = all.filter((r) => r.status === 'pending');
  const L = view === 'pending' ? wait : all.filter((r) => r.status !== 'pending');
  const send = async (r: ReceiptRequest, what: 'approve' | 'reject' | 'allow-edit', body: object, done: string) => {
    setBusy(r.id);
    try {
      await api(`/receipt-requests/${r.id}/${what}`, { method: 'POST', body });
      showToast(done);
      await Promise.all(BOOKS.map((k) => qc.invalidateQueries({ queryKey: [k] })));
    } catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not save. Please try again.'); } finally { setBusy(''); }
  };
  return (
    <div className="card ptxc" id="rqCard" style={{ marginBottom: ui.sp(16) }}>
      <div className="ptfil" style={{ padding: ui.sp('14px 16px'), alignItems: 'center' }}><h3 style={{ margin: 0 }}>Payments taken by salesmen</h3>
        <div className="sumrow sumin"><div><small>Waiting for approval</small><b className={wait.length ? 'lowq' : ''}>{wait.length}</b></div><div><small>Amount waiting</small><b>{inr(wait.reduce((a, r) => a.plus(r.amount), money(0)).toFixed(2))}</b></div></div>
        <div className="seg2 sm"><button data-rqv="pending" className={view === 'pending' ? 'on' : ''} onClick={() => setView('pending')}>Waiting</button><button data-rqv="done" className={view === 'done' ? 'on' : ''} onClick={() => setView('done')}>Approved / Rejected</button></div></div>
      <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Date</th><th>Receipt no.</th><th>Party</th><th>Taken by</th><th>Mode</th><th>Reference</th><th className="n">Amount</th><th>Status</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
        <tbody id="rqRows">{L.length ? L.map((r) => (
          <tr key={r.id} data-rqno={r.number} tabIndex={0} onClick={(e) => { if (!(e.target as HTMLElement).closest('button')) setModal(requestModal(r)); }} onKeyDown={(e) => { if (e.key === 'Enter' && e.target === e.currentTarget) setModal(requestModal(r)); }}>
            <td>{dmy(r.date)}</td><td className="mono">{r.number}</td><td><b style={{ fontWeight: 600 }}>{r.party.name}</b></td><td>{r.by}</td><td>{r.mode}</td><td className="mono mu">{r.reference || '—'}</td><td className="n"><b>{inr2f(r.amount)}</b></td><td><Chip r={r} /></td>
            <td className="n" style={{ whiteSpace: 'nowrap' }}>
              {r.status === 'pending' ? <><button className="btn p sm" data-rqok={r.number} disabled={busy === r.id} onClick={() => void send(r, 'approve', {}, `${r.number} approved. ${r.party.name}’s dues are updated.`)}>Approve</button>{' '}<button className="btn sm" data-rqno2={r.number} disabled={busy === r.id} onClick={() => { setWhy(''); setRejecting(r); }}>Reject</button>{' '}</> : null}
              {r.status !== 'deleted' ? <button className="btn sm" data-rqedit={r.number} disabled={busy === r.id || r.editAllowed} title="The salesman can change it once. Then it needs your approval again." onClick={() => void send(r, 'allow-edit', {}, `${r.by} can change ${r.number} once`)}>{r.editAllowed ? 'Edit allowed' : 'Allow edit'}</button> : null}</td></tr>
        )) : <tr><td colSpan={9} className="ptempty">{view === 'pending' ? 'No payments are waiting.' : 'Nothing approved or rejected yet.'}</td></tr>}</tbody></table></div>
      <SlModal m={rejecting ? {
        title: `Reject ${rejecting.number}?`, sub: `${rejecting.party.name} · ₹${inr2f(rejecting.amount)} · taken by ${rejecting.by}`, ok: 'Reject payment', danger: true,
        body: <><p style={{ margin: 0 }}>It never enters the books and {rejecting.party.name}’s dues stay as they are. The number stays on record.</p><label className="fl" htmlFor="rqWhy" style={{ marginTop: ui.sp(12) }}>Reason for the salesman (optional)<input className="fi" id="rqWhy" autoComplete="off" maxLength={200} value={why} onChange={(e) => setWhy(e.target.value)} /></label></>,
        onOk: () => { const r = rejecting; setRejecting(null); void send(r, 'reject', { note: why.trim() }, `${r.number} rejected`); },
      } : modal} onClose={() => { setRejecting(null); setModal(null); }} />
    </div>
  );
}

/** The salesman's own payments, with what happened to each. */
export function MyPayments({ rows, onEdit, onView }: { rows: ReceiptRequest[]; onEdit: (r: ReceiptRequest) => void; onView: (r: ReceiptRequest) => void }) {
  return (
    <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Date</th><th>Receipt no.</th><th>Party</th><th>Mode</th><th>Reference</th><th className="n">Amount</th><th>Status</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
      <tbody id="rqRows">{rows.length ? rows.map((r) => (
        <tr key={r.id} data-rqno={r.number} tabIndex={0} onClick={(e) => { if (!(e.target as HTMLElement).closest('button')) onView(r); }} onKeyDown={(e) => { if (e.key === 'Enter' && e.target === e.currentTarget) onView(r); }}>
          <td>{dmy(r.date)}</td><td className="mono">{r.number}</td><td><b style={{ fontWeight: 600 }}>{r.party.name}</b></td><td>{r.mode}</td><td className="mono mu">{r.reference || '—'}</td><td className="n"><b>{inr2f(r.amount)}</b></td><td><Chip r={r} /></td>
          <td className="n" style={{ whiteSpace: 'nowrap' }}><button className="btn sm" data-rqshare={r.number} onClick={() => onView(r)}>Receipt</button>{r.editAllowed ? <>{' '}<button className="btn p sm" data-rqchange={r.number} onClick={() => onEdit(r)}>Edit</button></> : null}</td></tr>
      )) : <tr><td colSpan={8}><div className="ptempty pue"><b>No payments found</b><span>Payments you take from customers show here until the owner approves them, and after.</span></div></td></tr>}</tbody></table></div>
  );
}
