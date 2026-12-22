/**
 * Adds the staff logins, beats and a little salesman's work to a demo shop that already exists (a new one
 * gets them from seed-demo-shop.ts). It goes through the API's own "Open the demo shop", so it needs no
 * password and can only ever touch the demo shop. Running it again adds nothing twice.
 *
 *   API_URL=http://localhost:3310 pnpm --filter @billing/api db:seed-demo-staff
 */
import { addDemoStaff } from './demo-staff';

const API = (process.env.API_URL ?? 'http://localhost:3000').replace(/\/+$/, '') + '/api';
const SHOP = 'Sharma Electricals & Hardware';

async function main() {
  const post = async (path: string, token?: string, body: object = {}) => {
    const r = await fetch(API + path, { method: 'POST', headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) }, body: JSON.stringify(body) });
    const j = await r.json();
    if (!r.ok) throw new Error(`${path} → ${r.status}: ${j?.message}`);
    return j as { accessToken: string };
  };
  let token = (await post('/auth/demo')).accessToken;
  const me = (await (await fetch(API + '/me', { headers: { authorization: `Bearer ${token}` } })).json()) as { memberships: { businessId: string; businessName: string; role: string }[] };
  const shop = me.memberships.find((m) => m.businessName === SHOP && m.role === 'owner');
  if (!shop) throw new Error(`The demo login has no shop named ${SHOP}.`);
  token = (await post('/businesses/switch', token, { businessId: shop.businessId })).accessToken;
  console.log(SHOP);
  await addDemoStaff(API, token);
  console.log('Done.');
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
