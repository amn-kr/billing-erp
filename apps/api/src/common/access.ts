import { ForbiddenException } from '@nestjs/common';
import { can } from '@billing/shared';
import type { RequestContext } from './context';

/** Purchases, suppliers, purchase rates, cost and profit: one permission decides them all. */
export const seesCost = (ctx: RequestContext) => can(ctx.permissions, 'purchases.view');

/** The code of a refusal only the shop owner can lift: the phone app answers it with "Ask The Owner" (step 8.10-5). */
export const ASK_OWNER = 'ask_owner';

export const NOT_YOURS = 'You can change only what you made yourself. Ask the shop owner.';

/** Without sales.edit_all a person changes only the documents they made. */
export function refuseIfNotMine(ctx: RequestContext, createdBy: string | undefined): void {
  if (createdBy !== undefined && createdBy !== ctx.userId && !can(ctx.permissions, 'sales.edit_all')) throw new ForbiddenException({ message: NOT_YOURS, code: ASK_OWNER });
}
