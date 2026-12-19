/** Team setup › Beat setup: rounds of customers, who visits them and on which days. A change counts from today. */
import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { daysText, WEEKDAYS, type BeatRow } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { RawIcon } from '../../components/Icon';
import { useShell } from '../shell/store';
import type { Party } from '../parties/PartiesPage';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { beatModal, Empty, PAD, TEAM_KEY, useOverview } from './model';
import { ui } from '../../styles/uiSize';

const PLUS = '<path d="M12 5v14M5 12h14"/>', SEARCH = '<circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/>';
interface Draft { id?: string; name: string; staffId: string; days: number[]; partyIds: string[] }

export function BeatsPage() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const q = useOverview('month'), parties = useQuery({ queryKey: ['parties'], queryFn: () => api<Party[]>('/parties') });
  const [draft, setDraft] = useState<Draft | null>(null);
  const [find, setFind] = useState('');
  const [err, setErr] = useState('');
  const [modal, setModal] = useState<SlModalProps | null>(null);
  useEffect(() => { setFind(''); setErr(''); }, [draft?.id, !draft]); // eslint-disable-line react-hooks/exhaustive-deps
  const B = q.data?.beats ?? [], S = (q.data?.staff ?? []).filter((s) => !s.leftOn), C = (parties.data ?? []).filter((p) => p.kind !== 'supplier');
  const name = new Map(C.map((p) => [p.id, p.name]));
  const onBeat = new Set(B.flatMap((b) => b.customers.map((c) => c.id))), loose = C.filter((p) => !onBeat.has(p.id));
  const refresh = () => qc.invalidateQueries({ queryKey: [TEAM_KEY] });
  const open = (b?: BeatRow) => setDraft(b ? { id: b.id, name: b.name, staffId: b.staffId ?? '', days: b.days, partyIds: b.customers.map((c) => c.id) } : { name: '', staffId: S.find((s) => s.role === 'field_salesman')?.id ?? '', days: [], partyIds: [] });
  const set = (p: Partial<Draft>) => { setErr(''); setDraft((d) => d && { ...d, ...p }); };
  const flip = <T,>(L: T[], x: T) => (L.includes(x) ? L.filter((y) => y !== x) : [...L, x]);

  async function save() {
    const d = draft!;
    if (!d.name.trim()) return setErr('Enter the beat’s name.');
    if (!d.days.length) return setErr('Choose at least one day.');
    if (!d.partyIds.length) return setErr('Choose at least one customer.');
    try {
      await api(d.id ? `/team/beats/${d.id}` : '/team/beats', { method: d.id ? 'PUT' : 'POST', body: { name: d.name, staffId: d.staffId || null, days: d.days, partyIds: d.partyIds } });
      setDraft(null); await refresh(); showToast(`${d.name.trim()} saved`);
    } catch (e) { setErr(e instanceof ApiError ? e.message : 'Could not save the beat.'); }
  }
  const remove = (b: BeatRow) => setModal({
    title: `Remove ${b.name}?`, sub: `${b.customers.length} customers · ${daysText(b.days)}`, body: <p style={{ margin: 0 }}>Nobody visits it from today. The customers stay in your list, and the orders and visits made on it are kept.</p>, ok: 'Remove beat', danger: true,
    onOk: async () => {
      setModal(null);
      try { await api(`/team/beats/${b.id}/remove`, { method: 'POST', body: {} }); await refresh(); showToast(`${b.name} removed`); }
      catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not remove the beat.'); }
    },
  });

  const s = find.trim().toLowerCase(), shown = draft ? C.filter((p) => !s || p.name.toLowerCase().includes(s) || p.phone.includes(s) || (p.billing?.city ?? '').toLowerCase().includes(s)) : [];
  const form: SlModalProps | null = draft && {
    title: draft.id ? 'Edit beat' : 'New beat', sub: 'A round of customers visited on fixed days. Changes count from today.', wide: 'min(620px,100%)', ok: 'Save beat', cancel: 'Cancel', onOk: () => void save(),
    body: <>
      <div className="two"><label className="fl" htmlFor="btN">Beat name<input className="fi" id="btN" autoComplete="off" placeholder="e.g. Station Road" maxLength={80} value={draft.name} onChange={(e) => set({ name: e.target.value })} /></label>
        <label className="fl" htmlFor="btS">Salesman<select className="fi" id="btS" value={draft.staffId} onChange={(e) => set({ staffId: e.target.value })}><option value="">Nobody yet</option>{S.map((x) => <option value={x.id} key={x.id}>{x.name}{x.job ? ` (${x.job})` : ''}</option>)}</select></label></div>
      <div className="fl">Days<div className="seg2 sm" id="btD" style={{ display: 'flex', marginTop: ui.sp(6) }}>{WEEKDAYS.map(([k, l]) => <button type="button" key={k} className={draft.days.includes(k) ? 'on' : ''} aria-pressed={draft.days.includes(k)} onClick={() => set({ days: flip(draft.days, k) })}>{l}</button>)}</div></div>
      <label className="fl" htmlFor="btF">Customers · {draft.partyIds.length} chosen<input className="fi" id="btF" autoComplete="off" placeholder="Search name, mobile or city" value={find} onChange={(e) => setFind(e.target.value)} /></label>
      <div className="cmrl" id="btC" style={{ maxHeight: '32vh' }}>{shown.length ? shown.map((p) => <label className="cb2" key={p.id}><input type="checkbox" checked={draft.partyIds.includes(p.id)} onChange={() => set({ partyIds: flip(draft.partyIds, p.id) })} />{p.name}{p.billing?.city ? <small className="mu">{p.billing.city}</small> : null}</label>) : <p className="mu" style={{ margin: 0 }}>No customer matches.</p>}</div>
      <div className="msg bad" id="btErr" role="alert">{err}</div></>,
  };
  return (
    <section id="vBeats">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>Beat setup</h1><span className="pttot">Which customers are visited, by whom and on which days</span><div className="sp"></div><button className="btn p" id="btNew" onClick={() => open()}><RawIcon d={PLUS} />New beat</button></div>
      <div className="card ptxc" style={{ marginBottom: ui.sp(14) }}>
        <div className="tw" style={{ margin: 0 }}><table className="ptt2"><thead><tr><th>Beat</th><th>Salesman</th><th>Days</th><th className="n">Customers</th><th>First customers</th><th className="n"><span className="vh">Actions</span></th></tr></thead>
          <tbody id="btRows">{B.length ? B.map((b) => (
            <tr tabIndex={0} key={b.id} onClick={(e) => { if (!(e.target as HTMLElement).closest('button')) setModal(beatModal(b, 'This month')); }}><td><b>{b.name}</b></td><td>{b.staffName || <span className="neg">Nobody</span>}</td><td>{daysText(b.days)}</td><td className="n">{b.customers.length}</td>
              <td>{b.customers.slice(0, 2).map((c) => c.name).join(', ')}{b.customers.length > 2 ? <small className="mu"> +{b.customers.length - 2} more</small> : null}</td>
              <td className="n"><button className="btn sm" data-bted={b.name} onClick={() => open(b)}>Edit</button> <button className="btn sm" data-btrm={b.name} onClick={() => remove(b)}>Remove</button></td></tr>
          )) : q.data ? <tr><td colSpan={6}><Empty t="No beats yet" s="Put customers of one area together, choose the days and who goes. The salesman sees them under My beat."><button className="btn p sm" onClick={() => open()}>New beat</button></Empty></td></tr> : null}</tbody></table></div></div>
      {B.length && loose.length ? <div className="card ptxc" id="btLoose"><div className="ptfil" style={PAD}><RawIcon d={SEARCH} /><b>{loose.length} {loose.length === 1 ? 'customer is' : 'customers are'} on no beat</b><span className="mu">{loose.slice(0, 6).map((p) => name.get(p.id)).join(', ')}{loose.length > 6 ? ` and ${loose.length - 6} more` : ''}</span></div></div> : null}
      <SlModal m={form ?? modal} onClose={() => (draft ? setDraft(null) : setModal(null))} />
    </section>
  );
}
