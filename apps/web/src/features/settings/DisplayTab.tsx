/** Settings › Display: the app's colours (this device), density and text size (this person), the ₹ sign and the shortcut keys. */
import { useMe } from '../../lib/me';
import { DENSITIES, TEXT_SIZES } from '../../styles/uiSize';
import { useQuick } from '../sales/QuickSale';
import { useSaveDisplay } from '../shell/display';
import { PAL } from '../shell/palette';
import { useShell } from '../shell/store';
import { Card, Col, Line, Name, Opt, Seg } from './cards';
import { useS, useSaveS } from './model';

/** the Alt keys the app frame handles (AppShell) */
const KEYS: [key: string, what: string][] = [['Alt+S', 'New sale invoice'], ['Alt+R', 'Receive payment'], ['Alt+P', 'New purchase bill'], ['Alt+E', 'New expense']];

export function DisplayTab() {
  const { S } = useS();
  const d = useMe().data?.user;
  const save = useSaveS();
  const saveDisplay = useSaveDisplay();
  const { showToast, palId, choosePal } = useShell();
  return (
    <>
      <Col>
        <Card id="clrCard" title="Colour & text size">
          <Name t="Colour combination" help="Colours of the whole app on this device. Invoices and print are not affected." />
          <div className="st-cs" id="setPal" role="radiogroup" aria-label="Colour combination">
            {PAL.map((p) => <button className="po" type="button" role="radio" data-p={p.id} aria-checked={palId === p.id} key={p.id} title={p.why} onClick={() => choosePal(p.id)}><span className="sw"><i style={{ background: p.ac }}></i></span><b>{p.name}</b></button>)}
          </div>
          {d && <>
            <Seg id="setDen" t="Density" help="Comfortable is the usual spacing. Compact fits more rows on the screen. Only for you: everyone picks their own." v={d.density} list={DENSITIES} onChange={(density) => void saveDisplay({ density })} />
            <Seg id="setTxt" t="Text size" help="Size of the writing on every screen. Invoices and print are not affected. Only for you." v={d.textSize} list={TEXT_SIZES} onChange={(textSize) => void saveDisplay({ textSize })} />
          </>}
          <div data-keepcur><Opt id="sCur" t="Show currency symbol" help="Show ₹ before amounts, e.g. ₹1,250.00. Turned off, amounts show as plain numbers: 1,250.00." on={S.showCurrency} onChange={(v) => { void save({ data: { showCurrency: v } }); showToast(v ? 'Currency symbol shown' : 'Currency symbol hidden'); }} /></div>
        </Card>
      </Col>
      <Col>
        <Card id="keysCard" title="Shortcuts" help="Keys that work on any screen.">
          <Line t="Quick sale" help="A walk-in cash sale in a small window, without leaving the screen you are on."><button className="btn st-btn" type="button" id="qsOpen" onClick={() => useQuick.getState().show()}>Open</button><kbd className="kh">Alt+N</kbd></Line>
          {KEYS.map(([k, w]) => <Line key={k} t={w}><kbd className="kh">{k}</kbd></Line>)}
        </Card>
      </Col>
    </>
  );
}
