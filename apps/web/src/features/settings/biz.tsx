/** The business details form: its fields and checks, shared by Settings › Business and "Start fresh". */
import { GSTIN_RE, STATES } from '@billing/shared';

export interface Biz { name: string; shortName: string; ownerName: string; phone: string; email: string; address: string; city: string; pin: string; stateCode: string; gstin: string; invoiceNext: number }

export type BzForm = { name: string; short: string; owner: string; phone: string; email: string; upi: string; addr: string; city: string; pin: string; state: string; gstin: string; inv: string; cash?: string };
/** the prototype's bzCheck */
export function bzCheck(o: BzForm): string | null {
  if (!o.name) return 'Enter the business name.';
  if (o.gstin && !GSTIN_RE.test(o.gstin)) return 'This GSTIN doesn’t look right — it has 15 characters, like 09ABCDE1234F1Z5.';
  if (o.gstin && o.gstin.slice(0, 2) !== o.state) return `GSTIN starts with ${o.gstin.slice(0, 2)}, but the state chosen is ${o.state}. Pick the matching state.`;
  if (o.pin && !/^\d{6}$/.test(o.pin)) return 'PIN code has 6 digits.';
  if (o.inv && !/^\d{1,6}$/.test(o.inv)) return 'Next invoice number should be a number, e.g. 1 or 415.';
  if (o.upi && !/^[\w.\-]{2,}@[a-z]{2,}$/i.test(o.upi)) return 'UPI ID looks like name@bank, e.g. gupta@okhdfcbank.';
  return null;
}
export const Field = ({ id, lbl, v, set, ph, im, mono, up, cls = 'fl' }: { id: string; lbl: string; v: string; set: (v: string) => void; ph?: string; im?: 'tel' | 'email' | 'numeric' | 'decimal'; mono?: boolean; up?: boolean; cls?: string }) => (
  <label className={cls} htmlFor={id}>{lbl}<input className={`fi${mono ? ' mono' : ''}`} id={id} value={v} placeholder={ph} inputMode={im} autoComplete="off" style={up ? { textTransform: 'uppercase' } : undefined} onChange={(e) => set(e.target.value)} /></label>
);
export const StateSel = ({ id, v, set, cls = 'fl' }: { id: string; v: string; set: (v: string) => void; cls?: string }) => (
  <label className={cls} htmlFor={id}>State<select className="fi" id={id} value={v} onChange={(e) => set(e.target.value)}>{STATES.map((s) => <option value={s[0]} key={s[0]}>{s[0]} · {s[1]}</option>)}</select></label>
);
