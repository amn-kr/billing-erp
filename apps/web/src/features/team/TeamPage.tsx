/** Team › Team: who can open these books. The owner invites, changes a role, resets a password or removes. */
import { useState } from 'react';
import { can, INVITE_ROLES, ROLE_LABELS, todayIst, type TeamInvite, type TeamMember } from '@billing/shared';
import { Icon } from '../../components/Icon';
import { atButton, RowMenu, RowMenuButton, type RowAction, type RowMenuAt } from '../../components/RowMenu';
import { SlModal } from '../sales/SlModal';
import { detailsModal, periods, STATUS, type TeamPerson } from '../settings/team';
import { useTeam } from '../settings/useTeam';
import { daysBetween, Empty, fmtD, Head, Page, Pill, plural, setErr, spanText, Title, val, Who } from './model';

type Tab = 'working' | 'invited' | 'past';
interface Line { key: string; p: TeamPerson; m?: TeamMember; i?: TeamInvite }
const day = (iso?: string) => (iso ? todayIst(new Date(iso)) : '');
const long = (a: string, b: string, none: string) => { const n = daysBetween(a, b); return n ? plural(n, 'day') : none; };
const CAN: [string, 'receipt' | 'truck', string, string][] = [
  ['Billing Staff', 'receipt', 'Makes bills, challans and quotations, takes payments, adds customers.', 'Can’t see purchase rates, profit, reports or cash and bank.'],
  ['Field Salesman', 'truck', 'Takes orders and payments, sees stock, sale prices and customer dues.', 'Can’t make bills. Their payments wait for your approval.'],
];

export function TeamPage() {
  const T = useTeam(), { me, owner } = T;
  const [tab, setTab] = useState<Tab>('working');
  const [menu, setMenu] = useState<RowMenuAt<Line> | null>(null);
  if (!can(me?.permissions, 'members.view')) return <Page id="vTeam" />;
  const lists: Record<Tab, Line[]> = {
    working: T.members.map((m) => ({ key: m.id, p: T.ofMember(m), m })),
    invited: T.invites.map((i) => ({ key: i.id, p: i, i })),
    past: T.past.map((p, k) => ({ key: `${p.email}${k}`, p })),
  };
  const L = lists[tab], now = todayIst();
  const when = ({ p }: Line) => {
    const w = periods(p.history), last = w[w.length - 1], at = (what: string) => day(p.history.filter((e) => e.what === what).pop()?.at);
    if (tab === 'invited') return <>{fmtD(at('invited'))}<small>Not joined yet</small></>;
    if (tab === 'working') return last ? <>{fmtD(day(last.from))}<small>{long(day(last.from), now, 'Today')}</small></> : '—';
    if (last) return <>{spanText(day(last.from), day(last.to ?? undefined) || now)}<small>{long(day(last.from), day(last.to ?? undefined) || now, 'Less than a day')}</small></>;
    const end = at('cancelled') || at('expired');
    return <>Never joined<small>{at('invited') && end ? spanText(at('invited'), end) : ''}</small></>;
  };
  const acts = (x: Line): RowAction[] => [['view', 'Details'], ...(owner && x.m ? [['edit', 'Edit role'], ['reset', 'Reset password'], '-', ['remove', 'Remove', 'dz']] as RowAction[] : []), ...(owner && x.i ? ['-', ['cancel', 'Cancel invite', 'dz']] as RowAction[] : [])];
  const edit = (m: TeamMember) => T.setModal({
    title: `Edit ${m.name || m.email}`, sub: m.email, ok: 'Continue', cancel: 'Cancel',
    body: <><label className="fl" htmlFor="tmRl">Role<select className="fi" id="tmRl" defaultValue={m.role}>
      {INVITE_ROLES.some((r) => r.key === m.role) ? null : <option value={m.role}>{ROLE_LABELS[m.role]}</option>}
      {INVITE_ROLES.map((r) => <option key={r.key} value={r.key} disabled={!r.open && r.key !== m.role}>{r.label}{r.open || r.key === m.role ? '' : ' (Coming soon)'}</option>)}</select></label>
      <div className="msg bad" id="tmRlErr" role="alert"></div></>,
    onOk: () => (val('tmRl') === m.role ? setErr('tmRlErr', `${m.name || m.email} already has this role.`) : T.changeRole(m, val('tmRl'))),
  });
  const pick = (a: string) => {
    const { p, m, i } = menu!.row;
    setMenu(null);
    if (a === 'view') T.setModal(detailsModal(p));
    if (a === 'edit') edit(m!);
    if (a === 'reset') T.reset(m!);
    if (a === 'remove') T.remove(m!);
    if (a === 'cancel') T.cancelInvite(i!);
  };
  return (
    <Page id="vTeam">
      <Head t="Team" s="The people who can open your shop’s books" />
      {owner ? <div className="tmc pad"><Title t="Invite a new person" s="They sign in at this website with the same email and join your shop." />
        <form className="tminv" noValidate onSubmit={(e) => { e.preventDefault(); void T.invite(); }}>
          <label htmlFor="tmName">Name<input className="fi" id="tmName" placeholder="Full name" autoComplete="off" maxLength={120} value={T.name} onChange={(e) => { T.setName(e.target.value); T.setErr(''); }} /></label>
          <label htmlFor="tmEmail">Email<input className="fi" id="tmEmail" type="email" placeholder="name@email.com" autoComplete="off" value={T.email} onChange={(e) => { T.setEmail(e.target.value); T.setErr(''); }} /></label>
          <label htmlFor="tmRole">Role<select className="fi" id="tmRole" value={T.role} onChange={(e) => { T.setRole(e.target.value); T.setErr(''); }}><option value="">Choose role</option>{INVITE_ROLES.map((r) => <option key={r.key} value={r.key} disabled={!r.open}>{r.label}{r.open ? '' : ' (Coming soon)'}</option>)}</select></label>
          <button className="btn p tmbig" id="tmInvite" disabled={T.busy}><Icon name="plus" />Send invite</button></form>
        {T.err ? <div className="msg bad" id="tmErr" role="alert" style={{ margin: '10px 0 0' }}>{T.err}</div> : null}</div> : null}
      <div className="tmc clip">
        <div className="tmtabs" id="tmTabs">{([['working', 'Working'], ['invited', 'Invited'], ['past', 'Past']] as [Tab, string][]).map(([k, l]) => <button type="button" key={k} data-k={k} className={tab === k ? 'on' : ''} aria-pressed={tab === k} onClick={() => { setMenu(null); setTab(k); }}>{l} {lists[k].length}</button>)}</div>
        <div className="tw" style={{ margin: 0 }}><table className="tmt"><thead><tr><th>Name</th><th>Email</th><th>Role</th>{tab === 'past' ? <th>Status</th> : null}<th>{{ working: 'Working since', invited: 'Invited on', past: 'Worked' }[tab]}</th><th className="n">Action</th></tr></thead>
          <tbody id="tmList">{L.length ? L.map((x) => {
            const boss = x.m?.role === 'owner', you = x.m?.userId === me?.user.id, name = x.p.name || x.p.email;
            return (
              <tr key={x.key} data-tm={name}><td><Who n={name} off={tab === 'past'} s={you ? 'You' : undefined} /></td><td>{x.p.email}</td><td><Pill c={boss ? 't' : ''}>{ROLE_LABELS[x.p.role]}</Pill></td>
                {tab === 'past' ? <td><Pill c={x.p.status === 'removed' ? 'r' : 'x'}>{x.p.status === 'removed' ? 'Removed' : `Invite ${STATUS[x.p.status].t.toLowerCase()}`}</Pill></td> : null}
                <td>{boss ? <span className="mu">—</span> : when(x)}</td>
                <td className="n">{boss ? <span className="mu">—</span> : <RowMenuButton no={x.key} label={`Actions for ${name}`} onOpen={(b) => setMenu({ row: x, ...atButton(b), tr: b.closest('tr') })} />}</td></tr>
            );
          }) : T.team.isError || T.team.data ? <tr><td colSpan={6}><Empty t={T.team.isError ? 'Couldn’t load the team' : tab === 'invited' ? 'No invite is waiting' : 'Nobody here yet'} s={T.team.isError ? 'Check the connection and open this page again.' : tab === 'invited' ? 'People you invite stay here until they join.' : 'People who left and cancelled invites are kept here.'} /></td></tr> : null}</tbody></table></div></div>
      <Title t="What each role can do" />
      <div className="tmgrid two">{CAN.map(([t, i, yes, no]) => <div className="tmc tmrole" key={t}><span className="tmico"><Icon name={i} /></span><div><h3>{t}</h3><p><Icon name="check" />{yes}</p><p className="no"><Icon name="lock" />{no}</p></div></div>)}</div>
      <RowMenu id="tmMenu" label="Actions" rows="#tmList tr" menu={menu} head={<b>{menu?.row.p.name || menu?.row.p.email}</b>} actions={menu ? acts(menu.row) : []}
        off={menu?.row.m?.inOtherShops ? { reset: 'Uses this account in another shop: they can use “Forgot password?” on the sign-in page.' } : undefined} onPick={pick} onClose={() => { const b = menu?.tr?.querySelector<HTMLElement>('[data-slm]'); setMenu(null); return b; }} />
      <SlModal m={T.modal} onClose={() => T.setModal(null)} />
    </Page>
  );
}
