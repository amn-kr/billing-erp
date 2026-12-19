import type { Permission } from '@billing/shared';
import type { IconName } from '../../components/icon-paths';

/**
 * The sidebar, as the prototype finally renders it (NAV plus its later
 * changes: Commission under Sales, report sections, Accounting hidden), grouped
 * under headings with Settings at the bottom (owner, 16 Dec 2026).
 * `view` is the prototype's data-view id; `soon` items show a toast.
 */
export interface NavLink {
  label: string;
  view?: string;
  soon?: string;
  rsec?: string;
  /** who sees a row that has no screen of its own */
  need?: Permission[];
  /** rendered without the <span class="lb"> wrapper, as in the prototype */
  bare?: boolean;
}

export interface NavEntry {
  icon: IconName;
  label: string;
  view?: string;
  soon?: string;
  need?: Permission[];
  /** quick-add "+" button title, e.g. "New party" */
  add?: string;
  addNeed?: Permission;
  /** left out for a person who may do this (they have a fuller screen) */
  notFor?: Permission;
  /** low-stock counter (Items & stock) */
  count?: boolean;
  badge?: string;
  cls?: string;
  hidden?: boolean;
  kids?: NavLink[];
}

export type NavRow = NavEntry | { heading: string };

export const NAV: NavRow[] = [
  { heading: 'Overview' },
  { icon: 'home', label: 'Home', view: 'dash' },
  { icon: 'truck', label: 'My beat', view: 'mybeat', notFor: 'team.view' },
  { heading: 'Sell' },
  {
    icon: 'receipt', label: 'Sales', add: 'New invoice', addNeed: 'sales.create',
    kids: [
      { label: 'Quotations', view: 'quo' }, { label: 'Sale orders', view: 'sos' }, { label: 'Sales invoices', view: 'sales' }, { label: 'Delivery challans', view: 'dcs' },
      { label: 'Payments received', view: 'pin' }, { label: 'Credit notes', view: 'cns' }, { label: 'Commission', view: 'com', bare: true },
    ],
  },
  { icon: 'users', label: 'Parties', view: 'parties', add: 'New party', addNeed: 'masters.manage' },
  { heading: 'Catalog' },
  {
    icon: 'box', label: 'Items & stock', count: true, add: 'New item', addNeed: 'masters.manage',
    kids: [{ label: 'Items', view: 'items' }, { label: 'Price manager', view: 'prices' }, { label: 'Stock adjustments', view: 'adjs' }, { label: 'Godowns', view: 'gds' }],
  },
  {
    icon: 'cart', label: 'Purchases', add: 'New bill', addNeed: 'purchases.manage',
    kids: [{ label: 'Purchase orders', view: 'pos' }, { label: 'Purchase bills', view: 'pur' }, { label: 'Payments made', view: 'pmade' }, { label: 'Debit notes', view: 'dns' }],
  },
  { icon: 'wallet', label: 'Expenses', view: 'exp', add: 'New expense', addNeed: 'money.manage' },
  { heading: 'Finance' },
  {
    icon: 'bank', label: 'Banking & cash',
    kids: [{ label: 'Bank accounts', view: 'bks' }, { label: 'Cash in hand', view: 'cash' }, { label: 'Cheques', view: 'chq' }, { label: 'Reconciliation', view: 'rec' }],
  },
  {
    icon: 'book', label: 'Accounting', hidden: true,
    kids: [{ label: 'Chart of accounts', soon: 'Chart of accounts', need: ['reports.view'] }, { label: 'Journal vouchers', soon: 'Journal vouchers', need: ['reports.view'] }, { label: 'Day book', soon: 'Day book', need: ['reports.view'] }],
  },
  {
    icon: 'pct', label: 'GST', cls: 'needs-gst',
    kids: [{ label: 'GST Check', view: 'gck' }, { label: 'GSTR-1', view: 'gr1' }, { label: 'GSTR-3B', view: 'gr3' }, { label: 'E-invoices', soon: 'E-invoices', need: ['reports.view'] }, { label: 'E-way bills', soon: 'E-way bills', need: ['reports.view'] }],
  },
  {
    icon: 'chart', label: 'Reports',
    kids: [
      { label: 'Transaction reports', view: 'rep', rsec: 'txn', bare: true }, { label: 'Party reports', view: 'rep', rsec: 'party', bare: true },
      { label: 'Item & stock reports', view: 'rep', rsec: 'item', bare: true }, { label: 'Business status', view: 'rep', rsec: 'biz', bare: true },
      { label: 'Taxes', view: 'rep', rsec: 'tax', bare: true }, { label: 'Expense reports', view: 'rep', rsec: 'exp', bare: true },
      { label: 'Order reports', view: 'rep', rsec: 'ord', bare: true }, { label: 'Loan accounts', view: 'rep', rsec: 'loan', bare: true },
    ],
  },
  { heading: 'Team setup' },
  { icon: 'chart', label: 'Team overview', view: 'tov' },
  { icon: 'users', label: 'Team', view: 'team' },
  { icon: 'wallet', label: 'Payroll', view: 'payr' },
  { icon: 'truck', label: 'Beat setup', view: 'beats' },
];

/** Kept at the bottom of the sidebar, always in sight. */
export const NAV_FOOT: NavEntry[] = [
  { icon: 'gear', label: 'Settings', view: 'set' },
];

/** Prototype view id → route path in the rebuild. Only built screens are routed. */
export const VIEW_PATH: Record<string, string> = { dash: '/', parties: '/parties', items: '/items', prices: '/prices', adjs: '/stock-adjustments', gds: '/godowns', set: '/settings', sales: '/sales', sos: '/sale-orders', quo: '/quotations', pin: '/payments-received', cns: '/credit-notes', dcs: '/delivery-challans', pos: '/purchase-orders', pur: '/purchase-bills', pmade: '/payments-made', dns: '/debit-notes', bks: '/bank-accounts', cash: '/cash-in-hand', exp: '/expenses', chq: '/cheques', rec: '/reconciliation', com: '/commission', rep: '/reports', gck: '/gst-check', gr1: '/gstr-1', gr3: '/gstr-3b', tov: '/team-overview', team: '/team', payr: '/payroll', beats: '/beat-setup', mybeat: '/my-beat' };

/** Names used in the "… screen is coming next" toast for screens not rebuilt yet. */
export const VIEW_LABEL: Record<string, string> = {
  dash: 'Home', parties: 'Parties', items: 'Items', prices: 'Price manager', adjs: 'Stock adjustments', gds: 'Godowns',
  quo: 'Quotations', sales: 'Sales invoices', sos: 'Sale orders', dcs: 'Delivery challans', pin: 'Payments received', cns: 'Credit notes',
  com: 'Commission', pos: 'Purchase orders', pur: 'Purchase bills', pmade: 'Payments made', dns: 'Debit notes',
  exp: 'Expenses', bks: 'Bank accounts', cash: 'Cash in hand', chq: 'Cheques', rec: 'Reconciliation', rep: 'Reports', gck: 'GST Check', gr1: 'GSTR-1', gr3: 'GSTR-3B',
  set: 'Settings', sub: 'Subscription', tov: 'Team overview', team: 'Team', payr: 'Payroll', beats: 'Beat setup', mybeat: 'My beat',
};

/** Who sees each screen (any one of these). A screen not named here is open to everyone. The server checks the same. */
const VIEW_NEED: Record<string, Permission[]> = {
  parties: ['masters.view'], items: ['masters.view'], prices: ['purchases.view'], adjs: ['purchases.view'], gds: ['purchases.view'],
  quo: ['sales.view'], sales: ['sales.view'], sos: ['orders.view'], dcs: ['sales.view'], pin: ['sales.view', 'receipts.request'], cns: ['sales.view'], com: ['reports.view'],
  pos: ['purchases.view'], pur: ['purchases.view'], pmade: ['purchases.view'], dns: ['purchases.view'], exp: ['money.view'], bks: ['money.view'], cash: ['money.view'], chq: ['money.view'], rec: ['money.view'],
  rep: ['reports.view'], gck: ['reports.view'], gr1: ['reports.view'], gr3: ['reports.view'], set: ['settings.manage', 'members.view'],
  tov: ['team.view'], team: ['members.view'], payr: ['payroll.manage'], beats: ['team.view'], mybeat: ['beats.work'],
};
/** Screens inside a page that ask for more than the page does. */
const PATH_NEED: [string, Permission[]][] = [
  ['/sales/new', ['sales.create']], ['/purchases/new', ['purchases.manage']], ['/parties/import', ['masters.manage']],
  ['/items/', ['masters.manage']], ['/reports', ['reports.view', 'statement.view']],
];
type Can = (...any: Permission[]) => boolean;
export const viewOpen = (can: Can, view: string) => !VIEW_NEED[view] || can(...VIEW_NEED[view]);
/** May this person open this address? Someone who typed it, or followed an old link, gets Home instead. */
export function pathOpen(can: Can, path: string): boolean {
  const inside = PATH_NEED.find(([p]) => path.startsWith(p));
  if (inside) return can(...inside[1]);
  const view = Object.entries(VIEW_PATH).find(([, p]) => p !== '/' && (path === p || path.startsWith(p + '/')))?.[0];
  return !view || viewOpen(can, view);
}

const rowOpen = (can: Can, r: { view?: string; need?: Permission[]; notFor?: Permission }) => !(r.notFor && can(r.notFor)) && (r.need ? can(...r.need) : !r.view || viewOpen(can, r.view));
/** The menu for this person: no empty groups, and no heading with nothing under it. */
export function navFor(can: Can): NavRow[] {
  const rows = NAV.flatMap((r): NavRow[] => {
    if ('heading' in r) return [r];
    const e: NavEntry = { ...r, add: r.add && (!r.addNeed || can(r.addNeed)) ? r.add : undefined };
    if (!e.kids) return rowOpen(can, e) ? [e] : [];
    e.kids = e.kids.filter((k) => rowOpen(can, k));
    return e.kids.length ? [e] : [];
  });
  return rows.filter((r, i) => !('heading' in r) || (!!rows[i + 1] && !('heading' in rows[i + 1]!)));
}
export const navFootFor = (can: Can): NavEntry[] => NAV_FOOT.filter((e) => rowOpen(can, e));
