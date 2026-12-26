import { CanActivate, ExecutionContext, ForbiddenException, Injectable, UnauthorizedException } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { JwtService } from '@nestjs/jwt';
import type { Permission, RoleKey } from '@billing/shared';
import type { Request } from 'express';
import { DbService } from './db.service';
import { IS_PUBLIC, PERMISSION, WITH_TEMP_PASSWORD } from './decorators';
import type { RequestContext } from './context';
import { OWNER_ROUTE } from '../owner/owner.guard';
import { ASK_OWNER } from './access';

/** A shop suspended in the owner panel. */
export const SHOP_PAUSED = 'This shop’s account is paused. Please contact support.';

/** A shop whose books were taken down to a PC (step 7b): online it can be looked at and printed, not changed. */
export const movedToPcMessage = (at: Date) =>
  `These books were moved to a PC on ${at.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata' })}. You can look and print here; billing happens on that PC.`;
const READS = new Set(['GET', 'HEAD', 'OPTIONS']);

export interface AccessClaims {
  sub: string;
  email: string;
  sid: string;
  bid: string | null;
}

/**
 * Runs on every endpoint. Checks the access token, then loads the person's
 * role and permissions in the token's shop fresh from the database, so a
 * removed member or changed role takes effect on the next request.
 */
@Injectable()
export class AuthGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly jwt: JwtService,
    private readonly db: DbService,
  ) {}

  async canActivate(ec: ExecutionContext): Promise<boolean> {
    const targets = [ec.getHandler(), ec.getClass()];
    if (this.reflector.getAllAndOverride<boolean>(IS_PUBLIC, targets)) return true;
    // the owner panel's routes are checked by OwnerGuard, which accepts only panel tokens
    if (this.reflector.getAllAndOverride<boolean>(OWNER_ROUTE, targets)) return true;
    const req = ec.switchToHttp().getRequest<Request & { ctx?: RequestContext }>();
    const header = req.headers.authorization ?? '';
    const token = header.startsWith('Bearer ') ? header.slice(7) : '';
    if (!token) throw new UnauthorizedException({ message: 'Please sign in.' });
    let claims: AccessClaims;
    try {
      claims = await this.jwt.verifyAsync<AccessClaims>(token);
    } catch {
      throw new UnauthorizedException({ message: 'Your session has expired. Please sign in again.' });
    }

    let role: RoleKey | null = null;
    let permissions: Permission[] = [];
    let mustChangePassword: boolean;
    let movedToPcAt: Date | null = null;
    if (claims.bid) {
      const m = await this.db.scoped({ businessId: claims.bid, userId: claims.sub, email: claims.email }, (tx) =>
        tx.membership.findFirst({
          where: { businessId: claims.bid!, userId: claims.sub, status: 'active' },
          include: { role: { include: { permissions: true } }, user: { select: { mustChangePassword: true } }, business: { select: { status: true, movedToPcAt: true } } },
        }),
      );
      if (!m) throw new ForbiddenException({ message: 'You no longer have access to that shop.', code: 'removed' });
      // suspended in the owner panel: checked on every request, so it takes effect at once (nothing is deleted)
      if (m.business.status === 'suspended') throw new ForbiddenException({ message: SHOP_PAUSED, code: 'suspended' });
      movedToPcAt = m.business.movedToPcAt;
      role = m.role.key as RoleKey;
      permissions = m.role.permissions.map((p) => p.permission as Permission);
      mustChangePassword = m.user.mustChangePassword;
    } else {
      mustChangePassword = !!(await this.db.user.findUnique({ where: { id: claims.sub }, select: { mustChangePassword: true } }))?.mustChangePassword;
    }
    // a temporary password from the shop owner opens only "Choose a new password", checked on every request
    if (mustChangePassword && !this.reflector.getAllAndOverride<boolean>(WITH_TEMP_PASSWORD, targets)) {
      throw new ForbiddenException({ message: 'Choose a new password first.', code: 'change_password' });
    }

    req.ctx = {
      userId: claims.sub,
      email: claims.email,
      sessionId: claims.sid,
      businessId: claims.bid,
      role,
      permissions,
      ip: req.ip ?? '',
    };

    const any = this.reflector.getAllAndOverride<Permission[] | undefined>(PERMISSION, targets);
    if (any) {
      if (!claims.bid) throw new ForbiddenException({ message: 'Set up or choose a shop first.' });
      const need = any.find((p) => permissions.includes(p));
      if (!need) throw new ForbiddenException({ message: 'Your role does not allow this. Ask the shop owner.', code: ASK_OWNER });
      // moved to a PC: every change to the shop is refused; looking (and the few reads sent as POST) still work
      if (movedToPcAt && !READS.has(req.method) && !need.endsWith('.view')) throw new ForbiddenException({ message: movedToPcMessage(movedToPcAt), code: 'moved_to_pc' });
    }
    return true;
  }
}
