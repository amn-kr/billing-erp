import type { Permission, RoleKey } from './permissions.js';
import type { FeatureKey } from './features.js';
import type { ItemOptions } from './item-options.js';

/** How tightly each person's screens are laid out (Settings › General › Display); Comfortable is the prototype's look. */
export const DENSITY_KEYS = ['comfortable', 'compact'] as const;
export type Density = (typeof DENSITY_KEYS)[number];
/** Each person's text size; Normal is the prototype's. */
export const TEXT_SIZE_KEYS = ['small', 'normal', 'large'] as const;
export type TextSize = (typeof TEXT_SIZE_KEYS)[number];

export interface MeUser {
  id: string;
  name: string;
  email: string;
  /** signed in with a temporary password from the shop owner: choose a new one before anything else */
  mustChangePassword: boolean;
  /** this person's own display choices (the same in every shop they belong to) */
  density: Density;
  textSize: TextSize;
}

export interface MeMembership {
  businessId: string;
  businessName: string;
  businessShort: string;
  businessCode: string;
  city: string;
  gstin: string;
  role: RoleKey;
}

export interface MeBusiness {
  id: string;
  code: string;
  name: string;
  short: string;
  city: string;
  gstin: string;
  state: string;
  gstEnabled: boolean;
  plan: 'trial' | 'paid' | 'expired';
  /** ISO date the trial or paid plan ends (inclusive). */
  planEndsOn: string;
  /** What the shop's owner turned on in Settings › Items. */
  features: FeatureKey[];
  itemOptions: ItemOptions;
  /** The books were moved to a PC on this ISO date (Bring my online books to this PC): online they are view-only. */
  movedToPcOn: string | null;
}

export interface MeResponse {
  user: MeUser;
  /** null when the person has no shop yet (show "Set up your shop"). */
  business: MeBusiness | null;
  role: RoleKey | null;
  permissions: Permission[];
  memberships: MeMembership[];
  /** Invites waiting for this email (show "Join <shop>"). */
  invites: { id: string; businessName: string; role: RoleKey; /** as the owner typed it; may be empty */ name: string }[];
}

export interface AuthTokens {
  accessToken: string;
  /** Seconds until the access token expires. */
  expiresIn: number;
  /** Phone app only (step 8.1c): the "stay signed in" token, kept in Android's safe store. The web gets a cookie instead. */
  refreshToken?: string;
  /** Phone app only: when `refreshToken` stops working (ISO time). */
  refreshExpires?: string;
}

/** Settings › General › Team: one person in the shop. */
export interface TeamMember {
  id: string;
  userId: string;
  name: string;
  email: string;
  role: RoleKey;
  status: string;
  lastLoginAt: string | null;
  joinedAt: string;
  /** also active in another shop: the owner can't reset this account's password */
  inOtherShops: boolean;
  history: TeamEvent[];
}

/** One thing that happened to a person in the team, oldest first in a history. */
export interface TeamEvent {
  at: string;
  what: 'invited' | 'cancelled' | 'expired' | 'joined' | 'role' | 'removed';
  role: RoleKey;
  /** for a role change: the role before */
  from?: RoleKey;
}

/** Settings › Team: an invite that is waiting, or one that was cancelled or ran out. */
export interface TeamInvite {
  id: string;
  name: string;
  email: string;
  role: RoleKey;
  expiresAt: string;
  status: 'waiting' | 'cancelled' | 'expired';
  history: TeamEvent[];
}

/** Settings › General › Team: what the server says after "Reset password" (shown once, never again). */
export interface TempPassword {
  temporaryPassword: string;
  expiresAt: string;
}

/** Recovery codes card: how many unused codes are left from the last set (never the codes themselves). */
export interface RecoveryCodesState {
  left: number;
  total: number;
  madeAt: string | null;
}

/** A new set of recovery codes, shown once right after "Make codes". */
export interface RecoveryCodes {
  codes: string[];
  madeAt: string;
}
