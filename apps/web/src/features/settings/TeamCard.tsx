/**
 * Settings › Team & safety › Team (#tmCard): the prototype website's team section (saas-ui.js teamSection),
 * Invite staff, Remove and Cancel invite as in the
 * prototype; "Reset password" (owner's request, 25 Oct 2026) gives a temporary password, shown once,
 * for staff whose account is used in this shop only. The owner chooses each person's role (18 Dec 2026):
 * what a role may do is the same for every shop, and the roles not ready yet say "Coming soon". People
 * who left and cancelled invites stay in the list, with their dates in Details (19 Dec 2026).
 */
import { useState, type CSSProperties, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { can, INVITE_ROLES, ROLE_LABELS, type TeamInvite, type TeamMember, type TempPassword } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useMe } from '../../lib/me';
import { useShell } from '../shell/store';
import { SlModal, type SlModalProps } from '../sales/SlModal';
import { Card, Name } from './cards';
import { detailsModal, span, STATUS, type TeamPerson } from './team';
import { ui } from '../../styles/uiSize';

interface Team { members: TeamMember[]; invites: TeamInvite[] }
const TEAM_KEY = ['members'] as const;
const ROW: CSSProperties = { display: 'flex', alignItems: 'center', gap: ui.sp(10), padding: ui.sp('7px 0'), borderTop: '1px solid var(--bd,#e2e8f0)', fontSize: ui.fs(13) };
/** `wide`: the name on a line of its own, its buttons under it. */
const Row = ({ l, r, wide }: { l: ReactNode; r?: ReactNode; wide?: boolean }) => <div style={wide ? { ...ROW, flexWrap: 'wrap' } : ROW}><span style={{ flex: wide ? '1 0 100%' : 1, minWidth: 0 }}>{l}</span>{r}</div>;
const until = (iso: string) => new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
const msgOf = (e: unknown, d: string) => (e instanceof ApiError ? e.message : d);

export function TeamCard() {
  const me = useMe().data;
  const qc = useQueryClient();
  const { showToast } = useShell();
  const owner = me?.role === 'owner';
  const team = useQuery({ queryKey: TEAM_KEY, queryFn: () => api<Team>('/members'), enabled: can(me?.permissions, 'members.view') });
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [role, setRole] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  const [modal, setModal] = useState<SlModalProps | null>(null);
  if (!can(me?.permissions, 'members.view')) return null;
  const reload = () => qc.invalidateQueries({ queryKey: TEAM_KEY });

  async function invite() {
    const em = email.trim().toLowerCase(), n = name.trim();
    setErr('');
    if (!n) return setErr('Enter the person’s name.');
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(em)) return setErr('Enter a valid email address.');
    if (em === me?.user.email.toLowerCase()) return setErr('That’s your own email.');
    if (!role) return setErr('Choose what this person does in the shop.');
    setBusy(true);
    try {
      await api('/members/invites', { body: { name: n, email: em, role } });
      setName('');
      setEmail('');
      setRole('');
      showToast(`Invite sent to ${n}. Ask them to sign in at ${location.host} with ${em}.`);
      void reload();
    } catch (x) {
      setErr(msgOf(x, 'Couldn’t send the invite.'));
    } finally {
      setBusy(false);
    }
  }

  function cancelInvite(i: TeamInvite) {
    const n = i.name || i.email;
    setModal({
      title: `Cancel the invite for ${n}?`, sub: i.email, body: <p style={{ margin: 0 }}>They can’t join with it any more. It stays in the list as cancelled, with today’s date.</p>, ok: 'Cancel invite', danger: true,
      onOk: async () => {
        setModal(null);
        try {
          await api(`/members/invites/${i.id}/revoke`, { method: 'POST' });
          showToast('Invite cancelled');
          void reload();
        } catch (x) {
          showToast(msgOf(x, 'Couldn’t cancel the invite'));
        }
      },
    });
  }

  function changeRole(m: TeamMember, to: string) {
    const r = INVITE_ROLES.find((x) => x.key === to)!, n = m.name || m.email;
    setModal({
      title: `Make ${n} ${r.label}?`, sub: `${n} is ${ROLE_LABELS[m.role]} now.`, body: <p style={{ margin: 0 }}>{r.help} It changes straight away.</p>, ok: 'Change role',
      onOk: async () => {
        setModal(null);
        try {
          await api(`/members/${m.id}/role`, { method: 'PATCH', body: { role: to } });
          showToast(`${n} is now ${r.label}`);
          void reload();
        } catch (x) {
          showToast(msgOf(x, 'Couldn’t change the role'));
        }
      },
    });
  }

  function remove(m: TeamMember) {
    setModal({
      title: `Remove ${m.name || m.email}?`, sub: 'They lose access to these books straight away.', body: <p style={{ margin: 0 }}>Their past entries stay in the books, and they stay in the list below with the dates they worked.</p>, ok: 'Remove', danger: true,
      onOk: async () => {
        setModal(null);
        try {
          await api(`/members/${m.id}/remove`, { method: 'POST' });
          showToast(`${m.name || m.email} removed`);
          void reload();
        } catch (x) {
          showToast(msgOf(x, 'Couldn’t remove'));
        }
      },
    });
  }

  function reset(m: TeamMember) {
    const n = m.name || m.email;
    setModal({
      title: `Reset ${n}’s password?`, sub: 'They are signed out on every device straight away.', body: <p style={{ margin: 0 }}>You get a temporary password to give them. They choose their own password when they sign in with it.</p>, ok: 'Reset password', danger: true,
      onOk: async () => {
        setModal(null);
        try {
          const t = await api<TempPassword>(`/members/${m.id}/reset-password`, { method: 'POST' });
          setModal({
            title: `Temporary password for ${n}`, sub: 'Shown only once. Give it to them in person.', cancel: 'Done',
            body: (
              <>
                <div style={{ display: 'flex', gap: ui.sp(8) }}><input className="fi mono" id="tmTemp" readOnly value={t.temporaryPassword} aria-label="Temporary password" style={{ margin: 0, flex: 1, fontSize: ui.fs(18), letterSpacing: 1 }} onFocus={(e) => e.target.select()} />
                  <button className="btn" type="button" id="tmCopy" onClick={() => void navigator.clipboard?.writeText(t.temporaryPassword).then(() => showToast('Copied'), () => showToast('Select it and copy'))}>Copy</button></div>
                <p className="hint" style={{ margin: ui.sp('10px 0 0') }}>It works until {until(t.expiresAt)}. When {n} signs in with it, they choose their own password.</p>
              </>
            ),
          });
        } catch (x) {
          showToast(msgOf(x, 'Couldn’t reset the password'));
        }
      },
    });
  }

  const members = (team.data?.members ?? []).filter((m) => m.status === 'active');
  const invites = (team.data?.invites ?? []).filter((i) => i.status === 'waiting');
  const ofMember = (m: TeamMember): TeamPerson => ({ name: m.name, email: m.email, role: m.role, status: m.status === 'active' ? 'working' : 'removed', history: m.history });
  const lastAt = (p: TeamPerson) => p.history[p.history.length - 1]?.at ?? '';
  const past: TeamPerson[] = [...(team.data?.members ?? []).filter((m) => m.status !== 'active').map(ofMember), ...(team.data?.invites ?? []).filter((i) => i.status !== 'waiting')]
    .sort((a, b) => lastAt(b).localeCompare(lastAt(a)));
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
