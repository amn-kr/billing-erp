/**
 * Team › Payroll (the owner only): each month's salaries, worked out from attendance, and advances.
 * What is paid is saved as an expense under Salary & wages, so it also comes out of the cash or bank book.
 */
import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { addDays, formatLongDate, MARKS, monthDays, monthEnd, monthStart, ROLE_LABELS, sum, weekdayOf, WEEKDAYS, type AttendanceMonthRow, type AttendanceRow, type Mark, type PayrollRow } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { today } from '../../lib/time';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { cancelAsk, withPasscode } from '../settings/passcode';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { Bar, clock, dmy, Empty, fmtD, Head, inr, inr2f, MARK_CLASS, opens, Page, Pill, plural, Seg, setErr, Step, Title, val, Who } from './model';
import { ui } from '../../styles/uiSize';

const MODES = ['Cash', 'UPI', 'Bank transfer', 'Card'];
/** an amount typed in a box */
const amt = (id: string) => val(id).replace(/[^\d.]/g, '');
const LETTER: Record<Mark, string> = { present: 'P', half: 'H', absent: 'A', leave: 'L' };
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
  const grid = useQuery({ queryKey: ['attendance', 'month', date.slice(0, 7)], queryFn: () => api<AttendanceMonthRow[]>(`/team/attendance/month?month=${date.slice(0, 7)}`), enabled: tab === 'attendance' });
  const L = pay.data ?? [];
  // what is cut from a salary still to be paid, and what is handed over then
  const cutOf = (r: PayrollRow) => Math.min(Number(r.advance), Number(r.earned)), netOf = (r: PayrollRow) => Number(r.earned) - cutOf(r);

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
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: ui.sp(8), marginTop: ui.sp(14) }}><button className="btn sm" id="pyEd" onClick={() => edit(r)}>Edit salary and target</button><button className="btn sm" onClick={() => advance(r)}>Give advance</button>
          {r.paid ? <button className="btn sm" id="pyCx" onClick={() => askCancel(r.paid!.id, r.paid!.number, 'salary', r.name, r.paid!.amount)}>Cancel this salary</button> : null}</div>
        {r.advances.length ? <div className="tw" style={{ margin: ui.sp('14px 0 0') }}><table className="slht"><thead><tr><th>Advance on</th><th>Paid by</th><th className="n">Amount</th><th></th></tr></thead><tbody>{r.advances.map((a) => <tr key={a.id}><td>{dmy(a.date)}</td><td>{a.mode}</td><td className="n">{inr2f(a.amount)}</td><td className="n"><button className="btn sm" onClick={() => askCancel(a.id, a.number, 'advance', r.name, a.amount)}>Cancel</button></td></tr>)}</tbody></table></div> : null}</div>,
    });
  };
  const mark = async (r: AttendanceRow, m: string) => {
    try { await api('/team/attendance', { method: 'PUT', body: { staffId: r.staffId, date, mark: r.mark === m ? null : m } }); await refresh(); }
    catch (e) { showToast(msg(e, 'Could not save the attendance.')); }
  };

  const due = L.filter((r) => !r.paid && Number(r.earned)), done = L.filter((r) => r.paid);
  const left = sum(due.map((r) => r.earned)), cuts = sum(due.map(cutOf)), give = left.minus(cuts), given = sum(done.map((r) => r.paid!.amount)), all = given.plus(give);
  const cutText = (r: PayrollRow) => [r.absent && `${r.absent} absent`, r.half && plural(r.half, 'half day')].filter(Boolean).join(', ') || (r.onRoll < r.days ? 'None' : 'Full month');
  const moveMonth = (d: number) => setMonth(d < 0 ? addDays(monthStart(month), -1).slice(0, 7) : addDays(monthEnd(month), 1).slice(0, 7));
  const A = att.data ?? [], G = grid.data ?? [], m0 = date.slice(0, 7), last = m0 === T.slice(0, 7) ? Number(T.slice(8)) : monthDays(m0);
  const nums = Array.from({ length: last }, (_, i) => i + 1), iso = (n: number) => `${m0}-${String(n).padStart(2, '0')}`;
  const tally = MARKS.map((m) => [A.filter((r) => r.mark === m.key).length, m.label.toLowerCase()] as const).filter(([n]) => n);

  return (
    <Page id="vPayr">
      <Head t="Payroll" s="Attendance, salaries and advances. Only you see this page."><button className="btn tmbig" id="pyNew" onClick={() => edit()}><Icon name="plus" />Add staff</button></Head>
      <div className="tmh"><div><Seg id="pyTab" of={[['salary', 'Salary', 'wallet'], ['attendance', 'Attendance', 'cal']]} on={tab} pick={setTab} /></div>
        {tab === 'salary' ? <Step id="pyMonth" what="month" text={monthName(month)} back={() => moveMonth(-1)} next={month < T.slice(0, 7) ? () => moveMonth(1) : null} />
          : <Step id="pyDate" what="day" text={`${WEEKDAYS.find(([k]) => k === weekdayOf(date))![1]}, ${fmtD(date)}`} back={() => setDate(addDays(date, -1))} next={date < T ? () => setDate(addDays(date, 1)) : null} />}</div>
      {tab === 'salary' ? <>
        {L.length ? <div className="tmc tmgive" id="pySum"><div><span>Still to give</span><strong>{inr(give.toFixed(2))}</strong><span>{due.length ? `to ${plural(due.length, 'person', 'people')}${cuts.gt(0) ? `, after cutting ${inr(cuts.toFixed(2))} of advances` : ''}` : done.length ? 'Everyone is paid' : 'No salary is due'}</span></div>
          <div><div className="tmkv"><span><b>{done.length} of {done.length + due.length}</b> people paid</span><span>{inr(given.toFixed(2))} of {inr(all.toFixed(2))}</span></div><Bar cls="big" pct={all.gt(0) ? given.div(all).times(100).toNumber() : 0} />
            <div className="sums"><span>Paid <b>{inr(given.toFixed(2))}</b></span><span>Salary left <b>{inr(left.toFixed(2))}</b></span><span>Advances to cut <b>{inr(cuts.toFixed(2))}</b></span></div></div></div> : null}
        <div className="tmc clip"><div className="tmch"><Title t="Salaries" s="Only absent and half days cut the salary. Click a person for the full detail." /></div>
          <div className="tw" style={{ margin: 0 }}><table className="tmt" style={{ minWidth: 960 }}><thead><tr><th>Person</th><th className="n">Monthly salary</th><th>Days cut</th><th className="n">Earned</th><th className="n">Advance</th><th className="n">To give</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
            <tbody id="pyRows">{L.length ? L.map((r) => {
              const cut = r.paid ? Number(r.paid.advanceCut) : cutOf(r), none = cutText(r);
              return (
                <tr key={r.id} {...opens(() => view(r))}><td><Who n={r.name} s={[jobOf(r), r.leftOn && `left ${fmtD(r.leftOn)}`].filter(Boolean).join(' · ')} off={!!r.leftOn} /></td>
                  <td className="n">{Number(r.salary) ? inr(r.salary) : <span className="mu">Not set</span>}</td><td>{r.absent || r.half ? none : <span className="mu">{none}</span>}</td><td className="n"><b>{inr(r.paid?.earned ?? r.earned)}</b></td>
                  <td className="n">{cut ? <b style={{ color: 'var(--warn)' }}>− {inr(cut.toFixed(2))}</b> : <span className="mu">None</span>}{Number(r.advance) > (r.paid ? 0 : cut) ? <small>{inr((Number(r.advance) - (r.paid ? 0 : cut)).toFixed(2))} left</small> : null}</td>
                  <td className="n"><b>{inr(r.paid?.amount ?? netOf(r).toFixed(2))}</b>{Number(r.paid?.bonus) ? <small>with {inr(r.paid!.bonus)} bonus</small> : null}</td>
                  <td className="n"><div className="tmacts">{r.paid ? <><Pill c="g" dot>Paid {fmtD(r.paid.date).replace(/ \d{4}$/, '')}</Pill><button className="btn md" onClick={() => view(r)}>View</button></>
                    : <>{r.leftOn && !Number(r.salary) ? null : <button className="btn md" data-pyadv={r.name} onClick={() => advance(r)}>Advance</button>}{Number(r.salary) ? <button className="btn p md" data-pypay={r.name} disabled={!Number(r.earned)} onClick={() => salary(r)}>Pay</button> : r.leftOn ? <button className="btn md" onClick={() => view(r)}>View</button> : <button className="btn p md" data-pyed={r.name} onClick={() => edit(r)}>Set salary</button>}</>}</div></td></tr>
              );
            }) : pay.data ? <tr><td colSpan={7}><Empty t="No staff in this month" s="People you invite from Team appear here. Add a helper or driver who has no login yourself."><button className="btn p sm" onClick={() => edit()}>Add staff</button></Empty></td></tr> : null}</tbody></table></div></div>
      </> : <>
        <div className="tmc clip" id="pyAtt"><div className="tmch"><Title t={date === T ? 'Today' : fmtD(date)} s="A day left unmarked is paid in full." /><span>{tally.map(([n, l], i) => <span key={l}>{i ? ' · ' : ''}<b>{n}</b> {l}</span>)}</span></div>
          {A.length ? A.map((r) => (
            <div className="tmday" key={r.staffId}><Who n={r.name} s={[r.job, r.startedAt && (r.endedAt ? `${clock(r.startedAt)} to ${clock(r.endedAt)}` : `started ${clock(r.startedAt)}`), r.locked && 'salary already paid'].filter(Boolean).join(' · ')} />
              <div className="tmmarks">{MARKS.map((m) => <button type="button" key={m.key} data-mk={m.key} className={r.mark === m.key ? `on ${MARK_CLASS[m.key]}` : ''} aria-pressed={r.mark === m.key} disabled={r.locked} onClick={() => void mark(r, m.key)}>{m.label}</button>)}</div></div>
          )) : att.data ? <Empty t="No staff on this day" s="Nobody had joined yet." /> : null}</div>
        {G.length ? <div className="tmc clip" id="pyMon"><div className="tmch"><Title t={m0 === T.slice(0, 7) ? 'This month' : monthName(m0)} s="Click a date to see or change that day." /></div>
          <div className="tmlegend">{MARKS.map((m) => <span key={m.key}><i className={`tmm ${MARK_CLASS[m.key]}`}>{LETTER[m.key]}</i>{m.label}</span>)}<span><i className="tmm">–</i>Not marked</span></div>
          <div className="tw" style={{ margin: 0 }}><table className="tmt tmmon"><thead><tr><th>Person</th>{nums.map((n) => <th className="d" key={n}><button type="button" aria-label={fmtD(iso(n))} className={iso(n) === date ? 'on' : ''} onClick={() => setDate(iso(n))}>{n}</button></th>)}<th className="n">Days paid</th></tr></thead>
            <tbody>{G.map((r) => {
              const by = new Map(r.marks.map((x) => [x.date, x.mark])), on = nums.map(iso).filter((d) => d >= r.joinedOn && (!r.leftOn || d <= r.leftOn));
              const paid = on.reduce((a, d) => a + (by.get(d) === 'absent' ? 0 : by.get(d) === 'half' ? 0.5 : 1), 0);
              return <tr key={r.staffId}><td><b>{r.name}</b><small>{r.job}</small></td>{nums.map((n) => { const k = by.get(iso(n)); return <td className="d" key={n}>{on.includes(iso(n)) ? <i className={`tmm ${k ? MARK_CLASS[k] : ''}`} title={k ? MARKS.find((m) => m.key === k)!.label : 'Not marked'}>{k ? LETTER[k] : '–'}</i> : null}</td>; })}<td className="n"><b>{paid}</b> of {on.length}</td></tr>;
            })}</tbody></table></div></div> : null}
      </>}
      <SlModal m={modal} onClose={close} />
    </Page>
  );
}
