package billingo.app.ui.docs

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseLine
import billingo.app.data.PurchaseRow
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.MenuRow
import billingo.app.ui.sale.TL
import billingo.app.ui.sale.batchText
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal
import kotlinx.coroutines.launch

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun inr(v: BigDecimal) = Format.inr(v)
private fun n(s: String?) = DocMaths.num(s)

/**
 * Purchase Bills (design 7.4f pblist): Bought This Month and ↑ Still To Pay, search by number,
 * supplier or the supplier's bill number, All / To Pay / Paid / Cancelled, newest first.
 */
@Composable
fun PurchaseBillsScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (PurchaseRow) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.purchaseBills() }
    val hi = hindi()
    val today = Format.todayIso()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.p_all), stringResource(R.string.pb_to_pay), stringResource(R.string.pp_paid), stringResource(R.string.b_cancelled))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_purchase_bills), onBack = onBack, foot = {
            Btn(stringResource(R.string.pb_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
        }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (bought, dues) = PurchaseMaths.summary(all, today)
                    DocSum(stringResource(R.string.pb_month) to "₹" + m2(bought), stringResource(R.string.pb_still) to "₹" + m2(dues), Colours.Red)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { PurchaseMaths.matches(it, f, query) }
                if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { b ->
                    val sub = b.number + " | " + Format.date(b.date, hi) + (if (b.supplierRef.isNotBlank()) " · " + b.supplierRef else "")
                    ListRow(b.partyName, sub, { onOpen(b) }) {
                        T(m2(n(b.total)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = b.cancelled)
                        BillBadge(PurchaseMaths.state(b, today))
                    }
                }
            }
        }
        if (pick) ChoiceSheet(stringResource(R.string.dl_status), names, f, { pick = false }) { f = it; pick = false }
    }
}

/** A label and a blue figure that opens something (design .kvl). */
@Composable
internal fun LinkTL(k: String, v: String, onTap: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Size.Tap).clickable(role = Role.Button, onClick = onTap), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        T(k, Modifier.weight(1f), size = 14.sp)
        T(v, size = 14.sp, weight = FontWeight.Bold, colour = Colours.Blue)
    }
}

/** A purchase's lines: number, name, "40 Pcs × 70", the discount, its batch and expiry, the amount. */
@Composable
internal fun PurchaseLines(lines: List<PurchaseLine>, hi: Boolean) {
    Grp {
        lines.forEachIndexed { k, l ->
            if (k > 0) Line()
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                T((k + 1).toString(), Modifier.widthIn(min = 16.dp), size = 12.sp, weight = FontWeight.Bold, colour = Colours.Text3)
                Column(Modifier.weight(1f)) {
                    T(l.name, oneLine = true)
                    T(Format.qty(l.qty) + " " + l.unit + " × " + m2(n(l.rate)) + (if (n(l.discPct).signum() > 0) " − " + Format.qty(l.discPct) + "%" else ""), size = 12.sp, colour = Colours.Text3)
                    if (l.batchNo.isNotBlank()) {
                        T(batchText(l.batchNo, l.expiry, hi), size = 12.sp, colour = Colours.Text3)
                    }
                }
                T(m2(n(l.amount)), weight = FontWeight.Bold, numbers = true)
            }
        }
    }
}

/** A purchase's figures from the server: items, discount, GST, charges, round off and the total. */
@Composable
internal fun PurchaseFigures(d: PurchaseDoc) {
    TL(stringResource(R.string.sl_items_total), "₹" + inr(n(d.itemsTotal)))
    if (n(d.billDiscount).signum() > 0) TL(stringResource(R.string.sl_discount), "−₹" + inr(n(d.billDiscount)), Colours.Red)
    if (n(d.tax).signum() > 0 || d.taxMode != "none") {
        TL(stringResource(R.string.sl_taxable), "₹" + inr(n(d.taxable)))
        if (n(d.igst).signum() > 0) TL(stringResource(R.string.pb_input, "IGST"), "₹" + inr(n(d.igst)))
        else { TL(stringResource(R.string.pb_input, "CGST"), "₹" + inr(n(d.cgst))); TL(stringResource(R.string.pb_input, "SGST"), "₹" + inr(n(d.sgst))) }
    }
    if (d.reverseCharge) T(stringResource(R.string.pb_rcm), size = 12.sp, colour = Colours.Text3)
    val ch = PurchaseMaths.charges(d)
    if (ch.signum() > 0) TL(stringResource(R.string.dv_charges), "+₹" + inr(ch))
    val ro = n(d.roundAmount)
    if (ro.signum() != 0) TL(stringResource(R.string.sl_round), (if (ro.signum() < 0) "−" else "+") + "₹" + inr(ro.abs()))
    TL(stringResource(R.string.sl_total), "₹" + inr(n(d.total)), big = true)
}

/**
 * A purchase bill's page (design 7.4f pbview): the total with its badge, the supplier (opens the
 * party), the supplier's bill number and date, the order it came from, the due date, the items with
 * their batches, the figures with ↑ Paid and To Pay, and the payments. ⋮ has Edit, Print and Cancel.
 */
@Composable
fun PurchaseBillScreen(
    api: Api, id: String, number: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onChanged: () -> Unit, onEdit: () -> Unit, onOrder: (id: String, number: String) -> Unit, onPay: (partyId: String) -> Unit, onPayment: (id: String, number: String) -> Unit, onReturn: (partyId: String) -> Unit, onNote: (id: String, number: String) -> Unit, onLater: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val today = Format.todayIso()
    val doc = load(version = version) { api.purchase(id) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var pass by rememberSaveable { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    // each refused passcode empties the dots for the next try
    var tries by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    /** Cancel: first without the passcode; when the shop asks for it, the passcode box opens and sends it along. */
    fun cancel(passcode: String?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val r = api.cancelPurchase(id, passcode)
                pass = false; ask = false
                val adv = n(r.movedToAdvance)
                say(ctx, if (adv.signum() > 0) ctx.getString(R.string.pb_cancelled_adv, r.number, inr(adv)) else ctx.getString(R.string.dv_cancelled, r.number))
                doc.reload(); onChanged()
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { ask = false; passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { say(ctx, why(ctx, e)); ask = false; pass = false }
            } finally { busy = false }
        }
    }

    val d = doc.data
    Box(Modifier.fillMaxSize()) {
        Frame(
            d?.number ?: number, d?.date?.takeIf { it.isNotBlank() }?.let { Format.date(it, hi) }, onBack,
            right = { if (d != null && !d.cancelled) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) },
            foot = if (d == null || d.cancelled) null else ({
                if (n(d.balance).signum() > 0) Btn(stringResource(R.string.pb_record), { onPay(d.party.id) }, Modifier.weight(1f), Kind.Soft, Icons.Rupee)
                Btn(stringResource(R.string.pb_return), { onReturn(d.party.id) }, Modifier.weight(1f), Kind.Line)
            }),
        ) {
            if (d == null) { Waiting(doc); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val total = n(d.total)
                val dues = n(d.balance)
                ViewHead(stringResource(R.string.dv_bill_total), "₹" + m2(total)) { BillBadge(DocMaths.state(d.cancelled, total, dues, d.dueDate, today)) }
                if (d.cancelled) {
                    val shape = RoundedCornerShape(Size.RadiusSmall)
                    T(stringResource(R.string.pb_is_cancelled), Modifier.fillMaxWidth().background(Colours.LightRed, shape).padding(horizontal = 12.dp, vertical = 10.dp), size = 13.sp, colour = Colours.Red)
                }
                PartyCard(d.party.name) { onParty(d.party.id, d.party.name) }
                if (d.supplierRef.isNotBlank() || !d.supplierDate.isNullOrBlank() || d.source.isNotBlank() || !d.dueDate.isNullOrBlank()) BoxCol {
                    if (d.supplierRef.isNotBlank()) TL(stringResource(R.string.pb_sup_no), d.supplierRef)
                    if (!d.supplierDate.isNullOrBlank()) TL(stringResource(R.string.pb_sup_date), Format.date(d.supplierDate, hi))
                    val from = d.sourceId
                    if (d.source.isNotBlank() && from != null) LinkTL(stringResource(R.string.pb_order), d.source) { onOrder(from, d.source) }
                    if (!d.dueDate.isNullOrBlank()) TL(stringResource(R.string.pb_due), Format.date(d.dueDate, hi))
                }
                SectionTitle(stringResource(R.string.dv_items, d.lines.size))
                PurchaseLines(d.lines, hi)
                BoxCol {
                    PurchaseFigures(d)
                    TL(stringResource(R.string.pb_paid), "₹" + inr(PurchaseMaths.paid(d)))
                    if (dues.signum() > 0) TL(stringResource(R.string.pb_to_pay), "₹" + inr(dues), Colours.Red)
                }
                val pays = d.settlements.filter { n(it.amount).signum() > 0 }
                if (!d.cancelled && pays.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.dv_payments))
                    Grp {
                        pays.forEachIndexed { k, x ->
                            if (k > 0) Line()
                            // the bill names its payments and debit notes by number, so the id is looked up when it is tapped
                            val open = if (x.number.isBlank()) Modifier else Modifier.clickable(role = Role.Button) {
                                scope.launch { try {
                                    if (x.kind == "debit_note") api.debitNotes().firstOrNull { it.number == x.number }?.let { onNote(it.id, it.number) }
                                    else api.paymentsMade().firstOrNull { it.number == x.number }?.let { onPayment(it.id, it.number) }
                                } catch (e: ApiError) { say(ctx, why(ctx, e)) } }
                            }
                            Row(Modifier.fillMaxWidth().heightIn(min = Size.Tap).then(open).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(stringResource(if (x.kind == "debit_note") R.string.tx_debit_note else R.string.tx_pay_out), oneLine = true)
                                    val sub = listOfNotNull(x.number.takeIf { it.isNotBlank() }, x.date?.takeIf { it.isNotBlank() }?.let { Format.date(it, hi) }).joinToString(" | ") + (if (x.mode.isNotBlank()) " · " + modeWord(x.mode) else "")
                                    T(sub, size = 12.sp, colour = Colours.Text3)
                                }
                                T("₹" + m2(n(x.amount)), weight = FontWeight.Bold, numbers = true)
                            }
                        }
                    }
                }
                if (d.notes.isNotBlank()) T(d.notes, size = 13.sp, colour = Colours.Text2)
            }
        }
        if (menu && d != null) Dim({ menu = false }) {
            Sheet(stringResource(R.string.more_options)) {
                Grp {
                    if (d.locked.isBlank()) { MenuRow(Icons.Edit, stringResource(R.string.pu_edit), null) { menu = false; onEdit() }; Line() }
                    MenuRow(Icons.Bill, stringResource(R.string.pdf_print), null) { menu = false; onLater() }
                    Line()
                    DangerRow(Icons.Close, stringResource(R.string.pb_cancel)) { menu = false; ask = true }
                }
            }
        }
        if (ask && d != null) {
            val dues = n(d.balance)
            val paid = PurchaseMaths.paid(d)
            var text = if (dues.signum() > 0) stringResource(R.string.pb_cancel_text_due, inr(dues), d.party.name) else stringResource(R.string.pb_cancel_text)
            if (paid.signum() > 0) text += " " + stringResource(R.string.pb_cancel_adv, inr(paid), d.party.name)
            text += "\n\n" + stringResource(R.string.dv_never_deleted)
            Dim({ ask = false }, centre = true, canClose = !busy) {
                ConfirmBox(stringResource(R.string.dv_cancel_q, d.number), text, stringResource(R.string.go_back), stringResource(R.string.dv_yes_cancel), { ask = false }, { cancel(null) })
            }
        }
        if (pass && d != null) PasscodeSheet(stringResource(R.string.dv_cancel_q, d.number), stringResource(R.string.pc_cancel_text), passErr, tries, busy, { pass = false; passErr = null }) { cancel(it) }
    }
}
