/** Request shapes shared by the API (validation) and the web app (forms). */
import { z } from 'zod';
import { GSTIN_RE, PIN_RE, STATE_CODES } from './india.js';
import { canGiveRole, ROLE_KEYS } from './permissions.js';

const email = z.string().trim().toLowerCase().email('That email doesn’t look right.');
const password = z.string().min(8, 'Use at least 8 characters for the password.').max(200);

export const registerSchema = z.object({
  name: z.string().trim().max(120).optional().default(''),
  email,
  password,
});
export type RegisterInput = z.infer<typeof registerSchema>;

export const loginSchema = z.object({ email, password: z.string().min(1, 'Enter your password.') });
export type LoginInput = z.infer<typeof loginSchema>;

/** "Open the demo shop": who to open it as. The web sends nothing and gets the owner. */
export const DEMO_ROLES = ['owner', 'billing_staff', 'field_salesman'] as const;
export type DemoRole = (typeof DEMO_ROLES)[number];
export const demoSchema = z.object({ as: z.enum(DEMO_ROLES).default('owner') });
export type DemoInput = z.infer<typeof demoSchema>;

/** Matches the website's "Set up your shop" form and the prototype's bzCheck rules. */
export const createBusinessSchema = z
  .object({
    name: z.string().trim().min(1, 'Enter your business name.').max(160),
    owner: z.string().trim().min(1, 'Enter your name.').max(120),
    phone: z.string().trim().max(20).optional().default(''),
    addr: z.string().trim().max(240).optional().default(''),
    city: z.string().trim().max(80).optional().default(''),
    pin: z.string().trim().optional().default('').refine((v) => !v || PIN_RE.test(v), 'PIN code has 6 digits.'),
    state: z.string().refine((v) => STATE_CODES.includes(v), 'Choose a state.'),
    gstin: z
      .string()
      .trim()
      .toUpperCase()
      .optional()
      .default('')
      .refine((v) => !v || GSTIN_RE.test(v), 'This GSTIN doesn’t look right — 15 characters, like 09ABCDE1234F1Z5.'),
    inv: z.string().trim().optional().default('1').refine((v) => /^\d{1,6}$/.test(v || '1'), 'First invoice number should be a number.'),
  })
  .superRefine((o, ctx) => {
    if (o.gstin && o.gstin.slice(0, 2) !== o.state)
      ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['gstin'], message: `GSTIN starts with ${o.gstin.slice(0, 2)} — choose that state.` });
  });
export type CreateBusinessInput = z.infer<typeof createBusinessSchema>;

/** A role the owner can give now: the open ones on the invite window. */
const givenRole = z.enum(ROLE_KEYS)
  .refine((r): boolean => r !== 'owner', 'A shop has one owner. Choose another role.')
  .refine((r) => r === ('owner' as string) || canGiveRole(r), 'This role is coming soon. Choose Billing Staff or Field Salesman.');

export const inviteSchema = z.object({
  name: z.string().trim().max(120).default(''),
  email,
  role: givenRole,
});
export type InviteInput = z.infer<typeof inviteSchema>;

export const acceptInviteSchema = z.object({ name: z.string().trim().min(1, 'Enter your name.').max(120) });

/** "Choose a new password" after signing in with a temporary one. */
export const changePasswordSchema = z.object({ current: z.string().min(1, 'Enter your current password.').max(200), password });
export type ChangePasswordInput = z.infer<typeof changePasswordSchema>;

/** Recovery codes: the person's own password before making them (shown once). */
export const makeRecoveryCodesSchema = z.object({ password: z.string().min(1, 'Enter your password.').max(200) });
export type MakeRecoveryCodesInput = z.infer<typeof makeRecoveryCodesSchema>;

/** "Use a recovery code" on the sign-in page: email, one code and a new password. */
export const recoverSchema = z.object({ email, code: z.string().trim().min(1, 'Enter a recovery code.').max(40), password });
export type RecoverInput = z.infer<typeof recoverSchema>;

export const changeRoleSchema = z.object({ role: givenRole });

export const switchBusinessSchema = z.object({ businessId: z.string().uuid() });

/** First message of a zod error, in the plain wording shown under forms. */
export const firstError = (e: z.ZodError): string => e.issues[0]?.message ?? 'Something went wrong.';
