/**
 * Add item (#ai) — product or service. Same markup, checks and wording as the
 * prototype's renderAI / saveItem, plus (asked for by the owner):
 * - a Single / Variant switch next to Product / Service (always opens on Product, Single).
 *   Single: everything is in the item name, brand optional. Variant: a parent item
 *   (pick one or add one), a brand and a series that must be new for that parent and brand;
 * - "Assign code" fills the next free own code: the shop's prefix + 3–5 digits (JE001);
 * - a Select unit window: base unit, optional secondary unit and its conversion rate;
 * - adding a brand, category, unit, series or parent item opens a small popup;
 * - Parent item, Brand, Series and Category are searchable drop-downs (components/SearchSelect). Series lists
 *   only the chosen brand's series (Brands & Series plus those typed on its items); one this parent item
 *   already has with that brand is marked "already added": it can be chosen, but a red line under the field
 *   says so (with "Open that item") and Save refuses it. "+ Add series" saves it on the brand at once.
 * Saves through POST /api/items. Edit item (owner, Oct 2026) is the same window filled in with the item:
 * PATCH /api/items/:id, the Product / Service and Single / Variant switches and the opening stock can't be changed there (stock
 * changes go through Adjust stock), and Delete sits on the left of the footer as in the prototype's expense window.
 */
import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { UQC, uqcOf } from '@billing/shared';
import { api, ApiError } from '../../lib/api';
import { inr2f } from '../../lib/format';
import { useCur, useSettings } from '../../lib/settings';
import { today } from '../../lib/time';
import { Icon, RawIcon } from '../../components/Icon';
import { SearchSelect } from '../../components/SearchSelect';
import { useShell } from '../shell/store';
import { qfmt } from './ItemsPage';
import { useBatchView, useFeature, useItemFields, useItemOptions } from '../../lib/features';
import { Sw } from '../settings/model';
import { ui } from '../../styles/uiSize';

const GEAR = '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M19 5l-2 2M7 17l-2 2"/>';
const X = '<path d="M6 6l12 12M18 6L6 18"/>';

interface Unit { code: string; name: string }
interface Rate { unit: string; secondaryUnit: string; rate: string }
interface Brand { id: string; name: string }
interface Catalogue { units: Unit[]; categories: { name: string }[]; brands: Brand[]; groups: { name: string }[]; rates: Rate[] }
/** GET /brands/:id/series: taken = this parent item already has it with this brand (itemId = that item) */
interface BrandSeries { name: string; taken: boolean; itemId?: string }
const F0 = { name: '', group: '', hsn: '', unit: 'PCS', sec: '', rate: '', pu: '', ps: '', cat: '', code: '', brand: '', series: '', sale: '', mrp: '', saleTax: 'With tax', disc: '', whole: '', wholeQty: '', gst: '18', oq: '', op: '', od: '', min: '', loc: '', track: false, ob: '', om: '', oe: '' };
type Form = typeof F0;
const num = (x: string) => Number(String(x).replace(/,/g, ''));
const vname = (g: string, b: string, s: string) => `${g} · ${b}${s ? ' ' + s : ''}`;
const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();
/** 90.000 → 90, 2.500 → 2.5 */
const qty = (r: string) => String(Number(r));
/** Edit item: the Product / Service and Single / Variant switches are locked (the prototype's faded switch; its pointer would still be a hand) */
const LOCKED = { cursor: 'not-allowed' } as const;
/** a saved amount or quantity as the form shows it: 120.00 → 120, nothing for 0 */
const shown = (v: string | null | undefined) => (v && Number(v) ? String(Number(v)) : '');

/** The item Edit item opens with (GET /items/:id), and its opening stock if it has one. */
export interface EditItem {
  id: string; kind: 'goods' | 'service'; name: string; code: string; hsn: string; unit: string; secondaryUnit: string; unitRate: string | null; packUnit?: string; packSize?: string | null; /** it has stock movements, so its pack can't change */ hasStockHistory?: boolean;
  category: string; brand: string; group: string; series: string; gstRate: string; taxClass?: '' | 'exempt' | 'nongst'; sale: string; mrp: string; wholesale: string; wholesaleMinQty: string;
  minStock: string; location: string; opening: { qty: string; rate: string; date: string } | null; trackBatch?: boolean;
}
const formOf = (i: EditItem): Partial<Form> => ({
  name: i.name, group: i.group, hsn: i.hsn, unit: i.unit || 'PCS', sec: i.secondaryUnit, rate: i.secondaryUnit && i.unitRate ? qty(i.unitRate) : '', pu: i.packUnit ?? '', ps: i.packSize ? qty(i.packSize) : '', cat: i.category, code: i.code,
  brand: i.brand, series: i.series, sale: shown(i.sale), mrp: shown(i.mrp), gst: Number(i.gstRate) ? String(Number(i.gstRate)) : `0${i.taxClass ? ':' + i.taxClass : ''}`, whole: shown(i.wholesale), wholeQty: shown(i.wholesaleMinQty),
  oq: shown(i.opening?.qty), op: shown(i.opening?.rate), od: i.opening?.date ?? '', min: shown(i.minStock), loc: i.location, track: !!i.trackBatch,
});

type Pop = 'brand' | 'cat' | 'group' | 'unit' | 'series' | null;
/** Select unit window: base, secondary ('' = None) and the chosen rate ('new' = typed in, else a saved rate). */
interface UnitWin { base: string; sec: string; pick: string; typed: string; err: string; addFor: 'base' | 'sec' | 'pack'; /** Settings › Items › MRP and Pack */ on: boolean; pack: string; size: string }

/**
 * onOpenItem: "Open that item" for a variant that already exists (Items page: its detail screen). Without it
 * (a bill being made) the button reads "Use that item" and hands the existing item to onSaved instead.
 * edit: Edit item for this item; onDelete: its Delete button (the Items page asks and deletes).
 */
export function AddItemDialog({ open, onClose, onSaved, onOpenItem, edit, start, onDelete }: { open: boolean; /** a new item starts with these (an item read from a bill) */ start?: { name: string; hsn: string; unit?: string; gst?: string }; onClose: () => void; onSaved: (id: string, svc: boolean, group?: string) => void; onOpenItem?: (id: string) => void; edit?: EditItem | null; onDelete?: () => void }) {
  const cur = useCur();
  const settings = useSettings().data;
  const qc = useQueryClient();
  const { showToast } = useShell();
  const cat = useQuery({ queryKey: ['catalogue'], queryFn: () => api<Catalogue>('/catalogue'), enabled: open });
  const [svc, setSvc] = useState(false);
  const [vary, setVary] = useState(false);
  const [tab, setTab] = useState<'price' | 'stock'>('price');
  const [f, setF] = useState<Form>({ ...F0, od: today() });
  const batchOn = useFeature('batch_no');
  const bv = useBatchView();
  const defaultUnit = useItemOptions().defaultUnit ?? F0.unit;
  // Settings › Items: a box turned off is hidden, and an edited item keeps what it has
  const show = useItemFields();
  const canVary = show.brand && show.series;
  useEffect(() => { if (!edit && !canVary && vary) setVary(false); }, [edit, canVary, vary]);
  const packOn = useFeature('pack_loose');
  const [err, setErr] = useState<Record<string, string>>({});
  const [pop, setPop] = useState<Pop>(null);
  /** what was typed in the drop-down when its "+ Add" row was picked: the popup starts with it */
  const [popText, setPopText] = useState('');
  const [uw, setUw] = useState<UnitWin | null>(null);
  const [extraBrands, setExtraBrands] = useState<Brand[]>([]);
  const [extraCats, setExtraCats] = useState<string[]>([]);
  const [extraGroups, setExtraGroups] = useState<string[]>([]);
  const [extraUnits, setExtraUnits] = useState<Unit[]>([]);
  const [busy, setBusy] = useState(false);
  const nameRef = useRef<HTMLInputElement>(null);
  // Escape closes the top-most window first
  const top = useRef({ pop, uw: !!uw });
  top.current = { pop, uw: !!uw };

  /** Fresh form. "Save & new" on a variant keeps the parent, brand and shared details. */
  const reset = (keep?: Partial<Form>) => {
    setTab('price'); setErr({}); setPop(null); setUw(null);
    setF({ ...F0, unit: defaultUnit, od: today(), ...keep });
  };
  useEffect(() => {
    if (!open) return;
    setSvc(edit?.kind === 'service'); setVary(!!edit?.group);
    reset(edit ? formOf(edit) : start);
    setTimeout(() => nameRef.current?.focus(), 0);
    const esc = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      if (top.current.pop) setPop(null);
      else if (top.current.uw) setUw(null);
      else onClose();
    };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const set = (k: keyof Form) => (e: { target: { value: string } }) => setF((x) => ({ ...x, [k]: e.target.value }));
  const E = (k: string) => (err[k] ? <div className="aperr">{err[k]}</div> : null);
  const bad = (k: string) => (err[k] ? 'bad' : '');
  const units = [...(cat.data?.units ?? ['PCS', 'BOX', 'KG', 'MTR', 'COIL', 'BAG', 'LTR', 'NOS', 'SET', 'PAIR'].map((code) => ({ code, name: '' }))), ...extraUnits.filter((u) => !cat.data?.units.some((x) => x.code === u.code))];
  const uLabel = (code: string) => { const u = units.find((x) => x.code === code); return u?.name ? `${u.code} (${u.name})` : code; };
  const cats = [...(cat.data?.categories.map((c) => c.name) ?? []), ...extraCats.filter((c) => !cat.data?.categories.some((x) => x.name === c))];
  const brandRows = [...(cat.data?.brands ?? []), ...extraBrands];
  const brands = [...new Set(brandRows.map((b) => b.name))].sort((a, b) => a.localeCompare(b));
  const brandId = brandRows.find((b) => b.name === f.brand)?.id;
  const seriesQ = useQuery({
    queryKey: ['brand-series-of', brandId, f.group],
    queryFn: () => api<BrandSeries[]>(`/brands/${brandId}/series?group=${encodeURIComponent(f.group)}`),
    enabled: open && vary && !!brandId,
  });
  const seriesList = brandId ? (seriesQ.data ?? []) : [];
  /** the chosen series is already a variant of this parent item with this brand */
  const dup = vary && f.series ? seriesList.find((x) => x.taken && x.itemId !== edit?.id && same(x.name, f.series)) : undefined;
  const dupText = dup ? `${f.group} ${f.brand} ${dup.name} is already added.` : '';
  const groups = [...new Set([...(cat.data?.groups.map((g) => g.name) ?? []), ...extraGroups])].sort((a, b) => a.localeCompare(b));
  const gstList = (settings?.taxes ?? []).filter((t) => t.kind === 'GST');
  const pre = cur('₹') ? 'pre2' : 'pre2 ncur';
  const s = parseFloat(f.sale), p = parseFloat(f.op);
  const gstSel = (
    <label className="apf needs-gst">GST rate<select className="fi" data-f="gst" value={f.gst} onChange={set('gst')}>
      {gstList.map((t) => <option key={t.id} value={String(Number(t.rate))}>{t.name}{t.isOld ? ' (older rate)' : ''}</option>)}
      <option value="0:exempt">Exempt</option><option value="0:nongst">Non-GST</option>
    </select></label>
  );

  /** Fills in the next free own code, e.g. JE001 (prefix from Settings › Items). */
  async function assignCode() {
    try {
      const r = await api<{ code: string }>('/items/next-code');
      setF((x) => ({ ...x, code: r.code }));
      setErr(({ code: _, ...x }) => x);
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : 'Could not get the next item code.');
    }
  }

  async function save(again: boolean) {
    const er: Record<string, string> = {};
    const series = f.series.trim(), code = f.code.trim();
    // an edited variant keeps its own name until its parent, brand or series changes (imported names differ)
    const name = vary ? (edit && f.group === edit.group && f.brand === edit.brand && series === edit.series ? edit.name : vname(f.group, f.brand, series)) : f.name.trim();
    if (vary) {
      if (!f.group) er.name = 'Choose the parent item.';
      if (!f.brand) er.brand = 'Choose a brand.';
      if (!series) er.series = 'Choose or add a series.';
      else if (dup) er.series = dupText;
    } else if (!name) er.name = svc ? 'Enter the service name.' : 'Enter the item name.';
    if (f.hsn && !/^\d{4,8}$/.test(f.hsn)) er.hsn = 'HSN/SAC is 4 to 8 digits.';
    if (f.sale && Number.isNaN(num(f.sale))) er.sale = 'Enter a number.';
    else if (f.mrp && num(f.sale) > num(f.mrp)) er.sale = `Sale price can’t be above MRP (${cur('₹')}${inr2f(num(f.mrp))}).`;
    if (f.oq && Number.isNaN(num(f.oq))) er.oq = 'Enter a number.';
    setErr(er);
    if (Object.keys(er).length) {
      if (er.oq) setTab('stock');
      else if (er.sale) setTab('price');
      return;
    }
    const body = {
      name, kind: svc ? 'service' : 'goods', code, hsn: f.hsn, unit: f.unit, secondaryUnit: f.sec, unitRate: f.sec ? f.rate : null, category: f.cat,
      brand: svc ? '' : f.brand, series: vary ? series : '', ...(vary ? { group: f.group } : {}),
      gstRate: Number(f.gst.split(':')[0]) || 0, taxClass: (f.gst.split(':')[1] ?? '') as '' | 'exempt' | 'nongst', sale: f.sale || null, mrp: f.mrp || null, wholesale: svc ? null : f.whole || null,
      wholesaleMinQty: svc ? null : f.wholeQty || null, minStock: svc ? null : f.min || null, location: svc ? '' : f.loc,
      ...(!edit && !svc && f.oq && num(f.oq) ? { openingQty: f.oq, openingRate: f.op || null, openingDate: f.od || today() } : {}),
      ...(batchOn && !svc ? { trackBatch: f.track } : {}),
      ...(packOn && !svc ? { packUnit: f.pu, packSize: f.pu ? f.ps : null } : {}),
      ...(batchOn && !svc && !edit && f.track && f.ob.trim() ? { openingBatchNo: f.ob.trim(), openingMfg: f.om, openingExpiry: f.oe } : {}),
    };
    setBusy(true);
    try {
      if (edit) {
        const it = await api<{ id: string; name: string }>(`/items/${edit.id}`, { method: 'PATCH', body });
        await Promise.all(['items', 'item', 'catalogue', 'brand-series-of'].map((k) => qc.invalidateQueries({ queryKey: [k] })));
        showToast(`${it.name} saved`, 'ok');
        return onSaved(it.id, svc, vary ? f.group : undefined);
      }
      const it = await api<{ id: string; name: string; stock: string | null; unit: string }>('/items', { body });
      await qc.invalidateQueries({ queryKey: ['items'] });
      await qc.invalidateQueries({ queryKey: ['catalogue'] });
      if (vary) await qc.invalidateQueries({ queryKey: ['brand-series-of'] });
      showToast(`${it.name} added${it.stock && num(it.stock) ? ` with ${qfmt(it.stock)} ${it.unit} in stock` : ''}`);
      if (again) {
        reset(vary ? { group: f.group, brand: f.brand, hsn: f.hsn, unit: f.unit, sec: f.sec, rate: f.rate, cat: f.cat, gst: f.gst } : { unit: f.unit, gst: f.gst });
        nameRef.current?.focus();
      } else onSaved(it.id, svc, vary ? f.group : undefined);
    } catch (e) {
      if (e instanceof ApiError) setErr({ [/series/i.test(e.message) ? 'series' : /unit/i.test(e.message) ? 'unit' : /code/i.test(e.message) ? 'code' : 'name']: e.message });
      else showToast('Could not save the item.');
    } finally {
      setBusy(false);
    }
  }

  /** Create in a popup: brand / category / unit / series are saved at once; a new parent item is saved with its first variant. */
  async function create(kind: Exclude<Pop, null>, name: string, short = '', uqc = ''): Promise<string | void> {
    if (kind === 'group') {
      const n = name.replace(/\s+/g, ' ');
      const hit = groups.find((g) => same(g, n));
      if (!hit) setExtraGroups((x) => [...x, n]);
      setF((x) => ({ ...x, group: hit ?? n }));
      setErr(({ name: _, ...x }) => x);
      setPop(null);
      showToast(hit ? `“${hit}” is already a parent item — picked it` : `Parent item “${n}” will be added when you save`);
      return;
    }
    try {
      if (kind === 'series') {
        // the chosen brand's series, added the same way as on Items › Brands & Series (same duplicate rules)
        const n = name.replace(/\s+/g, ' ');
        const hit = seriesList.find((x) => same(x.name, n));
        if (!hit) {
          await api('/brand-series', { body: { brandId, name: n } });
          await Promise.all(['brand-series-of', 'brand-series', 'brands'].map((k) => qc.invalidateQueries({ queryKey: [k] })));
        }
        setF((x) => ({ ...x, series: hit?.name ?? n }));
        setErr(({ series: _, ...x }) => x);
        setPop(null);
        showToast(hit ? `“${hit.name}” is already a ${f.brand} series — picked it` : `Series “${n}” added to ${f.brand}`);
        return;
      }
      if (kind === 'unit') {
        const u = await api<Unit>('/catalogue/units', { body: { code: short, name, uqc } });
        setExtraUnits((x) => [...x, u]);
        setUw((w) => (w ? { ...w, [w.addFor]: u.code, ...(w.addFor === 'base' && w.sec === u.code ? { sec: '' } : {}), pick: 'new', err: '' } : w));
        showToast(`Unit “${u.code}” added`);
      } else {
        const made = await api<Brand>(kind === 'brand' ? '/catalogue/brands' : '/catalogue/categories', { body: { name } });
        if (kind === 'brand') { setExtraBrands((x) => [...x, made]); setF((x) => ({ ...x, brand: name, series: '' })); setErr(({ brand: _, ...x }) => x); }
        else { setExtraCats((x) => [...x, name]); setF((x) => ({ ...x, cat: name })); }
        showToast(`${kind === 'brand' ? 'Brand' : 'Category'} “${name}” added`);
      }
      setPop(null);
    } catch (e) {
      return e instanceof ApiError ? e.message : 'Could not add it.';
    }
  }

  const addNew = (kind: Exclude<Pop, null>, typed: string) => { setPopText(typed); setPop(kind); };

  const unitText = f.pu ? `1 ${f.pu} = ${qty(f.ps)} ${f.unit}` : f.sec ? `${f.unit} · 1 ${f.unit} = ${qty(f.rate)} ${f.sec}` : uLabel(f.unit);
  const openUnits = () => setUw({ base: f.unit, sec: f.sec, pick: 'new', typed: f.sec ? qty(f.rate) : '', err: '', addFor: 'base', on: !!f.pu, pack: f.pu, size: f.ps });
  const saved = uw && uw.sec ? (cat.data?.rates ?? []).filter((r) => r.unit === uw.base && r.secondaryUnit === uw.sec) : [];
  function saveUnits() {
    if (!uw) return;
    // Settings › Items › MRP and Pack: only an item with no stock history can change it (owner, 2 Nov 2026)
    const packChanged = uw.on !== !!f.pu || (uw.on && (uw.pack !== f.pu || num(uw.size) !== num(f.ps) || uw.base !== f.unit));
    if (packChanged && edit?.hasStockHistory) return setUw({ ...uw, err: 'This item already has stock history, so its unit can’t change. Make a new item with pack and loose, and move the stock with an adjustment on each.' });
    if (uw.on) {
      if (!uw.pack) return setUw({ ...uw, err: 'Choose the pack unit.' });
      if (uw.pack === uw.base) return setUw({ ...uw, err: 'The pack unit and the loose unit must be different.' });
      if (!(num(uw.size) > 1)) return setUw({ ...uw, err: `Enter how many ${uw.base} are in 1 ${uw.pack}: more than 1.` });
      setF((x) => ({ ...x, unit: uw.base, sec: '', rate: '', pu: uw.pack, ps: uw.size.trim() }));
      setErr(({ unit: _, ...x }) => x);
      return setUw(null);
    }
    if (uw.sec && uw.sec === uw.base) return setUw({ ...uw, err: 'The secondary unit must be different from the base unit.' });
    const rate = uw.pick === 'new' ? uw.typed.trim() : uw.pick;
    if (uw.sec && !(num(rate) > 0)) return setUw({ ...uw, err: `Enter how many ${uw.sec} make 1 ${uw.base}.` });
    setF((x) => ({ ...x, unit: uw.base, sec: uw.sec, rate: uw.sec ? rate : '', pu: '', ps: '' }));
    setErr(({ unit: _, ...x }) => x);
    setUw(null);
  }

  return (
    <>
      <div className="ov c" id="ai" hidden={!open} onClick={(e) => { e.stopPropagation(); if ((e.target as HTMLElement).id === 'ai') onClose(); }}>
        <div className="mdl apm" role="dialog" aria-modal="true" aria-labelledby="aiT">
          <div className="aphd">
            <h3 id="aiT" style={{ flex: 'none' }}>{edit ? 'Edit item' : 'Add item'}</h3>
            <div className="aisw" id="aiTypeSw">
              <span className={svc ? '' : 'on'}>Product</span>
              <label className="tgs" style={{ margin: 0 }}><input type="checkbox" id="aiSvc" checked={svc} disabled={!!edit} style={edit ? LOCKED : undefined} aria-label="Service item" onChange={(e) => { const v = e.target.checked; setSvc(v); if (v) { setVary(false); setTab('price'); } }} /><i></i></label>
              <span className={svc ? 'on' : ''}>Service</span>
            </div>
            {!svc && canVary && (
              <div className="aisw" id="aiVarSw">
                <span className={vary ? '' : 'on'}>Single</span>
                <label className="tgs" style={{ margin: 0 }}><input type="checkbox" id="aiVar" checked={vary} disabled={!!edit} style={edit ? LOCKED : undefined} aria-label="Variant item" onChange={(e) => { setVary(e.target.checked); setErr({}); }} /><i></i></label>
                <span className={vary ? 'on' : ''}>Variant</span>
              </div>
            )}
            <span style={{ flex: 1 }}></span>
            <button className="ib" type="button" data-soon="Item settings" aria-label="Item settings" title="Item settings" onClick={() => showToast('Item settings screen is coming next')}><RawIcon d={GEAR} /></button>
            <button className="ib" type="button" id="aiClose" aria-label="Close" onClick={onClose}><RawIcon d={X} /></button>
          </div>
          <div className="apbody" id="aiBody">
            <div className="aitop">
              <div className="aifields">
                {vary ? (
                  <label className="apf" style={{ gridColumn: 'span 2' }}>Parent item <span className="req">*</span><SearchSelect id="aiName" dataF="group" className={bad('name')} inputRef={nameRef} value={f.group} options={groups.map((g) => ({ value: g }))} placeholder="Choose parent item" add="+ Add new parent item" onAdd={(t) => addNew('group', t)} onChange={(v) => { setF((x) => ({ ...x, group: v })); setErr(({ name: _, ...x }) => x); }} />{E('name')}</label>
                ) : (
                  <label className="apf" style={{ gridColumn: 'span 2' }}>{svc ? 'Service name' : 'Item name'} <span className="req">*</span><input className={`fi ${bad('name')}`} id="aiName" data-f="name" value={f.name} onChange={set('name')} placeholder={svc ? 'e.g. Home delivery' : 'e.g. Steel bottle 1 L'} autoComplete="off" role="combobox" aria-autocomplete="list" aria-controls="aiSug" aria-expanded={false} ref={nameRef} />{E('name')}<div className="aisug" id="aiSug" hidden role="listbox"></div></label>
                )}
                <label className="apf needs-gst">{svc ? 'SAC' : 'HSN'} code<input className={`fi ${bad('hsn')}`} data-f="hsn" value={f.hsn} onChange={set('hsn')} placeholder={svc ? '995461' : '8536'} inputMode="numeric" maxLength={8} />{E('hsn')}</label>
                <label className="apf">Unit<button type="button" className={`fi ${bad('unit')}`} id="aiUnit" style={{ textAlign: 'left' }} onClick={openUnits}>{unitText}</button>{E('unit')}</label>
                {show.category && <label className="apf">Category<SearchSelect id="aiCat" dataF="cat" value={f.cat} options={cats.map((c) => ({ value: c }))} placeholder="No category" empty="No category" add="+ Add category" onAdd={(t) => addNew('cat', t)} onChange={(v) => setF((x) => ({ ...x, cat: v }))} /></label>}
                <label className="apf">Item code<span className="aicode"><input className={`fi ${bad('code')}`} data-f="code" id="aiCode" value={f.code} onChange={set('code')} placeholder="Maker's code" autoComplete="off" /><button type="button" className="btn sm" id="aiGen" onClick={assignCode}>Assign code</button></span>{E('code')}</label>
                {!svc && show.brand && <label className="apf">Brand{vary && <> <span className="req">*</span></>}<SearchSelect id="aiBrandSel" dataF="brand" className={bad('brand')} value={f.brand} options={brands.map((b) => ({ value: b }))} placeholder={vary ? 'Choose brand' : 'No brand'} empty={vary ? undefined : 'No brand'} add="+ Add new brand" onAdd={(t) => addNew('brand', t)} onChange={(v) => { setF((x) => (v === x.brand ? x : { ...x, brand: v, series: '' })); setErr(({ brand: _, ...x }) => x); }} />{E('brand')}</label>}
                {vary && show.series && <label className="apf">Series / model <span className="req">*</span><SearchSelect id="aiSeries" dataF="series" className={bad('series')} value={f.series} disabled={!f.brand} options={seriesList.map((x) => ({ value: x.name, note: x.taken ? 'already added' : undefined }))} placeholder={f.brand ? 'Choose series' : 'Choose a brand first'} add="+ Add series" onAdd={(t) => addNew('series', t)} onChange={(v) => { setF((x) => ({ ...x, series: v })); setErr(({ series: _, ...x }) => x); }} />{dup ? (
                  <div className="aperr" id="aiSeriesDup">{dupText} <button type="button" className="btn sm" id="aiOpenDup" onClick={() => (onOpenItem ? onOpenItem(dup.itemId!) : onSaved(dup.itemId!, false, f.group))}>{onOpenItem ? 'Open that item' : 'Use that item'}</button></div>
                ) : E('series')}</label>}
              </div>
              <label className="aiimg" htmlFor="aiFile" title="Add item image"><Icon name="cam" /><span>Add image</span><small>JPG or PNG</small><input type="file" id="aiFile" accept="image/*" onChange={() => showToast('Item photos come with file storage')} /></label>
            </div>
            <div className="aptabs" role="tablist">
              <button type="button" className={tab === 'price' ? 'on' : ''} data-aitab="price" onClick={() => setTab('price')}>Pricing</button>
              {!svc && <button type="button" className={tab === 'stock' ? 'on' : ''} data-aitab="stock" onClick={() => setTab('stock')}>Stock</button>}
            </div>
            <div className="appane" hidden={tab !== 'price'}>
              <div className="aiprice">
                <div className="aibox">
                  <b className="aph">Sale price</b>
                  <div className="two">
                    <label className="apf">Sale price<span className={pre}><span>{cur('₹')}</span><input className={`fi ${bad('sale')}`} data-f="sale" id="aiSale" value={f.sale} onChange={set('sale')} inputMode="decimal" placeholder="0.00" /></span>{E('sale')}</label>
                    <label className="apf">{bv.word('mrp', 'MRP')}<span className={pre}><span>{cur('₹')}</span><input className="fi" data-f="mrp" id="aiMrp" value={f.mrp} onChange={set('mrp')} inputMode="decimal" placeholder="Optional" /></span></label>
                  </div>
                  <div className="two">
                    <label className="apf needs-gst">Price is<select className="fi" data-f="saleTax" value={f.saleTax} onChange={set('saleTax')}><option>With tax</option><option>Without tax</option></select></label>
                    <label className="apf">Discount on sale (%)<input className="fi" data-f="disc" value={f.disc} onChange={set('disc')} inputMode="decimal" placeholder="0" /></label>
                  </div>
                  {!svc && (
                    <div className="two">
                      <label className="apf">Wholesale price<span className={pre}><span>{cur('₹')}</span><input className="fi" data-f="whole" value={f.whole} onChange={set('whole')} inputMode="decimal" placeholder="Optional" /></span></label>
                      <label className="apf">Min. wholesale qty<input className="fi" data-f="wholeQty" value={f.wholeQty} onChange={set('wholeQty')} inputMode="numeric" placeholder="e.g. 10" /></label>
                    </div>
                  )}
                </div>
                {/* no Purchase price box (owner, Oct 2026): the purchase price is automatic, from the opening stock's rate and later the newest purchase bill */}
                <div className="aibox">
                  <div className="needs-gst"><b className="aph" style={{ marginTop: 0 }}>Tax</b>{gstSel}</div>
                  <div className="aimargin" id="aiMargin">{s > 0 && p > 0 && <>Margin per unit: <b className={s - p >= 0 ? 'pos' : 'neg'}>{inr2f(s - p)}</b> ({Math.round(((s - p) / p) * 100)}%)</>}</div>
                </div>
              </div>
            </div>
            <div className="appane" hidden={tab !== 'stock'}>
              <div className="aiprice">
                <div className="aibox">
                  {batchOn && (
                    <div className="tgl" id="aiTrack" style={{ margin: ui.sp('0 0 14px') }}><div className="tx" style={{ flex: 1 }}><b>{bv.exp ? 'Track batch and expiry' : 'Track batch'}</b><small>{bv.exp ? 'Ask for batch no. and expiry on purchases, and pick the earliest expiry first on sales.' : 'Ask for batch no. on purchases, and pick the oldest batch first on sales.'}</small></div><Sw id="aiTrackSw" on={f.track} label="Track batch and expiry" onChange={(v) => setF((x) => ({ ...x, track: v }))} /></div>
                  )}
                  <b className="aph">Opening stock</b>
                  <div className="two">
                    <label className="apf">Opening quantity{f.pu ? ` (${f.unit})` : ''}<input className={`fi ${bad('oq')}`} data-f="oq" value={f.oq} onChange={set('oq')} disabled={!!edit} inputMode="decimal" placeholder="0" />{E('oq')}</label>
                    <label className="apf">{f.pu ? `At price / ${f.pu}` : 'At price / unit'}<span className={pre}><span>{cur('₹')}</span><input className="fi" data-f="op" value={f.op} onChange={set('op')} disabled={!!edit} inputMode="decimal" placeholder="Purchase price" /></span></label>
                  </div>
                  <label className="apf">As of date<input className="fi" type="date" data-f="od" value={f.od} onChange={set('od')} disabled={!!edit} />{edit && <small className="aphint">Opening stock can’t be changed here. Use Adjust stock.</small>}</label>
                  {batchOn && f.track && !edit && (
                    <div className="two">
                      <label className="apf">{bv.word('batch', 'Batch no.')}<input className="fi" data-f="ob" value={f.ob} onChange={set('ob')} placeholder="Blank = No batch" autoComplete="off" /></label>
                      {bv.exp ? <label className="apf">{bv.word('exp', 'Expiry')}<input className="fi" data-f="oe" value={f.oe} onChange={set('oe')} placeholder={bv.hint('expiry')} autoComplete="off" /></label> : null}
                    </div>
                  )}
                </div>
                <div className="aibox">
                  <b className="aph">Stock alerts</b>
                  <label className="apf">Minimum stock to maintain{f.pu ? ` (${f.unit})` : ''}<input className="fi" data-f="min" value={f.min} onChange={set('min')} inputMode="decimal" placeholder="e.g. 20" /><small className="aphint">You’ll see a low-stock alert when stock falls below this.</small></label>
                  {show.location && <label className="apf">{bv.word('location', 'Location')}<input className="fi" data-f="loc" value={f.loc} onChange={set('loc')} placeholder="e.g. Rack A1 or Godown" autoComplete="off" /></label>}
                </div>
              </div>
            </div>
          </div>
          <div className="apft">
            {edit ? (
              <><button className="btn dz" type="button" id="aiDel" disabled={busy} onClick={onDelete}>Delete</button><span style={{ flex: 1 }}></span></>
            ) : <button className="btn" type="button" id="aiSaveNew" disabled={busy} onClick={() => save(true)}>Save &amp; new</button>}
            <button className="btn p" type="button" id="aiSave" disabled={busy} onClick={() => save(false)}>Save</button>
          </div>
        </div>
      </div>

      {/* Select unit: base unit, secondary unit and conversion rate */}
      <div className="ov c" id="aiUnits" hidden={!open || !uw} onClick={(e) => { e.stopPropagation(); if (e.target === e.currentTarget) setUw(null); }}>
        {uw && (
          <div className="mdl" role="dialog" aria-modal="true" aria-labelledby="aiUnitsT">
            <div className="dh" style={{ marginBottom: ui.sp(14) }}><h3 id="aiUnitsT" style={{ margin: 0, fontSize: ui.fs(18) }}>Select unit</h3><button className="ib" type="button" aria-label="Close" onClick={() => setUw(null)}><RawIcon d={X} /></button></div>
            {packOn && !svc ? (
              <div style={{ display: 'flex', gap: ui.sp(12), alignItems: 'flex-start', marginBottom: ui.sp(12) }}>
                <div style={{ flex: 1 }}><b style={{ display: 'block', fontSize: ui.fs(15) }}>Sell in pack and loose</b><small className="mu" style={{ fontSize: ui.fs(13) }}>Stock is counted in the loose unit, so every tablet is exact.</small></div>
                <label className="tgs" style={{ margin: 0 }}><input type="checkbox" id="aiUPack" checked={uw.on} aria-label="Sell in pack and loose" onChange={(e) => setUw({ ...uw, on: e.target.checked, sec: '', err: '' })} /><i></i></label>
              </div>
            ) : null}
            {uw.on ? (
              <>
                <div className="two">
                  <label className="fl" htmlFor="aiUPackU">Pack unit<select className="fi" id="aiUPackU" value={uw.pack} onChange={(e) => (e.target.value === '__new' ? (setUw({ ...uw, addFor: 'pack' }), setPop('unit')) : setUw({ ...uw, pack: e.target.value, err: '' }))}>
                    <option value="">Choose</option>{units.filter((u) => u.code !== uw.base).map((u) => <option key={u.code} value={u.code}>{uLabel(u.code)}</option>)}<option value="__new">+ Add new unit</option></select></label>
                  <label className="fl" htmlFor="aiUBase">Loose unit<select className="fi" id="aiUBase" value={uw.base} onChange={(e) => (e.target.value === '__new' ? (setUw({ ...uw, addFor: 'base' }), setPop('unit')) : setUw({ ...uw, base: e.target.value, err: '' }))}>
                    {units.map((u) => <option key={u.code} value={u.code}>{uLabel(u.code)}</option>)}<option value="__new">+ Add new unit</option></select></label>
                </div>
                <b className="aph">How many in a pack</b>
                <label className="cb2">1 {uw.pack || 'pack'} =<input className="fi" id="aiUSize" style={{ width: 90, height: ui.h(42), margin: 0 }} value={uw.size} inputMode="decimal" onChange={(e) => setUw({ ...uw, size: e.target.value.replace(/[^\d.]/g, ''), err: '' })} />{uw.base}</label>
                <small className="mu" style={{ display: 'block', fontSize: ui.fs(13), marginTop: ui.sp(8) }}>Prices and MRP are per {uw.pack || 'pack'}. The price of 1 {uw.base} is worked out from it.</small>
              </>
            ) : <>
            <div className="two">
              <label className="fl" htmlFor="aiUBase">Base unit<select className="fi" id="aiUBase" value={uw.base} onChange={(e) => (e.target.value === '__new' ? (setUw({ ...uw, addFor: 'base' }), setPop('unit')) : setUw({ ...uw, base: e.target.value, sec: uw.sec === e.target.value ? '' : uw.sec, pick: 'new', err: '' }))}>
                {units.map((u) => <option key={u.code} value={u.code}>{uLabel(u.code)}</option>)}<option value="__new">+ Add new unit</option></select></label>
              <label className="fl" htmlFor="aiUSec">Secondary unit<select className="fi" id="aiUSec" value={uw.sec} onChange={(e) => (e.target.value === '__new' ? (setUw({ ...uw, addFor: 'sec' }), setPop('unit')) : setUw({ ...uw, sec: e.target.value, pick: 'new', err: '' }))}>
                <option value="">None</option>{units.filter((u) => u.code !== uw.base).map((u) => <option key={u.code} value={u.code}>{uLabel(u.code)}</option>)}<option value="__new">+ Add new unit</option></select></label>
            </div>
            {uw.sec && (
              <>
                <b className="aph">Conversion rates</b>
                <label className="cb2"><input type="radio" name="aiRate" checked={uw.pick === 'new'} onChange={() => setUw({ ...uw, pick: 'new', err: '' })} />1 {uw.base} =<input className="fi" id="aiURate" style={{ width: 90, height: ui.h(42), margin: 0 }} value={uw.typed} inputMode="decimal" placeholder="0" aria-label={`${uw.sec} in 1 ${uw.base}`} onFocus={() => setUw({ ...uw, pick: 'new' })} onChange={(e) => setUw({ ...uw, typed: e.target.value, pick: 'new', err: '' })} />{uw.sec}</label>
                {saved.map((r) => (
                  <label className="cb2" key={r.rate}><input type="radio" name="aiRate" checked={uw.pick === r.rate} onChange={() => setUw({ ...uw, pick: r.rate, err: '' })} />1 {uw.base} = {qty(r.rate)} {uw.sec}</label>
                ))}
              </>
            )}
            </>}
            <div className="msg bad" role="alert" style={{ marginTop: ui.sp(8) }}>{uw.err}</div>
            <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end' }}><button className="btn p" type="button" id="aiUSave" onClick={saveUnits}>Save</button></div>
          </div>
        )}
      </div>

      <AddPopup kind="group" open={open && pop === 'group'} initial={popText} title="Add parent item" label="Parent item name" ph="e.g., Steel bottle" onClose={() => setPop(null)} onCreate={create} />
      <AddPopup kind="brand" open={open && pop === 'brand'} initial={popText} title="Add brand" label="Brand name" ph="e.g., Tata" onClose={() => setPop(null)} onCreate={create} />
      <AddPopup kind="series" open={open && pop === 'series'} initial={popText} title={`Add series to ${f.brand}`} label="Series name" ph="e.g., Gold" onClose={() => setPop(null)} onCreate={create} />
      <AddPopup kind="cat" open={open && pop === 'cat'} initial={popText} title="Add category" label="Category name" ph="e.g., Grocery" onClose={() => setPop(null)} onCreate={create} />
      <AddPopup kind="unit" open={open && pop === 'unit'} title="Add unit" label="Unit name" ph="e.g., Dozen" onClose={() => setPop(null)} onCreate={create} />
    </>
  );
}

/** Small "add new" popup in the middle of the screen: title, a name (and a short name for units), × and Create. Starts with what was typed in the drop-down. */
function AddPopup({ kind, open, initial = '', title, label, ph, onClose, onCreate }: {
  kind: Exclude<Pop, null>; open: boolean; initial?: string; title: string; label: string; ph: string; onClose: () => void;
  onCreate: (kind: Exclude<Pop, null>, name: string, short?: string, uqc?: string) => Promise<string | void>;
}) {
  const [name, setName] = useState('');
  const [short, setShort] = useState('');
  /** the GST portal's unit; follows the short name until picked */
  const [uqc, setUqc] = useState<string | null>(null);
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  const ref = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (!open) return;
    setName(initial); setShort(''); setUqc(null); setErr('');
    setTimeout(() => ref.current?.focus(), 0);
  }, [open]);
  const id = `aiAdd_${kind}`;
  async function go() {
    const n = name.trim(), c = short.trim().toUpperCase();
    if (!n) { setErr(`Enter the ${label.toLowerCase()}.`); return ref.current?.focus(); }
    if (kind === 'unit' && !/^[A-Z0-9]{1,20}$/.test(c)) return setErr('Enter a short name: letters or numbers only, e.g. DZN.');
    setBusy(true);
    const m = await onCreate(kind, n, c, kind === 'unit' ? uqc ?? '' : undefined);
    setBusy(false);
    if (m) setErr(m);
  }
  const enter = (e: React.KeyboardEvent) => e.key === 'Enter' && void go();
  return (
    <div className="ov c" id={id} hidden={!open} onClick={(e) => { e.stopPropagation(); if (e.target === e.currentTarget) onClose(); }}>
      <div className="mdl" role="dialog" aria-modal="true" aria-labelledby={id + 'T'}>
        <div className="dh" style={{ marginBottom: ui.sp(14) }}><h3 id={id + 'T'} style={{ margin: 0, fontSize: ui.fs(18) }}>{title}</h3><button className="ib" type="button" aria-label="Close" onClick={onClose}><RawIcon d={X} /></button></div>
        <label className="fl" htmlFor={id + 'N'}>{label}<input className="fi" id={id + 'N'} ref={ref} value={name} placeholder={ph} autoComplete="off" onChange={(e) => { setName(e.target.value); setErr(''); }} onKeyDown={enter} /></label>
        {kind === 'unit' && <label className="fl" htmlFor={id + 'S'}>Short name<input className="fi mono" id={id + 'S'} value={short} placeholder="e.g., DZN" maxLength={20} autoComplete="off" onChange={(e) => { setShort(e.target.value.toUpperCase()); setErr(''); }} onKeyDown={enter} /></label>}
        {kind === 'unit' && <label className="fl needs-gst" htmlFor={id + 'U'}>GST unit<select className="fi" id={id + 'U'} value={uqc ?? uqcOf(short)} onChange={(e) => setUqc(e.target.value)}><option value="">Choose</option>{UQC.map(([c, n]) => <option value={c} key={c}>{c} · {n}</option>)}</select></label>}
        <div className="msg bad" role="alert">{err}</div>
        <div style={{ display: 'flex', gap: ui.sp(10), justifyContent: 'flex-end' }}><button className="btn p" type="button" id={id + 'Go'} disabled={busy} onClick={() => void go()}>Create</button></div>
      </div>
    </div>
  );
}
