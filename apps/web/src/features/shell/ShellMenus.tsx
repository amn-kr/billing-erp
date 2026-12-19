/**
 * The shop menu and the account menu. They sat at the right of the top bar; since 16 Dec 2026 (owner) they
 * open from the sidebar: the shop's card under the logo, and the person's name at the bottom.
 */
import type { MouseEvent as RMouseEvent } from 'react';
import { ROLE_LABELS, can, daysBetween, formatLongDate, type MeResponse } from '@billing/shared';
import { Icon, RawIcon } from '../../components/Icon';
import { ui } from '../../styles/uiSize';
import { displayLabel } from './display';
import { useShell, type PopId } from './store';
import { KEYS } from './TopBar';

const PROFILE = '<circle cx="12" cy="8" r="4"/><path d="M4 21c1-4 4-6 8-6s7 2 8 6"/>';
const LICENSE = '<rect x="3" y="5" width="18" height="14" rx="2"/><circle cx="9" cy="12" r="2.5"/><path d="M14 10h4M14 14h3"/>';
const LOCK = '<rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>';
const OUT = '<path d="M9 4H5v16h4M16 8l4 4-4 4M20 12H9"/>';
const DISPLAY = '<path d="M4 7V5h10v2M9 5v14M7 19h4M14 13v-1h6v1M17 12v7M15.5 19h3"/>';
const SHOP = '<path d="M4 11v9h16v-9M3 7l2-3h14l2 3v1a3 3 0 0 1-6 0 3 3 0 0 1-6 0 3 3 0 0 1-6 0zM9 15a3 3 0 0 0 6 0"/>';
const DOTS = '<path d="M5 12h.01M12 12h.01M19 12h.01"/>';
const UPDOWN = '<path d="M8 9l4-4 4 4M8 15l4 4 4-4"/>';

const initial = (s: string) => (s.trim()[0] ?? 'B').toUpperCase();

/** Opens and closes one menu; the page closes it on a click anywhere else (AppShell). */
function useMenu(id: PopId) {
  const { pop, setPop } = useShell();
  return {
    open: pop === id,
    setPop,
    toggle: (e: RMouseEvent) => {
      e.stopPropagation();
      setPop(pop === id ? null : id);
    },
  };
}

export function ShopMenu({ me, onSwitch, onAddBusiness }: { me: MeResponse; onSwitch: (businessId: string) => void; onAddBusiness: () => void }) {
  const { open, setPop, toggle } = useMenu('orgPop');
  const b = me.business!;
  const others = me.memberships.filter((m) => m.businessId !== b.id);
  return (
    <div className="sbiz">
      <button className="sbizb" id="orgBtn" title={b.name} aria-haspopup="true" aria-expanded={open} onClick={toggle}>
        <span className="sbizi"><RawIcon d={SHOP} /></span>
        <span className="sbt2"><b id="orgName">{b.short || b.name}</b><small>Switch business</small></span>
        <RawIcon d={UPDOWN} />
      </button>
      <div className="pop" id="orgPop" hidden={!open}>
        <h4>Your businesses</h4>
        <button className="cur" onClick={() => setPop(null)}>
          <span className="logo" style={{ width: ui.w(28), height: ui.h(28), fontSize: ui.fs(12) }}>{initial(b.name)}</span>
          <span><b>{b.name}</b><small className="needs-gst" id="bizGst" hidden={!b.gstin}>{b.gstin ? 'GSTIN ' + b.gstin : ''}</small></span>
        </button>
        {others.map((m) => (
          <button key={m.businessId} onClick={() => { setPop(null); onSwitch(m.businessId); }}>
            <span className="logo" style={{ width: ui.w(28), height: ui.h(28), fontSize: ui.fs(12), background: '#c2410c' }}>{initial(m.businessName)}</span>
            <span><b>{m.businessName}</b><small>{m.city}</small></span>
          </button>
        ))}
        <button onClick={() => { setPop(null); onAddBusiness(); }}><span id="orgAdd"><Icon name="plus" /></span>Add a business</button>
      </div>
    </div>
  );
}

interface AccountProps {
  me: MeResponse;
  today: string;
  onView: (v: string) => void;
  onSoon: (what: string) => void;
  onSignOut: () => void;
  /** Display (density and text size) */
  onDisplay: () => void;
}

export function AccountMenu({ me, today, onView, onSoon, onSignOut, onDisplay }: AccountProps) {
  const { open, setPop, toggle } = useMenu('avPop');
  const b = me.business!;
  const left = Math.max(0, daysBetween(today, b.planEndsOn));
  const lic = b.plan === 'trial' ? `Free trial · ${left} days left` : b.plan === 'expired' ? 'Trial ended · choose a plan' : `Paid · till ${formatLongDate(b.planEndsOn)}`;
  const ownerName = me.user.name || b.name;
  return (
    <div className="susr">
      <button className="susrb" id="avBtn" aria-label="Account menu" title={me.user.name || me.user.email} aria-haspopup="true" aria-expanded={open} onClick={toggle}>
        <span className="av">{initial(ownerName)}</span>
        <span className="sbt2"><b>{me.user.name || me.user.email}</b><small>{me.role ? ROLE_LABELS[me.role] : ''}</small></span>
        <RawIcon d={DOTS} />
      </button>
      <div className="pop avp" id="avPop" hidden={!open} role="menu">
        <div className="avh">
          <span className="av" style={{ width: ui.w(42), height: ui.h(42), fontSize: ui.fs(16) }}>{initial(ownerName)}</span>
          <div><b>{me.user.name || me.user.email}</b><small>{me.user.email}</small><span className="st g" style={{ marginTop: ui.sp(4) }}>{me.role ? ROLE_LABELS[me.role] : ''} · {b.code}</span></div>
        </div>
        <button role="menuitem" id="miProfile" onClick={() => { setPop(null); onSoon('My profile'); }}><RawIcon d={PROFILE} /><span>My profile<small>Name, mobile, email, password</small></span></button>
        {can(me.permissions, 'settings.manage') ? <button role="menuitem" id="miLicense" onClick={() => { setPop(null); onView('sub'); }}><RawIcon d={LICENSE} /><span>License<small id="miLicSub">{lic}</small></span></button> : null}
        <button role="menuitem" id="miKeys" onClick={() => { setPop(null); onSoon('Keyboard shortcuts'); }}><RawIcon d={KEYS} /><span>Keyboard shortcuts<small>Press ?</small></span></button>
        <button role="menuitem" id="miDisplay" onClick={() => { setPop(null); onDisplay(); }}><RawIcon d={DISPLAY} /><span>Display<small id="miDisplaySub">{displayLabel({ density: me.user.density, textSize: me.user.textSize })}</small></span></button>
        <button role="menuitem" id="miLock" onClick={() => { setPop(null); onSoon('Lock screen'); }}><RawIcon d={LOCK} /><span>Lock screen<small>Ctrl + Shift + L</small></span></button>
        <div className="avsep"></div>
        <button role="menuitem" id="miOut" className="out" onClick={() => { setPop(null); onSignOut(); }}><RawIcon d={OUT} /><span>Sign out</span></button>
      </div>
    </div>
  );
}
