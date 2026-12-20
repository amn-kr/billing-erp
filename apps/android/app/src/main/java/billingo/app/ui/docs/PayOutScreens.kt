package billingo.app.ui.docs

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.PaymentMade
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.CodeKeys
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
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun inr(v: BigDecimal) = Format.inr(v)
private fun n(s: String?) = DocMaths.num(s)
private fun plain(v: BigDecimal) = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

@Composable
private fun OutBadge(cancelled: Boolean, text: String) =
    if (cancelled) Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey, struck = true) else Badge(text, BadgeKind.Due)

/**
 * Payments Made (design 7.4f pmlist): ↑ Paid This Month and Still To Pay, search by number, supplier,
 * reference or bill, the mode choice, each payment with "PO-0018 | 5 Nov 2026" and its amount.
 */
@Composable
fun PaymentsMadeScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (PaymentMade) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.paymentsMade() }
    val bills = load(version = version) { api.purchaseBills() }
    val hi = hindi()
    val today = Format.todayIso()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.pr_all_modes)) + PurchaseMaths.MODES.map { modeName(it) } + stringResource(R.string.b_cancelled)
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_paid_out), onBack = onBack, foot = {
            Btn(stringResource(R.string.pp_pay_supplier), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
        }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (month, pay) = PurchaseMaths.paySummary(all, bills.data.orEmpty(), today)
                    DocSum(stringResource(R.string.px_month) to "₹" + m2(month), stringResource(R.string.px_still) to (if (bills.data == null) "…" else "₹" + m2(pay)), Colours.Text, Colours.Red)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { PurchaseMaths.payMatches(it, f, query) }
                if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { p ->
                    ListRow(p.partyName, p.number + " | " + Format.date(p.date, hi), { onOpen(p) }) {
                        T(m2(n(p.amount)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = p.cancelled)
                        OutBadge(p.cancelled, stringResource(R.string.pb_paid))
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.px_from), names, f, { pick = false }) { f = it; pick = false }
        }
    }
}

/**
 * A payment made (design 7.4f pmview): ↑ Amount Paid, the supplier, how it was paid and its reference,
 * the bill it was paid with, the bills it settled (each opens) and any advance; ⋮ has Edit Payment
 * and Delete Payment (as on the computer).
 */
@Composable
fun PaymentMadeScreen(
    api: Api, id: String, number: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onBill: (id: String, number: String) -> Unit, onEdit: () -> Unit, onGone: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val row = load(version = version) { api.paymentsMade().firstOrNull { it.id == id } }
    val doc = load(version = version) { api.paymentMade(id) }
    val bills = load(version = version) { api.purchaseBills() }
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var pass by rememberSaveable { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    fun delete(passcode: String?) {
        busy = true
        scope.launch {
            try {
                api.deletePaymentMade(id, passcode)
                pass = false; ask = false
                say(ctx, ctx.getString(R.string.pr_deleted, number))
                onGone()
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { ask = false; passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { say(ctx, why(ctx, e)); ask = false; pass = false }
            } finally { busy = false }
        }
    }

    val r = row.data
    val d = doc.data
    Box(Modifier.fillMaxSize()) {
        Frame(number, r?.date?.let { Format.date(it, hi) }, onBack, right = { if (r != null && d != null && !r.cancelled) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) }) {
            if (r == null || d == null) { if (row.loading || doc.loading) Waiting(if (doc.problem != null) doc else row) else T(stringResource(R.string.pr_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(R.string.px_amount), "₹" + m2(n(r.amount)), Colours.Red) { OutBadge(r.cancelled, stringResource(R.string.pp_paid)) }
                PartyCard(r.partyName, r.party?.let { p -> { onParty(p.id, p.name) } })
                BoxCol {
                    TL(stringResource(R.string.px_from), modeName(r.mode))
                    if (r.ref.isNotBlank()) TL(stringResource(R.string.pr_ref), r.ref)
                    if (r.atBill) r.bills.firstOrNull()?.let { TL(stringResource(R.string.px_with_bill), it.number) }
                }
                // a bill cancelled since then no longer holds the money: it is an advance
                val settled = d.allocations.mapNotNull { a -> bills.data?.firstOrNull { it.id == a.to && !it.cancelled }?.let { it to a.amount } }
                if (settled.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.pr_settled))
                    Grp {
                        settled.forEachIndexed { k, (b, amt) ->
                            if (k > 0) Line()
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = Size.Tap).clickable(role = Role.Button) { onBill(b.id, b.number) }.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    T(b.number, oneLine = true)
                                    T(Format.date(b.date, hi) + " · " + stringResource(R.string.pr_bill_of, m2(n(b.total))), size = 12.sp, colour = Colours.Text3)
                                }
                                T("₹" + m2(n(amt)), weight = FontWeight.Bold, numbers = true)
                            }
                        }
                    }
                }
                val adv = n(r.unused)
                if (adv.signum() > 0) Advance(stringResource(R.string.px_kept_adv, inr(adv)))
                if (d.notes.isNotBlank()) T(d.notes, size = 13.sp, colour = Colours.Text2)
            }
        }
        if (menu && d != null) {
            BackHandler { menu = false }
            Dim({ menu = false }) {
                Sheet(stringResource(R.string.more_options)) {
                    Grp {
                        // a payment made with a bill is changed on the bill (the server says why)
                        MenuRow(Icons.Edit, stringResource(R.string.pr_edit), null) { menu = false; if (d.locked.isNotBlank()) say(ctx, d.locked) else onEdit() }
                        Line()
                        DangerRow(Icons.Trash, stringResource(R.string.pr_delete)) { menu = false; ask = true }
                    }
                }
            }
        }
        if (ask && r != null) {
            BackHandler { ask = false }
            val text = stringResource(R.string.px_delete_owe, r.partyName, inr(n(r.amount))) +
                (if (r.mode == "Cheque") " " + stringResource(R.string.pr_delete_cheque) else "") + "\n\n" + stringResource(R.string.pr_delete_kept)
            Dim({ ask = false }, centre = true, canClose = !busy) {
                ConfirmBox(stringResource(R.string.pr_delete_q, number), text, stringResource(R.string.go_back), stringResource(R.string.pr_yes_delete), { ask = false }, { if (!busy) delete(null) })
            }
        }
        if (pass) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.pr_delete_q, number), stringResource(R.string.pr_pass_delete), passErr, tries, busy, { pass = false; passErr = null }) { delete(it) }
        }
    }
}

@Composable
private fun Advance(text: String) =
    T(text, Modifier.fillMaxWidth().background(Colours.LightGreen, RoundedCornerShape(Size.RadiusSmall)).padding(horizontal = 12.dp, vertical = 10.dp), size = 13.sp, colour = Colours.Green)

/** As on the web, the last way of paying is offered again while the app is open. */
private var lastMode = "Bank transfer"

/**
 * Pay Supplier / Edit Payment Made (design 7.4f pmform): the number and date, the supplier with what
 * you owe them, ↑ Amount Paid, Paid From and its reference, and Settle Against Bills: the unpaid
 * bills, oldest first. Choosing a supplier ticks them all and fills in the whole amount;
 * [startBill] (a bill's Record Payment) ticks that bill alone, as on the web.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PayScreen(api: Api, startParty: String?, startBill: String?, editId: String?, onBack: () -> Unit, onSaved: (id: String, number: String) -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val scope = rememberCoroutineScope()
    var partyId by rememberSaveable { mutableStateOf(startParty) }
    var partyName by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(lastMode) }
    var ref by rememberSaveable { mutableStateOf("") }
    var ticked by remember { mutableStateOf<Set<String>?>(null) }
    var date by rememberSaveable { mutableStateOf(Format.todayIso()) }
    var notes by rememberSaveable { mutableStateOf("") }
    var no by rememberSaveable { mutableStateOf("") }
    var pickSup by remember { mutableStateOf(startParty == null && editId == null) }
    var pickMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var touched by rememberSaveable { mutableStateOf(false) }
    var filled by rememberSaveable { mutableStateOf(false) }
    /** the save last sent and its one-time key: sent again unchanged, it is done once */
    var sent by remember { mutableStateOf("" to "") }

    // a saved payment: as it was
    val saved = load(editId) { editId?.let { api.paymentMade(it) } }
    LaunchedEffect(saved.data) {
        val s = saved.data ?: return@LaunchedEffect
        if (filled) return@LaunchedEffect
        partyId = s.partyId; amount = plain(n(s.amount)); mode = s.mode; ref = s.ref; date = s.date; notes = s.notes; no = s.number
        ticked = s.allocations.map { it.to }.toSet(); filled = true
    }
    // the next number (shown, never typed)
    LaunchedEffect(editId, date) { if (editId == null) try { no = api.nextPurchaseNumber(date, "payment").number } catch (_: ApiError) {} }
    val parties = load { api.partiesFull() }
    val party = parties.data?.firstOrNull { it.id == partyId }
    LaunchedEffect(party) { party?.let { partyName = it.name } }
    val dues = load(partyId, editId) { partyId?.let { api.unpaidBills(it, editId) } }
    LaunchedEffect(dues.data) {
        val list = dues.data ?: return@LaunchedEffect
        if (editId != null) return@LaunchedEffect
        val pay = list.filter { it.to == startBill && partyId == startParty }.ifEmpty { list }
        ticked = pay.map { it.to }.toSet()
        amount = if (pay.isEmpty()) "" else plain(pay.fold(BigDecimal.ZERO) { a, x -> a + n(x.balance) })
    }
    fun split() = PurchaseMaths.paySplit(dues.data.orEmpty(), ticked.orEmpty(), n(amount), saved.data)

    fun save(passcode: String? = null) {
        val p = partyId
        if (p == null) { say(ctx, ctx.getString(R.string.px_need_sup)); pickSup = true; return }
        val amt = n(amount)
        if (amt.signum() <= 0) { say(ctx, ctx.getString(R.string.px_need_amt)); return }
        if (mode == "Cheque" && ref.isBlank()) { say(ctx, ctx.getString(R.string.pr_need_cheque)); return }
        // until the bills are here, nobody can see what the money settles
        if (dues.data == null) { say(ctx, ctx.getString(R.string.px_wait)); return }
        val body = buildJsonObject {
            put("partyId", p); put("date", date); put("amount", plain(amt)); put("mode", mode)
            put("accountId", PurchaseMaths.keepAccount(saved.data, mode)?.let { JsonPrimitive(it) } ?: JsonNull)
            put("ref", if (mode == "Cash") "" else ref.trim()); put("notes", notes)
            put("allocations", JsonArray(split().to.filter { it.second.signum() > 0 }.map { (to, a) -> buildJsonObject { put("to", to); put("amount", plain(a)) } }))
        }
        if (sent.first != body.toString()) sent = body.toString() to UUID.randomUUID().toString()
        busy = true
        scope.launch {
            try {
                val r = api.savePaymentMade(body, sent.second, editId, passcode)
                pass = false
                if (editId == null) lastMode = mode
                onSaved(r.id, r.number)
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE && editId != null) { passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else say(ctx, why(ctx, e))
            } finally { busy = false }
        }
    }

    // leaving after a change asks first, so it isn't lost by a stray tap (the phone's Back too, once the keyboard is closed)
    val close = { if (touched) leave = true else onBack() }
    BackHandler(enabled = touched && !leave && !WindowInsets.isImeVisible) { leave = true }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId != null) R.string.px_edit else R.string.pp_pay_supplier), onBack = close, foot = {
            Btn(stringResource(R.string.px_save), { save() }, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = busy)
        }) {
            if (editId != null && saved.data == null) { Waiting(saved); return@Frame }
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NoDate(stringResource(R.string.px_no), no, date, hi) { date = it; touched = true }
                val owe = party?.balance
                PartyField(
                    partyId?.let { partyName }, stringResource(R.string.pu_choose), "Supplier",
                    if (owe == null) null else if (owe.signum() < 0) stringResource(R.string.px_to_pay, m2(owe.abs())) else stringResource(R.string.sl_no_dues), editId == null,
                ) { pickSup = true }
                Field(stringResource(R.string.px_amount), amount, { v -> touched = true; amount = v.filter { it.isDigit() || it == '.' }.take(12) }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), placeholder = "0", prefix = "₹", bold = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) { ChoiceField(stringResource(R.string.px_from), modeName(mode)) { pickMode = true } }
                    if (mode != "Cash") Field(stringResource(R.string.pr_ref), ref, { ref = it.take(80); touched = true }, Modifier.weight(1f), CodeKeys.copy(capitalization = KeyboardCapitalization.None), placeholder = stringResource(R.string.pr_ref_ph))
                    else Box(Modifier.weight(1f))
                }
                SectionTitle(stringResource(R.string.pr_settle))
                val list = dues.data
                when {
                    partyId == null -> T(stringResource(R.string.px_choose_first), size = 12.sp, colour = Colours.Text3)
                    list == null -> Waiting(dues)
                    list.isEmpty() -> T(stringResource(R.string.pr_no_bills), size = 12.sp, colour = Colours.Text3)
                    else -> {
                        val put = split()
                        Grp {
                            list.forEachIndexed { k, x -> if (k > 0) Line(); DueRow(x, x.to in ticked.orEmpty(), put.to.firstOrNull { it.first == x.to }?.second, hi, Colours.Text) { touched = true; ticked = ticked.orEmpty().let { s -> if (x.to in s) s - x.to else s + x.to } } }
                        }
                        T(stringResource(R.string.pr_oldest), size = 12.sp, colour = Colours.Text3)
                    }
                }
                val adv = if (partyId != null && list != null) split().advance else BigDecimal.ZERO
                if (adv.signum() > 0) Advance(stringResource(R.string.px_adv_note, inr(adv)))
            }
        }
        if (pickSup) {
            BackHandler { pickSup = false }
            CustomerPick(api, { pickSup = false }, supplier = true) { id, name -> if (id != partyId) { partyId = id; partyName = name; ticked = null; amount = ""; touched = true }; pickSup = false }
        }
        if (pickMode) {
            BackHandler { pickMode = false }
            ChoiceSheet(stringResource(R.string.px_from), PurchaseMaths.MODES.map { modeName(it) }, PurchaseMaths.MODES.indexOf(mode).coerceAtLeast(0), { pickMode = false }) { mode = PurchaseMaths.MODES[it]; touched = true; pickMode = false }
        }
        if (leave) {
            BackHandler { leave = false }
            Dim({ leave = false }, centre = true) {
                ConfirmBox(stringResource(R.string.eb_leave_q), stringResource(R.string.pr_leave_t), stringResource(R.string.keep), stringResource(R.string.eb_leave), { leave = false }, { leave = false; onBack() })
            }
        }
        if (pass) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.eb_pass_t, no), stringResource(R.string.pr_pass_edit), passErr, tries, busy, { pass = false; passErr = null }) { save(it) }
        }
    }
}
