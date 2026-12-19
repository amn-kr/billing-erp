/**
 * Settings (#vSet; owner, 19 Dec 2026, "Design 2"): eight tabs on top, each with small cards side by side, and
 * a search that opens the right tab and rings the card. The explanations are behind (i) buttons (cards.tsx).
 */
import { useEffect, useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { Icon, RawIcon } from '../../components/Icon';
import type { IconName } from '../../components/icon-paths';
import { soon, useShell } from '../shell/store';
import { useMe } from '../../lib/me';
import { useStyles } from '../../lib/useStyles';
import css from './settings.css?inline';
import { BackupTab } from './BackupTab';
import { BusinessTab } from './BusinessTab';
import { DisplayTab } from './DisplayTab';
import { ItemsTab } from './ItemsTab';
import { useS, useSetTab, type SetTab } from './model';
import { PrintTab } from './PrintTab';
import { RecoveryCard } from './RecoveryCard';
import { findSettings, TAB_NAMES, type Found } from './search';
import { TaxTab } from './TaxTab';
import { TeamCard } from './TeamCard';
import { TxnTab } from './TxnTab';
import { Col } from './cards';

const CLOUD = '<path d="M7 18a4.5 4.5 0 01-.6-8.96A6 6 0 0118 8.5a4.75 4.75 0 01-.5 9.5z"/>';
const TABS: [SetTab, IconName?][] = [['biz', 'home'], ['tax', 'pct'], ['txn', 'receipt'], ['print', 'doc'], ['items', 'box'], ['display', 'palette'], ['team', 'users'], ['backup']];
/** not in the app yet: named at the bottom of their tab, then the ones for the whole page */
const SOON: Partial<Record<SetTab, string>> = {
  items: 'Product or Service choice, Barcode scan, Low stock dialog, Manufacturing, Party wise item rate, Wholesale price by quantity, Item wise tax and discount, Update sale price from transaction, Tax based on MRP, Quantity decimal places, Model No., Size, Serial No., Custom fields',
  print: 'Thermal printer',
};
/** back from Google's sign-in (Settings › Backup & data › Connect Google Drive) */
const DRIVE_BACK: Record<string, string> = {
  connected: 'Google Drive connected. The first full copy goes there within a minute.',
  cancelled: 'Google Drive was not connected: the sign-in at Google was cancelled.',
  failed: 'Couldn’t connect Google Drive. Please try again.',
};

/** The old address of the Features page: its switches are on Settings › Items now (owner only; anyone else gets Settings as usual). */
export function OldFeaturesPage() {
  const { set } = useSetTab();
  useEffect(() => set('items'), [set]);
  return <Navigate to="/settings" replace />;
}

export function SettingsPage() {
  useStyles([css], 'settings');
  const { tab: openTab, hl, sub, set } = useSetTab();
  // Items is for the shop's owner only, also when the owner left it open in this browser and someone else signed in
  const owner = useMe().data?.role === 'owner';
  const tab = openTab === 'items' && !owner ? 'biz' : openTab;
  const { S, ready } = useS();
  const navigate = useNavigate();
  const location = useLocation();
  const { showToast } = useShell();
  useEffect(() => {
    const r = new URLSearchParams(location.search).get('drive');
    if (!r) return;
    set('backup');
    showToast(DRIVE_BACK[r] ?? DRIVE_BACK.failed!);
    navigate('/settings', { replace: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.search]);
  // the search may jump to a card below the edge of a small screen
  useEffect(() => { if (hl) document.getElementById(hl)?.scrollIntoView({ block: 'nearest' }); }, [hl, tab, sub]);
  if (!ready) return <section id="vSet"></section>;
  const coming = [SOON[tab], 'Messages, Parties, Reminders, Multi-currency', S.acct ? 'Accounting settings' : ''].filter(Boolean).join(', ');
  return (
    <section id="vSet">
      <div className="st-hd">
        <h1 id="setH">Settings</h1><p>Changes save on their own.</p>
        <button type="button" className="lnk" id="setSub" onClick={() => soon('Subscription')}>Subscription</button>
        <Find owner={owner} />
      </div>
      <nav className="card st-tabs" id="subnav" aria-label="Settings sections">
        {TABS.filter(([t]) => t !== 'items' || owner).map(([t, ic]) => (
          <button type="button" key={t} className={t === tab ? 'on' : ''} aria-current={t === tab ? 'page' : undefined} data-settab={t} onClick={() => set(t)}>{ic ? <Icon name={ic} /> : <RawIcon d={CLOUD} />}{TAB_NAMES[t]}</button>
        ))}
      </nav>
      <div className={`st-pg${tab === 'tax' || tab === 'print' ? ' pv3' : ''}${tab === 'print' ? ' prn' : ''}`} key={tab}>
        {tab === 'biz' && <BusinessTab />}
        {tab === 'tax' && <TaxTab />}
        {tab === 'txn' && <TxnTab />}
        {tab === 'print' && <PrintTab />}
        {tab === 'items' && <ItemsTab />}
        {tab === 'display' && <DisplayTab />}
        {tab === 'team' && <><Col><TeamCard /></Col><Col><RecoveryCard /></Col></>}
        {tab === 'backup' && <BackupTab />}
      </div>
      <p className="st-soon" id="setSoon">Coming soon: {coming}</p>
    </section>
  );
}

/** Type a word, pick a line (mouse, or arrows and Enter): its tab opens with the card ringed. */
function Find({ owner }: { owner: boolean }) {
  const go = useSetTab((s) => s.go);
  const [q, setQ] = useState('');
  const [at, setAt] = useState(0);
  const hits = findSettings(q, (t) => t !== 'items' || owner).slice(0, 12);
  const pick = (f: Found) => { setQ(''); go(f.tab, f.card, f.sub); };
  const onKey = (e: React.KeyboardEvent) => {
    if (e.key === 'Escape') return setQ('');
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); setAt((n) => Math.max(0, Math.min(hits.length - 1, n + (e.key === 'ArrowDown' ? 1 : -1)))); }
    if (e.key === 'Enter' && hits[at]) pick(hits[at]);
  };
  return (
    <div className="st-find" onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget)) setQ(''); }}>
      <Icon name="search" />
      <input className="fi" id="setQ" type="search" role="combobox" aria-expanded={!!q.trim()} aria-controls="setHits" aria-activedescendant={hits[at] ? `setHit${at}` : undefined} aria-label="Search settings" placeholder="Search settings, e.g. UPI" autoComplete="off" value={q} onChange={(e) => { setQ(e.target.value); setAt(0); }} onKeyDown={onKey} />
      {q.trim() ? (
        <div className="card st-pop" id="setHits" role="listbox" aria-label="Settings found">
          {hits.map((f, i) => <button type="button" role="option" id={`setHit${i}`} aria-selected={i === at} className={i === at ? 'on' : ''} key={f.card + f.name} onClick={() => pick(f)}>{f.name}<small>{TAB_NAMES[f.tab]}{f.name === f.title ? '' : ` › ${f.title}`}</small></button>)}
          {!hits.length && <p role="status">No setting found. Try another word.</p>}
        </div>
      ) : null}
    </div>
  );
}
