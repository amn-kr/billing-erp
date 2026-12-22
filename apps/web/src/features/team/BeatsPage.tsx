/** Team › Beat setup: rounds of customers, who visits them and on which days. A change counts from today. */
import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { daysText, WEEKDAYS, type BeatRow } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { beatModal, Empty, Head, LooseNote, opens, Page, plural, TEAM_KEY, Title, useLoose, useOverview, Who } from './model';
import { ShiftRequests } from './ShiftRequests';
import { ui } from '../../styles/uiSize';

interface Draft { id?: string; name: string; staffId: string; days: number[]; partyIds: string[] }

export function BeatsPage() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const q = useOverview('month'), { customers: C, loose } = useLoose(q.data?.beats);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [add, setAdd] = useState<{ beatId: string; ids: string[] } | null>(null);
  const [find, setFind] = useState('');
  const [err, setErr] = useState('');
  const [modal, setModal] = useState<SlModalProps | null>(null);
  useEffect(() => { setFind(''); setErr(''); }, [draft?.id, !draft, !add]); // eslint-disable-line react-hooks/exhaustive-deps
  const B = q.data?.beats ?? [], S = (q.data?.staff ?? []).filter((s) => !s.leftOn);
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
  /** Customers on no beat, put on one of the beats. */
  async function saveAdd() {
    const b = B.find((x) => x.id === add!.beatId);
    if (!b) return setErr('Choose the beat.');
    if (!add!.ids.length) return setErr('Choose at least one customer.');
    try {
      await api(`/team/beats/${b.id}`, { method: 'PUT', body: { name: b.name, staffId: b.staffId, days: b.days, partyIds: [...b.customers.map((c) => c.id), ...add!.ids] } });
      const n = add!.ids.length;
      setAdd(null); await refresh(); showToast(`${plural(n, 'customer')} added to ${b.name}`);
    } catch (e) { setErr(e instanceof ApiError ? e.message : 'Could not add them.'); }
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
      {draft.id ? <button className="btn sm" type="button" id="btRm" style={{ marginTop: ui.sp(12) }} onClick={() => { const b = B.find((x) => x.id === draft.id)!; setDraft(null); remove(b); }}>Remove this beat</button> : null}
      <div className="msg bad" id="btErr" role="alert">{err}</div></>,
  };
  const adding: SlModalProps | null = add && {
    title: 'Add to a beat', sub: 'These customers are on no beat. They are visited from today.', ok: 'Add to beat', cancel: 'Cancel', onOk: () => void saveAdd(),
    body: <><label className="fl" htmlFor="btTo">Beat<select className="fi" id="btTo" value={add.beatId} onChange={(e) => { setErr(''); setAdd({ ...add, beatId: e.target.value }); }}><option value="">Choose a beat</option>{B.map((b) => <option value={b.id} key={b.id}>{b.name} · {b.staffName || 'Nobody'} · {daysText(b.days)}</option>)}</select></label>
      <div className="fl">Customers · {add.ids.length} chosen</div><div className="cmrl" id="btToC" style={{ maxHeight: '40vh' }}>{loose.map((p) => <label className="cb2" key={p.id}><input type="checkbox" checked={add.ids.includes(p.id)} onChange={() => { setErr(''); setAdd({ ...add, ids: flip(add.ids, p.id) }); }} />{p.name}{p.billing?.city ? <small className="mu">{p.billing.city}</small> : null}</label>)}</div>
      <div className="msg bad" id="btErr" role="alert">{err}</div></>,
  };
  // one person's beats take turns in the two soft colours, so the week reads at a glance
  const tone = new Map(B.map((b) => [b.id, B.filter((x) => x.staffId === b.staffId).indexOf(b) % 2 ? 'b' : '']));
  const weeks = [...new Set(B.map((b) => b.staffId))].map((id) => ({ id, mine: B.filter((b) => b.staffId === id) })).sort((a, b) => Number(!a.id) - Number(!b.id) || a.mine[0]!.staffName.localeCompare(b.mine[0]!.staffName));
  return (
    <Page id="vBeats">
      <Head t="Beat setup" s="Which customers are visited, by whom and on which days"><button className="btn p tmbig" id="btNew" onClick={() => open()}><Icon name="plus" />New beat</button></Head>
      <ShiftRequests />
      {B.length ? <div className="tmc clip"><div className="tmch"><Title t="The week" s="Who goes where on which day" /></div>
        <div className="tw" style={{ margin: 0 }}><table className="tmt tmweek"><thead><tr><th>Salesman</th>{WEEKDAYS.map(([k, l]) => <th key={k}>{l}</th>)}</tr></thead>
          <tbody id="btWeek">{weeks.map(({ id, mine }) => <tr key={id ?? 'none'}><td><Who n={id ? mine[0]!.staffName : 'Nobody yet'} mark={id ? undefined : '?'} off={!id} s={plural(new Set(mine.flatMap((b) => b.customers.map((c) => c.id))).size, 'customer')} /></td>
            {WEEKDAYS.map(([k]) => <td key={k}>{mine.filter((b) => b.days.includes(k)).map((b) => <span className={`tmslot ${tone.get(b.id)}`} key={b.id} title={b.name}><b>{b.name}</b><small>{plural(b.customers.length, 'customer')}</small></span>)}</td>)}</tr>)}</tbody></table></div></div> : null}
      {loose.length ? <LooseNote L={loose}><button className="btn md" id="btAdd" onClick={() => setAdd({ beatId: B.length === 1 ? B[0]!.id : '', ids: [] })}>Add to a beat</button></LooseNote> : null}
      {B.length ? <><Title t="All beats" s={`${plural(B.length, 'beat')}, ${plural(new Set(B.flatMap((b) => b.customers.map((c) => c.id))).size, 'customer')}. Click a beat for its customers.`} />
        <div className="tmgrid three" id="btRows">{B.map((b) => {
          const t = tone.get(b.id), more = b.customers.length - 3;
          return (
            <div className="tmc tmbeat" role="button" aria-label={`Customers of ${b.name}`} key={b.id} {...opens(() => setModal(beatModal(b, 'This month')))}>
              <div className="tmtop"><div className="tmwho"><span className={`tmico ${t}`}><Icon name="truck" /></span><div><b>{b.name}</b><small>{b.staffName || <span className="neg">Nobody goes yet</span>}</small></div></div><button className="btn md" data-bted={b.name} onClick={() => open(b)}><Icon name="edit" />Edit</button></div>
              <div className="tmdays" aria-label={daysText(b.days)}>{WEEKDAYS.map(([k, l]) => <span key={k} className={b.days.includes(k) ? `on ${t}` : ''}>{l}</span>)}</div>
              <div className="tmfoot"><b>{plural(b.customers.length, 'customer')}</b><span>{b.customers.slice(0, 3).map((c) => c.name).join(', ')}{more > 0 ? ` and ${more} more` : ''}</span></div>
            </div>
          );
        })}</div></> : q.data ? <div className="tmc"><Empty t="No beats yet" s="Put customers of one area together, choose the days and who goes. The salesman sees them under My beat."><button className="btn p sm" onClick={() => open()}>New beat</button></Empty></div> : null}
      <SlModal m={form ?? adding ?? modal} onClose={() => (draft ? setDraft(null) : add ? setAdd(null) : setModal(null))} />
    </Page>
  );
}
