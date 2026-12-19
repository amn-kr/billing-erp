/**
 * What the search on the Settings page finds: every card and setting, with the words people may type for it.
 * e2e/settings.flows.spec.ts opens every entry, so one that points to the wrong place fails there.
 */
export type SetTab = 'biz' | 'tax' | 'txn' | 'print' | 'items' | 'display' | 'team' | 'backup';
/** the two halves of the Print tab */
export type PrintSub = 'look' | 'what';

export const TAB_NAMES: Record<SetTab, string> = { biz: 'Business', tax: 'Taxes & GST', txn: 'Transactions', print: 'Print & invoice', items: 'Items', display: 'Display', team: 'Team & safety', backup: 'Backup & data' };

export interface Found { name: string; words: string; tab: SetTab; card: string; title: string; sub?: PrintSub }

/** tab, card id, card title, its settings as "Name" or "Name|other words", the Print tab's half */
const CARDS: [SetTab, string, string, string[], PrintSub?][] = [
  ['biz', 'bzCard', 'Business details|shop company profile', ['Business name', 'Short name (top bar)', 'Owner name', 'Phone|mobile number', 'Email', 'Next invoice number', 'Address', 'City', 'PIN code', 'State', 'GSTIN|gst number']],
  ['biz', 'payCard', 'Payment links|upi qr whatsapp', ['Your UPI ID', 'Name shown to customer', 'Print payment QR on invoices|upi', 'Payment link in WhatsApp messages|upi']],
  ['biz', 'modCard', 'Modules', ['Accounting|journal day book chart of accounts']],
  ['tax', 'cGst', 'GST|tax', ['Enable GST', 'Registration type|regular composition', 'GSTIN|gst number', 'State', 'Turnover last year', 'GST returns|monthly quarterly qrmp gstr', 'Show HSN/SAC code on invoices', 'Show place of supply', 'Reverse charge on purchases|rcm', 'GST on transport and labour|freight charges', 'Additional cess']],
  ['tax', 'cTcs', 'TCS & TDS|tax at source', ['Enable TCS', 'Enable TDS']],
  ['tax', 'cRates', 'Tax list|gst rates', ['Tax rates']],
  ['txn', 'cTxHead', 'Transaction header', ['Invoice / bill number', 'Add time on transactions', 'Cash sale by default', 'Billing name of parties']],
  ['txn', 'cTxLock', 'Edit / delete passcode|password lock pin', ['Passcode to edit or cancel|password lock pin']],
  ['txn', 'cTxPre', 'Number prefixes|invoice series INV', []],
  ['print', 'cPrLayout', 'Layout & colour|design theme', ['Invoice layout|classic simple tally', 'Colour of lines and headings|color', 'Transaction names|tax invoice title'], 'look'],
  ['print', 'cPrStmt', 'Party statement|ledger', ['Statement style'], 'look'],
  ['print', 'cPrHead', 'Header & paper', ['Company name', 'Address', 'Email', 'Phone number', 'Paper size|a4 a5', 'Orientation|portrait landscape', 'Company name size', 'Invoice text size|font', 'Firm name (optional)'], 'look'],
  ['print', 'cPrPage', 'Page parts|order hide', ['Document name', 'Business & invoice details', 'Bill to', 'Bank details & UPI QR', 'Terms and conditions', 'Signature', 'Item area|fill page minimum rows', 'Page margins'], 'what'],
  ['print', 'cPrTot', 'Item table & totals', ['Item table columns', 'Amounts box', 'Total quantity', 'Received amount', 'Balance due', 'Party’s balance', 'Tax details', '“You saved”', 'Amount in words', 'Amounts with commas'], 'what'],
  ['print', 'cPrFoot', 'Footer & copies', ['Terms and conditions', 'Signature text', 'Description|notes', 'Payment mode', 'Copies to print|original duplicate triplicate'], 'what'],
  ['items', 'cItemSet', 'Item fields', ['Item category', 'Brand', 'Series', 'Item location|rack shelf', 'Item code prefix']],
  ['items', 'cPriceUnit', 'Price & units', ['MRP', 'Pack and loose|strip tablet', 'Default unit|pcs box kg']],
  ['items', 'cPlSet', 'Price lists|wholesale rate', []],
  ['items', 'cBatch', 'Batch & expiry', ['Batch No.', 'Exp Date|expiry', 'Mfg Date|manufacture']],
  ['display', 'clrCard', 'Colour & text size|color theme', ['Colour combination|color theme', 'Density|compact comfortable', 'Text size|font', 'Show currency symbol|rupee ₹']],
  ['display', 'keysCard', 'Shortcuts|keys alt', ['Quick sale']],
  ['team', 'tmCard', 'Team|staff members', ['Invite staff|user employee']],
  ['team', 'rcCard', 'Recovery codes|forgot password', []],
  ['backup', 'bkpCard', 'Backup & restore|google drive pen drive', ['Backup file|download restore']],
  ['backup', 'syncCard', 'Cloud sync|online', []],
  ['backup', 'bzFresh', 'Start fresh|new books reset', ['Start new books from zero']],
];

export const INDEX: Found[] = CARDS.flatMap(([tab, card, head, rows, sub]) => {
  const [title = '', more = ''] = head.split('|');
  return [head, ...rows].map((r, i) => { const [name = '', words = ''] = r.split('|'); return { name, words: i ? words : more, tab, card, title, sub }; });
});

/** Names that start with the typed words first, then names that hold them, then other words for the setting. */
export function findSettings(q: string, allowed: (t: SetTab) => boolean): Found[] {
  const t = q.trim().toLowerCase();
  if (!t) return [];
  const rank = (f: Found) => { const n = f.name.toLowerCase(); return n.startsWith(t) ? 0 : n.includes(t) ? 1 : f.words.toLowerCase().includes(t) ? 2 : 3; };
  return INDEX.filter((f) => allowed(f.tab)).map((f) => [rank(f), f] as const).filter(([r]) => r < 3).sort((a, b) => a[0] - b[0]).map(([, f]) => f);
}
