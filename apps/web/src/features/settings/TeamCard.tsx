/**
 * Settings › Team & safety › Team (#tmCard): the prototype website's team section (saas-ui.js teamSection),
 * Invite staff, Remove and Cancel invite as in the
 * prototype; "Reset password" (owner's request, 25 Oct 2026) gives a temporary password, shown once,
 * for staff whose account is used in this shop only. The owner chooses each person's role (18 Dec 2026):
 * what a role may do is the same for every shop, and the roles not ready yet say "Coming soon". People
 * who left and cancelled invites stay in the list, with their dates in Details (19 Dec 2026).
 */
import { type CSSProperties, type ReactNode } from 'react';
import { can, INVITE_ROLES, ROLE_LABELS } from '@billing/shared';
import { SlModal } from '../sales/SlModal';
import { Card, Name } from './cards';
import { detailsModal, span, STATUS, type TeamPerson } from './team';
import { useTeam } from './useTeam';
import { ui } from '../../styles/uiSize';

const ROW: CSSProperties = { display: 'flex', alignItems: 'center', gap: ui.sp(10), padding: ui.sp('7px 0'), borderTop: '1px solid var(--bd,#e2e8f0)', fontSize: ui.fs(13) };
/** `wide`: the name on a line of its own, its buttons under it. */
const Row = ({ l, r, wide }: { l: ReactNode; r?: ReactNode; wide?: boolean }) => <div style={wide ? { ...ROW, flexWrap: 'wrap' } : ROW}><span style={{ flex: wide ? '1 0 100%' : 1, minWidth: 0 }}>{l}</span>{r}</div>;

export function TeamCard() {
  const { me, owner, team, name, setName, email, setEmail, role, setRole, err, setErr, busy, modal, setModal, invite, cancelInvite, changeRole, remove, reset, members, invites, ofMember, past } = useTeam();
  if (!can(me?.permissions, 'members.view')) return null;
  const Details = ({ p }: { p: TeamPerson }) => <button className="btn sm" type="button" data-tmdt={p.email} onClick={() => setModal(detailsModal(p))}>Details</button>;
  return (
    <>
      <Card id="tmCard" title="Team" help="People who can open these books. Each person signs in with their own email.">
        {owner && <>
          <div className="st-row" style={{ flexWrap: 'wrap' }}><div style={{ flex: '1 0 auto' }}><Name t="Invite staff" help="They sign in at this website with the same email and join your shop." /></div>
            {/* on a line of their own when the card is narrow, so no box is cut */}
            <div style={{ display: 'flex', alignItems: 'center', flexWrap: 'wrap', gap: ui.sp(10), flex: '4 1 600px', minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: ui.sp(10), flex: '1 1 320px', minWidth: 0 }}>
            <input className="fi" id="tmName" placeholder="Name" aria-label="Staff name" autoComplete="off" maxLength={120} style={{ margin: 0, flex: '1 1 130px', width: 'auto', minWidth: 0, height: ui.h(32) }} value={name} onChange={(e) => { setName(e.target.value); setErr(''); }} />
            <input className="fi" id="tmEmail" type="email" placeholder="staff@email.com" aria-label="Staff email" autoComplete="off" style={{ margin: 0, flex: '2 1 180px', width: 'auto', minWidth: 0, height: ui.h(32) }} value={email} onChange={(e) => { setEmail(e.target.value); setErr(''); }} onKeyDown={(e) => e.key === 'Enter' && void invite()} />
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: ui.sp(10), flex: '1 1 250px', minWidth: 0 }}>
            <select className="fi" id="tmRole" aria-label="Role" style={{ margin: 0, flex: '1 1 150px', width: 'auto', minWidth: 0, height: ui.h(32) }} value={role} onChange={(e) => { setRole(e.target.value); setErr(''); }}>
              <option value="">Choose role</option>
              {INVITE_ROLES.map((r) => <option key={r.key} value={r.key} disabled={!r.open}>{r.label}{r.open ? '' : ' (Coming soon)'}</option>)}
            </select>
            <button className="btn p st-btn" type="button" id="tmInvite" disabled={busy} onClick={() => void invite()}>Send invite</button></div></div></div>
          {role ? <p className="mu" id="tmRoleHelp" style={{ margin: ui.sp('4px 0 8px'), fontSize: ui.fs(12) }}>{INVITE_ROLES.find((r) => r.key === role)?.help}</p> : null}
          <div className="msg bad" id="tmErr" role="alert">{err}</div>
        </>}
        <div id="tmList">
          {team.isError ? 'Couldn’t load the team right now.' : (
            <>
              {members.map((m) => {
                const isOwner = m.role === 'owner';
                const you = m.userId === me?.user.id;
                return (
                  <Row key={m.id} wide={owner && !isOwner} l={<><b>{m.name || m.email}</b> <small className="mu">{m.email}{you ? ' · you' : ''}{isOwner ? '' : ` · ${span(ofMember(m))}`}</small></>}
                    r={<>{owner && !isOwner ? (
                      <select className="fi" data-tmrl={m.id} aria-label={`Role of ${m.name || m.email}`} style={{ width: 'auto', flex: '1 1 120px', minWidth: 0, margin: 0, height: ui.h(32) }} value={m.role} onChange={(e) => changeRole(m, e.target.value)}>
                        {INVITE_ROLES.some((r) => r.key === m.role) ? null : <option value={m.role}>{ROLE_LABELS[m.role]}</option>}
                        {INVITE_ROLES.map((r) => <option key={r.key} value={r.key} disabled={!r.open && r.key !== m.role}>{r.label}{r.open || r.key === m.role ? '' : ' (Coming soon)'}</option>)}
                      </select>
                    ) : <span className={`st ${isOwner ? 'g' : 'b'}`}>{ROLE_LABELS[m.role]}</span>}
                      {isOwner ? null : <Details p={ofMember(m)} />}
                      {owner && !isOwner && <button className="btn sm" type="button" data-tmrp={m.id} disabled={m.inOtherShops} title={m.inOtherShops ? 'Uses this account in another shop: they can use “Forgot password?” on the sign-in page.' : undefined} onClick={() => reset(m)}>Reset password</button>}
                      {owner && !isOwner && <button className="btn sm dz" type="button" data-tmrm={m.id} onClick={() => remove(m)}>Remove</button>}</>} />
                );
              })}
              {invites.map((i) => (
                <Row key={i.id} l={<><b>{i.name || i.email}</b> <small className="mu">{i.name ? `${i.email} · ` : ''}{span(i)} as {ROLE_LABELS[i.role]} · not joined yet</small></>}
                  r={<><Details p={i} />{owner ? <button className="btn sm" type="button" data-tmcx={i.id} onClick={() => cancelInvite(i)}>Cancel invite</button> : null}</>} />
              ))}
              {past.length ? <div style={{ ...ROW, color: 'var(--t2)', fontWeight: 600 }} id="tmPast">Past staff and cancelled invites</div> : null}
              {past.map((p) => (
                <Row key={p.email} l={<><b>{p.name || p.email}</b> <small className="mu">{p.name ? `${p.email} · ` : ''}{ROLE_LABELS[p.role]} · {span(p)}</small></>}
                  r={<><span className={`stt ${STATUS[p.status].c}`}>{STATUS[p.status].t}</span><Details p={p} /></>} />
              ))}
            </>
          )}
        </div>
      </Card>
      <SlModal m={modal} onClose={() => setModal(null)} />
    </>
  );
}
