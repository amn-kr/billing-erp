import type { INestApplication } from '@nestjs/common';
import request from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { DEMO_ROLES } from '@billing/shared';
import { DEMO_STAFF } from '../scripts/demo-staff';
import { resetConfig } from '../src/config';
import { demoEmail } from '../src/modules/auth/demo';
import { auth, owner, startApp } from './helpers';

/** "Open the demo shop", with "Login As" on the phone (owner, 22 Dec 2026). */
let app: INestApplication;
const http = () => request(app.getHttpServer());
beforeAll(async () => { app = await startApp(); });
afterAll(async () => { delete process.env.DEMO_EMAIL; resetConfig(); await app.close(); });

const join = async (o: { token: string }, email: string, role: string) => {
  const s = await http().post('/api/auth/register').send({ email, name: 'Demo Person', password: 'demo-password-1' }).expect(201);
  const inv = await http().post('/api/members/invites').set(auth(o)).send({ name: 'Demo Person', email, role }).expect(201);
  await http().post(`/api/invites/${inv.body.id}/accept`).set('Authorization', `Bearer ${s.body.accessToken}`).send({ name: 'Demo Person' }).expect(200);
};
const demo = (body?: object) => http().post('/api/auth/demo').send(body);
const me = async (token: string) => (await http().get('/api/me').set({ Authorization: `Bearer ${token}` }).expect(200)).body;

describe('Open the demo shop', () => {
  it('opens as the owner, Billing Staff or Field Salesman, and visitors cannot close the staff logins', async () => {
    const o = await owner(app);
    process.env.DEMO_EMAIL = o.email;
    resetConfig();

    // the web sends no body: the owner, as before
    expect((await me((await demo().expect(200)).body.accessToken)).role).toBe('owner');
    await demo({ as: 'manager' }).expect(400);
    await demo({ as: 'field_salesman' }).expect(404);

    // someone else's shop with the demo salesman's email in it is never opened
    const stranger = await owner(app);
    await join(stranger, demoEmail('field_salesman'), 'field_salesman');
    await demo({ as: 'field_salesman' }).expect(404);

    await join(o, demoEmail('billing_staff'), 'billing_staff');
    const s = await me((await demo({ as: 'billing_staff' }).expect(200)).body.accessToken);
    expect(s.role).toBe('billing_staff');
    expect(s.business.id).toBe((await me(o.token)).business.id);

    const m = (await http().get('/api/members').set(auth(o)).expect(200)).body.members.find((x: { email: string }) => x.email === demoEmail('billing_staff'));
    await http().post(`/api/members/${m.id}/remove`).set(auth(o)).send({}).expect(403);
    await http().post(`/api/members/${m.id}/reset-password`).set(auth(o)).send({}).expect(403);
    await http().patch(`/api/members/${m.id}/role`).set(auth(o)).send({ role: 'field_salesman' }).expect(403);
    await demo({ as: 'billing_staff' }).expect(200);
  });

  it('the script makes exactly the logins the server opens', () => {
    expect(DEMO_STAFF.map((s) => [s.role, s.email])).toEqual(DEMO_ROLES.filter((r) => r !== 'owner').map((r) => [r, demoEmail(r)]));
  });
});
