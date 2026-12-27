import { todayIst } from '@billing/shared';
import { z } from 'zod';

const schema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  PORT: z.coerce.number().default(3000),
  /** The app role (erp_app). Never the owner role: RLS must apply. */
  DATABASE_URL: z.string().url(),
  JWT_SECRET: z.string().min(32, 'JWT_SECRET must be at least 32 characters'),
  ACCESS_TOKEN_MINUTES: z.coerce.number().default(15),
  REFRESH_TOKEN_DAYS: z.coerce.number().default(30),
  COOKIE_SECURE: z
    .string()
    .optional()
    .transform((v) => v === 'true'),
  /** Comma-separated origins allowed to call the API from a browser (the web app). */
  WEB_ORIGINS: z.string().default('http://localhost:5173'),
  TRIAL_DAYS: z.coerce.number().default(14),
  /** Lets "Open the demo shop" sign in to the demo account. */
  DEMO_ENABLED: z
    .string()
    .optional()
    .transform((v) => v === 'true'),
  DEMO_EMAIL: z.string().default('demo@billing-erp.example.com'),
  /**
   * Real-time backup: the master key every backup file is locked with (each shop gets its own key
   * made from it). At least 32 random characters, e.g. Render's "Generate" value. Without it no
   * backups are sent. Losing it makes every backup unreadable: keep a copy in a safe place.
   */
  BACKUP_MASTER_KEY: z.preprocess((v) => (v === '' ? undefined : v), z.string().min(32, 'BACKUP_MASTER_KEY must be at least 32 characters').optional()),
  /** off: this server does not run the every-minute backup sender (tests call it directly). */
  BACKUP_WORKER: z.enum(['on', 'off']).optional(),
  /**
   * on: backups into a folder or pen drive on this computer, and restoring from such files. Only the
   * Windows app's single-PC mode turns it on (its server runs on the shop's own PC); the live server
   * never reads or writes folders.
   */
  BACKUP_FOLDERS: z.enum(['on', 'off']).optional(),
  /**
   * Windows app, single-PC mode: the online app's address, where "Move to cloud" sends the shop's books
   * (the live app; tests: the test server). Unset on the live server itself.
   */
  CLOUD_URL: z.preprocess((v) => (v === '' ? undefined : v), z.string().url().optional()),
  /** The database plan's size limit, for the "space for your books" bar and warnings (Neon free plan: 500 MB). */
  DB_SPACE_LIMIT_MB: z.coerce.number().positive().default(500),
  /**
   * Google Drive backups: the OAuth client made in Google Cloud (Google Auth Platform › Clients, a
   * "Web application" whose redirect URI is APP_URL/api/backup/drive/callback). Without them the
   * "Connect Google Drive" button says Drive isn't set up on this server. Never logged.
   */
  GOOGLE_CLIENT_ID: z.preprocess((v) => (v === '' ? undefined : v), z.string().optional()),
  GOOGLE_CLIENT_SECRET: z.preprocess((v) => (v === '' ? undefined : v), z.string().optional()),
  /** The address people open the app at (Google sends them back here); default: the first of WEB_ORIGINS. */
  APP_URL: z.preprocess((v) => (v === '' ? undefined : v), z.string().url().optional()),
  /** Tests only: Google's addresses (sign-in, tokens, Drive), pointed at a pretend Google. */
  GOOGLE_ACCOUNTS_URL: z.string().url().default('https://accounts.google.com'),
  GOOGLE_OAUTH2_URL: z.string().url().default('https://oauth2.googleapis.com'),
  GOOGLE_API_URL: z.string().url().default('https://www.googleapis.com'),
  /**
   * Check For Update on the phone (step 8.1d): where the releases are read from. Phone releases are
   * tagged android-v<version> with an .apk file. Tests point RELEASES_API_URL at a pretend GitHub.
   */
  RELEASES_API_URL: z.string().url().default('https://api.github.com'),
  /** the releases page's site; its public feed (releases.atom) is read when there is no key */
  RELEASES_WEB_URL: z.string().url().default('https://github.com'),
  /** optional GitHub key (read-only) for the releases; without it the public feed is read */
  RELEASES_READ_TOKEN: z.preprocess((v) => (v === '' ? undefined : v), z.string().optional()),
  RELEASES_REPO: z.string().regex(/^[\w.-]+\/[\w.-]+$/).default('amn-kr/billing-erp-releases'),
  /** The oldest phone version still allowed; older phones see "Update Needed". Empty: any version. */
  ANDROID_MIN_VERSION: z.preprocess((v) => (v === '' ? undefined : v), z.string().regex(/^\d+\.\d+\.\d+$/).optional()),
  /**
   * Owner panel: the one-time setup code for /login?setup (making the software owner's account). Set it in
   * Render yourself, use it once, then delete it. Without it, or once an owner account exists, setup is closed.
   */
  OWNER_SETUP_CODE: z.preprocess((v) => (v === '' ? undefined : v), z.string().min(12, 'OWNER_SETUP_CODE must be at least 12 characters').optional()),
  /**
   * Fill a purchase bill from a photo or PDF: the software owner's Claude API key (Claude Console › API keys).
   * Every reading is paid from that account. Empty: the feature is off and its button is hidden. Never logged.
   */
  BILL_SCAN_API_KEY: z.preprocess((v) => (v === '' ? undefined : v), z.string().optional()),
  /** Tests only: a pretend Claude. */
  BILL_SCAN_API_URL: z.string().url().default('https://api.anthropic.com'),
  /** The most all shops' readings together may cost in a month, in US dollars; then reading stops until the next month. */
  BILL_SCAN_MONTHLY_USD: z.coerce.number().min(0).max(10_000).default(5),
  /** Bills a shop may read in a month: on a paid plan, and in the free trial. The owner panel can change it for one shop. */
  BILL_SCAN_PAID_LIMIT: z.coerce.number().int().min(0).default(100),
  BILL_SCAN_TRIAL_LIMIT: z.coerce.number().int().min(0).default(10),
  /** Browser tests only (ignored unless NODE_ENV=test): the date the plan's days left are counted from, matching the tests' frozen clock. */
  TEST_TODAY: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
});

export type Config = z.infer<typeof schema>;

let cached: Config | null = null;
export function config(): Config {
  if (!cached) {
    const r = schema.safeParse(process.env);
    if (!r.success) {
      throw new Error('Bad environment: ' + r.error.issues.map((i) => `${i.path.join('.')}: ${i.message}`).join('; '));
    }
    cached = r.data;
  }
  return cached;
}

/** Today in India; under NODE_ENV=test, TEST_TODAY when set. */
export function planToday(): string {
  const c = config();
  return c.NODE_ENV === 'test' && c.TEST_TODAY ? c.TEST_TODAY : todayIst();
}

/** Where the web app is opened (no trailing slash). */
export const appUrl = (): string => (config().APP_URL ?? config().WEB_ORIGINS.split(',')[0]!.trim()).replace(/\/+$/, '');

/** Tests change env between files. */
export function resetConfig(): void {
  cached = null;
}
