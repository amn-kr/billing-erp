/**
 * Home (#vDash): the business at a glance, laid out as the owner's chosen "Sample A" (17 Dec 2026): greeting
 * and hero actions, six tiles, sales this financial year by month against last year, stock value by category,
 * low stock, highest dues, top parties by turnover, top selling items, cash & bank and "needs a look".
 * Every figure comes from the books, with the same rules as before (prototype homeLive / bkDash / exDash);
 * the new ones are plain sums of invoices, stock values and balances. Nothing here is a guess.
 */
import type { ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useFeature } from '../../lib/features';
import { expirySummary, useExpiry } from '../reports/expiry';
import { useNavigate, useOutletContext } from 'react-router-dom';
import { can, gstChoices, gstDues, sum, type MeResponse, type Permission } from '@billing/shared';
import { useSettings } from '../../lib/settings';
import { api } from '../../lib/api';
import { inr } from '../../lib/format';
import { greeting, today } from '../../lib/time';
import { Icon } from '../../components/Icon';
import type { IconName } from '../../components/icon-paths';
import { soon } from '../shell/store';
import { tint, useAccounts } from '../banking/model';
import { useExpenses } from '../expenses/ExpensesPage';
import type { Item } from '../items/ItemsPage';
import type { Party } from '../parties/PartiesPage';
import type { SaleRow } from '../sales/model';
import { useRequests } from '../sales/ReceiptRequests';
import type { PurchaseRow } from '../purchases/model';
import { dt } from '../reports/periods';

interface Home {
  today: number; todayBills: number; yesterday: number; gst: { out: number; inp: number }; top: [string, number][]; cashToday: number;
  recent: { id: string; number: string; date: string; due: string; total: number; balance: number; party: string; city: string; items: number; payMode: string }[];
}
interface Chq { dir: 'in' | 'out'; status: string; amount: string }

const pdi = (iso: string) => { const [y, m, d] = iso.split('-').map(Number) as [number, number, number]; return new Date(y, m - 1, d); };
const days = (a: string, b: string) => Math.round((pdi(b).getTime() - pdi(a).getTime()) / 864e5);
const longDate = (iso: string) => pdi(iso).toLocaleDateString('en-IN', { weekday: 'long' }) + ', ' + pdi(iso).getDate() + ' ' + pdi(iso).toLocaleString('en-IN', { month: 'short' }) + ' ' + pdi(iso).getFullYear();
const dm = (iso: string) => pdi(iso).getDate() + ' ' + pdi(iso).toLocaleString('en-IN', { month: 'short' });
const hmL = (n: number) => (Math.abs(n) >= 1e5 ? '₹' + (n / 1e5).toFixed(2) + 'L' : inr(n));
/** chart labels: 12.4L, 86K, 900 */
const short = (n: number) => (n >= 1e5 ? (n / 1e5).toFixed(1) + 'L' : n >= 1e3 ? Math.round(n / 1e3) + 'K' : String(Math.round(n)));
const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
const tot = (xs: (string | number)[]) => sum(xs).toNumber();
const opt = <T,>(path: string, key: unknown[]) => ({ queryKey: key, queryFn: () => api<T>(path), retry: false });
/** the theme's chart colours, in order */
const PAL = ['--ac', '--green', '--amber', '--blue', '--pink', '--slate'];
const MONTHS = ['Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec', 'Jan', 'Feb', 'Mar'];

function Stat({ icon, color, label, value, em, emc, sub, cls = '', view, soonOf, onGo }: { icon: IconName; color: string; label: string; value: string; em: string; emc: string; sub: ReactNode; cls?: string; view?: string; soonOf?: string; onGo: () => void }) {
  return (
    <div className={`card stat ${cls}`} role="button" tabIndex={0} data-view={view} data-soon={soonOf} onClick={onGo} onKeyDown={(e) => { if (e.key === 'Enter') onGo(); }}>
      <div className="ico" style={tint(color)}><Icon name={icon} /></div><small>{label}</small><b>{value}</b><span className="d"><em className={emc}>{em}</em>{sub}</span>
    </div>
  );
}

function Look({ icon, color, title, sub, value, cls, view, onGo }: { icon: IconName; color: string; title: string; sub: string; value: string; cls?: string; view?: string; onGo: () => void }) {
  return (
    <a href="#" className={`row ${cls ?? ''}`} data-view={view} style={{ textDecoration: 'none', color: 'inherit' }} onClick={(e) => { e.preventDefault(); onGo(); }}>
      <div className="ico" style={tint(color)}><Icon name={icon} /></div><div style={{ minWidth: 0 }}><b>{title}</b><small>{sub}</small></div><div className="v">{value}</div>
    </a>
  );
}

/** The whole picture for those who see reports; the day's work for everyone else (billing staff, salesman). */
export function HomePage() {
  const me = useOutletContext<MeResponse>();
  return can(me.permissions, 'reports.view') ? <BusinessHome /> : <StaffHome me={me} />;
}

/** Home without money totals of the business: what this person can start, and what is waiting. */
function StaffHome({ me }: { me: MeResponse }) {
  const nav = useNavigate();
  const ok = (p: Permission) => can(me.permissions, p);
  const first = (me.user.name || '').trim().split(/\s+/)[0];
  const sales = useQuery({ ...opt<SaleRow[]>('/sales?kind=invoice', ['sales', 'invoice']), enabled: ok('sales.view') });
  const orders = useQuery({ ...opt<SaleRow[]>('/sale-orders', ['sale-orders']), enabled: ok('orders.view') });
  const parties = useQuery(opt<Party[]>('/parties', ['parties']));
  const asked = useRequests();
  const T = today();
  const mine = (sales.data ?? []).filter((s) => s.mine && !s.cancelled && s.date === T);
  const open = (orders.data ?? []).filter((o) => o.status === 'open');
  const owe = (parties.data ?? []).filter((p) => p.kind !== 'supplier' && Number(p.balance) > 0);
  const wait = (asked.data ?? []).filter((r) => r.status === 'pending');
  const pay = () => nav('/payments-received?party=');
  return (
    <section id="vDash">
      <div className="hero">
        <div><h1>{greeting()}{first ? ', ' + first : ''}</h1><p>{longDate(T)} · {me.business?.name}</p></div>
        <div className="acts" id="heroActs">
          {ok('receipts.create') || ok('receipts.request') ? <button className="btn" data-soon="Payments" onClick={pay}><Icon name="dn" />Receive payment</button> : null}
          {ok('orders.create') ? <button className={ok('sales.create') ? 'btn' : 'btn p'} id="heroOrder" onClick={() => nav('/sale-orders?new=1')}><Icon name="plus" />New sale order</button> : null}
          {ok('sales.create') ? <button className="btn p" data-soon="New invoice" onClick={() => nav(`/sales/new?n=${Date.now()}`)}><Icon name="plus" />New invoice</button> : null}
        </div>
      </div>
      <div className="stats" id="stats">
        {ok('sales.view') ? <Stat icon="receipt" color="--ac" label="My bills today" value={inr(tot(mine.map((s) => s.total)))} em={plural(mine.length, 'bill', 'bills')} emc="" sub=" made by you" view="sales" onGo={() => nav('/sales')} /> : null}
        {ok('orders.view') ? <Stat icon="doc" color="--blue" label="Open sale orders" value={String(open.length)} em={inr(tot(open.map((o) => o.total)))} emc="" sub=" to bill" view="sos" onGo={() => nav('/sale-orders')} /> : null}
        {ok('receipts.request') ? <Stat icon="clock" color="--amber" label="Payments waiting" value={inr(tot(wait.map((r) => r.amount)))} em={plural(wait.length, 'payment', 'payments')} emc="" sub=" for the owner to approve" view="pin" onGo={() => nav('/payments-received')} /> : null}
        <Stat icon="users" color="--green" label="To collect" value={inr(tot(owe.map((p) => p.balance)))} em={plural(owe.length, 'customer', 'customers')} emc="" sub=" with dues" view="parties" onGo={() => nav('/parties')} />
      </div>
    </section>
  );
}

function BusinessHome() {
  const me = useOutletContext<MeResponse>();
  const nav = useNavigate();
  const first = (me.user.name || '').trim().split(/\s+/)[0];
  const home = useQuery(opt<Home>(`/reports/home?today=${today()}`, ['home']));
  // Settings › Items › Batch No.: for those who can see reports, when anything is expired or expiring soon
  const batchOn = useFeature('exp_date');
  const expRows = useExpiry(batchOn && can(me.permissions, 'reports.view')).data?.rows;
  const expiry = expRows ? expirySummary(expRows, today()) : null;
  const parties = useQuery(opt<Party[]>('/parties', ['parties']));
  const sales = useQuery(opt<SaleRow[]>('/sales?kind=invoice', ['sales', 'invoice']));
  const bills = useQuery(opt<PurchaseRow[]>('/purchases?kind=bill', ['purchases', 'bill']));
  const items = useQuery(opt<Item[]>('/items', ['items']));
  const chq = useQuery(opt<Chq[]>('/banking/cheques', ['cheques']));
  const accts = useAccounts();
  const exps = useExpenses();
  const gstSet = useSettings().data?.data;
  const hero = (
    <div className="hero">
      <div><h1>{greeting()}{first ? ', ' + first : ''}</h1><p>{longDate(today())} · Here is how your business is doing</p></div>
      <div className="acts" id="heroActs">
        <button className="btn" data-soon="Purchases" onClick={() => nav(`/purchases/new?kind=bill&n=${Date.now()}`)}><Icon name="cart" />Add purchase</button>
        <button className="btn" data-soon="Payments" onClick={() => nav('/payments-received?party=')}><Icon name="dn" />Receive payment</button>
        <button className="btn p" data-soon="New invoice" onClick={() => nav(`/sales/new?n=${Date.now()}`)}><Icon name="plus" />New invoice</button>
      </div>
    </div>
  );
  const ready = home.data && parties.data && (sales.data || sales.isError) && (bills.data || bills.isError) && (items.data || items.isError) && (chq.data || chq.isError) && (accts.data || accts.isError) && (exps.data || exps.isError);
  if (!ready) return <section id="vDash">{hero}</section>;

  const T = today(), D = dt(), H = home.data!;
  const S = (sales.data ?? []).filter((s) => !s.cancelled);
  // tiles
  const tv = H.today, yv = H.yesterday;
  const mSales = S.filter((s) => s.date >= D.mS && s.date <= D.mE), mv = tot(mSales.map((s) => s.total));
  const lmv = tot(S.filter((s) => s.date >= D.lS && s.date <= D.lS.slice(0, 8) + T.slice(8)).map((s) => s.total));
  const Cust = parties.data!.filter((p) => p.kind !== 'supplier' && Number(p.balance) > 0), rec = tot(Cust.map((p) => p.balance));
  const od = tot(S.filter((s) => Number(s.balance) > 0 && s.dueDate && s.dueDate < T).map((s) => s.balance));
  const Sp = parties.data!.filter((p) => p.kind === 'supplier' && Number(p.balance) < 0), pay = -tot(Sp.map((p) => p.balance));
  const wkB = (bills.data ?? []).filter((b) => !b.cancelled && Number(b.balance) > 0 && b.dueDate && days(T, b.dueDate) <= 7), wk = tot(wkB.map((b) => b.balance));
  const A = accts.data ?? [];
  const cashTot = tot(A.map((x) => x.balance)), ct = H.cashToday;
  const net = Math.round((H.gst.out - H.gst.inp) * 100) / 100;
  const dues = gstDues(T, { composition: gstSet?.reg === 'composition', quarterly: gstChoices(gstSet).quarterly, state: me.business?.state ?? '' });
  const lastDue = dues[dues.length - 1]!;
  const M = (exps.data ?? []).filter((x) => x.date >= D.mS && x.date <= D.mE), xt = tot(M.map((x) => x.total));
  // stock
  const goods = (items.data ?? []).filter((i) => i.kind === 'goods');
  const stockVal = tot(goods.map((i) => i.value ?? 0));
  const st = goods.filter((i) => Number(i.minStock) > 0).map((i) => [i, Number(i.stock ?? 0)] as const);
  const low = st.filter((x) => x[1] <= Number(x[0].minStock)), crit = low.filter((x) => x[1] <= 0);
  const LW = low.slice().sort((a, b) => a[1] / (Number(a[0].minStock) || 1) - b[1] / (Number(b[0].minStock) || 1)).slice(0, 5);
  const byCat = new Map<string, (string | number)[]>();
  goods.forEach((i) => { if (Number(i.value ?? 0) > 0) { const k = i.category || 'No category'; byCat.set(k, [...(byCat.get(k) ?? []), i.value ?? 0]); } });
  let cats = [...byCat.entries()].map(([n, v]) => ({ n, v: tot(v) })).sort((a, b) => b.v - a.v);
  if (cats.length > 6) cats = [...cats.slice(0, 5), { n: 'Others', v: tot(cats.slice(5).map((c) => c.v)) }];
  let acc = 0;
  const cone = cats.length && stockVal > 0 ? `conic-gradient(${cats.map((c, i) => { const a = acc; acc += (c.v / stockVal) * 100; return `var(${PAL[i]}) ${a.toFixed(2)}% ${acc.toFixed(2)}%`; }).join(',')})` : 'var(--bd)';
  // sales this financial year by month, against the same months last year
  const fy = Number(D.fyS.slice(0, 4)), nowM = (Number(T.slice(5, 7)) + 8) % 12;
  const mIdx = (iso: string, y: number) => { const yy = Number(iso.slice(0, 4)), mm = Number(iso.slice(5, 7)); return (yy - y) * 12 + mm - 4; };
  const cur = Array.from({ length: 12 }, () => [] as string[]), ly = Array.from({ length: 12 }, () => [] as string[]);
  const lyT = String(fy - 1 + (Number(T.slice(5, 7)) >= 4 ? 0 : 1)) + T.slice(4);
  S.forEach((s) => { const i = mIdx(s.date, fy), j = mIdx(s.date, fy - 1); if (i >= 0 && i <= nowM && s.date <= T) cur[i]!.push(s.total); else if (j >= 0 && j < 12) ly[j]!.push(s.total); });
  const CV = cur.slice(0, nowM + 1).map(tot), LV = ly.slice(0, nowM + 1).map(tot), mx = Math.max(1, ...CV, ...LV);
  const fyTot = tot(CV), lyTot = tot(S.filter((s) => s.date >= `${fy - 1}-04-01` && s.date <= lyT).map((s) => s.total));
  const best = CV.reduce((b, v, i) => (v > CV[b]! ? i : b), 0);
  const vsLy = lyTot > 0 ? ((fyTot - lyTot) / lyTot) * 100 : null;
  // parties: highest dues (oldest unpaid bill) and top turnover this year
  const unpaid = S.filter((s) => Number(s.balance) > 0 && s.party);
  const DU = Cust.slice().sort((a, b) => Number(b.balance) - Number(a.balance)).slice(0, 5).map((p) => {
    const U = unpaid.filter((s) => s.party!.id === p.id), old = U.reduce((o, s) => (s.date < o ? s.date : o), T);
    const age = U.length ? days(old, T) : 0;
    return { p, n: U.length, age, c: age > 60 ? 'var(--red)' : age > 30 ? 'var(--amber)' : 'var(--t2)' };
  });
  const turn = new Map<string, { name: string; v: string[] }>();
  S.filter((s) => s.party && s.date >= D.fyS && s.date <= T).forEach((s) => { const o = turn.get(s.party!.id) ?? { name: s.party!.name, v: [] }; o.v.push(s.total); turn.set(s.party!.id, o); });
  const TO = [...turn.entries()].map(([id, o]) => ({ id, name: o.name, n: o.v.length, v: tot(o.v) })).sort((a, b) => b.v - a.v).slice(0, 5), tmx = TO[0]?.v || 1;
  const TP = H.top, tm = TP.length ? TP[0]![1] : 1;
  // cash & bank, cheques
  const pos = A.filter((a) => Number(a.balance) > 0), posT = tot(pos.map((a) => a.balance)) || 1;
  const pc = (chq.data ?? []).filter((c) => c.dir === 'in' && c.status === 'pending');
  const ini = (n: string) => n.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]!.toUpperCase()).join('');
  const odCount = S.filter((s) => Number(s.balance) > 0 && s.dueDate && s.dueDate < T).length;

  return (
    <section id="vDash">
      {hero}
      <div className="stats" id="stats">
        <Stat icon="receipt" color="--ac" label="Today’s sales" value={inr(tv)} em={yv ? (tv >= yv ? '▲ ' : '▼ ') + Math.abs(((tv - yv) / yv) * 100).toFixed(1) + '%' : plural(H.todayBills, 'bill', 'bills')} emc={tv >= yv ? 'g' : 'r'} sub={yv ? ' vs yesterday' : ' today'} view="sales" onGo={() => nav('/sales')} />
        <Stat icon="cal" color="--ac2" label={'Sales · ' + D.monName} value={hmL(mv)} em={lmv ? (mv >= lmv ? '▲ ' : '▼ ') + Math.abs(((mv - lmv) / lmv) * 100).toFixed(1) + '%' : plural(mSales.length, 'bill', 'bills')} emc={mv >= lmv ? 'g' : 'r'} sub={lmv ? ' vs last month' : ' this month'} view="sales" onGo={() => nav('/sales')} />
        <Stat icon="box" color="--amber" label="Stock value" value={hmL(stockVal)} em={low.length ? plural(low.length, 'low', 'low') : 'All good'} emc={low.length ? 'r' : 'g'} sub={' · ' + plural(goods.length, 'item', 'items')} view="items" onGo={() => nav('/items')} />
        <Stat icon="up" color="--blue" label="Receivables" value={hmL(rec)} em={od ? hmL(od) : 'None'} emc={od ? 'r' : 'g'} sub=" overdue" view="parties" onGo={() => nav('/parties')} />
        <Stat icon="dn" color="--pink" label="Payables" value={hmL(pay)} em={wkB.length ? plural(wkB.length, 'bill', 'bills') : 'None'} emc={wkB.length ? 'a' : 'g'} sub=" due this week" view="parties" onGo={() => nav('/parties')} />
        <Stat icon="wallet" color="--green" label="Cash & bank" value={hmL(cashTot)} em={(ct >= 0 ? '+' : '−') + inr(Math.abs(ct))} emc={ct >= 0 ? 'g' : 'r'} sub=" today" soonOf="Banking" onGo={() => nav('/bank-accounts')} />
      </div>

      <div className="dg">
        <section className="card w2" id="salesChart">
          <div className="hd"><h3>Sales this year <span>· {D.fyL.replace(/^This year \(|\)$/g, '')}, by month</span></h3>
            <div className="dkey"><span><i style={{ background: 'var(--ac)' }}></i>This year</span><span><i className="ly"></i>Last year</span></div></div>
          <div className="dsum">
            <div><small>Total sales</small><b>{inr(fyTot)}</b></div>
            <div><small>Vs last year, same days</small><b style={{ color: vsLy === null ? 'var(--t2)' : vsLy >= 0 ? 'var(--green)' : 'var(--red)' }}>{vsLy === null ? 'No sales last year' : (vsLy >= 0 ? '▲ ' : '▼ ') + Math.abs(vsLy).toFixed(1) + '%'}</b></div>
            {fyTot > 0 ? <div><small>Best month</small><b>{MONTHS[best]} · {hmL(CV[best]!)}</b></div> : null}
          </div>
          <div className="sch" role="img" aria-label="Sales by month this year and last year">{CV.map((v, i) => (
            <div key={MONTHS[i]}><span>{v ? short(v) : ''}</span>
              <div className="bp" style={{ height: `${(Math.max(v, LV[i]!) / mx) * 100}%` }}>
                <i className="ly" style={{ height: `${Math.max(v, LV[i]!) ? (LV[i]! / Math.max(v, LV[i]!)) * 100 : 0}%` }}></i>
                <i className={i === best && v ? 'top' : ''} style={{ height: `${Math.max(v, LV[i]!) ? (v / Math.max(v, LV[i]!)) * 100 : 0}%` }}></i>
              </div></div>
          ))}</div>
          <div className="schx">{CV.map((_, i) => <span key={MONTHS[i]}>{MONTHS[i]}{i === nowM ? ' *' : ''}</span>)}</div>
          <small className="dnote">* {MONTHS[nowM]} till {dm(T)}. Last year’s bars are the whole month.</small>
        </section>

        <section className="card" id="stockCat">
          <div className="hd"><h3>Stock value by category</h3><button className="lnk" onClick={() => nav('/items')}>Items &amp; stock →</button></div>
          <div className="flex">
            <div className="donut" style={{ background: cone }}><div><span><b>{hmL(stockVal)}</b><small>{plural(goods.length, 'item', 'items')}</small></span></div></div>
            <div className="legend">{cats.length ? cats.map((c, i) => <div key={c.n}><i style={{ background: `var(${PAL[i]})` }}></i><span className="dname" title={c.n}>{c.n}</span><b>{hmL(c.v)}</b><span className="dp">{Math.round((c.v / stockVal) * 100)}%</span></div>) : <small className="mu">Stock value will show here once items have stock.</small>}</div>
          </div>
        </section>

        <section className="card" id="low">
          <div className="hd"><h3>Low stock {low.length ? <span className="st r">{plural(low.length, 'item', 'items')}</span> : null}</h3><button className="lnk" onClick={() => nav('/items')}>Items &amp; stock →</button></div>
          {LW.length ? LW.map(([i, q]) => {
            const m = Number(i.minStock) || 1, p = Math.max(3, Math.min(100, (q / m) * 100)), out = q <= 0, c = out ? 'var(--red)' : 'var(--amber)';
            return <div className="row" key={i.id}><div style={{ flex: 1, minWidth: 0 }}><b>{i.name}</b><small>{q} {i.unit || ''} left · reorder at {m}</small><div className="bar"><i style={{ width: `${p}%`, background: c }}></i></div></div><div className="v"><span className={`st ${out ? 'r' : 'a'}`}>{out ? 'Out' : 'Low'}</span></div></div>;
          }) : <p className="mu dnone">All items are above their reorder level.</p>}
        </section>

        <section className="card" id="dues">
          <div className="hd"><h3>Highest dues</h3><button className="lnk" onClick={() => nav('/parties')}>All parties →</button></div>
          {DU.length ? DU.map((d) => (
            <a href="#" className="row" key={d.p.id} style={{ textDecoration: 'none', color: 'inherit' }} onClick={(e) => { e.preventDefault(); nav(`/parties?sel=${d.p.id}`); }}>
              <div className="ico" style={tint('--ac')}><b className="dini">{ini(d.p.name)}</b></div>
              <div style={{ flex: 1, minWidth: 0 }}><b>{d.p.name}</b><small>{d.n ? plural(d.n, 'bill', 'bills') + ' unpaid' : 'Opening balance'}</small></div>
              <div className="v">{inr(d.p.balance)}{d.n ? <small style={{ color: d.c, fontWeight: 600 }}>{plural(d.age, 'day', 'days')}</small> : null}</div>
            </a>
          )) : <p className="mu dnone">No party owes you money.</p>}
        </section>

        <section className="card" id="turnover">
          <div className="hd"><h3>Top parties by sales <span>· this year</span></h3><button className="lnk" onClick={() => nav('/parties')}>All parties →</button></div>
          {TO.length ? TO.map((t, i) => (
            <div className="row" key={t.id}><span className="drk">{i + 1}</span><div style={{ flex: 1, minWidth: 0 }}><b>{t.name}</b><div className="bar"><i style={{ width: `${(t.v / tmx) * 100}%`, background: 'var(--ac)' }}></i></div></div><div className="v">{hmL(t.v)}<small>{plural(t.n, 'bill', 'bills')}</small></div></div>
          )) : <p className="mu dnone">Sales to parties this year will show here.</p>}
        </section>

        <section className="card" id="top">
          <div className="hd"><h3>Top selling items</h3><span className="pill">This year</span></div>
          {TP.length ? TP.map((t, i) => (
            <div className="row" key={t[0]}><span className="drk">{i + 1}</span><div style={{ flex: 1, minWidth: 0 }}><b>{t[0]}</b><div className="bar"><i style={{ width: `${(t[1] / tm) * 100}%`, background: 'var(--green)' }}></i></div></div><div className="v">{hmL(t[1])}</div></div>
          )) : <p className="mu dnone">Sales this year will show here.</p>}
        </section>

        <section className="card" id="bank">
          <div className="hd"><h3>Cash &amp; bank</h3><button className="lnk" data-soon="Banking" onClick={() => nav('/bank-accounts')}>Banking →</button></div>
          {pos.length ? <div className="dmix">{pos.map((a, i) => <i key={a.id} style={{ width: `${(Number(a.balance) / posT) * 100}%`, background: `var(${PAL[i % PAL.length]})` }}></i>)}</div> : null}
          <div className="legend">{A.map((a) => { const i = pos.indexOf(a); return (
            <div key={a.id} role="link" tabIndex={0} style={{ cursor: 'pointer' }} onClick={() => nav(a.kind === 'cash' ? '/cash-in-hand' : `/bank-accounts?sel=${a.id}`)} onKeyDown={(e) => { if (e.key === 'Enter') nav(a.kind === 'cash' ? '/cash-in-hand' : `/bank-accounts?sel=${a.id}`); }}>
              <i style={{ background: i >= 0 ? `var(${PAL[i % PAL.length]})` : 'var(--bd)' }}></i><span className="dname">{a.name}</span><b>{inr(a.balance)}</b><span className="dp">{i >= 0 ? Math.round((Number(a.balance) / posT) * 100) + '%' : ''}</span>
            </div>); })}</div>
          <div className="dtot"><span>Total across {plural(A.length, 'account', 'accounts')}</span><b>{inr(cashTot)}</b></div>
        </section>

        <section className="card" id="look">
          <div className="hd"><h3>Needs a look</h3></div>
          <Look cls="needs-gst" icon="pct" color="--ac" title={net < 0 ? 'GST credit carried' : 'GST to pay · ' + D.monName} sub={`${lastDue.form} · due ${dm(lastDue.date)}`} value={inr(Math.abs(net))} onGo={() => soon('GST')} />
          {crit.length ? <Look icon="alert" color="--red" title="Out of stock" sub={crit.slice(0, 2).map((x) => x[0].name).join(', ') + (crit.length > 2 ? ` and ${crit.length - 2} more` : '')} value={plural(crit.length, 'item', 'items')} onGo={() => nav('/items')} /> : null}
          {od ? <Look icon="clock" color="--red" title="Overdue invoices" sub={plural(odCount, 'invoice', 'invoices') + ' past due date'} value={hmL(od)} onGo={() => nav('/sales')} /> : null}
          {wk ? <Look icon="dn" color="--amber" title="Bills to pay this week" sub={plural(wkB.length, 'purchase bill', 'purchase bills')} value={hmL(wk)} onGo={() => nav('/purchases')} /> : null}
          {pc.length ? <Look icon="doc" color="--blue" title="Cheques to deposit" sub={plural(pc.length, 'cheque', 'cheques') + ' pending'} value={hmL(tot(pc.map((c) => c.amount)))} onGo={() => nav('/cheques')} /> : null}
          {expiry && expiry.expired + expiry.soon > 0 ? <Look icon="alert" color="--amber" view="exp-stock" title="Expiring stock" sub={`${plural(expiry.expired, 'batch', 'batches')} expired · ${expiry.soon} within 90 days`} value={hmL(Number(expiry.value))} onGo={() => nav('/reports?r=expiry')} /> : null}
          <Look icon="wallet" color="--pink" title={'Expenses · ' + D.monName} sub={plural(M.length, 'entry', 'entries')} value={hmL(xt)} onGo={() => nav('/expenses')} />
        </section>
      </div>
    </section>
  );
}
