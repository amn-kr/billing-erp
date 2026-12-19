/**
 * The pieces every Settings tab is built from (owner, 19 Dec 2026, "Design 2"): small cards side by side, one
 * setting per line, and its explanation behind an (i) button. Sizes are in settings.css.
 */
import { useState, type ReactNode } from 'react';
import { Icon } from '../../components/Icon';
import { Sw, useSetTab } from './model';

export const Col = ({ children }: { children: ReactNode }) => <div className="st-col">{children}</div>;

/** A setting's name; `help` opens under it with the (i) button, `note` always shows. */
export function Name({ t, help, note, tag, title }: { t: string; help?: ReactNode; note?: ReactNode; tag?: ReactNode; title?: boolean }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="st-nm">
      {title ? <h2>{t}</h2> : <b>{t}</b>}
      {help ? <button type="button" className="st-help" aria-label={`About ${t}`} aria-expanded={open} onClick={() => setOpen(!open)}><Icon name="info" /></button> : null}
      {tag ? <> {tag}</> : null}
      {note ? <small>{note}</small> : null}
      {open ? <small>{help}</small> : null}
    </div>
  );
}

/** One card; the search puts a ring around it. */
export function Card({ id, title, help, act, children }: { id: string; title: string; help?: ReactNode; act?: ReactNode; children: ReactNode }) {
  const hl = useSetTab((s) => s.hl === id);
  return <section className={`card st-card${hl ? ' hl' : ''}`} id={id}><header><Name title t={title} help={help} />{act}</header>{children}</section>;
}

/** A line: the name on the left, anything on the right. */
export const Line = ({ t, help, note, tag, box, children }: { t: string; help?: ReactNode; note?: ReactNode; tag?: ReactNode; box?: string; children?: ReactNode }) => (
  <div className="st-row" data-box={box}><Name t={t} help={help} note={note} tag={tag} />{children}</div>
);

/** A line with a switch. */
export const Opt = ({ id, t, help, note, tag, on, disabled, onChange, children }: { id: string; t: string; help?: ReactNode; note?: ReactNode; tag?: ReactNode; on: boolean; disabled?: boolean; onChange: (v: boolean) => void; children?: ReactNode }) => (
  <Line t={t} help={help} note={note} tag={tag} box={id}>{children}<Sw id={id} on={on} label={t} disabled={disabled} onChange={onChange} /></Line>
);

/** A tick box in a group of ticks. */
export const Tick = ({ id, t, title, on, onChange }: { id: string; t: string; title?: string; on: boolean; onChange: (v: boolean) => void }) => (
  <label className="cb2" title={title}><input type="checkbox" id={id} checked={on} onChange={(e) => onChange(e.target.checked)} />{t}</label>
);

/** A few choices side by side (the app's .seg2). */
export function Seg<V extends string>({ id, t, help, v, list, wide, onChange }: { id?: string; t: string; help?: ReactNode; v: V; list: readonly (readonly [V, string])[]; wide?: boolean; onChange: (v: V) => void }) {
  return (
    <div className={`st-f${wide ? ' wide' : ''}`}>{help ? <Name t={t} help={help} /> : t}
      <div className="seg2" role="radiogroup" aria-label={t} id={id}>{list.map(([k, n]) => <button type="button" role="radio" aria-checked={v === k} className={v === k ? 'on' : ''} data-v={k} key={k} onClick={() => v !== k && onChange(k)}>{n}</button>)}</div>
    </div>
  );
}
