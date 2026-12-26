import { ConflictException, ForbiddenException, Injectable, NotFoundException } from '@nestjs/common';
import { todayIst, type InviteInput, type RoleKey, type TeamEvent, type TeamInvite, type TempPassword } from '@billing/shared';
import { DbService, type Tx } from '../../common/db.service';
import { AuditService } from '../../common/audit.service';
import type { RequestContext } from '../../common/context';
import { day } from '../../common/lookups';
import { isDemoStaff } from '../auth/demo';
import { issueTempPassword } from './temp-password';
import { ASK_OWNER } from '../../common/access';

const INVITE_DAYS = 14;

@Injectable()
export class MembersService {
  constructor(
    private readonly db: DbService,
    private readonly audit: AuditService,
  ) {}

  private scope(ctx: RequestContext) {
    return { businessId: ctx.businessId, userId: ctx.userId, email: ctx.email };
  }

  private role(tx: Tx, key: RoleKey) {
    return tx.role.findFirstOrThrow({ where: { key, businessId: null } });
  }

  /**
   * How many other shops this person is active in. Row-level security shows a person's own memberships
   * in every shop, so this one count is read as that person; then the request's own person is put back.
   * Only ever called for someone already found in the current shop.
   */
  private async otherShops(tx: Tx, ctx: RequestContext, userId: string): Promise<number> {
    await tx.$queryRaw`SELECT set_config('app.user_id', ${userId}, true)`;
    try {
      return await tx.membership.count({ where: { userId, status: 'active', businessId: { not: ctx.businessId! } } });
    } finally {
      await tx.$queryRaw`SELECT set_config('app.user_id', ${ctx.userId}, true)`;
    }
  }

  list(ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const members = await tx.membership.findMany({
        where: { businessId: ctx.businessId! },
        include: { user: { select: { id: true, name: true, email: true, lastLoginAt: true } }, role: true },
        orderBy: { createdAt: 'asc' },
      });
      const all = await tx.invite.findMany({ where: { businessId: ctx.businessId! }, include: { role: true }, orderBy: { createdAt: 'asc' } });
      const logs = await tx.auditLog.findMany({
        where: { businessId: ctx.businessId!, entity: 'membership', action: { in: ['role_change', 'remove_member'] } },
        orderBy: { createdAt: 'asc' },
      });
      // an invite that ran out is closed with its own last day (see invite), so it never reads as cancelled
      const state = (i: (typeof all)[number]): TeamInvite['status'] | 'joined' =>
        i.acceptedAt ? 'joined' : i.revokedAt ? (i.revokedAt >= i.expiresAt ? 'expired' : 'cancelled') : i.expiresAt <= new Date() ? 'expired' : 'waiting';
      const invited = (email: string): TeamEvent[] => all.filter((i) => i.email === email).flatMap((i) => {
        const role = i.role.key as RoleKey, st = state(i);
        const end = st === 'joined' ? i.acceptedAt! : st === 'cancelled' ? i.revokedAt! : i.expiresAt;
        return [{ at: i.createdAt.toISOString(), what: 'invited' as const, role }, ...(st === 'waiting' ? [] : [{ at: end.toISOString(), what: st, role }])];
      });
      const sorted = (h: TeamEvent[]) => h.sort((a, b) => a.at.localeCompare(b.at));
      const history = (m: (typeof members)[number]): TeamEvent[] => {
        const role = m.role.key as RoleKey, h = invited(m.user.email);
        // someone here without an invite (the owner)
        if (!h.some((e) => e.what === 'joined')) h.push({ at: m.createdAt.toISOString(), what: 'joined', role });
        for (const l of logs) {
          if (l.entityId !== m.id) continue;
          const was = (l.before as { role?: RoleKey } | null)?.role;
          if (l.action === 'remove_member') h.push({ at: l.createdAt.toISOString(), what: 'removed', role: was ?? role });
          else h.push({ at: l.createdAt.toISOString(), what: 'role', role: (l.after as { role?: RoleKey } | null)?.role ?? role, from: was });
        }
        return sorted(h);
      };
      // one line per person: a waiting invite always; a closed one only for somebody who never joined, the latest
      const known = new Set(members.map((m) => m.user.email));
      const waiting = all.filter((i) => state(i) === 'waiting');
      for (const i of waiting) known.add(i.email);
      const closed: typeof all = [];
      for (const i of [...all].reverse()) if (!known.has(i.email)) { known.add(i.email); closed.push(i); }
      const others = new Map<string, number>();
      for (const m of members) if (m.status === 'active') others.set(m.userId, await this.otherShops(tx, ctx, m.userId));
      return {
        members: members.map((m) => ({
          id: m.id, userId: m.userId, name: m.displayName || m.user.name, email: m.user.email, role: m.role.key, status: m.status,
          lastLoginAt: m.user.lastLoginAt, joinedAt: m.createdAt, inOtherShops: (others.get(m.userId) ?? 0) > 0, history: history(m),
        })),
        invites: [...waiting.reverse(), ...closed].map((i) => ({ id: i.id, name: i.name, email: i.email, role: i.role.key, expiresAt: i.expiresAt, status: state(i), history: sorted(invited(i.email)) })),
      };
    });
  }

  /** Invite, Cancel invite, Change role, Remove and Reset password: the shop owner only (owner's decision, 25 Oct and 18 Dec 2026), not a manager. */
  private ownerOnly(ctx: RequestContext, what: string) {
    if (ctx.role !== 'owner') throw new ForbiddenException({ message: `Only the shop owner can ${what}.`, code: ASK_OWNER });
  }

  invite(ctx: RequestContext, input: InviteInput) {
    this.ownerOnly(ctx, 'invite people');
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const already = await tx.membership.findFirst({ where: { businessId: ctx.businessId!, status: 'active', user: { email: input.email } } });
      if (already) throw new ConflictException({ message: 'This person is already in your shop.' });
      const open = await tx.invite.findFirst({ where: { businessId: ctx.businessId!, email: input.email, acceptedAt: null, revokedAt: null } });
      if (open && open.expiresAt > new Date()) throw new ConflictException({ message: 'An invite for this email is already waiting.' });
      // one that ran out makes room for the new one, closed on its own last day
      if (open) await tx.invite.update({ where: { id: open.id }, data: { revokedAt: open.expiresAt } });
      const role = await this.role(tx, input.role);
      const inv = await tx.invite.create({
        data: { businessId: ctx.businessId!, name: input.name, email: input.email, roleId: role.id, expiresAt: new Date(Date.now() + INVITE_DAYS * 86_400_000), createdBy: ctx.userId },
      });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'invite', entity: 'invite', entityId: inv.id, after: { name: inv.name, email: inv.email, role: input.role }, ip: ctx.ip });
      return { id: inv.id, name: inv.name, email: inv.email, role: input.role, expiresAt: inv.expiresAt };
    });
  }

  revokeInvite(ctx: RequestContext, id: string) {
    this.ownerOnly(ctx, 'cancel an invite');
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const inv = await tx.invite.findFirst({ where: { id, businessId: ctx.businessId! } });
      if (!inv || inv.acceptedAt || inv.revokedAt) throw new NotFoundException({ message: 'That invite is no longer open.' });
      await tx.invite.update({ where: { id }, data: { revokedAt: new Date() } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'revoke_invite', entity: 'invite', entityId: id, before: { email: inv.email }, ip: ctx.ip });
    });
  }

  /** The invited person accepts. Returns the shop id so the caller can switch tokens to it. */
  async accept(ctx: RequestContext, inviteId: string, name: string): Promise<string> {
    const inv = await this.db.scoped({ userId: ctx.userId, email: ctx.email }, (tx) => tx.invite.findFirst({ where: { id: inviteId, email: ctx.email } }));
    if (!inv || inv.acceptedAt || inv.revokedAt || inv.expiresAt < new Date()) throw new NotFoundException({ message: 'This invite is no longer open. Ask the shop owner to invite you again.' });
    await this.db.scoped({ businessId: inv.businessId, userId: ctx.userId, email: ctx.email }, async (tx) => {
      const prev = await tx.membership.findFirst({ where: { businessId: inv.businessId, userId: ctx.userId } });
      const m = prev
        ? await tx.membership.update({ where: { id: prev.id }, data: { status: 'active', removedAt: null, roleId: inv.roleId, displayName: name } })
        : await tx.membership.create({ data: { businessId: inv.businessId, userId: ctx.userId, roleId: inv.roleId, displayName: name, createdBy: ctx.userId } });
      // their staff record (attendance, salary, beats); someone who comes back starts again today
      const st = await tx.staff.findFirst({ where: { userId: ctx.userId } });
      if (st) await tx.staff.update({ where: { id: st.id }, data: { name, ...(st.leftOn && { leftOn: null, joinedOn: day(todayIst()) }) } });
      else await tx.staff.create({ data: { businessId: inv.businessId, userId: ctx.userId, name, joinedOn: day(todayIst()), createdBy: ctx.userId } });
      await tx.invite.update({ where: { id: inv.id }, data: { acceptedAt: new Date() } });
      const u = await tx.user.findUniqueOrThrow({ where: { id: ctx.userId } });
      if (!u.name) await tx.user.update({ where: { id: u.id }, data: { name } });
      await this.audit.log(tx, { businessId: inv.businessId, userId: ctx.userId, action: 'join', entity: 'membership', entityId: m.id, after: { name, inviteId }, ip: ctx.ip });
    });
    return inv.businessId;
  }

  private async target(tx: Tx, ctx: RequestContext, membershipId: string) {
    const m = await tx.membership.findFirst({ where: { id: membershipId, businessId: ctx.businessId! }, include: { role: true, user: { select: { email: true } } } });
    if (!m || m.status !== 'active') throw new NotFoundException({ message: 'That person is not in your shop.' });
    if (m.role.key === 'owner') throw new ForbiddenException({ message: 'The owner’s access can’t be changed.' });
    if (m.userId === ctx.userId) throw new ForbiddenException({ message: 'You can’t change your own access.' });
    // every visitor shares these logins: one visitor must not close them for the next
    if (isDemoStaff(m.user.email)) throw new ForbiddenException({ message: 'The demo shop’s staff can’t be changed.' });
    return m;
  }

  changeRole(ctx: RequestContext, membershipId: string, role: RoleKey) {
    this.ownerOnly(ctx, 'change a role');
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const m = await this.target(tx, ctx, membershipId);
      const r = await this.role(tx, role);
      await tx.membership.update({ where: { id: m.id }, data: { roleId: r.id } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'role_change', entity: 'membership', entityId: m.id, before: { role: m.role.key }, after: { role }, ip: ctx.ip });
    });
  }

  remove(ctx: RequestContext, membershipId: string) {
    this.ownerOnly(ctx, 'remove people');
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const m = await this.target(tx, ctx, membershipId);
      await tx.membership.update({ where: { id: m.id }, data: { status: 'removed', removedAt: new Date() } });
      await tx.staff.updateMany({ where: { userId: m.userId }, data: { leftOn: day(todayIst()) } });
      await tx.session.updateMany({ where: { userId: m.userId, businessId: ctx.businessId!, revokedAt: null }, data: { revokedAt: new Date() } });
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'remove_member', entity: 'membership', entityId: m.id, before: { role: m.role.key, status: 'active' }, after: { status: 'removed' }, ip: ctx.ip });
    });
  }

  /**
   * Settings › General › Team › Reset password: only the shop owner, only for someone in this shop who
   * isn't in any other shop (their account is theirs alone to this shop). Returns the temporary
   * password once; only its hash is kept.
   */
  resetPassword(ctx: RequestContext, membershipId: string): Promise<TempPassword> {
    this.ownerOnly(ctx, 'reset a password');
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const m = await this.target(tx, ctx, membershipId);
      if ((await this.otherShops(tx, ctx, m.userId)) > 0) {
        throw new ForbiddenException({ message: 'This person also uses their account in another shop. They can use “Forgot password?” on the sign-in page instead.' });
      }
      const t = await issueTempPassword(tx, m.userId);
      await this.audit.log(tx, { businessId: ctx.businessId!, userId: ctx.userId, action: 'reset_password', entity: 'membership', entityId: m.id, after: { by: 'owner', expiresAt: t.expiresAt }, ip: ctx.ip });
      return { temporaryPassword: t.temporaryPassword, expiresAt: t.expiresAt.toISOString() };
    });
  }

  roles(ctx: RequestContext) {
    return this.db.scoped(this.scope(ctx), async (tx) => {
      const roles = await tx.role.findMany({ include: { permissions: true }, orderBy: { createdAt: 'asc' } });
      return roles.map((r) => ({ key: r.key, name: r.name, system: r.businessId === null, permissions: r.permissions.map((p) => p.permission).sort() }));
    });
  }
}
