/**
 * Who works in this shop and what the owner can do about it: invite, cancel an invite, change a role, reset a
 * password, remove. Shared by the Team page and the Team card in Settings (owner, 20 Dec 2026).
 */
import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { can, INVITE_ROLES, ROLE_LABELS, type TeamInvite, type TeamMember, type TempPassword } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { useMe } from '../../lib/me';
import { useShell } from '../shell/store';
import type { SlModalProps } from '../sales/SlModal';
import type { TeamPerson } from './team';
import { ui } from '../../styles/uiSize';

interface Team { members: TeamMember[]; invites: TeamInvite[] }
const TEAM_KEY = ['members'] as const;
const until = (iso: string) => new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
const msgOf = (e: unknown, d: string) => (e instanceof ApiError ? e.message : d);


export function useTeam() {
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
  return { me, owner, team, name, setName, email, setEmail, role, setRole, err, setErr, busy, modal, setModal, invite, cancelInvite, changeRole, remove, reset, members, invites, ofMember, past };
}
