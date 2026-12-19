import { can, type Permission } from '@billing/shared';
import { useMe } from './me';

/** What the signed-in person may do in this shop. Only hides what they can't use: the server decides. */
export function useCan(): (...any: Permission[]) => boolean {
  const granted = useMe().data?.permissions;
  return (...any) => any.some((p) => can(granted, p));
}
