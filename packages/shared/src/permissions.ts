/**
 * Roles and permissions. The server checks these on every endpoint; the web
 * app only uses them to hide menus and buttons a person cannot use.
 *
 * What a role may do is fixed here, the same for every shop (owner, 18 Dec 2026): the shop
 * owner chooses a person's role, never its contents.
 */
export const ROLE_KEYS = ['owner', 'manager', 'billing_staff', 'field_salesman', 'accountant'] as const;
export type RoleKey = (typeof ROLE_KEYS)[number];

export const ROLE_LABELS: Record<RoleKey, string> = {
  owner: 'Owner',
  manager: 'Manager',
  billing_staff: 'Billing Staff',
  field_salesman: 'Field Salesman',
  accountant: 'Accountant',
};

/** The roles on the invite window, in its order. Only the open ones can be given; the rest say "Coming soon". */
export const INVITE_ROLES: readonly { key: string; label: string; help: string; open: boolean }[] = [
  { key: 'manager', label: 'Manager', help: 'Runs the shop with you.', open: false },
  { key: 'billing_staff', label: 'Billing Staff', help: 'Makes bills, challans, quotations and credit notes, and takes payments. Does not see purchases, rates you buy at, or profit.', open: true },
  { key: 'field_salesman', label: 'Field Salesman', help: 'Takes sale orders and payments from customers. You approve each payment before it enters the books.', open: true },
  { key: 'accountant', label: 'Accountant', help: 'Purchases, expenses, banking and reports.', open: false },
  { key: 'stock_keeper', label: 'Stock Keeper', help: 'Looks after stock and godowns.', open: false },
];
export const canGiveRole = (key: string): boolean => INVITE_ROLES.some((r) => r.key === key && r.open);

export const PERMISSIONS = [
  'business.view',
  'business.update',
  'members.view',
  'members.manage',
  'billing.manage',
  'audit.view',
  'masters.view',
  'masters.manage',
  /** add a customer (never a supplier), without the rest of masters.manage */
  'customers.create',
  /** one customer's transactions and statement */
  'statement.view',
  'sales.view',
  'sales.create',
  /** change bills, challans, quotations and credit notes made by someone else; without it only one's own */
  'sales.edit_all',
  'sales.cancel',
  'orders.view',
  'orders.create',
  /** take a payment that goes straight into the books */
  'receipts.create',
  /** take a payment that waits for the owner or a manager */
  'receipts.request',
  /** edit and delete payments received, and approve the waiting ones */
  'receipts.manage',
  /** purchases, suppliers, and everywhere a purchase rate, a cost or a profit shows */
  'purchases.view',
  'purchases.manage',
  'money.view',
  'money.manage',
  'reports.view',
  'settings.manage',
  /** how each person and each beat is doing, and setting up the beats */
  'team.view',
  /** salaries, advances and attendance: the owner only */
  'payroll.manage',
  /** one's own beat of the day: start and end the day, and note a visit without an order */
  'beats.work',
] as const;
export type Permission = (typeof PERMISSIONS)[number];

const ALL = [...PERMISSIONS];

export const DEFAULT_ROLE_PERMISSIONS: Record<RoleKey, readonly Permission[]> = {
  owner: ALL,
  manager: ALL.filter((p) => p !== 'billing.manage' && p !== 'business.update' && p !== 'payroll.manage'),
  billing_staff: ['business.view', 'masters.view', 'customers.create', 'sales.view', 'sales.create', 'orders.view', 'orders.create', 'receipts.create'],
  field_salesman: ['business.view', 'masters.view', 'statement.view', 'orders.view', 'orders.create', 'receipts.request', 'beats.work'],
  accountant: [
    'business.view', 'members.view', 'audit.view', 'masters.view', 'statement.view', 'sales.view', 'orders.view', 'purchases.view',
    'purchases.manage', 'money.view', 'money.manage', 'reports.view',
  ],
};

export const can = (granted: readonly string[] | undefined, p: Permission): boolean => !!granted?.includes(p);
