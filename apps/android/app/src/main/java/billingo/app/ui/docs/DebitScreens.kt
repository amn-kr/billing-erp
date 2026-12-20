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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BillRow
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseRow
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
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
import billingo.app.ui.parts.LinkButton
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
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun inr(v: BigDecimal) = Format.inr(v)
private fun n(s: String?) = DocMaths.num(s)
private fun qty(v: BigDecimal) = Format.qty(v.toPlainString())

/** Adjusted, Unused Credit (more than the bill still owed) or Cancelled. */
@Composable
private fun DebitBadge(d: PurchaseRow) = when {
    d.cancelled -> Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey, struck = true)
    n(d.balance).signum() > 0 -> Badge(stringResource(R.string.cn_unused), BadgeKind.Credit)
    else -> Badge(stringResource(R.string.cn_adjusted), BadgeKind.Info)
}

/** The server's reason in the phone's words. */
@Composable
private fun reasonWord(r: String) = when (DebitMaths.REASONS.indexOf(r)) {
    0 -> stringResource(R.string.cn_r_damaged)
    1 -> stringResource(R.string.dn_r_expired)
    2 -> stringResource(R.string.cn_r_wrong)
    3 -> stringResource(R.string.cn_r_extra)
    4 -> stringResource(R.string.cn_r_rate)
    5 -> stringResource(R.string.cn_r_other)
    else -> r
}

/**
 * Debit Notes (design 7.4f dnlist): Returned To Suppliers and how many, search by number, supplier or
 * bill, the status choice, each note with "DN-0002 | 12 Nov 2026", its total and badge.
 */
@Composable
fun DebitNotesScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (PurchaseRow) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.debitNotes() }
    val hi = hindi()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.p_all), stringResource(R.string.cn_adjusted), stringResource(R.string.cn_unused), stringResource(R.string.b_cancelled))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_debit_notes), onBack = onBack, foot = { Btn(stringResource(R.string.dn_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus) }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                if (all.isEmpty()) { item { EmptyState(Icons.Box, stringResource(R.string.dn_none), stringResource(R.string.dn_none_sub), null, null) }; return@LazyColumn }
                item { val (v, c) = DebitMaths.summary(all); DocSum(stringResource(R.string.dn_sum) to "₹" + m2(v), stringResource(R.string.m_debit_notes) to c.toString()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { DebitMaths.matches(it, f, query) }
                if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { d ->
                    ListRow(d.partyName, d.number + " | " + Format.date(d.date, hi), { onOpen(d) }) {
                        T(m2(n(d.total)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = d.cancelled)
                        DebitBadge(d)
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.dl_status), names, f, { pick = false }) { f = it; pick = false }
        }
    }
}

/**
 * A debit note's page (design 7.4f dnview): its total and badge, the supplier, the bill it returns
 * (opens it), the reason and how it was settled, the items, and its figures. ⋮ has Edit Debit Note
 * (as on the computer) and Cancel Debit Note.
 */
@Composable
fun DebitNoteScreen(
    api: Api, id: String, number: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onBill: (id: String, number: String) -> Unit, onEdit: () -> Unit, onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    // the list's row has the credit left; the document has the items and the GST
    val both = load(version = version) { api.debitNotes().firstOrNull { it.id == id } to api.purchase(id) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var pass by rememberSaveable { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    fun cancel(passcode: String?) {
        busy = true
        scope.launch {
            try {
                api.cancelPurchase(id, passcode)
                pass = false; ask = false
                say(ctx, ctx.getString(R.string.dv_cancelled, number))
                both.reload(); onChanged()
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { ask = false; passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { Toast.makeText(ctx, why(ctx, e), Toast.LENGTH_LONG).show(); ask = false; pass = false }
            } finally { busy = false }
        }
    }

    val r = both.data?.first
    val d = both.data?.second
    Box(Modifier.fillMaxSize()) {
        Frame(d?.number ?: number, d?.date?.takeIf { it.isNotBlank() }?.let { Format.date(it, hi) }, onBack, right = { if (d != null && !d.cancelled) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) }) {
            if (both.data == null) { Waiting(both); return@Frame }
            // deleted on the computer meanwhile
            if (r == null || d == null) { T(stringResource(R.string.dn_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(R.string.dn_total), "₹" + m2(n(d.total))) { DebitBadge(r) }
                PartyCard(d.party.name) { onParty(d.party.id, d.party.name) }
                BoxCol {
                    val bill = d.sourceId
                    if (bill != null && d.source.isNotBlank()) LinkTL(stringResource(R.string.dn_against), d.source) { onBill(bill, d.source) }
                    TL(stringResource(R.string.cn_reason), reasonWord(d.reason))
                    if (!d.cancelled) {
                        TL(stringResource(R.string.cn_settled_as), stringResource(R.string.cn_adj_in))
                        if (n(r.balance).signum() > 0) TL(stringResource(R.string.cn_unused), "₹" + inr(n(r.balance)))
                    }
                }
                SectionTitle(stringResource(R.string.dn_items))
                PurchaseLines(d.lines, hi)
                BoxCol { PurchaseFigures(d) }
                if (d.notes.isNotBlank()) T(d.notes, size = 13.sp, colour = Colours.Text2)
            }
        }
        if (menu && d != null) {
            BackHandler { menu = false }
            Dim({ menu = false }) {
                Sheet(stringResource(R.string.more_options)) {
                    Grp {
                        MenuRow(Icons.Edit, stringResource(R.string.dn_edit), null) { menu = false; if (d.locked.isNotBlank()) say(ctx, d.locked) else onEdit() }
                        Line()
                        DangerRow(Icons.Close, stringResource(R.string.dn_cancel)) { menu = false; ask = true }
                    }
                }
            }
        }
        if (ask && d != null) {
            BackHandler { ask = false }
            Dim({ ask = false }, centre = true, canClose = !busy) {
                ConfirmBox(
                    stringResource(R.string.dv_cancel_q, d.number), stringResource(R.string.dn_cancel_text, d.party.name, inr(n(d.total))) + "\n\n" + stringResource(R.string.dv_never_deleted),
                    stringResource(R.string.go_back), stringResource(R.string.dv_yes_cancel), { ask = false }, { if (!busy) cancel(null) },
                )
            }
        }
        if (pass && d != null) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.dv_cancel_q, d.number), stringResource(R.string.pc_cancel_text), passErr, tries, busy, { pass = false; passErr = null }) { cancel(it) }
        }
    }
}

/**
 * New / Edit Debit Note (design 7.4f dnform): the number and date, the supplier, their bills (one for
 * each note, as the server keeps it), what goes back of that bill's items (never more than was bought
 * and not returned yet), the reason, and the total with its GST. The bill's own rates, discounts and
 * batches are used. The server only takes a note off the supplier's account, so there is no refund choice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebitFormScreen(api: Api, startParty: String?, startBill: String?, editId: String?, onBack: () -> Unit, onSaved: (id: String, number: String) -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val scope = rememberCoroutineScope()
    var partyId by remember { mutableStateOf(startParty) }
    var partyName by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Format.todayIso()) }
    var no by remember { mutableStateOf("") }
    var bill by remember { mutableStateOf<PurchaseDoc?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf<List<DebitMaths.Line>>(emptyList()) }
    var reason by remember { mutableIntStateOf(0) }
    var find by remember { mutableStateOf("") }
    var pickSup by remember { mutableStateOf(startParty == null && editId == null) }
    var pickReason by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(editId == null) }
    var touched by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    // the one-time key: the same for every try of the same note, a new one when the note changed
    var sent by remember { mutableStateOf("" to "") }

    val bills = load { api.purchaseBills() }
    val shop = load { api.settings() }
    val parties = load { api.partiesFull() }
    val party = parties.data?.firstOrNull { it.id == partyId }
    LaunchedEffect(party) { party?.let { partyName = it.name } }
    LaunchedEffect(editId, date) { if (editId == null) try { no = api.nextPurchaseNumber(date, "debit_note").number } catch (_: ApiError) {} }

    /** a bill, and its other debit notes: what they returned can't go back again */
    suspend fun open(id: String, number: String): Pair<PurchaseDoc, List<PurchaseDoc>> =
        api.purchase(id) to api.debitNotes().filter { !it.cancelled && it.id != editId && it.against == number }.map { api.purchase(it.id) }

    // a saved one: as it was, with its bill
    val saved = load(editId) { editId?.let { e -> val d = api.purchase(e); d to d.sourceId?.let { open(it, d.source) } } }
    val note = saved.data?.first
    LaunchedEffect(saved.data) {
        val (d, b) = saved.data ?: return@LaunchedEffect
        if (ready) return@LaunchedEffect
        partyId = d.party.id; partyName = d.party.name; date = d.date; no = d.number; reason = DebitMaths.REASONS.indexOf(d.reason).coerceAtLeast(0)
        bill = b?.first; lines = if (b != null) DebitMaths.lines(b.first, b.second, d) else DebitMaths.loose(d)
        ready = true
    }
    /** the saved note, while the same bill is chosen: it keeps its own rates, discount and charges */
    val was = note?.takeIf { it.sourceId == bill?.id }

    fun tick(id: String, number: String) {
        if (opening != null) return
        if (bill?.id == id) { touched = true; bill = null; lines = note?.takeIf { it.sourceId == null }?.let(DebitMaths::loose).orEmpty(); return }
        opening = id
        val who = partyId
        scope.launch {
            try {
                val (b, others) = open(id, number)
                if (who == partyId && opening == id) { bill = b; lines = DebitMaths.lines(b, others, note?.takeIf { it.sourceId == id }) }
            } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { if (opening == id) opening = null }
        }
    }
    // from a bill's Return Goods: that bill
    LaunchedEffect(bills.data) { val b = bills.data?.firstOrNull { it.id == startBill }; if (b != null && bill == null && editId == null && !touched) tick(b.id, b.number) }

    val gst = shop.data?.let(CreditMaths::gstOn) ?: false
    val terms = DebitMaths.terms(bill, was)

    fun save(passcode: String? = null) {
        if (busy) return
        val p = partyId
        if (p == null) { say(ctx, ctx.getString(R.string.px_need_sup)); pickSup = true; return }
        if (DebitMaths.qty(lines).signum() <= 0) { say(ctx, ctx.getString(R.string.cn_need_qty)); return }
        if (shop.data == null) { say(ctx, ctx.getString(R.string.dn_wait)); shop.reload(); return }
        val body = DebitMaths.body(p, bill?.id, date, DebitMaths.REASONS[reason], lines, terms, gst, was)
        if (sent.first != body.toString()) sent = body.toString() to UUID.randomUUID().toString()
        busy = true
        scope.launch {
            try {
                val r = api.savePurchase(body, sent.second, editId, passcode)
                pass = false
                onSaved(r.id, r.number)
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE && editId != null) { passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { pass = false; Toast.makeText(ctx, why(ctx, e), Toast.LENGTH_LONG).show() }
            } finally { busy = false }
        }
    }

    // leaving with something entered asks first, so it isn't lost by a stray tap
    val close = { if (touched) leave = true else onBack() }
    BackHandler(enabled = touched && !leave && !WindowInsets.isImeVisible) { leave = true }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId != null) R.string.dn_edit else R.string.dn_new), onBack = close, foot = {
            Btn(stringResource(R.string.dn_save), { save() }, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = busy)
        }) {
            if (!ready) { Waiting(saved); return@Frame }
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NoDate(stringResource(R.string.dn_no), no, date, hi) { date = it; touched = true }
                val owe = party?.balance
                PartyField(
                    partyId?.let { partyName }, stringResource(R.string.pu_choose), "Supplier",
                    if (owe == null) null else if (owe.signum() < 0) stringResource(R.string.px_to_pay, m2(owe.abs())) else stringResource(R.string.sl_no_dues), editId == null,
                ) { pickSup = true }
                T(stringResource(R.string.dn_goods), size = 12.sp, colour = Colours.Text3)

                SectionTitle(stringResource(R.string.dn_against))
                val all = bills.data
                val theirs = all.orEmpty().filter { !it.cancelled && it.party?.id == partyId }
                when {
                    partyId == null -> T(stringResource(R.string.dn_choose_first), size = 12.sp, colour = Colours.Text3)
                    all == null -> Waiting(bills)
                    theirs.isEmpty() -> T(stringResource(R.string.dn_no_bills), size = 12.sp, colour = Colours.Text3)
                    else -> {
                        if (theirs.size > 6) Field(null, find, { find = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.cn_find), leading = Icons.Search)
                        val t = find.trim().lowercase()
                        // the chosen one stays in sight; the rest, newest first, up to 10 (search finds the others)
                        val shown = theirs.filter { it.id == bill?.id } + theirs.filter { it.id != bill?.id && (t.isEmpty() || (it.number + " " + it.supplierRef + " " + Format.date(it.date, hi)).lowercase().contains(t)) }.take(10)
                        if (shown.isEmpty()) T(stringResource(R.string.dl_none), size = 12.sp, colour = Colours.Text3)
                        else Grp { shown.forEachIndexed { k, b -> if (k > 0) Line(); BillTick(BillRow(id = b.id, number = b.number, date = b.date, total = b.total, balance = b.balance), b.id == bill?.id, opening == b.id, false, hi) { tick(b.id, b.number) } } }
                        T(stringResource(R.string.dn_one), size = 12.sp, colour = Colours.Text3)
                    }
                }

                if (lines.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionTitle(bill?.let { stringResource(R.string.cn_items_of, it.number) } ?: stringResource(R.string.cn_other_items)) }
                        if (lines.any { (it.max?.signum() ?: 0) > 0 }) LinkButton(stringResource(R.string.cn_all), { touched = true; lines = DebitMaths.returnAll(lines) })
                    }
                    Grp {
                        lines.forEachIndexed { k, l ->
                            if (k > 0) Line()
                            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val none = l.max != null && l.max.signum() <= 0
                                Column(Modifier.weight(1f)) {
                                    T(l.name, oneLine = true)
                                    T(
                                        if (none) stringResource(R.string.cn_already) else if (l.max == null) stringResource(R.string.cn_each, Format.inr(l.net)) else stringResource(R.string.cn_can, qty(l.max) + " " + l.unit, Format.inr(l.net)),
                                        size = 12.sp, colour = Colours.Text3,
                                    )
                                    if (l.batchNo.isNotBlank()) T(batchText(l.batchNo, l.expiry, hi), size = 12.sp, colour = Colours.Text3)
                                }
                                if (!none) QtyStepper(l.qty, l.max, { say(ctx, ctx.getString(R.string.cn_only, qty(l.max!!) + " " + l.unit, bill?.number.orEmpty())) }) { q -> touched = true; lines = lines.mapIndexed { i, x -> if (i == k) x.copy(qty = q) else x } }
                            }
                        }
                    }
                }

                Box { ChoiceField(stringResource(R.string.cn_reason), reasonWord(DebitMaths.REASONS[reason])) { pickReason = true } }

                val s = DebitMaths.totals(lines, terms, gst)
                val any = DebitMaths.qty(lines)
                val total = if (any.signum() > 0) s.total else BigDecimal.ZERO
                BoxCol {
                    TL(stringResource(R.string.dn_items), qty(any))
                    if (any.signum() > 0) {
                        if (s.billDiscount.signum() > 0) TL(stringResource(R.string.sl_discount), "−₹" + inr(s.billDiscount), Colours.Red)
                        if (gst) { TL(stringResource(R.string.cn_value), "₹" + inr(s.taxable)); TL("GST", "₹" + inr(s.tax)) }
                        if (s.roundOff.signum() != 0) TL(stringResource(R.string.sl_round), (if (s.roundOff.signum() < 0) "−" else "+") + "₹" + inr(s.roundOff.abs()))
                    }
                    TL(stringResource(R.string.dn_total), "₹" + inr(total), big = true)
                }
                if (terms.rcm && gst) T(stringResource(R.string.pb_rcm), size = 12.sp, colour = Colours.Text3)
                if (total.signum() > 0) {
                    val (off, credit) = DebitMaths.split(total, bill, was)
                    val b = bill
                    if (b != null && off.signum() > 0) T(stringResource(R.string.dn_off, inr(off), b.number), size = 12.sp, colour = Colours.Text3)
                    if (credit.signum() > 0) T(stringResource(R.string.dn_credit, inr(credit)), size = 12.sp, colour = Colours.Text3)
                }
            }
        }
        if (pickSup) {
            BackHandler { pickSup = false }
            CustomerPick(api, { pickSup = false }, supplier = true) { id, name -> if (id != partyId) { partyId = id; partyName = name; bill = null; opening = null; lines = emptyList(); find = "" }; pickSup = false }
        }
        if (pickReason) {
            BackHandler { pickReason = false }
            ChoiceSheet(stringResource(R.string.cn_reason), DebitMaths.REASONS.map { reasonWord(it) }, reason, { pickReason = false }) { if (it != reason) touched = true; reason = it; pickReason = false }
        }
        if (leave) {
            BackHandler { leave = false }
            Dim({ leave = false }, centre = true) {
                ConfirmBox(stringResource(R.string.eb_leave_q), stringResource(R.string.dn_leave_t), stringResource(R.string.keep), stringResource(R.string.eb_leave), { leave = false }, { leave = false; onBack() })
            }
        }
        if (pass) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.eb_pass_t, no), stringResource(R.string.dn_pass_edit), passErr, tries, busy, { pass = false; passErr = null }) { save(it) }
        }
    }
}
