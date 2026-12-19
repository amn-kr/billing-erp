/**
 * Settings › Business: the business details printed on every document, the UPI payment links and the
 * modules. The UPI ID has one place, the Payment links card.
 */
import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, ApiError } from '../../lib/api';
import { useShell } from '../shell/store';
import { bzCheck, Field, StateSel, type Biz, type BzForm } from './biz';
import { Card, Col, Opt } from './cards';
import { useS, useSaveS } from './model';

const upiOk = (v: string) => /^[\w.\-]{2,}@[a-zA-Z][\w.\-]{1,}$/.test((v || '').trim());

export function BusinessTab() {
  return <><Col><Details /></Col><Col><PayLinks /><Modules /></Col></>;
}

function Details() {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const biz = useQuery({ queryKey: ['business-current'], queryFn: () => api<Biz>('/businesses/current') });
  const [bz, setBz] = useState<BzForm | null>(null);
  const [bzErr, setBzErr] = useState('');
  useEffect(() => {
    const b = biz.data;
    if (b) setBz({ name: b.name, short: b.shortName, owner: b.ownerName, phone: b.phone, email: b.email, upi: '', addr: b.address, city: b.city, pin: b.pin, state: b.stateCode || '09', gstin: b.gstin, inv: String(b.invoiceNext) });
  }, [biz.data]);
  const f = (k: keyof BzForm) => (v: string) => setBz((x) => (x ? { ...x, [k]: v } : x));

  async function saveBz() {
    if (!bz) return;
    const o = { ...bz, name: bz.name.trim(), gstin: bz.gstin.trim().toUpperCase() };
    setBzErr('');
    const e = bzCheck(o);
    if (e) return setBzErr(e);
    try {
      await api('/businesses/current', { method: 'PATCH', body: { name: o.name, short: o.short.trim(), owner: o.owner.trim(), phone: o.phone.trim(), email: o.email.trim(), addr: o.addr.trim(), city: o.city.trim(), pin: o.pin.trim(), state: o.state, gstin: o.gstin, inv: o.inv.trim() } });
      await Promise.all(['business-current', 'me'].map((k) => qc.invalidateQueries({ queryKey: [k] })));
      showToast('Business details saved');
    } catch (x) {
      setBzErr(x instanceof ApiError ? x.message : 'Could not save the business details.');
    }
  }
  return (
    <Card id="bzCard" title="Business details" help="Printed on every invoice, challan, statement and report, and used in WhatsApp messages. These save with the button."
      act={<button className="btn p st-btn" type="button" id="bzSaveBtn" disabled={!bz} onClick={() => void saveBz()}>Save details</button>}>
      <div className="msg bad" id="bzErr" role="alert">{bzErr}</div>
      {bz && <>
        <Field cls="st-f" id="bzName" lbl="Business name" v={bz.name} set={f('name')} ph="e.g. Gupta Traders" />
        <Field cls="st-f" id="bzShort" lbl="Short name (top bar)" v={bz.short} set={f('short')} ph="e.g. Gupta Traders" />
        <Field cls="st-f" id="bzOwner" lbl="Owner name" v={bz.owner} set={f('owner')} />
        <Field cls="st-f" id="bzPhone" lbl="Phone" v={bz.phone} set={f('phone')} im="tel" ph="+91 " />
        <Field cls="st-f" id="bzEmail" lbl="Email" v={bz.email} set={f('email')} im="email" />
        <Field cls="st-f" id="bzInv" lbl="Next invoice number" v={bz.inv} set={f('inv')} im="numeric" />
        <Field cls="st-f" id="bzAddr" lbl="Address" v={bz.addr} set={f('addr')} ph="Shop no., street, area" />
        <Field cls="st-f" id="bzCity" lbl="City" v={bz.city} set={f('city')} />
        <Field cls="st-f" id="bzPin" lbl="PIN code" v={bz.pin} set={f('pin')} im="numeric" />
        <StateSel cls="st-f" id="bzSt" v={bz.state} set={f('state')} />
        <Field cls="st-f" id="bzGstin" lbl="GSTIN" v={bz.gstin} set={f('gstin')} mono up ph="Empty if not registered" />
      </>}
    </Card>
  );
}

function PayLinks() {
  const { S } = useS();
  const save = useSaveS();
  const { showToast } = useShell();
  const [upi, setUpi] = useState(S.upi);
  const [upiN, setUpiN] = useState(S.upiName);
  useEffect(() => { setUpi(S.upi); setUpiN(S.upiName); }, [S.upi, S.upiName]);
  const savePay = (which: 'upi' | 'name') => {
    const v = upi.trim();
    const ok = !v || upiOk(v); // empty takes the UPI ID away
    if (which === 'upi' && !ok) return;
    void save({ data: { upi: ok ? v : S.upi, upiName: upiN.trim() } });
    showToast('Payment details saved');
  };
  return (
    <Card id="payCard" title="Payment links" help="Customers pay straight into this UPI ID from the link or the QR on their invoice.">
      <label className="st-f" htmlFor="sUpi">Your UPI ID<input className="fi" id="sUpi" value={upi} placeholder="yourshop@okhdfcbank" autoComplete="off" onChange={(e) => setUpi(e.target.value)} onBlur={() => upi !== S.upi && savePay('upi')} /></label>
      <p className="xperr" id="sUpiErr" hidden={!upi || upiOk(upi)}>Enter a UPI ID like yourshop@okhdfcbank.</p>
      <label className="st-f" htmlFor="sUpiN">Name shown to customer<input className="fi" id="sUpiN" value={upiN} autoComplete="off" onChange={(e) => setUpiN(e.target.value)} onBlur={() => upiN !== S.upiName && savePay('name')} /></label>
      <Opt id="sPayQr" t="Print payment QR on invoices" help="Unpaid invoices get a UPI QR for the balance due, beside your UPI ID." on={S.payQr} onChange={(v) => { void save({ data: { payQr: v } }); showToast(`Payment QR ${v ? 'on' : 'off'}`); }} />
      <Opt id="sWaLink" t="Payment link in WhatsApp messages" help="When you share an unpaid invoice on WhatsApp, the message includes your UPI ID and a pay link." on={S.waLink} onChange={(v) => { void save({ data: { waLink: v } }); showToast(`WhatsApp pay link ${v ? 'on' : 'off'}`); }} />
    </Card>
  );
}

function Modules() {
  const { S } = useS();
  const save = useSaveS();
  const { showToast } = useShell();
  return (
    <Card id="modCard" title="Modules" help="Turn off parts of the app you don’t use. Your data is kept.">
      <Opt id="sAcct" t="Accounting" help="Chart of accounts, journal vouchers and day book in the side menu." on={S.acct} onChange={(v) => { void save({ data: { acct: v } }); showToast(v ? 'Accounting turned on' : 'Accounting turned off'); }} />
    </Card>
  );
}
