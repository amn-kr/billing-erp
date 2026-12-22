/**
 * The app frame: <div class="app" id="app"> with sidebar, top bar and <main class="page">.
 * Same DOM as the prototype; screens render inside <main> through the router.
 */
import { useMrpOn } from '../../lib/settings';
import { QuickSale, useQuick } from '../sales/QuickSale';
import { PasscodeBox } from '../settings/passcode';
import { useCallback, useEffect, useLayoutEffect } from 'react';
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, apiWithToken, signOut, ApiError } from '../../lib/api';
import { useMe } from '../../lib/me';
import { useCan } from '../../lib/access';
import { useSession } from '../../lib/session';
import { today as todayFn } from '../../lib/time';
import { useStyles } from '../../lib/useStyles';
import { curStart, curStop } from '../../lib/currency';
import { useSettings } from '../../lib/settings';
import { goToLogin } from '../../lib/nav';
import { setGo } from '../../lib/go';
import { APP_STYLES } from '../../styles';
import toastCss from './toast.css?inline';
import rowMenuCss from './row-menu.css?inline';
import rowHeightCss from './row-height.css?inline';
import gridFitCss from '../sales/editor/grid-fit.css?inline';
import { pathOpen, VIEW_LABEL, VIEW_PATH, type NavLink } from './nav';
import { REPSEC, repOf } from '../reports/catalogue';
import { Sidebar } from './Sidebar';
import { SignOutDialog } from './SignOutDialog';
import { DisplayDialog, useDisplayStyles } from './display';
import { Toast } from './Toast';
import { DiscardDialog } from '../../components/Discard';
import { TopBar } from './TopBar';
import { AccountMenu, ShopMenu } from './ShellMenus';
import type { Item } from '../items/ItemsPage';
import { statusOf, type SaleRow } from '../sales/model';
import { useWaitingPayments } from '../sales/ReceiptRequests';
import { useWaitingShifts } from '../team/ShiftRequests';
import { statusOfBill, type PurchaseRow } from '../purchases/model';
import { BackupBanner, BackupSide } from '../settings/BackupCard';
import { Icon } from '../../components/Icon';
import { soon, useOnline, useShell } from './store';
import { APP_NAME } from '../../lib/brand';
import type { Permission } from '@billing/shared';

/** What each quick action needs; the rest of the list has no limit of its own. */
const ACT_NEED: [RegExp, Permission[]][] = [
  [/^New invoice$/i, ['sales.create']], [/^New delivery challan$/i, ['sales.create']], [/^New sale order$/i, ['orders.create']],
  [/^(Receive payment|Payments|New payment received)$/i, ['receipts.create', 'receipts.request']],
  [/^New (purchase )?bill$/i, ['purchases.manage']], [/^New payment made$/i, ['purchases.manage']], [/^(new expense|expense|add expense)$/i, ['money.manage']],
];

function GoLogin({ query = '' }: { query?: string }) {
  useEffect(() => goToLogin(query), [query]);
  return null;
}

/**
 * The message strip sits beside the frame, not inside it: while the frame waits for another shop's data
 * (after switching shop or starting fresh books) it draws nothing, and a message sent then must still show.
 */
export function AppShell() {
  return (
    <>
      <AppFrame />
      <Toast />
    </>
  );
}

function AppFrame() {
  // the owner-approved toast change comes after the prototype's CSS, so it wins
  useStyles([...APP_STYLES, toastCss, rowMenuCss, rowHeightCss, gridFitCss], 'app');
  const token = useSession((s) => s.accessToken);
  const me = useMe();
  // this person's density and text size (Settings › Display); the default changes nothing
  const display = { density: me.data?.user.density ?? 'comfortable', textSize: me.data?.user.textSize ?? 'normal' } as const;
  useDisplayStyles(display);
  const settings = useSettings();
  const navigate = useNavigate();
  const location = useLocation();
  const qc = useQueryClient();
  const { mini, dialog, setDialog, closeAll, setPop, showToast } = useShell();
  const pal = useShell((s) => s.palId);
  const online = useOnline();
  const business = me.data?.business ?? null;
  const can = useCan();

  /* html/body attributes the prototype's CSS keys off (data-pal, data-gst, data-sub, body classes) */
  useLayoutEffect(() => {
    const html = document.documentElement;
    html.dataset.pal = pal;
    if (business) {
      html.dataset.gst = business.gstEnabled ? 'on' : 'off';
      html.dataset.sub = business.plan === 'expired' ? 'ended' : business.plan === 'paid' ? 'active' : 'trial';
    }
    document.title = APP_NAME + ' – Dashboard';
  }, [pal, business]);
  // Settings › Display and Items: currency symbol and MRP switches (body classes + the prototype's ₹ remover)
  const sdata = settings.data?.data as { showCurrency?: boolean; mrp?: boolean; acct?: boolean } | undefined;
  const curOn = !!sdata?.showCurrency;
  const mrpOn = useMrpOn();
  useLayoutEffect(() => {
    document.body.classList.toggle('nocur', !curOn);
    document.body.classList.toggle('nomrp', !mrpOn);
    if (curOn) curStop();
    else curStart();
  }, [curOn, mrpOn]);
  useLayoutEffect(() => () => curStop(), []);
  useLayoutEffect(
    () => () => {
      const html = document.documentElement;
      delete html.dataset.pal;
      delete html.dataset.gst;
      delete html.dataset.sub;
      document.body.className = '';
    },
    [],
  );

  /* prototype: clicks outside a .pop close it; outside the drawer closes it */
  useEffect(() => {
    const onClick = (e: MouseEvent) => {
      const t = e.target as HTMLElement;
      if (!t.closest('.pop')) setPop(null);
      const side = document.getElementById('side');
      if (side?.classList.contains('open') && !side.contains(t) && t.id !== 'menuBtn') useShell.getState().setSideOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') closeAll();
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        document.getElementById('q')?.focus();
      }
    };
    document.addEventListener('click', onClick);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('click', onClick);
      document.removeEventListener('keydown', onKey);
    };
  }, [closeAll, setPop]);

  useEffect(() => setGo(navigate), [navigate]);
  // entry points that now open real screens (the rest still say "coming next")
  const act = useCallback(
    (what: string) => {
      const need = ACT_NEED.find(([w]) => w.test(what));
      if (need && !can(...need[1])) return;
      // a fresh address each time, so pressing it inside the editor opens another bill (or the empty one)
      if (what === 'New invoice') navigate(`/sales/new?n=${Date.now()}`);
      else if (/^(Receive payment|Payments|New payment received)$/i.test(what)) navigate('/payments-received?party=');
      else if (/^New sale order$/i.test(what)) navigate('/sale-orders?new=1');
      else if (/^New delivery challan$/i.test(what)) navigate('/delivery-challans?new=1');
      else if (/^New (purchase )?bill$/i.test(what)) navigate(`/purchases/new?kind=bill&n=${Date.now()}`);
      else if (/^New payment made$/i.test(what)) navigate('/payments-made?new=1');
      else if (/^(new expense|expense|add expense)$/i.test(what)) navigate(`/expenses?new=${Date.now()}`);
      else soon(what);
    },
    [navigate, me.data?.permissions], // eslint-disable-line react-hooks/exhaustive-deps
  );
  // Alt shortcuts, like desktop billing software (prototype KS): Alt+S new invoice, Alt+R receive payment, Alt+P new purchase bill, Alt+E new expense, Alt+N quick sale
  useEffect(() => {
    const k = (e: KeyboardEvent) => {
      if (!e.altKey || e.ctrlKey || e.metaKey) return;
      if ([...document.querySelectorAll<HTMLElement>('.ov')].some((o) => !o.hidden)) return;
      if (e.code === 'KeyS') { e.preventDefault(); act('New invoice'); }
      else if (e.code === 'KeyR') { e.preventDefault(); act('Receive payment'); }
      else if (e.code === 'KeyP') { e.preventDefault(); act('New purchase bill'); }
      else if (e.code === 'KeyE') { e.preventDefault(); act('New expense'); }
      else if (e.code === 'KeyN') { e.preventDefault(); if (can('sales.create')) useQuick.getState().show(); }
    };
    document.addEventListener('keydown', k);
    return () => document.removeEventListener('keydown', k);
  }, [act]); // eslint-disable-line react-hooks/exhaustive-deps

  const onView = useCallback(
    (view: string, link?: NavLink) => {
      useShell.getState().setSideOpen(false);
      const path = VIEW_PATH[view];
      if (view === 'rep' && link?.rsec) navigate(`/reports?r=${REPSEC[link.rsec] ?? 'sale'}&sec=1`);
      else if (path) navigate(path);
      else soon(link?.rsec ? link.label : VIEW_LABEL[view] ?? view);
    },
    [navigate],
  );

  // Items & stock counter, as the prototype's home refresh sets it: goods with a minimum, at or below it
  const items = useQuery({ queryKey: ['items'], queryFn: () => api<Item[]>('/items'), enabled: !!me.data?.business });
  // overdue bills and invoices for the bell (staff without purchases simply get none)
  const sales = useQuery({ queryKey: ['sales', 'invoice'], queryFn: () => api<SaleRow[]>('/sales?kind=invoice'), enabled: !!me.data?.business && can('sales.view'), retry: false });
  const bills = useQuery({ queryKey: ['purchases', 'bill'], queryFn: () => api<PurchaseRow[]>('/purchases?kind=bill'), enabled: !!me.data?.business && can('purchases.view'), retry: false });
  const waiting = useWaitingPayments(), shifts = useWaitingShifts();
  const odBills = (bills.data ?? []).filter((b) => Number(b.balance) > 0 && statusOfBill(b).t.startsWith('Overdue'));
  const odSales = (sales.data ?? []).filter((x) => Number(x.balance) > 0 && statusOf(x).t.startsWith('Overdue'));
  const lowStock = (items.data ?? []).filter((i) => i.kind === 'goods' && Number(i.minStock) > 0 && Number(i.stock ?? 0) <= Number(i.minStock)).length;

  if (!token) return <GoLogin />;
  if (me.error instanceof ApiError && me.error.status === 403 && me.error.code === 'removed') return <GoLogin query="?removed=1" />;
  if (me.error instanceof ApiError && (me.error.status === 401 || me.error.status === 403)) return <GoLogin />;
  if (!me.data) return null;
  if (!me.data.business) return <GoLogin />;
  // a temporary password from the shop owner: the sign-in page asks for a new one first
  if (me.data.user.mustChangePassword) return <GoLogin />;

  // a screen inside a page (Items › Brands & Series) keeps that page lit in the sidebar
  const active = (Object.entries(VIEW_PATH).find(([, p]) => p === location.pathname) ?? Object.entries(VIEW_PATH).find(([, p]) => p !== '/' && location.pathname.startsWith(p + '/')))?.[0] ?? '';
  // on Reports, the sidebar marks the section of the report on screen
  const rsec = active === 'rep' ? repOf(new URLSearchParams(location.search).get('r') ?? '')?.sec ?? 'txn' : '';

  const onSwitch = async (businessId: string) => {
    try {
      await apiWithToken('/businesses/switch', { businessId });
      await qc.invalidateQueries();
      navigate('/');
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : 'Could not switch business.');
    }
  };

  return (
    <>
      <div className={mini ? 'app mini' : 'app'} id="app">
        <Sidebar
          active={active}
          rsec={rsec}
          lowStock={lowStock}
          acct={!!sdata?.acct}
          onView={onView}
          onSoon={act}
          shop={<ShopMenu me={me.data} onSwitch={(id) => void onSwitch(id)} onAddBusiness={() => goToLogin('?new=1')} />}
          foot={
            <>
              {can('settings.manage') ? <BackupSide /> : null}
              <AccountMenu me={me.data} today={todayFn()} onView={onView} onSoon={act} onSignOut={() => setDialog('so')} onDisplay={() => setDialog('display')} />
            </>
          }
        />
        <div style={{ minWidth: 0 }}>
          <TopBar
            me={me.data}
            today={todayFn()}
            waiting={waiting}
            shifts={shifts}
            overdue={{ bills: odBills, sales: odSales }}
            lowItems={(items.data ?? []).filter((i) => i.kind === 'goods' && i.level !== 'ok').length}
            online={online}
            onView={onView}
            onSoon={act}
            onSearch={(q) => showToast(`Search for “${q}” comes with the Sales screen`)}
          />
          <main className="page">
            <div className="subbar" id="subBar" hidden role="status"></div>
            {can('settings.manage') ? <BackupBanner /> : null}
            {business?.movedToPcOn && (
              <div className="subbar pending" id="movedBar" role="status">
                <Icon name="alert" />
                <span><b>These books were moved to a PC on {new Date(business.movedToPcOn).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata' })}.</b> You can look and print here; billing happens on that PC.</span>
              </div>
            )}
            {/* an address this person's role doesn't open: Home instead */}
            {pathOpen(can, location.pathname) ? <Outlet context={me.data} /> : <Navigate to="/" replace />}
          </main>
        </div>
      </div>
      <SignOutDialog
        open={dialog === 'so'}
        onCancel={() => setDialog(null)}
        onConfirm={async () => {
          setDialog(null);
          await signOut();
          goToLogin();
        }}
      />
      <DisplayDialog open={dialog === 'display'} d={display} onClose={() => setDialog(null)} />
      <DiscardDialog />
      <QuickSale />
      <PasscodeBox />
    </>
  );
}
