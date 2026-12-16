/**
 * GST › GST Check: what to put right before a month's GST return, and marking the month as filed
 * (entries dated in a filed month can't change). Built from the Reconciliation page's parts.
 */
import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { UQC, shiftMonth as shift } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useMe } from '../../lib/me';
import { useFitTables } from '../../lib/useFitTables';
import { useOpenFocus } from '../../lib/useOpenFocus';
import { Icon } from '../../components/Icon';
import { useSetTab } from '../settings/model';
import { PeriodPick, useGstPeriod } from './period';
import { useShell } from '../shell/store';
import { ui } from '../../styles/uiSize';

type RefType = 'settings' | 'sale' | 'credit_note' | 'purchase' | 'debit_note' | 'expense' | 'item' | 'unit';
interface Problem { level: 'fix' | 'look'; area: string; title: string; detail: string; ref: { type: RefType; id: string } }
interface Check {
  month: string; name: string; gst: boolean; filed: boolean; filedTill: string | null; ended: boolean;
  counts: { sales: number; creditNotes: number; purchases: number; debitNotes: number; expenses: number }; problems: Problem[];
}

const OPEN: Record<Exclude<RefType, 'unit'>, string> = { settings: 'Open settings', sale: 'Open invoice', credit_note: 'Open credit note', purchase: 'Open bill', debit_note: 'Open debit note', expense: 'Open expense', item: 'Open item' };

export function GstCheckPage() {
  useFitTables();
  const qc = useQueryClient();
  const nav = useNavigate();
  const { showToast } = useShell();
  const owner = useMe().data?.role === 'owner';
  const { ready, quarterly, month, setMonth } = useGstPeriod();
  const word = quarterly ? 'quarter' : 'month';
  const [show, setShow] = useState<'all' | 'fix'>('all');
  const [ask, setAsk] = useState<'file' | 'reopen' | null>(null);
  const q = useQuery({ queryKey: ['gst-check', month], queryFn: () => api<Check>(`/gst/check?month=${month}`), staleTime: 0, enabled: ready });
  const c = q.data;
  const fix = c?.problems.filter((p) => p.level === 'fix').length ?? 0;
  const R = (c?.problems ?? []).filter((p) => show === 'all' || p.level === 'fix');

  const open = (r: Problem['ref']) => {
    if (r.type === 'settings') { useSetTab.getState().set('tax'); return nav('/settings'); }
    if (r.type === 'sale') return nav(`/sales/new?edit=${r.id}`);
    if (r.type === 'credit_note') return nav('/credit-notes', { state: { view: r.id } });
    if (r.type === 'item') return nav('/items', { state: { open: r.id } });
    if (r.type === 'expense') return nav('/expenses', { state: { open: r.id } });
    return nav(`/purchases/new?edit=${r.id}`);
  };
  const setUnit = async (id: string, uqc: string) => {
    try {
      await api(`/gst/units/${id}`, { method: 'PATCH', body: { uqc } });
      await Promise.all([qc.invalidateQueries({ queryKey: ['gst-check'] }), qc.invalidateQueries({ queryKey: ['catalogue'] })]);
      showToast('GST unit saved');
    } catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not save the GST unit.'); }
  };
  const setFiled = async (till: string | null, done: string) => {
    try {
      await api('/gst/filed', { method: 'POST', body: { month: till } });
      await qc.invalidateQueries({ queryKey: ['gst-check'] });
      showToast(done);
    } catch (e) { showToast(e instanceof ApiError ? e.message : 'Could not save. Try again.'); }
    setAsk(null);
  };

  return (
    <section id="vGck">
      <div className="pthd"><h1 className="ptkind" style={{ cursor: 'default' }}>GST Check</h1><span className="pttot">What to put right before you file a GST return</span></div>
      <div className="card bkrbar"><PeriodPick id="gckMonth" quarterly={quarterly} month={month} setMonth={setMonth} /></div>
      {!c ? (q.isError ? <div className="bkmsg bad"><Icon name="alert" /><span>Could not check this {word}. Try again.</span></div> : null) : !c.gst ? <div className="bkmsg">GST is not charged on your bills, so there is nothing to check.</div> : <>
        <div className="sumrow" id="gckSum"><div><small>Sales invoices</small><b>{c.counts.sales}</b></div><div><small>Credit notes</small><b>{c.counts.creditNotes}</b></div><div><small>Purchase bills and debit notes</small><b>{c.counts.purchases + c.counts.debitNotes}</b></div><div><small>Expenses with GST</small><b>{c.counts.expenses}</b></div></div>
        <div id="gckMsg">{c.filed
          ? <div className="bkmsg ok"><Icon name="check" /><span><b>{c.name} is filed.</b> Entries dated in this {word} can’t be added, changed or cancelled.{owner ? <> <button type="button" className="lnk" id="gckReopen" onClick={() => setAsk('reopen')}>Reopen this {word}</button></> : null}</span></div>
          : fix
            ? <div className="bkmsg bad"><Icon name="alert" /><span><b>{fix} {fix > 1 ? 'things' : 'thing'} to fix for {c.name}.</b> The return can be wrong or refused until {fix > 1 ? 'these are' : 'this is'} put right.{owner && c.ended ? <> Already filed it? <button type="button" className="lnk" id="gckFile" onClick={() => setAsk('file')}>Mark {c.name} as filed</button></> : null}</span></div>
            : <div className="bkmsg ok"><Icon name="check" /><span><b>Nothing to fix for {c.name}.</b>{owner && c.ended ? <> After you file the return, <button type="button" className="lnk" id="gckFile" onClick={() => setAsk('file')}>mark {c.name} as filed</button> so nothing in it changes by mistake.</> : c.ended ? '' : ` The ${word} is not over yet.`}</span></div>}</div>
        {c.problems.length ? <div className="card ptxc"><div className="ptfil" style={{ padding: ui.sp('12px 16px'), alignItems: 'center' }}><div className="seg2 sm" id="gckShow"><button data-show="all" className={show === 'all' ? 'on' : ''} onClick={() => setShow('all')}>All</button><button data-show="fix" className={show === 'fix' ? 'on' : ''} onClick={() => setShow('fix')}>To fix</button></div></div>
          <div className="tw" style={{ margin: 0 }}><table className="ptt2 bkt"><thead><tr><th>Where</th><th>Entry</th><th>What to do</th><th></th></tr></thead>
            <tbody id="gckRows">{R.length ? R.map((p, i) => (
              <tr key={`${p.ref.id}.${i}`}><td>{p.area}<small className="mu" style={{ display: 'block' }}>{p.level === 'fix' ? 'To fix' : 'Please check'}</small></td><td><b className="bkpn">{p.title}</b></td><Detail text={p.detail} />
                <td className="n">{p.ref.type === 'unit'
                  ? <select className="fi" aria-label={`GST unit for ${p.title}`} value="" style={{ width: ui.w(150), margin: '0 0 0 auto' }} onChange={(e) => void setUnit(p.ref.id, e.target.value)}><option value="">Choose</option>{UQC.map(([k, n]) => <option value={k} key={k}>{k} · {n}</option>)}</select>
                  : <button className="btn sm" type="button" onClick={() => open(p.ref)}>{OPEN[p.ref.type]}</button>}</td></tr>
            )) : <tr><td colSpan={4} className="ptempty">Nothing to fix.</td></tr>}</tbody></table></div></div> : null}
      </>}
      <AskFiled ask={ask} name={c?.name ?? ''} word={word} onClose={() => setAsk(null)}
        onYes={() => void (ask === 'file' ? setFiled(month, `${c!.name} marked as filed`) : setFiled(shift(c!.month, -1), `${c!.name} is open again`))} />
    </section>
  );
}

/** Table rows are one line high (row-height.css): the first sentence, with the rest as the grey second line. */
function Detail({ text }: { text: string }) {
  const [first, ...rest] = text.split(/(?<=\.) (?=[A-Z])/);
  return <td>{first}{rest.length ? <small className="mu">{rest.join(' ')}</small> : null}</td>;
}

function AskFiled({ ask, name, word, onClose, onYes }: { ask: 'file' | 'reopen' | null; name: string; word: string; onClose: () => void; onYes: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  useOpenFocus(!!ask, ref);
  useEffect(() => {
    if (!ask) return;
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [ask, onClose]);
  return (
    <div className="ov c" id="gckAsk" ref={ref} hidden={!ask} onClick={(e) => { if ((e.target as HTMLElement).id === 'gckAsk') onClose(); }}>
      <div className="mdl" role="alertdialog" aria-modal="true" aria-labelledby="gckAskT">
        <h3 id="gckAskT" style={{ margin: ui.sp('0 0 6px'), fontSize: ui.fs(18) }}>{ask === 'reopen' ? `Reopen ${name}?` : `Mark ${name} as filed?`}</h3>
        <p style={{ margin: ui.sp('0 0 18px'), color: 'var(--t2)' }}>{ask === 'reopen'
          ? `Entries dated in ${name} and later can be changed again. If you change one, your books will no longer match the return you filed.`
          : `Invoices, credit notes, purchase bills, debit notes and expenses with GST dated in ${name} or earlier can’t be added, changed or cancelled after this. You can reopen the ${word} later. This does not file the return on the GST portal.`}</p>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', flexWrap: 'wrap' }}><button className="btn" type="button" id="gckNo" onClick={onClose}>Cancel</button><button className="btn p" type="button" id="gckYes" onClick={onYes}>{ask === 'reopen' ? `Reopen ${word}` : 'Mark as filed'}</button></div>
      </div>
    </div>
  );
}
