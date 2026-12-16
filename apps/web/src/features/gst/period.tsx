/** The month or quarter a GST page shows (Settings › Taxes & GST › GST returns): the one before the running one opens first. */
import { useState } from 'react';
import { gstChoices, gstPeriod, shiftMonth } from '@billing/shared';
import { today } from '../../lib/time';
import { useSettings } from '../../lib/settings';

export function useGstPeriod() {
  const d = useSettings().data;
  const { quarterly } = gstChoices(d?.data);
  const [picked, setMonth] = useState<string | null>(null);
  const start = gstPeriod(today().slice(0, 7), quarterly).from;
  return { ready: !!d, quarterly, month: gstPeriod(picked ?? shiftMonth(start, -1), quarterly).from, setMonth };
}

export function PeriodPick({ id, quarterly, month, setMonth }: { id: string; quarterly: boolean; month: string; setMonth: (m: string) => void }) {
  const start = gstPeriod(today().slice(0, 7), quarterly).from;
  const list = Array.from({ length: quarterly ? 8 : 18 }, (_, i) => gstPeriod(shiftMonth(start, -i * (quarterly ? 3 : 1)), quarterly));
  return <label className="fl" htmlFor={id}>{quarterly ? 'Quarter' : 'Month'}<select className="fi" id={id} value={month} onChange={(e) => setMonth(e.target.value)}>{list.map((p) => <option value={p.from} key={p.from}>{p.name}</option>)}</select></label>;
}
