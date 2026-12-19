/**
 * Staff logins for trying the roles on this computer. Run after scripts/e2e-seed-masters.ts, with the API up:
 *
 *   API=http://localhost:3320 node scripts/seed-roles-demo.mjs
 *
 * Sample accounts for a local test database only (password for all three: demo-password-1):
 *   Owner            ravi.bank@gupta.example.com
 *   Billing Staff    pooja.billing@gupta.example.com
 *   Field Salesman   sunil.salesman@gupta.example.com
 */
const API = process.env.API ?? 'http://localhost:3320';
if (!/^http:\/\/(localhost|127\.0\.0\.1)(:|\/|$)/.test(API)) throw new Error('Only for a server on this computer.');
const PW = 'demo-password-1';
const call = async (path, { token, body, method } = {}) => {
  const r = await fetch(`${API}/api${path}`, { method: method ?? (body ? 'POST' : 'GET'), headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) }, ...(body && { body: JSON.stringify(body) }) });
  const d = r.status === 204 ? null : await r.json();
  if (!r.ok) throw new Error(`${path}: ${d?.message ?? r.status}`);
  return d;
};
const owner = (await call('/auth/login', { body: { email: 'ravi.bank@gupta.example.com', password: PW } })).accessToken;
const team = await call('/members', { token: owner });
for (const [email, name, role] of [['pooja.billing@gupta.example.com', 'Pooja Verma', 'billing_staff'], ['sunil.salesman@gupta.example.com', 'Sunil Yadav', 'field_salesman']]) {
  if (team.members.some((m) => m.email === email)) { console.log(`${name}: already in the team`); continue; }
  const inv = team.invites.find((i) => i.email === email) ?? (await call('/members/invites', { token: owner, body: { email, role } }));
  const s = await call('/auth/register', { body: { email, password: PW, name } }).catch(() => call('/auth/login', { body: { email, password: PW } }));
  await call(`/invites/${inv.id}/accept`, { token: s.accessToken, body: { name } });
  console.log(`${name}: ${role}`);
}
