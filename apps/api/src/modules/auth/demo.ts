import { DEMO_ROLES, type DemoRole } from '@billing/shared';
import { config } from '../../config';

/**
 * The demo shop's logins, one per role ("Login As" on the phone's sign-in page). The owner's email comes from
 * the settings; the staff are made by scripts/seed-demo-staff.ts. Nobody needs their passwords.
 */
export const demoEmail = (as: DemoRole): string =>
  as === 'owner' ? config().DEMO_EMAIL : as === 'billing_staff' ? 'demo-billing@billing-erp.example.com' : 'demo-salesman@billing-erp.example.com';

export const isDemoStaff = (email: string): boolean => DEMO_ROLES.some((r) => r !== 'owner' && demoEmail(r) === email);
export const isDemoLogin = (email: string): boolean => email === config().DEMO_EMAIL || isDemoStaff(email);
