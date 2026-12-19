/**
 * Settings › Taxes & GST — the prototype's renderGst / renderTcs / renderTds /
 * renderPv, the "Turn off GST?" question (#cfm) and the tax list (#tl).
 */
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { GSTIN_RE, STATES } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useMe } from '../../lib/me';
import { useOpenFocus } from '../../lib/useOpenFocus';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import { Card, Col, Line, Opt, Seg } from './cards';
import { inr2, pct, useS, useSaveS, type Tax } from './model';
import { ui } from '../../styles/uiSize';

const T = (c: string) => ({ background: `color-mix(in srgb,${c} 14%,transparent)`, color: c });
const stName = (c: string) => STATES.find((s) => s[0] === c)?.[1] ?? '';
/** the 7th of next month, e.g. "7 November" (TDS deposit date) */
const depositBy = () => { const d = new Date(); d.setMonth(d.getMonth() + 1, 7); return `7 ${d.toLocaleString('en-IN', { month: 'long' })}`; };

export function TaxTab() {
  const { S, gst, taxes, ofType } = useS();
  const save = useSaveS();
  const qc = useQueryClient();
  const { showToast } = useShell();
  const b = useMe().data?.business;
  const [gstin, setGstin] = useState(b?.gstin ?? '');
  const [cfm, setCfm] = useState(false);
  const [tl, setTl] = useState(false);
  useEffect(() => { setGstin(b?.gstin ?? ''); }, [b?.gstin]);
  const state = b?.state ?? '09';
  const commit = (data: Parameters<typeof save>[0]['data'], msg?: string) => { void save({ data }); if (msg) showToast(msg); };

  const saveBiz = async (body: Record<string, string>) => {
    await api('/businesses/current', { method: 'PATCH', body });
    await Promise.all([qc.invalidateQueries({ queryKey: ['me'] }), qc.invalidateQueries({ queryKey: ['settings'] }), qc.invalidateQueries({ queryKey: ['business-current'] })]);
  };
  const ok = GSTIN_RE.test(gstin);
  let msg: { c: string; t: string };
  if (!ok) msg = { c: 'msg bad', t: gstin.length < 15 ? `GSTIN has 15 characters (${gstin.length} entered), like 09ABCPS4821K1Z6.` : 'This doesn’t look like a valid GSTIN. Check the PAN part and the “Z” in position 14.' };
  else if (gstin.slice(0, 2) !== state) msg = { c: 'msg warn', t: `GSTIN starts with ${gstin.slice(0, 2)} (${stName(gstin.slice(0, 2)) || 'unknown'}), but the state is set to ${stName(state)}.` };
  else msg = { c: 'msg good', t: `Valid GSTIN · ${stName(state)}` };

  const onGstin = (raw: string) => {
    const v = raw.toUpperCase().replace(/[^0-9A-Z]/g, '');
    setGstin(v);
    if (GSTIN_RE.test(v)) {
      const c = v.slice(0, 2);
      void saveBiz(stName(c) && c !== state ? { gstin: v, state: c } : { gstin: v }).catch((e) => showToast(e instanceof ApiError ? e.message : 'Could not save the GSTIN.'));
    }
  };
  const opt = (id: string, key: 'hsn' | 'pos' | 'rcm' | 'chGst' | 'cess' | 'tdsBill' | 'tdsExp', t: string, d: string) => (
    <Opt id={id} t={t} help={d} on={!!S[key]} onChange={(v) => commit({ [key]: v }, 'Saved')} />
  );
  const sel = (id: string, list: Tax[], cur: string | undefined, key: 'tcsRate' | 'tdsRate', m: string) => (
    <select className="fi" id={id} value={cur} onChange={(e) => commit({ [key]: e.target.value }, m)}>{list.map((t) => <option value={t.id} key={t.id}>{t.name} — {t.note}</option>)}</select>
  );
  const tcsList = ofType('TCS');
  const tdsList = ofType('TDS');
  const tcsRate = tcsList.find((t) => t.id === S.tcsRate) ?? tcsList[0];
  const tdsRate = tdsList.find((t) => t.id === S.tdsRate) ?? tdsList[0];

  return (
    <>
      <Col>
        <Card id="cGst" title="GST">
          <Opt id="sGst" t="Enable GST" help="Charge CGST and SGST (or IGST) on sales and claim input credit on purchases. Turn it off if your business isn’t registered under GST." on={gst} onChange={(v) => { if (!v) setCfm(true); else { void save({ gstEnabled: true }); showToast('GST turned on. Tax fields are back on invoices.'); } }} />
          {gst ? <>
            <Seg t="Registration type" help={S.reg === 'regular' ? 'You charge GST on invoices and claim input tax credit on purchases.' : 'You issue bills of supply without GST, pay a fixed percentage of turnover every quarter (CMP-08), and can’t claim input credit.'}
              v={S.reg as 'regular' | 'composition'} list={[['regular', 'Regular'], ['composition', 'Composition']]} onChange={(r) => commit({ reg: r }, r === 'regular' ? 'Registration set to Regular' : 'Registration set to Composition')} />
            <label className="st-f" htmlFor="sGstin">GSTIN<input className={`fi mono ${ok ? '' : 'bad'}`} id="sGstin" value={gstin} maxLength={15} autoComplete="off" spellCheck={false} onChange={(e) => onGstin(e.target.value)} /></label>
            <div className={msg.c} id="gstinMsg">{msg.t}</div>
            <label className="st-f" htmlFor="sState">State<select className="fi" id="sState" value={state} onChange={(e) => { const c = e.target.value; void saveBiz({ state: c }).then(() => showToast(`State set to ${stName(c)}`), (x) => showToast(x instanceof ApiError ? x.message : 'Could not save the state.')); }}>{STATES.map((x) => <option value={x[0]} key={x[0]}>{x[0]} · {x[1]}</option>)}</select></label>
            {S.reg === 'regular' ? <>
              <label className="st-f" htmlFor="sTurn">Turnover last year<select className="fi" id="sTurn" value={S.gstTurnover} onChange={(e) => commit(e.target.value === 'above5' ? { gstTurnover: 'above5', gstPeriod: 'month' } : { gstTurnover: 'upto5' }, 'Turnover saved')}><option value="upto5">Up to ₹5 crore</option><option value="above5">Above ₹5 crore</option></select></label>
              <label className="st-f" htmlFor="sPeriod">GST returns<select className="fi" id="sPeriod" value={S.gstPeriod} disabled={S.gstTurnover === 'above5'} onChange={(e) => commit({ gstPeriod: e.target.value }, 'GST returns saved')}><option value="month">Every month</option><option value="quarter">Every quarter (QRMP)</option></select></label>
              <p className="hint">{S.gstTurnover === 'above5' ? 'Above ₹5 crore, returns are filed every month and HSN codes need at least 6 digits.' : S.gstPeriod === 'quarter' ? 'Only if you opted for QRMP on the GST portal. Returns are quarterly, but tax is still paid every month. HSN codes need at least 4 digits.' : 'HSN codes need at least 4 digits.'}</p>
            </> : null}
            {opt('oHsn', 'hsn', 'Show HSN/SAC code on invoices', 'Required on B2B invoices and in the GSTR-1 HSN summary.')}
            {opt('oPos', 'pos', 'Show place of supply', 'Decides whether CGST + SGST or IGST applies to a sale.')}
            {opt('oRcm', 'rcm', 'Reverse charge on purchases', 'For purchases where you pay the GST instead of the supplier.')}
            {opt('oChGst', 'chGst', 'GST on transport and labour', 'Adds GST to these charges on new sales, at the rate of the goods. Ask your CA before turning it on.')}
            {opt('oCess', 'cess', 'Additional cess', 'Adds a cess column to items, for goods such as tobacco or aerated drinks.')}
          </> : <p className="hint">GST is off. Sales are saved as plain bills without tax, and GST cards and reports are hidden.</p>}
        </Card>
      </Col>
      <Col>
        <Card id="cTcs" title="TCS & TDS">
          <Opt id="sTcs" t="Enable TCS" help="Collect tax at source on top of the invoice total. Only needed for specific goods, such as scrap, or when your CA advises it. TCS shows as a separate line on sales invoices; you can change it per invoice." on={S.tcs} onChange={(v) => commit({ tcs: v }, `TCS turned ${v ? 'on' : 'off'}`)} />
          {S.tcs && (tcsList.length ? <label className="st-f" htmlFor="sTcsRate">Default TCS rate{sel('sTcsRate', tcsList, tcsRate?.id, 'tcsRate', 'Default TCS rate saved')}</label> : <p className="hint">No TCS rates yet. Add one in the tax list.</p>)}
          <Opt id="sTds" t="Enable TDS" help="Deduct tax at source when you pay contractors, professionals, rent or commission, then deposit it by the 7th of the next month." on={S.tds} onChange={(v) => commit({ tds: v }, `TDS turned ${v ? 'on' : 'off'}`)} />
          {S.tds && <>
            {tdsList.length ? <label className="st-f" htmlFor="sTdsRate">Default TDS section{sel('sTdsRate', tdsList, tdsRate?.id, 'tdsRate', 'Default TDS section saved')}</label> : <p className="hint">No TDS sections yet. Add one in the tax list.</p>}
            {opt('oTdsBill', 'tdsBill', 'Deduct on purchase bills', 'Shows a TDS field when you record a supplier bill.')}
            {opt('oTdsExp', 'tdsExp', 'Deduct on expenses', 'Shows a TDS field on rent, professional fees and similar expenses.')}
          </>}
        </Card>
        <Card id="cRates" title="Tax list">
          <Line t="Tax rates" help="Rates you can pick on items, invoices and bills.">
            <button className="btn st-btn" type="button" id="taxListBtn" onClick={() => setTl(true)}>Open tax list <span className="cnt" id="tlCount">{taxes.length}</span></button></Line>
        </Card>
      </Col>
      <TaxPreview />
      <TaxList open={tl} onClose={() => setTl(false)} />
      <ConfirmGstOff open={cfm} onClose={() => setCfm(false)} onYes={() => { setCfm(false); void save({ gstEnabled: false }); showToast('GST turned off. Tax is hidden across the app.'); }} />
    </>
  );
}

/** Live preview (#pv) — the prototype's renderPv. */
function TaxPreview() {
  const { S, gst, ofType } = useS();
  const [pv, setPv] = useState<{ rate: string | null; inter: boolean }>({ rate: null, inter: false });
  const gl = ofType('GST');
  const rate = gl.find((t) => t.id === pv.rate) ?? gl.find((t) => Number(t.rate) === 18) ?? gl[0];
  const tcsList = ofType('TCS');
  const tdsList = ofType('TDS');
  const tcsRate = tcsList.find((t) => t.id === S.tcsRate) ?? tcsList[0];
  const t = S.tds ? tdsList.find((x) => x.id === S.tdsRate) ?? tdsList[0] : undefined;
  const gstOn = gst && S.reg === 'regular';
  const base = 10000;
  const L: [string, number][] = [];
  let doc: string;
  let note = '';
  let total = base;
  if (!gst) { doc = 'Bill'; note = 'GST is off, so no tax is charged.'; L.push(['Item value', base]); }
  else if (S.reg === 'composition') { doc = 'Bill of supply'; note = 'Composition dealers can’t collect GST from customers.'; L.push(['Item value', base]); }
  else {
    doc = 'Tax invoice';
    const r = rate ? Number(rate.rate) : 0;
    L.push(['Taxable value', base]);
    if (pv.inter) { const g = (base * r) / 100; L.push([`IGST ${pct(r)}`, g]); total += g; }
    else { const g = (base * r) / 200; L.push([`CGST ${pct(r / 2)}`, g], [`SGST ${pct(r / 2)}`, g]); total += 2 * g; }
  }
  if (S.tcs && tcsRate) { const v = (total * Number(tcsRate.rate)) / 100; L.push([`TCS ${pct(tcsRate.rate)}`, v]); total += v; }
  const a = 50000;
  const d = t ? (a * Number(t.rate)) / 100 : 0;
  return (
    <aside className="card pv" id="pv">
      <div className="hd"><h3>Live preview</h3></div>
      <div className="doc">{doc}</div><div className="pvsub">Sale of 1 × Steel bottle 1 L to Mehta Traders</div>
      {gstOn && (
        <div className="pvc"><select className="fi" id="pvRate" aria-label="GST rate for preview" value={rate?.id} onChange={(e) => setPv({ ...pv, rate: e.target.value })}>{gl.map((x) => <option value={x.id} key={x.id}>{x.name}</option>)}</select>
          <div className="seg2 sm" role="radiogroup" aria-label="Place of supply"><button role="radio" aria-checked={!pv.inter} className={pv.inter ? '' : 'on'} data-pv="0" onClick={() => setPv({ ...pv, inter: false })}>Same state</button><button role="radio" aria-checked={pv.inter} className={pv.inter ? 'on' : ''} data-pv="1" onClick={() => setPv({ ...pv, inter: true })}>Other state</button></div></div>
      )}
      {L.map((l) => <div className="pvl" key={l[0]}><span>{l[0]}</span><b>{inr2(l[1])}</b></div>)}<div className="pvl t"><span>Invoice total</span><b>{inr2(total)}</b></div>
      {note && <p className="hint" style={{ margin: ui.sp('10px 0 0') }}>{note}</p>}
      {t && (
        <>
          <div className="doc" style={{ marginTop: ui.sp(22) }}>Supplier payment</div><div className="pvsub">Supplier’s bill, paid under {t.name.split(' ·')[0]}</div>
          <div className="pvl"><span>Bill amount</span><b>{inr2(a)}</b></div><div className="pvl"><span>TDS {t.name}</span><b className="neg">−{inr2(d)}</b></div><div className="pvl t"><span>Pay supplier</span><b>{inr2(a - d)}</b></div>
          <p className="hint" style={{ margin: ui.sp('10px 0 0') }}>Deposit {inr2(d)} with the government by {depositBy()}.</p>
        </>
      )}
    </aside>
  );
}

function ConfirmGstOff({ open, onClose, onYes }: { open: boolean; onClose: () => void; onYes: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  useOpenFocus(open, ref);
  useEffect(() => {
    if (!open) return;
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [open, onClose]);
  return (
    <div className="ov c" id="cfm" ref={ref} hidden={!open} onClick={(e) => { e.stopPropagation(); if ((e.target as HTMLElement).id === 'cfm') onClose(); }}>
      <div className="mdl" role="alertdialog" aria-modal="true" aria-labelledby="cfmT">
        <div className="ti" style={{ background: 'color-mix(in srgb,var(--red) 14%,transparent)', color: 'var(--red)', marginBottom: ui.sp(12) }}><svg className="i" viewBox="0 0 24 24"><circle cx="12" cy="12" r="9" /><path d="M12 8v5M12 16v.5" /></svg></div>
        <h3 id="cfmT" style={{ margin: ui.sp('0 0 6px'), fontSize: ui.fs(18) }}>Turn off GST?</h3>
        <p style={{ margin: ui.sp('0 0 18px'), color: 'var(--t2)' }}>New sales will be saved as plain bills without tax, and GST cards and reports will be hidden. Your existing invoices keep their GST details.</p>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', flexWrap: 'wrap' }}><button className="btn" id="cfmNo" onClick={onClose}>Keep GST on</button><button className="btn dg" id="cfmYes" onClick={onYes}>Turn off GST</button></div>
      </div>
    </div>
  );
}

/** Tax list (#tl) */
function TaxList({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { ofType } = useS();
  const qc = useQueryClient();
  const { showToast } = useShell();
  const [tl, setTl] = useState<'GST' | 'TCS' | 'TDS'>('GST');
  const [f, setF] = useState({ name: '', rate: '', note: '' });
  const [m, setM] = useState<{ c: string; t: string }>({ c: 'msg', t: '' });
  const ref = useRef<HTMLDivElement>(null);
  const nameRef = useRef<HTMLInputElement>(null);
  const rateRef = useRef<HTMLInputElement>(null);
  useOpenFocus(open, ref);
  useEffect(() => {
    if (!open) return;
    setM({ c: 'msg', t: '' });
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [open, onClose]);
  const list = ofType(tl);
  const refresh = () => qc.invalidateQueries({ queryKey: ['settings'] });
  async function del(t: Tax) {
    try {
      await api(`/settings/taxes/${t.id}/remove`, { body: {} });
      await refresh();
      showToast(`${t.name} deleted`);
    } catch (e) {
      setM({ c: 'msg bad', t: e instanceof ApiError ? e.message : 'Could not delete the rate.' });
    }
  }
  async function add(e: FormEvent) {
    e.preventDefault();
    const n = f.name.trim();
    const r = parseFloat(f.rate);
    if (!n) { setM({ c: 'msg bad', t: 'Enter a name for the tax.' }); return nameRef.current?.focus(); }
    if (isNaN(r) || r < 0 || r > 100) { setM({ c: 'msg bad', t: 'Enter a rate between 0 and 100.' }); return rateRef.current?.focus(); }
    if (list.some((t) => t.name.toLowerCase() === n.toLowerCase())) { setM({ c: 'msg bad', t: `A ${tl} rate named “${n}” already exists.` }); return; }
    try {
      await api('/settings/taxes', { body: { kind: tl, name: n, rate: r, note: f.note.trim() } });
      setF({ name: '', rate: '', note: '' });
      setM({ c: 'msg', t: '' });
      await refresh();
      showToast(`${n} added`);
    } catch (x) {
      setM({ c: 'msg bad', t: x instanceof ApiError ? x.message : 'Could not add the rate.' });
    }
  }
  return (
    <div className="ov c" id="tl" ref={ref} hidden={!open} onClick={(e) => { e.stopPropagation(); if ((e.target as HTMLElement).id === 'tl') onClose(); }}>
      <div className="mdl wide" role="dialog" aria-modal="true" aria-labelledby="tlT">
        <div className="dh"><div><h3 id="tlT" style={{ margin: 0, fontSize: ui.fs(18) }}>Tax list</h3><small style={{ color: 'var(--t2)' }}>Rates you can pick on items, invoices and bills.</small></div><button className="ib" id="tlClose" aria-label="Close" onClick={onClose}><Icon name="x" /></button></div>
        <div className="seg2" role="tablist" id="tlTabs" style={{ margin: ui.sp('16px 0 12px') }}>{(['GST', 'TCS', 'TDS'] as const).map((t) => <button role="tab" aria-selected={t === tl} className={t === tl ? 'on' : ''} data-tl={t} key={t} onClick={() => { setTl(t); setM({ c: 'msg', t: '' }); }}>{t} <span>{ofType(t).length}</span></button>)}</div>
        <div className="tw stk"><table className="tlt"><thead><tr><th>Name</th><th className="n">Rate</th><th>How it applies</th><th className="n">Used in</th><th className="n"><span className="vh">Delete</span></th></tr></thead>
          <tbody id="tlBody">
            {list.length ? list.map((t) => (
              <tr key={t.id}><td><b>{t.name}</b>{t.isOld && <> <span className="st q">Older rate</span></>}<small>{t.note || ''}</small></td><td className="n">{pct(t.rate)}</td>
                <td>{tl === 'GST' ? <small style={{ margin: 0 }}>CGST {pct(Number(t.rate) / 2)} + SGST {pct(Number(t.rate) / 2)}<br />or IGST {pct(t.rate)}</small> : <small style={{ margin: 0 }}>{tl === 'TCS' ? 'Added to sale total' : 'Deducted from payment'}</small>}</td>
                <td className="n">{t.used ? `${t.used} items` : <span style={{ color: 'var(--t2)', fontWeight: 500 }}>Not used</span>}</td>
                <td className="n"><button className="ix" data-del={t.id} aria-label={`Delete ${t.name}`} onClick={() => void del(t)}><Icon name="x" /></button></td></tr>
            )) : <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--t2)', padding: ui.sp(28) }}>No {tl} rates yet. Add one below.</td></tr>}
          </tbody></table></div>
        <form className="addf" id="tlForm" noValidate onSubmit={add}>
          <label className="fl" htmlFor="tlName">Name<input className="fi" id="tlName" autoComplete="off" placeholder={tl === 'GST' ? 'e.g. GST 18%' : tl === 'TCS' ? 'e.g. TCS 1%' : 'e.g. 194C · 1%'} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} ref={nameRef} /></label>
          <label className="fl" htmlFor="tlRate">Rate %<input className="fi" id="tlRate" type="number" step="0.01" min="0" max="100" inputMode="decimal" value={f.rate} onChange={(e) => setF({ ...f, rate: e.target.value })} ref={rateRef} /></label>
          <label className="fl" htmlFor="tlNote">Used for<input className="fi" id="tlNote" placeholder="Optional" autoComplete="off" value={f.note} onChange={(e) => setF({ ...f, note: e.target.value })} /></label>
          <button className="btn p" type="submit" style={{ marginBottom: ui.sp(8) }}><Icon name="plus" />Add</button>
        </form>
        <div className={m.c} id="tlMsg" aria-live="polite">{m.t}</div>
      </div>
    </div>
  );
}
