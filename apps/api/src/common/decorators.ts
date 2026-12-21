import { createParamDecorator, ExecutionContext, SetMetadata } from '@nestjs/common';
import type { Permission } from '@billing/shared';
import type { RequestContext } from './context';

export const IS_PUBLIC = 'isPublic';
/** No sign-in needed (sign-in, sign-up, refresh, health). */
export const Public = () => SetMetadata(IS_PUBLIC, true);

export const WITH_TEMP_PASSWORD = 'withTempPassword';
/** Works while the person still has to replace a temporary password (who am I, choose a new password). */
export const WithTempPassword = () => SetMetadata(WITH_TEMP_PASSWORD, true);

export const NEEDS_BUSINESS = 'needsBusiness';
export const PERMISSION = 'permission';
/** Needs a current shop and this permission in it (given several: any one of them). */
export const RequirePermission = (...any: [Permission, ...Permission[]]) => SetMetadata(PERMISSION, any);

export const Ctx = createParamDecorator((_: unknown, ec: ExecutionContext): RequestContext => ec.switchToHttp().getRequest().ctx);
