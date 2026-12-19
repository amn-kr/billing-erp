/**
 * Settings › Backup & data: Backup & restore, Cloud sync and Start fresh. "Restore from file" takes the old
 * app's backup and imports it (Phase 2 import upload). Start fresh never deletes: it starts new books.
 */
import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { api, apiWithToken, ApiError } from '../../lib/api';
import { saveFile } from '../../lib/files';
import { today } from '../../lib/time';
import { useOpenFocus } from '../../lib/useOpenFocus';
import { Icon } from '../../components/Icon';
import { useDiscardGuard } from '../../components/Discard';
import { useOnline, useShell } from '../shell/store';
import { SYNC_LABEL } from '../shell/TopBar';
import { ui } from '../../styles/uiSize';
import { BackupLive } from './BackupCard';
import { bzCheck, Field, StateSel, type Biz, type BzForm } from './biz';
import { Card, Col, Line } from './cards';
import { useS } from './model';
import { MoveCard, onThisPc } from './MoveToCloud';

const when = (iso: string) => { const d = new Date(iso); return isNaN(+d) ? '' : d.toLocaleString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' }); };
const lastBackup = () => { try { return Number(localStorage.getItem('erp--bkp')) || 0; } catch { return 0; } };

export function BackupTab() {
  const { S } = useS();
  const qc = useQueryClient();
  const { showToast } = useShell();
  const online = useOnline();
  const biz = useQuery({ queryKey: ['business-current'], queryFn: () => api<Biz>('/businesses/current') });
  const [fresh, setFresh] = useState(false);
  const [restore, setRestore] = useState<{ text: string; file: string; d: Record<string, unknown> } | null>(null);
  const [, tick] = useState(0);
  const fileRef = useRef<HTMLInputElement>(null);
  async function download() {
    try {
      const d = await api<unknown>('/backup');
      const t = new Date();
      const name = ((biz.data?.name ?? '').replace(/[^\w]+/g, '-').replace(/^-|-$/g, '') || 'Books') + '-backup-' + today() + '-' + String(t.getHours()).padStart(2, '0') + String(t.getMinutes()).padStart(2, '0') + '.json';
      saveFile(name, new Blob([JSON.stringify(d)], { type: 'application/json' }));
      try { localStorage.setItem('erp--bkp', String(Date.now())); } catch { /* private window */ }
      tick((n) => n + 1);
      return true;
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : 'Could not make the backup.');
      return false;
    }
  }
  function pickFile(file: File | undefined) {
    if (!file) return;
    if (file.size > 25 * 1048576) return showToast('That file is too large to be a backup.');
    void file.text().then((text) => {
      let d: Record<string, unknown> | null = null;
      try { d = JSON.parse(text); } catch { /* not JSON */ }
      if (d && d.app === 'billing-erp-cloud') return showToast('Restoring a backup made by this app comes with hosting (Phase 5). To bring in books from the old app, choose its backup file.');
      if (!d || d.app !== 'billing-erp' || typeof d.keys !== 'object') return showToast('This file isn’t a backup from this app.');
      setRestore({ text, file: file.name, d });
    });
  }
  const l = lastBackup();
  const days = l ? Math.floor((Date.now() - l) / 864e5) : null;

  return (
    <>
      <Col>
        <Card id="bkpCard" title="Backup & restore" help="Keep a copy of your books outside the app. If entries are lost or deleted by mistake, restore the copy. Every change is copied within about a minute, and a full copy is made each day. Backups are locked (encrypted) so only this app can open them.">
          <BackupLive onDownload={() => void download()}>
            <div className="synccard"><div className="sx"><b>Backup file</b><span id="bkpLastTxt">{l ? `Last downloaded on this device ${when(new Date(l).toISOString())}${days! >= 7 ? ` — ${days} days ago, take a new one` : ''}.` : 'No backup downloaded on this device yet.'}</span></div><button className="btn" type="button" id="bkpRestoreBtn" onClick={() => fileRef.current?.click()}>Restore from file…</button><button className="btn p" type="button" id="bkpDlBtn" onClick={() => void download()}>Download backup</button></div>
          </BackupLive>
        </Card>
      </Col>
      <Col>
        <Card id="syncCard" title="Cloud sync" help="One shared set of books for your shop. Open it on any laptop or phone, at any location, and you and your staff see the same invoices, parties and stock.">
          {onThisPc() ? <MoveCard /> : (
            <div className="st-row"><div className="st-nm"><b>Status</b><small id="syncSt" data-st={online ? 'ok' : 'off'}>{SYNC_LABEL[online ? 'ok' : 'off']}</small></div>
              <button className="btn st-btn" type="button" id="syncNow" onClick={() => { if (!online) return showToast(SYNC_LABEL.off); void qc.invalidateQueries(); showToast('Synced'); }}>Sync now</button></div>
          )}
        </Card>
        <Card id="bzFresh" title="Start fresh">
          <Line t="Start new books from zero" note="These books are kept and stay available from the shop menu." help="Parties, items, invoices, purchases, payments, expenses and bank entries start empty in the new books. Nothing here is deleted."><button className="btn dz st-btn" type="button" id="bzFreshBtn" onClick={() => setFresh(true)}>Start fresh…</button></Line>
        </Card>
      </Col>
      <input type="file" id="bkpFile" accept=".json,application/json" hidden ref={fileRef} onChange={(e) => { const x = e.target.files?.[0]; e.target.value = ''; pickFile(x); }} />
      <StartFresh open={fresh} biz={biz.data} cash={S.cashOpen} onClose={() => setFresh(false)} />
      <RestoreBackup src={restore} onClose={() => setRestore(null)} download={download} />
    </>
  );
}

/** Start fresh (#bzm): new, empty books; the current ones are kept. */
function StartFresh({ open, biz, cash, onClose }: { open: boolean; biz?: Biz; cash?: string; onClose: () => void }) {
  const qc = useQueryClient();
  const navigate = useNavigate();
  const { showToast } = useShell();
  const ref = useRef<HTMLDivElement>(null);
  const [o, setO] = useState<BzForm>({ name: '', short: '', owner: '', phone: '', email: '', upi: '', addr: '', city: '', pin: '', state: '09', gstin: '', inv: '1', cash: '' });
  const [keep, setKeep] = useState(false);
  const [ok, setOk] = useState(false);
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  useOpenFocus(open, ref);
  const close = useDiscardGuard(open, ref, 'setup', onClose);
  const closeRef = useRef(close);
  closeRef.current = close;
  useEffect(() => {
    if (!open) return;
    // like the prototype for books that were started fresh: the form starts from the current business
    setO({ name: biz?.name ?? '', short: '', owner: biz?.ownerName ?? '', phone: biz?.phone ?? '', email: biz?.email ?? '', upi: '', addr: biz?.address ?? '', city: biz?.city ?? '', pin: biz?.pin ?? '', state: biz?.stateCode ?? '09', gstin: biz?.gstin ?? '', inv: String(biz?.invoiceNext ?? 1), cash: cash ?? '' });
    setKeep(false); setOk(false); setErr(''); setBusy(false);
    setTimeout(() => document.getElementById('bzfName')?.focus(), 30);
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && closeRef.current();
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);
  const f = (k: keyof BzForm) => (v: string) => setO((x) => ({ ...x, [k]: v }));
  async function go() {
    const v = { ...o, name: o.name.trim(), gstin: o.gstin.trim().toUpperCase() };
    setErr('');
    const e = bzCheck(v);
    if (e) return setErr(e);
    const cash = (o.cash ?? '').replace(/[^\d.]/g, '');
    setBusy(true);
    try {
      await apiWithToken('/businesses', { name: v.name, owner: v.owner.trim() || v.name, phone: v.phone.trim(), addr: v.addr.trim(), city: v.city.trim(), pin: v.pin.trim(), state: v.state, gstin: v.gstin, inv: v.inv.trim() || '1', keepItems: keep, ...(cash ? { cash } : {}) });
      if (v.email.trim()) await api('/businesses/current', { method: 'PATCH', body: { email: v.email.trim() } });
      await qc.invalidateQueries();
      onClose();
      navigate('/');
      showToast(`Fresh books started for ${v.name}. Add your parties and items to begin.`);
    } catch (x) {
      setErr(x instanceof ApiError ? x.message : 'Could not start the new books.');
      setBusy(false);
    }
  }
  return (
    <div className="ov c" id="bzm" ref={ref} hidden={!open} onClick={(e) => { e.stopPropagation(); if ((e.target as HTMLElement).id === 'bzm') close(); }}>
      <div className="mdl" role="dialog" aria-modal="true" aria-labelledby="bzmT" style={{ width: 'min(680px,100%)' }}>
        <div className="dh"><div><h3 id="bzmT" style={{ margin: 0, fontSize: ui.fs(18) }}>Start fresh with your own business</h3><small className="mu">New books start empty. These books are kept.</small></div><button className="ib" type="button" id="bzmClose" aria-label="Close" onClick={close}><Icon name="x" /></button></div>
        <div id="bzmBody" style={{ marginTop: ui.sp(12) }}>
          <div className="two"><Field id="bzfName" lbl="Business name" v={o.name} set={f('name')} ph="e.g. Gupta Traders" /><Field id="bzfOwner" lbl="Owner name" v={o.owner} set={f('owner')} /></div>
          <div className="two"><Field id="bzfPhone" lbl="Phone" v={o.phone} set={f('phone')} im="tel" ph="+91 " /><Field id="bzfEmail" lbl="Email" v={o.email} set={f('email')} im="email" /></div>
          <Field id="bzfAddr" lbl="Address" v={o.addr} set={f('addr')} ph="Shop no., street, area" />
          <div className="two"><Field id="bzfCity" lbl="City" v={o.city} set={f('city')} /><Field id="bzfPin" lbl="PIN code" v={o.pin} set={f('pin')} im="numeric" /></div>
          <div className="two"><StateSel id="bzfSt" v={o.state} set={f('state')} /><Field id="bzfGstin" lbl="GSTIN (leave empty if not registered)" v={o.gstin} set={f('gstin')} mono up ph="15 characters" /></div>
          <div className="two"><Field id="bzfInv" lbl="First invoice number" v={o.inv} set={f('inv')} im="numeric" /><Field id="bzfCash" lbl="Cash in hand today" v={o.cash ?? ''} set={f('cash')} im="decimal" ph="0" /></div>
          <p className="hint" style={{ margin: ui.sp('0 0 8px') }}>Continuing an existing bill book? Put the next number you would write, e.g. 415. Bank accounts, parties with old balances and opening stock can be added afterwards.</p>
          <label className="cb2"><input type="checkbox" id="bzfKeep" checked={keep} onChange={(e) => setKeep(e.target.checked)} /> Keep my item list (names and prices only, stock set to zero)</label>
          <label className="cb2" style={{ marginTop: ui.sp(6), alignItems: 'flex-start' }}><input type="checkbox" id="bzfOk" style={{ marginTop: ui.sp(3) }} checked={ok} onChange={(e) => setOk(e.target.checked)} /> <span><b>I understand</b> new, empty books are started for this business. The current books are kept and can be opened again from the shop menu.</span></label>
        </div>
        <div className="msg bad" id="bzmErr" role="alert">{err}</div>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', marginTop: ui.sp(12) }}><button className="btn" type="button" id="bzmCancel" onClick={close}>Cancel</button><button className="btn dz" type="button" id="bzmGo" disabled={!ok || busy} onClick={() => void go()}>{busy ? 'Starting fresh…' : 'Start new books'}</button></div>
      </div>
    </div>
  );
}

interface ImportResult { dryRun: boolean; counts: Record<string, number>; warnings: string[] }
/** Restore books (#rsm) for the old app's backup file: checked first (dry run), then imported. */
function RestoreBackup({ src, onClose, download }: { src: { text: string; file: string; d: Record<string, unknown> } | null; onClose: () => void; download: () => Promise<boolean> }) {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const ref = useRef<HTMLDivElement>(null);
  const [check, setCheck] = useState<ImportResult | null>(null);
  const [err, setErr] = useState('');
  const [safe, setSafe] = useState(true);
  const [ok, setOk] = useState(false);
  const [sample, setSample] = useState(false);
  const [busy, setBusy] = useState(false);
  useOpenFocus(!!src, ref);
  const close = useDiscardGuard(!!src, ref, 'restore', onClose);
  const closeRef = useRef(close);
  closeRef.current = close;
  const fresh = !!(src?.d as { fresh?: boolean } | undefined)?.fresh;
  useEffect(() => {
    if (!src) return;
    setCheck(null); setErr(''); setSafe(true); setOk(false); setSample(false); setBusy(false);
    const esc = (e: KeyboardEvent) => e.key === 'Escape' && closeRef.current();
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [src]);
  useEffect(() => {
    if (!src) return;
    let live = true;
    setCheck(null);
    api<ImportResult>('/imports?dryRun=true', { body: { fileName: src.file, backup: src.text, includeSample: sample } })
      .then((r) => live && setCheck(r), (e) => live && setErr(e instanceof ApiError ? e.message : 'Could not read the backup.'));
    return () => { live = false; };
  }, [src, sample]);
  // the prototype's counts, read from the file itself
  const P = (k: string) => { try { const v = JSON.parse(((src?.d.keys ?? {}) as Record<string, string>)[k] ?? 'null'); return Array.isArray(v) ? v : []; } catch { return []; } };
  const c = { inv: P('erp-invoices').length, par: P('erp-parties').length, itm: P('erp-items').length, pur: P('erp-pdocs').filter((x: { kind?: string }) => x.kind === 'bill').length, rc: P('erp-precv').length, exp: P('erp-exps').length };
  async function go() {
    if (!src) return;
    setBusy(true);
    setErr('');
    try {
      if (safe && !(await download())) { setErr('The backup of the current books wasn’t saved. Untick the first box to restore anyway.'); setBusy(false); return; }
      const r = await api<ImportResult>('/imports', { body: { fileName: src.file, backup: src.text, includeSample: sample } });
      await qc.invalidateQueries();
      onClose();
      showToast(`Books restored to ${when(String(src.d.at ?? ''))}. ${r.counts.parties ?? 0} parties and ${r.counts.items ?? 0} items came in.`);
    } catch (x) {
      setErr('Restore failed: ' + (x instanceof ApiError ? x.message : 'unknown error'));
      setBusy(false);
    }
  }
  return (
    <div className="ov c" id="rsm" ref={ref} hidden={!src} onClick={(e) => { e.stopPropagation(); if ((e.target as HTMLElement).id === 'rsm') close(); }}>
      <div className="mdl" role="dialog" aria-modal="true" aria-labelledby="rsmT" style={{ width: 'min(560px,100%)' }}>
        <div className="dh"><div><h3 id="rsmT" style={{ margin: 0, fontSize: ui.fs(18) }}>Restore books</h3><small className="mu" id="rsmSub">{src ? 'From file · ' + src.file : ''}</small></div><button className="ib" type="button" id="rsmClose" aria-label="Close" onClick={close}><Icon name="x" /></button></div>
        <div id="rsmBody" style={{ marginTop: ui.sp(12) }}>
          {src && (
            <>
              <div className="rcv"><div><span>Business</span><b>{String(src.d.biz ?? '—')}</b></div><div><span>Saved on</span><b>{when(String(src.d.at ?? ''))}</b></div>
                <div><span>Invoices</span><b>{c.inv}</b></div><div><span>Parties added</span><b>{c.par}</b></div><div><span>Items added</span><b>{c.itm}</b></div><div><span>Purchase bills</span><b>{c.pur}</b></div><div><span>Payments received</span><b>{c.rc}</b></div><div><span>Expenses</span><b>{c.exp}</b></div></div>
              <p className="hint" style={{ margin: ui.sp('10px 0') }}>Parties, items, opening balances and stock, prices, godowns, agents and settings from this backup come into these books. This works while the books are still empty. Invoices, purchases, payments and expenses come across in the next phase of the new app.</p>
              {check && <p className="hint" id="rsmCheck" style={{ margin: ui.sp('0 0 10px') }}>Ready: {check.counts.parties ?? 0} parties and {check.counts.items ?? 0} items.{check.warnings.map((w) => ' ' + w).join('')}</p>}
              {!fresh && <label className="cb2" style={{ marginBottom: ui.sp(6) }}><input type="checkbox" id="rsmSample" checked={sample} onChange={(e) => setSample(e.target.checked)} /> Also bring in the old app’s sample entries</label>}
              <label className="cb2"><input type="checkbox" id="rsmSafe" checked={safe} onChange={(e) => setSafe(e.target.checked)} /> First download a backup of the books as they are now</label>
              <label className="cb2" style={{ marginTop: ui.sp(6), alignItems: 'flex-start' }}><input type="checkbox" id="rsmOk" style={{ marginTop: ui.sp(3) }} checked={ok} onChange={(e) => setOk(e.target.checked)} /> <span><b>I understand</b> the entries in this backup are added to these books.</span></label>
            </>
          )}
        </div>
        <div className="msg bad" id="rsmErr" role="alert">{err}</div>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end', marginTop: ui.sp(12) }}><button className="btn" type="button" id="rsmCancel" onClick={close}>Cancel</button><button className="btn dz" type="button" id="rsmGo" disabled={!ok || busy || !check} onClick={() => void go()}>{busy ? 'Restoring…' : 'Restore these books'}</button></div>
      </div>
    </div>
  );
}
