/**
 * Team setup › Payroll (the owner only): each month's salaries, worked out from attendance, and advances.
 * What is paid is saved as an expense under Salary & wages, so it also comes out of the cash or bank book.
 */
import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { addDays, formatLongDate, MARKS, monthStart, ROLE_LABELS, sum, type AttendanceRow, type PayrollRow } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { dmy } from '../../lib/format';
import { today } from '../../lib/time';
import { RawIcon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { cancelAsk, withPasscode } from '../settings/passcode';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { clock, Empty, inr, inr2f, PAD, Seg, setErr, Tile, val } from './model';
import { ui } from '../../styles/uiSize';

const PLUS = '<path d="M12 5v14M5 12h14"/>';
const MODES = ['Cash', 'UPI', 'Bank transfer', 'Card'];
/** an amount typed in a box */
const amt = (id: string) => val(id).replace(/[^\d.]/g, '');
const monthName = (m: string) => formatLongDate(monthStart(m)).replace(/^1 /, '');
const jobOf = (r: PayrollRow) => r.job || (r.role ? ROLE_LABELS[r.role] : '');
const msg = (e: unknown, d: string) => (e instanceof ApiError ? e.message : d);

export function PayrollPage() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const T = today();
  const [tab, setTab] = useState<'salary' | 'attendance'>('salary');
  const [month, setMonth] = useState(T.slice(0, 7));
  const [date, setDate] = useState(T);
  const [modal, setModal] = useState<SlModalProps | null>(null);
  const pay = useQuery({ queryKey: ['payroll', month], queryFn: () => api<PayrollRow[]>(`/team/payroll?month=${month}`), enabled: tab === 'salary' });
  const att = useQuery({ queryKey: ['attendance', date], queryFn: () => api<AttendanceRow[]>(`/team/attendance?from=${date}&to=${date}`), enabled: tab === 'attendance' });
  const refresh = () => Promise.all(['payroll', 'attendance', 'team-overview', 'expenses', 'bank-accounts', 'bank-book', 'home', 'next-number'].map((k) => qc.invalidateQueries({ queryKey: [k] })));
  const close = () => setModal(null);
  const months: string[] = [];
  for (let m = T.slice(0, 7); months.length < 12; m = addDays(monthStart(m), -1).slice(0, 7)) months.push(m);
  const L = pay.data ?? [], due = (r: PayrollRow) => (r.paid ? '0' : r.earned);

  const edit = (r?: PayrollRow) => setModal({
    title: r ? r.name : 'Add staff without a login', sub: r ? 'Salary and monthly target' : 'A helper, driver or anyone who doesn’t open this app. Invite the others from Team.', ok: 'Save', cancel: 'Cancel',
    body: <>
      {r?.login ? null : <label className="fl" htmlFor="pyN">Name<input className="fi" id="pyN" autoComplete="off" maxLength={120} defaultValue={r?.name ?? ''} autoFocus /></label>}
      <div className="two"><label className="fl" htmlFor="pyJ">Work<input className="fi" id="pyJ" autoComplete="off" maxLength={60} placeholder={r?.role ? ROLE_LABELS[r.role] : 'e.g. Helper'} defaultValue={r?.job ?? ''} /></label><label className="fl" htmlFor="pyP">Mobile<input className="fi" id="pyP" inputMode="numeric" autoComplete="off" defaultValue={r?.phone ?? ''} /></label></div>
      <div className="two"><label className="fl" htmlFor="pyS">Salary per month<input className="fi n" id="pyS" inputMode="decimal" autoComplete="off" placeholder="0" defaultValue={Number(r?.salary) ? String(Number(r!.salary)) : ''} /></label><label className="fl" htmlFor="pyT">Sales target per month<input className="fi n" id="pyT" inputMode="decimal" autoComplete="off" placeholder="Optional" defaultValue={Number(r?.target) ? String(Number(r!.target)) : ''} /></label></div>
      <div className="two"><label className="fl" htmlFor="pyD">Joined on<input className="fi" id="pyD" type="date" defaultValue={r?.joinedOn ?? T} /></label>{r && !r.login ? <label className="fl" htmlFor="pyL">Last day<input className="fi" id="pyL" type="date" defaultValue={r.leftOn ?? ''} /></label> : null}</div>
      <div className="msg bad" id="pyErr" role="alert"></div></>,
    onOk: async () => {
      const name = r?.login ? r.name : val('pyN').trim();
      if (!name) return setErr('pyErr', 'Enter the name.');
      try {
        await api(r ? `/team/staff/${r.id}` : '/team/staff', { method: r ? 'PUT' : 'POST', body: { name, job: val('pyJ'), phone: val('pyP'), salary: amt('pyS'), target: amt('pyT'), joinedOn: val('pyD'), leftOn: val('pyL') || null } });
        close(); await refresh(); showToast(`${name} saved`);
      } catch (e) { setErr('pyErr', msg(e, 'Could not save.')); }
    },
  });

  const how = <div className="two"><label className="fl" htmlFor="pyM">Paid by<select className="fi" id="pyM">{MODES.map((m) => <option key={m}>{m}</option>)}</select></label><label className="fl" htmlFor="pyOn">Date<input className="fi" id="pyOn" type="date" max={T} defaultValue={T} /></label></div>;
  const advance = (r: PayrollRow) => setModal({
    title: `Advance to ${r.name}`, sub: Number(r.advance) ? `${inr2f(r.advance)} of advance is still to be cut` : 'It is cut from a later salary.', ok: 'Save advance', cancel: 'Cancel',
    body: <><label className="fl" htmlFor="pyA">Amount<input className="fi n" id="pyA" inputMode="decimal" autoComplete="off" autoFocus /></label>{how}<label className="fl" htmlFor="pyNo">Note<input className="fi" id="pyNo" autoComplete="off" placeholder="Optional" maxLength={200} /></label><div className="msg bad" id="pyErr" role="alert"></div></>,
    onOk: async () => {
      if (!(Number(amt('pyA')) > 0)) return setErr('pyErr', 'Enter the amount.');
      try { await api('/team/advances', { body: { staffId: r.id, amount: amt('pyA'), mode: val('pyM'), date: val('pyOn'), note: val('pyNo') } }); close(); await refresh(); showToast(`${inr2f(amt('pyA'))} advance given to ${r.name}`); }
      catch (e) { setErr('pyErr', msg(e, 'Could not save the advance.')); }
    },
  });
  const salary = (r: PayrollRow) => {
    const cut = Math.min(Number(r.advance), Number(r.earned));
    const net = () => sum([r.earned, amt('pyB') || 0]).minus(amt('pyC') || 0);
    const show = () => { const e = document.getElementById('pyNet'); if (e) e.textContent = inr2f(net().toFixed(2)); setErr('pyErr', ''); };
    setModal({
      title: `Pay ${r.name}`, sub: `${monthName(month)} · ${r.paidDays} of ${r.days} days`, ok: 'Pay salary', cancel: 'Cancel',
      body: <><div className="rcv" style={{ marginBottom: ui.sp(12) }}><div><span>Salary for {r.paidDays} days</span><b>{inr2f(r.earned)}</b></div><div><span>To pay now</span><b id="pyNet">{inr2f((Number(r.earned) - cut).toFixed(2))}</b></div></div>
        <div className="two"><label className="fl" htmlFor="pyB">Bonus or incentive<input className="fi n" id="pyB" inputMode="decimal" autoComplete="off" placeholder="0" onInput={show} /></label><label className="fl" htmlFor="pyC">Cut from advance{Number(r.advance) ? ` (${inr2f(r.advance)} left)` : ''}<input className="fi n" id="pyC" inputMode="decimal" autoComplete="off" placeholder="0" disabled={!Number(r.advance)} defaultValue={cut ? String(cut) : ''} onInput={show} /></label></div>
        {how}<label className="fl" htmlFor="pyNo">Note<input className="fi" id="pyNo" autoComplete="off" placeholder="Optional" maxLength={200} /></label><div className="msg bad" id="pyErr" role="alert"></div></>,
      onOk: async () => {
        if (net().lt(0)) return setErr('pyErr', 'The advance is more than the salary. Cut less of it this month.');
        try { await api('/team/salaries', { body: { staffId: r.id, month, bonus: amt('pyB'), advanceCut: amt('pyC'), net: net().toFixed(2), mode: val('pyM'), date: val('pyOn'), note: val('pyNo') } }); close(); await refresh(); showToast(`${r.name}’s salary for ${monthName(month)} paid`); }
        catch (e) { setErr('pyErr', msg(e, 'Could not save the payment.')); }
      },
    });
  };
  const cancel = async (id: string, no: string, what: string) => {
    try {
      if (!(await withPasscode(qc, cancelAsk(no || what, what), (h) => api(`/team/payments/${id}/cancel`, { method: 'POST', body: {}, headers: h })))) return;
      close(); await refresh(); showToast(`${what === 'salary' ? 'Salary' : 'Advance'} cancelled`);
    } catch (e) { showToast(msg(e, 'Could not cancel it.')); }
  };
  const askCancel = (id: string, no: string, what: 'salary' | 'advance', name: string, amount: string) => setModal({ title: `Cancel this ${what}?`, sub: `${name} · ${inr2f(amount)}${no ? ` · ${no}` : ''}`, body: <p style={{ margin: 0 }}>Its expense is cancelled too, and the money goes back into your cash or bank book.</p>, ok: `Cancel ${what}`, danger: true, onOk: () => void cancel(id, no, what) });
  const view = (r: PayrollRow) => {
    const box = (l: string, v: React.ReactNode) => <div><span>{l}</span><b>{v}</b></div>;
    setModal({
      title: r.name, sub: [jobOf(r), monthName(month)].filter(Boolean).join(' · '),
      body: <div id="pyView"><div className="rcv">{box('Salary per month', inr2f(r.salary))}{box('Joined on', dmy(r.joinedOn))}{box('Days paid', `${r.paidDays} of ${r.days}`)}{box('Absent · half · leave', `${r.absent} · ${r.half} · ${r.leave}`)}
        {r.paid ? <>{box('Paid', `${inr2f(r.paid.amount)} on ${dmy(r.paid.date)}`)}{box('Bonus · advance cut', `${inr2f(r.paid.bonus)} · ${inr2f(r.paid.advanceCut)}`)}</> : box('Salary earned', inr2f(r.earned))}{box('Advance left', inr2f(r.advance))}</div>
        {r.paid ? <button className="btn sm" id="pyCx" style={{ marginTop: ui.sp(14) }} onClick={() => askCancel(r.paid!.id, r.paid!.number, 'salary', r.name, r.paid!.amount)}>Cancel this salary</button> : null}
        {r.advances.length ? <div className="tw" style={{ margin: ui.sp('14px 0 0') }}><table className="slht"><thead><tr><th>Advance on</th><th>Paid by</th><th className="n">Amount</th><th></th></tr></thead><tbody>{r.advances.map((a) => <tr key={a.id}><td>{dmy(a.date)}</td><td>{a.mode}</td><td className="n">{inr2f(a.amount)}</td><td className="n"><button className="btn sm" onClick={() => askCancel(a.id, a.number, 'advance', r.name, a.amount)}>Cancel</button></td></tr>)}</tbody></table></div> : null}</div>,
    });
  };
  const mark = async (r: AttendanceRow, m: string) => {
    try { await api('/team/attendance', { method: 'PUT', body: { staffId: r.staffId, date, mark: r.mark === m ? null : m } }); await refresh(); }
    catch (e) { showToast(msg(e, 'Could not save the attendance.')); }
  };

  return (
    <section id="vPayr">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>Payroll</h1><span className="pttot">Attendance, salaries and advances · only you see this</span><div className="sp"></div><button className="btn" id="pyNew" onClick={() => edit()}><RawIcon d={PLUS} />Add staff</button></div>
      {tab === 'salary' ? <div className="sumrow" id="pySum"><Tile label={`Salaries for ${monthName(month)}`} value={inr(sum(L.map((r) => r.paid?.earned ?? r.earned)).toFixed(2))} /><Tile label="Paid" value={inr(sum(L.map((r) => r.paid?.amount ?? 0)).toFixed(2))} /><Tile label="Still to pay" value={inr(sum(L.map(due)).toFixed(2))} /><Tile label="Advances to cut" value={inr(sum(L.map((r) => r.advance)).toFixed(2))} /></div> : null}
      <div className="card ptxc"><div className="ptfil" style={PAD}><Seg id="pyTab" of={[['salary', 'Salary'], ['attendance', 'Attendance']]} on={tab} pick={setTab} />
        {tab === 'salary' ? <select className="fi" id="pyMonth" aria-label="Month" value={month} onChange={(e) => setMonth(e.target.value)}>{months.map((m) => <option value={m} key={m}>{monthName(m)}</option>)}</select>
          : <input className="fi" id="pyDate" type="date" aria-label="Date" max={T} value={date} onChange={(e) => { if (e.target.value) setDate(e.target.value); }} />}
        <span className="mu">{tab === 'salary' ? 'Only absent and half days cut the salary.' : 'A day left unmarked is paid in full.'}</span></div>
        <div className="tw" style={{ margin: 0 }}>{tab === 'salary' ? (
          <table className="ptt2"><thead><tr><th>Name</th><th className="n">Salary per month</th><th className="n">Absent</th><th className="n">Half days</th><th className="n">Earned</th><th className="n">Advance left</th><th>Status</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
            <tbody id="pyRows">{L.length ? L.map((r) => (
              <tr tabIndex={0} key={r.id} onClick={(e) => { if (!(e.target as HTMLElement).closest('button')) view(r); }} onKeyDown={(e) => { if (e.key === 'Enter' && e.target === e.currentTarget) view(r); }}>
                <td><b>{r.name}</b><small className="mu" style={{ display: 'block' }}>{[jobOf(r), r.leftOn && `left ${dmy(r.leftOn)}`].filter(Boolean).join(' · ')}</small></td><td className="n">{Number(r.salary) ? inr2f(r.salary) : <span className="mu">Not set</span>}</td><td className="n">{r.absent || '—'}</td><td className="n">{r.half || '—'}</td>
                <td className="n"><b>{inr2f(r.paid?.earned ?? r.earned)}</b></td><td className="n">{Number(r.advance) ? inr2f(r.advance) : '—'}</td><td>{r.paid ? <><span className="stt g">Paid</span><small className="mu" style={{ display: 'block' }}>{inr2f(r.paid.amount)} · {dmy(r.paid.date)}</small></> : Number(r.earned) ? <span className="stt a">To pay</span> : <span className="mu">—</span>}</td>
                <td className="n">{r.paid ? null : <><button className="btn p sm" data-pypay={r.name} disabled={!Number(r.earned)} onClick={() => salary(r)}>Pay</button>{' '}</>}<button className="btn sm" data-pyadv={r.name} onClick={() => advance(r)}>Advance</button> <button className="btn sm" data-pyed={r.name} onClick={() => edit(r)}>Edit</button></td></tr>
            )) : pay.data ? <tr><td colSpan={8}><Empty t="No staff in this month" s="People you invite from Team appear here. Add a helper or driver who has no login yourself."><button className="btn p sm" onClick={() => edit()}>Add staff</button></Empty></td></tr> : null}</tbody></table>
        ) : (
          <table className="ptt2"><thead><tr><th>Name</th><th>Day</th><th>{dmy(date)}</th></tr></thead>
            <tbody id="pyAtt">{att.data?.length ? att.data.map((r) => (
              <tr key={r.staffId}><td><b>{r.name}</b><small className="mu" style={{ display: 'block' }}>{r.job}</small></td><td>{r.startedAt ? `${clock(r.startedAt)}${r.endedAt ? ` to ${clock(r.endedAt)}` : ''}` : <span className="mu">—</span>}</td>
                <td><div className="seg2 sm">{MARKS.map((m) => <button type="button" key={m.key} data-mk={m.key} className={r.mark === m.key ? 'on' : ''} aria-pressed={r.mark === m.key} disabled={r.locked} onClick={() => void mark(r, m.key)}>{m.label}</button>)}</div>{r.locked ? <small className="mu" style={{ display: 'block' }}>Salary already paid</small> : null}</td></tr>
            )) : att.data ? <tr><td colSpan={3}><Empty t="No staff on this day" s="Nobody had joined yet." /></td></tr> : null}</tbody></table>
        )}</div></div>
      <SlModal m={modal} onClose={close} />
    </section>
  );
}
