/**
 * The demo shop's staff, so visitors can open it as Billing Staff or as a Field Salesman ("Login As" on the
 * phone's sign-in page). Made through the running API like everything else in the demo shop.
 */
import { randomBytes } from 'node:crypto';
import { todayIst } from '@billing/shared';

/** Same emails as demoEmail() in src/modules/auth/demo.ts (a test checks it). */
export const DEMO_STAFF = [
  { role: 'billing_staff', email: 'demo-billing@billing-erp.example.com', name: 'Pooja Verma' },
  { role: 'field_salesman', email: 'demo-salesman@billing-erp.example.com', name: 'Sunil Yadav' },
] as const;

/** Together the two beats cover all seven days, so My Beat has shops on whichever day a visitor looks. */
const BEATS = [
  { name: 'Aminabad Market', days: [0, 1, 3, 5] },
  { name: 'Gomti Nagar', days: [2, 4, 6] },
];
const SHOPS_PER_BEAT = 8;

/** [api] ends in /api; [owner] is the demo owner's token, already in the shop the staff join. Safe to run again. */
export async function addDemoStaff(api: string, owner: string): Promise<void> {
  const call = async <T = any>(token: string | null, method: string, path: string, body?: unknown): Promise<T> => {
    for (let tries = 0; ; tries++) {
      const res = await fetch(api + path, {
        method,
        headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      if (res.status === 429 && tries < 20) { await new Promise((r) => setTimeout(r, 5000)); continue; }
      const text = await res.text(), json = text ? JSON.parse(text) : null;
      if (!res.ok) throw new Error(`${method} ${path} → ${res.status}: ${json?.message ?? text}`);
      return json as T;
    }
  };

  const team = await call<{ members: { email: string; status: string }[]; invites: { id: string; email: string; status: string }[] }>(owner, 'GET', '/members');
  let salesman = '';
  for (const s of DEMO_STAFF) {
    if (team.members.some((m) => m.email === s.email && m.status === 'active')) { console.log(`  ${s.name}: already in the shop`); continue; }
    // nobody ever types this password: the demo opens without one
    const t = await call<{ accessToken: string }>(null, 'POST', '/auth/register', { email: s.email, name: s.name, password: randomBytes(24).toString('base64url') });
    const inv = team.invites.find((i) => i.email === s.email && i.status === 'waiting') ?? (await call<{ id: string }>(owner, 'POST', '/members/invites', { name: s.name, email: s.email, role: s.role }));
    const joined = await call<{ accessToken: string }>(t.accessToken, 'POST', `/invites/${inv.id}/accept`, { name: s.name });
    if (s.role === 'field_salesman') salesman = joined.accessToken;
    console.log(`  ${s.name}: ${s.role}`);
  }

  const beats = (await call<{ beats: { name: string }[]; staff: { id: string; name: string }[] }>(owner, 'GET', `/team/overview?from=${todayIst()}&to=${todayIst()}`));
  const staffId = beats.staff.find((s) => s.name === 'Sunil Yadav')?.id;
  if (!staffId) throw new Error('The salesman is not in the team list.');
  const customers = (await call<{ id: string; kind: string }[]>(owner, 'GET', '/parties')).filter((p) => p.kind === 'customer');
  for (const [i, b] of BEATS.entries()) {
    if (beats.beats.some((x) => x.name === b.name)) continue;
    const partyIds = customers.slice(i * SHOPS_PER_BEAT, (i + 1) * SHOPS_PER_BEAT).map((p) => p.id);
    await call(owner, 'POST', '/team/beats', { name: b.name, staffId, days: b.days, partyIds });
    console.log(`  beat ${b.name}: ${partyIds.length} shops`);
  }

  // a little work already done, so My Work is not empty
  if (salesman) {
    const today = todayIst();
    const items = (await call<{ id: string; name: string; sale: string; gstRate: string | number }[]>(owner, 'GET', '/items')).filter((x) => Number(x.sale) > 0).slice(0, 4);
    for (const n of [0, 1]) {
      await call(salesman, 'POST', '/sale-orders', {
        date: today, dueDate: today, partyId: customers[n * SHOPS_PER_BEAT]!.id,
        lines: items.slice(n * 2, n * 2 + 2).map((x) => ({ itemId: x.id, name: x.name, qty: '5', price: x.sale, gstRate: String(x.gstRate) })),
      });
    }
    await call(salesman, 'POST', '/receipt-requests', { partyId: customers[1]!.id, date: today, amount: '2000', mode: 'Cash' });
    console.log('  2 sale orders and 1 payment by the salesman');
  }
}
