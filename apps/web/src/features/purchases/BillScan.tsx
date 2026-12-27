/**
 * Fill a purchase bill from a photo or PDF (owner, 27 Dec 2026): the button in the bill's top row and the card
 * that says what to check. The screen itself is the preview: nothing is saved until the person presses Save.
 */
import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { SCAN_MAX_CHARS, SCAN_MAX_FILES, type ScannedBill, type ScanReply, type ScanStatus, type ScanType } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { inr2f } from '../../lib/format';
import { Icon } from '../../components/Icon';
import { useShell } from '../shell/store';
import type { SlModalProps } from '../sales/SlModal';
import { ui } from '../../styles/uiSize';

interface SendFile { type: ScanType; data: string }
/** the longest side of a photo as sent: a bigger one is not read any better */
const SIDE = 2500;
const KEY = ['bill-scans'];

const base64 = (b: Blob) => new Promise<string>((ok, no) => {
  const r = new FileReader();
  r.onload = () => ok(String(r.result).split(',')[1] ?? '');
  r.onerror = () => no(new Error('The file could not be opened.'));
  r.readAsDataURL(b);
});

/** A photo turned upright, made smaller and saved as JPG; a PDF as it is. */
async function toSend(f: File): Promise<SendFile> {
  if (f.type === 'application/pdf' || /\.pdf$/i.test(f.name)) return { type: 'application/pdf', data: await base64(f) };
  const img = await createImageBitmap(f).catch(() => { throw new Error(`“${f.name}” can’t be opened. Choose a JPG or PNG photo, or a PDF.`); });
  const by = Math.min(1, SIDE / Math.max(img.width, img.height));
  const cv = document.createElement('canvas');
  cv.width = Math.max(1, Math.round(img.width * by));
  cv.height = Math.max(1, Math.round(img.height * by));
  cv.getContext('2d')!.drawImage(img, 0, 0, cv.width, cv.height);
  img.close();
  const out = await new Promise<Blob | null>((ok) => cv.toBlob(ok, 'image/jpeg', 0.85));
  if (!out) throw new Error(`“${f.name}” can’t be opened. Choose a JPG or PNG photo, or a PDF.`);
  return { type: 'image/jpeg', data: await base64(out) };
}

export type BillScan = ReturnType<typeof useBillScan>;
export function useBillScan(wanted: boolean, onRead: (b: ScannedBill) => void) {
  const qc = useQueryClient();
  const { showToast } = useShell();
  const st = useQuery({ queryKey: KEY, queryFn: () => api<ScanStatus>('/bill-scans'), enabled: wanted, retry: false }).data;
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState<{ better: boolean } | null>(null);
  const sent = useRef<SendFile[]>([]);
  const live = useRef(true);
  useEffect(() => { live.current = true; return () => { live.current = false; }; }, []);

  const ask = async (files: SendFile[], better: boolean) => {
    const r = await api<ScanReply>('/bill-scans', { body: { files, better } });
    qc.setQueryData<ScanStatus>(KEY, { available: true, used: r.used, limit: r.limit });
    if (!live.current) return;
    sent.current = files;
    onRead(r.bill);
    setDone({ better: r.better });
  };
  const run = async (work: () => Promise<void>) => {
    if (busy) return;
    setBusy(true);
    try { await work(); } catch (e) {
      if (live.current) showToast(e instanceof ApiError || e instanceof Error ? e.message : 'The bill could not be read.');
    } finally { if (live.current) setBusy(false); }
  };
  return {
    on: wanted && !!st?.available, busy, done, used: st?.used ?? 0, limit: st?.limit ?? 0,
    photos: () => sent.current.filter((f) => f.type !== 'application/pdf').map((f) => `data:${f.type};base64,${f.data}`),
    read: (files: File[]) => run(async () => {
      if (files.length > SCAN_MAX_FILES) throw new Error(`Choose up to ${SCAN_MAX_FILES} pages of one bill.`);
      const out: SendFile[] = [];
      for (const f of files) out.push(await toSend(f));
      if (out.reduce((a, f) => a + f.data.length, 0) > SCAN_MAX_CHARS) throw new Error('These files are too big. Choose files up to 10 MB in all.');
      await ask(out, false);
    }),
    again: () => run(() => ask(sent.current, true)),
  };
}

export function ScanButton({ scan, onFiles }: { scan: BillScan; onFiles: (f: File[]) => void }) {
  const pick = useRef<HTMLInputElement>(null);
  const left = Math.max(0, scan.limit - scan.used);
  return (
    <>
      <button type="button" className="btn sm" id="peScan" disabled={scan.busy || !left} aria-busy={scan.busy} title={left ? `${left} of ${scan.limit} bills left this month` : 'No bills left to read this month'} onClick={() => pick.current?.click()}><Icon name="cam" />{scan.busy ? 'Reading the bill…' : 'Fill from photo or PDF'}</button>
      <input type="file" hidden ref={pick} id="peScanFile" accept="image/*,application/pdf,.pdf" multiple onChange={(e) => { const f = [...(e.target.files ?? [])]; e.target.value = ''; if (f.length) onFiles(f); }} />
    </>
  );
}

/** What was filled, what to check, and how its total compares with the total printed on the bill. */
export function ScanCard({ scan, total, now, notes, marked, onChecked, onShow }: { scan: BillScan; total: number; now: number; notes: string[]; marked: number; onChecked: () => void; onShow: (m: SlModalProps) => void }) {
  const photos = scan.photos();
  const diff = Math.round((now - total) * 100) / 100;
  const off = total > 0 && Math.abs(diff) > 1;
  return (
    <div className="card" id="peScanCard" role="status" style={{ marginBottom: ui.sp(14), padding: ui.sp('14px 18px') }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: ui.sp(10), flexWrap: 'wrap' }}>
        <div style={{ flex: '1 1 260px', minWidth: 0 }}><b>Filled from the bill. Check it, then press Save.</b>
          <small className="mu" style={{ display: 'block' }}>Nothing is saved yet. {marked ? 'Boxes with an amber border need a check. ' : ''}{scan.used} of {scan.limit} bills read this month.</small></div>
        {photos.length ? <button type="button" className="btn sm" id="peScanShow" onClick={() => onShow({ title: 'The bill', wide: 1, body: <div style={{ maxHeight: '65vh', overflow: 'auto' }}>{photos.map((src, i) => <img key={i} src={src} alt={`Page ${i + 1} of the bill`} style={{ display: 'block', width: '100%' }} />)}</div> })}><Icon name="cam" />Show the bill</button> : null}
        {!scan.done?.better ? <button type="button" className="btn sm" id="peScanAgain" disabled={scan.busy || scan.used >= scan.limit} title="Reads the same bill once more, more carefully. Counts as one more bill." onClick={() => void scan.again()}>{scan.busy ? 'Reading the bill…' : 'Not right? Read again'}</button> : null}
        {marked ? <button type="button" className="btn sm" id="peScanOk" onClick={onChecked}><Icon name="check" />I checked them</button> : null}
      </div>
      {notes.length || off || !total ? <ul className="slcl" id="peScanNotes" style={{ margin: ui.sp('10px 0 0') }}>
        {!total ? <li>The bill’s total couldn’t be read. Compare the total yourself.</li> : off ? <li>The total here is ₹{inr2f(now)}, the bill says ₹{inr2f(total)}: ₹{inr2f(Math.abs(diff))} {diff > 0 ? 'more' : 'less'}. Check the quantities, rates, discounts and GST.</li> : null}
        {notes.map((x) => <li key={x}>{x}</li>)}
      </ul> : null}
    </div>
  );
}
