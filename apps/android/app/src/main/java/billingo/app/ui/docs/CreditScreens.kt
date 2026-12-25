package billingo.app.ui.docs

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BillRow
import billingo.app.data.CreditDoc
import billingo.app.data.CreditLine
import billingo.app.data.CreditRow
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
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.MenuRow
import billingo.app.ui.sale.MenuRows
import billingo.app.ui.sale.TL
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"

private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun n(s: String?) = DocMaths.num(s)
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun inr(v: BigDecimal) = Format.inr(v)
private fun qty(v: BigDecimal) = Format.qty(v.toPlainString())

/** Adjusted, ↑ Refunded or Cancelled (design KD.cn). */
@Composable
private fun CreditBadge(cancelled: Boolean, settle: String) = when {
    cancelled -> Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey, struck = true)
    settle == "refund" -> Badge(stringResource(R.string.cn_refunded), BadgeKind.Credit)
    else -> Badge(stringResource(R.string.cn_adjusted), BadgeKind.Info)
}

/** The server's reason in the phone's words. */
@Composable
private fun reasonName(r: String) = when (CreditMaths.REASONS.indexOf(r)) {
    0 -> stringResource(R.string.cn_r_damaged)
    1 -> stringResource(R.string.cn_r_wrong)
    2 -> stringResource(R.string.cn_r_extra)
    3 -> stringResource(R.string.cn_r_mind)
    4 -> stringResource(R.string.cn_r_rate)
    5 -> stringResource(R.string.cn_r_other)
    else -> r
}

/**
 * Credit Notes (design 7.4e cnlist): Returns Value and how many, search, the status choice (All,
 * Adjusted, Refunded, Cancelled), each note with "CN-0005 | 14 Nov 2026", its total and badge.
 */
@Composable
fun CreditsScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (CreditRow) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.creditNotes() }
    val hi = hindi()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.p_all), stringResource(R.string.cn_adjusted), stringResource(R.string.cn_refunded), stringResource(R.string.b_cancelled))
    val counter = stringResource(R.string.sl_counter_name)
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_credit_notes), onBack = onBack, foot = if (!LocalCan.current("sales.create")) null else ({
            Btn(stringResource(R.string.cn_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
        })) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (value, count) = CreditMaths.summary(all)
                    DocSum(stringResource(R.string.cn_sum_value) to "₹" + m2(value), stringResource(R.string.m_credit_notes) to count.toString())
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { CreditMaths.matches(it, f, query) }
                if (shown.isEmpty()) item {
                    if (all.isEmpty()) EmptyState(Icons.Back, stringResource(R.string.cn_none), stringResource(R.string.cn_none_sub), null, null)
                    else EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null)
                }
                items(shown, key = { it.id }) { c ->
                    ListRow(c.partyName.ifBlank { counter }, c.number + " | " + Format.date(c.date, hi), { onOpen(c) }) {
                        T(m2(n(c.total)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = c.cancelled)
                        CreditBadge(c.cancelled, c.settle)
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
 * A credit note's page (design 7.4e cnview): its total and badge, the customer, the bills it
 * returns, the reason and how it was settled, the items, and value, GST and total. ⋮ has Edit
 * Credit Note (as on the computer) and Cancel Credit Note.
 */
@Composable
fun CreditScreen(
    api: Api, id: String, number: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onEdit: () -> Unit, onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    // the list's row has the bills and the credit left; the document has the items and the GST
    val both = load(version = version) { api.creditNotes().firstOrNull { it.id == id } to api.saleDoc(id) }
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
                api.cancelSale(id, passcode)
                pass = false; ask = false
                say(ctx, ctx.getString(R.string.dv_cancelled, number))
                onChanged()
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { ask = false; passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { Toast.makeText(ctx, why(ctx, e), Toast.LENGTH_LONG).show(); ask = false; pass = false }
            } finally { busy = false }
        }
    }

    val c = both.data?.first
    val can = LocalCan.current
    val mine = can.edits(c?.mine ?: false)
    val d = both.data?.second
    Box(Modifier.fillMaxSize()) {
        Frame(
            c?.number ?: number, c?.date?.let { Format.date(it, hi) }, onBack,
            right = { if (c != null && !c.cancelled && ((mine && can("sales.create")) || can("sales.cancel"))) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) },
        ) {
            if (both.data == null) { Waiting(both); return@Frame }
            if (c == null || d == null) { T(stringResource(R.string.cn_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(R.string.cn_total), "₹" + m2(n(c.total))) { CreditBadge(c.cancelled, c.settle) }
                PartyCard(c.partyName.ifBlank { stringResource(R.string.sl_counter_name) }, c.party?.let { p -> { onParty(p.id, p.name) } })
                BoxCol {
                    if (c.against.isNotEmpty()) TL(stringResource(R.string.cn_against), c.against.joinToString(", "))
                    TL(stringResource(R.string.cn_reason), reasonName(c.reason))
                    TL(stringResource(R.string.cn_settled_as), if (c.settle == "refund") stringResource(R.string.cn_refund_by, modeName(c.refundMode)) else stringResource(R.string.cn_adj_in))
                    if (n(c.unused).signum() > 0) TL(stringResource(R.string.cn_unused), "₹" + inr(n(c.unused)))
                }
                SectionTitle(stringResource(R.string.cn_returned))
                LineRows(d.lines, true)
                BoxCol {
                    if (d.taxMode == "gst") {
                        TL(stringResource(R.string.cn_value), "₹" + inr(n(d.taxable)))
                        TL("GST", "₹" + inr(n(d.tax)))
                    }
                    TL(stringResource(R.string.sl_total), "₹" + inr(n(d.total)), big = true)
                }
            }
        }
        if (menu && c != null) {
            BackHandler { menu = false }
            Dim({ menu = false }) {
                Sheet(stringResource(R.string.more_options)) {
                    MenuRows(
                        (mine && can("sales.create")) to { MenuRow(Icons.Edit, stringResource(R.string.cn_edit), null) { menu = false; onEdit() } },
                        can("sales.cancel") to { DangerRow(Icons.Close, stringResource(R.string.cn_cancel)) { menu = false; ask = true } },
                    )
                }
            }
        }
        if (ask && c != null) {
            BackHandler { ask = false }
            val text = (if (c.settle == "refund") stringResource(R.string.cn_cancel_refund, inr(n(c.total))) else stringResource(R.string.cn_cancel_adj, c.partyName, inr(n(c.total)))) +
                "\n\n" + stringResource(R.string.dv_never_deleted)
            Dim({ ask = false }, centre = true, canClose = !busy) {
                ConfirmBox(stringResource(R.string.dv_cancel_q, c.number), text, stringResource(R.string.go_back), stringResource(R.string.dv_yes_cancel), { ask = false }, { if (!busy) cancel(null) })
            }
        }
        if (pass && c != null) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.dv_cancel_q, c.number), stringResource(R.string.pc_cancel_text), passErr, tries, busy, { pass = false; passErr = null }) { cancel(it) }
        }
    }
}

/**
 * New / Edit Credit Note (design 7.4e cnform): the number and date, the customer (or Counter Sales,
 * which can only be refunded), their bills to tick, what came back of each bill's items (never more
 * than was sold and not returned yet), the reason, how to settle it, and the total with its GST.
 */
@Composable
fun CreditFormScreen(api: Api, features: List<String>, editId: String?, onBack: () -> Unit, onSaved: (id: String, number: String) -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(false) }
    var partyId by remember { mutableStateOf<String?>(null) }
    var partyName by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Format.todayIso()) }
    var no by remember { mutableStateOf("") }
    var ticked by remember { mutableStateOf<List<String>>(emptyList()) }
    var opening by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf<List<CreditMaths.Line>>(emptyList()) }
    var reason by remember { mutableIntStateOf(0) }
    var settle by remember { mutableIntStateOf(0) }
    var find by remember { mutableStateOf("") }
    var pickCust by remember { mutableStateOf(editId == null) }
    var pickReason by remember { mutableStateOf(false) }
    var pickSettle by remember { mutableStateOf(false) }
    var pickBatch by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var pass by remember { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    // the one-time key: the same for every try of the same note, a new one when the note changed
    var sent by remember { mutableStateOf("" to "") }

    val bills = load { api.bills() }
    val shop = load { api.settings() }
    val batchOn = "batch_no" in features
    val stock = load(batchOn) { if (batchOn) api.itemsFull().filter { it.trackBatch }.map { it.id }.toSet() to api.batches() else emptySet<String>() to emptyMap() }

    // a saved one: as it was, with what can come back leaving out this note
    val saved = load(editId) {
        editId?.let { e ->
            val doc: CreditDoc = api.creditNote(e)
            val ids = doc.lines.mapNotNull { it.invoiceId }.distinct()
            Triple(doc, ids, ids.flatMap { b -> CreditMaths.lines(b, api.returnable(b, e), doc) } + CreditMaths.loose(doc))
        }
    }
    LaunchedEffect(saved.data) {
        val (doc, ids, l) = saved.data ?: return@LaunchedEffect
        if (chosen) return@LaunchedEffect
        chosen = true; partyId = doc.partyId; date = doc.date; no = doc.number; ticked = ids; lines = l
        reason = CreditMaths.REASONS.indexOf(doc.reason).coerceAtLeast(0)
        settle = if (doc.settle == "refund") CreditMaths.SETTLE.indexOf("refund" to doc.refundMode).coerceAtLeast(1) else 0
        try { partyName = doc.partyId?.let { api.party(it).name }.orEmpty() } catch (_: ApiError) {}
    }
    // the next number (shown, never typed)
    LaunchedEffect(editId, date) { if (editId == null) try { no = api.nextSaleNumber(date, "credit_note").number } catch (_: ApiError) {} }

    val counter = chosen && partyId == null

    fun customer(id: String?, name: String) {
        pickCust = false
        if (chosen && id == partyId) return
        chosen = true; partyId = id; partyName = name; ticked = emptyList(); lines = emptyList(); find = ""; opening = null
        // a counter sale has no account to adjust in: the money is refunded
        settle = if (id == null) 1 else 0
    }

    fun tick(b: BillRow) {
        if (opening != null) return
        touched = true
        if (b.id in ticked) { ticked = ticked - b.id; lines = lines.filter { it.bill != b.id }; return }
        opening = b.id
        val who = partyId
        scope.launch {
            try {
                val can = api.returnable(b.id, editId)
                if (who == partyId && opening == b.id) { ticked = ticked + b.id; lines = lines + CreditMaths.lines(b.id, can) }
            } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { if (opening == b.id) opening = null }
        }
    }

    fun setLine(k: Int, f: (CreditMaths.Line) -> CreditMaths.Line) { touched = true; lines = lines.mapIndexed { i, l -> if (i == k) f(l) else l } }

    fun save(passcode: String? = null) {
        if (busy) return
        if (!chosen) { say(ctx, ctx.getString(R.string.pr_need_cust)); pickCust = true; return }
        if (lines.none { (it.qty?.signum() ?: 0) > 0 }) { say(ctx, ctx.getString(R.string.cn_need_qty)); return }
        val body = CreditMaths.body(partyId, date, CreditMaths.REASONS[reason], settle, lines)
        if (sent.first != body.toString()) sent = body.toString() to UUID.randomUUID().toString()
        busy = true
        scope.launch {
            try {
                val r = api.saveCreditNote(body, sent.second, editId, passcode)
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
    BackHandler(enabled = touched && !leave) { leave = true }
    val settleNames = listOf(stringResource(R.string.cn_s_adj), stringResource(R.string.cn_s_cash), stringResource(R.string.cn_s_upi), stringResource(R.string.cn_s_bank))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId != null) R.string.cn_edit else R.string.cn_new), onBack = close, foot = {
            Btn(stringResource(R.string.cn_save), { save() }, Modifier.weight(1f), Kind.Green, Icons.Check, busy = busy)
        }) {
            if (editId != null && !chosen) { Waiting(saved); return@Frame }
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(Size.Radius)
                Row(Modifier.fillMaxWidth().background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        T(stringResource(R.string.cn_no), size = 11.5.sp, weight = FontWeight.SemiBold, colour = Colours.Text3, oneLine = true)
                        T(no.ifBlank { "…" }, size = 14.sp, weight = FontWeight.Bold, oneLine = true)
                    }
                    Column(
                        Modifier.weight(1f).heightIn(min = Size.Tap).clickable(role = Role.Button) {
                            val (y, mo, dd) = date.split("-").map { it.toInt() }
                            DatePickerDialog(ctx, { _, yy, mm, d2 -> touched = touched || editId != null; date = "%04d-%02d-%02d".format(java.util.Locale.ROOT, yy, mm + 1, d2) }, y, mo - 1, dd).show()
                        }.padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        T(stringResource(R.string.sl_date), size = 11.5.sp, weight = FontWeight.SemiBold, colour = Colours.Text3, oneLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            T(Format.date(date, hi), size = 14.sp, weight = FontWeight.Bold, oneLine = true)
                            Icon(Icons.Next, contentDescription = null, tint = Colours.Blue, modifier = Modifier.size(16.dp).rotate(90f))
                        }
                    }
                }
                val small = RoundedCornerShape(Size.RadiusSmall)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Size.Tap).background(Colours.Card, small).border(1.dp, Colours.Border, small)
                        .clickable(role = Role.Button) { pickCust = true }.padding(horizontal = 10.dp).semantics { contentDescription = "Customer" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.User, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp))
                    if (!chosen) T(stringResource(R.string.sl_choose_customer), Modifier.weight(1f), colour = Colours.Text3, oneLine = true)
                    else T(if (counter) stringResource(R.string.cn_counter) else partyName.ifBlank { "…" }, Modifier.weight(1f), oneLine = true)
                    Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp).rotate(90f))
                }
                T(stringResource(R.string.cn_goods), size = 12.sp, colour = Colours.Text3)

                SectionTitle(stringResource(R.string.cn_against))
                val all = bills.data
                val theirs = all.orEmpty().filter { !it.cancelled && it.party?.id == partyId }
                when {
                    !chosen -> T(stringResource(R.string.cn_choose_first), size = 12.sp, colour = Colours.Text3)
                    all == null -> Waiting(bills)
                    theirs.isEmpty() -> T(stringResource(R.string.cn_no_bills), size = 12.sp, colour = Colours.Text3)
                    else -> {
                        if (theirs.size > 6) Field(null, find, { find = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.cn_find), leading = Icons.Search)
                        val t = find.trim().lowercase()
                        // the ticked ones stay in sight; the rest, newest first, up to 10 (search finds the others)
                        val shown = theirs.filter { it.id in ticked } + theirs.filter { it.id !in ticked && (t.isEmpty() || (it.number + " " + it.partyName.orEmpty() + " " + Format.date(it.date, hi)).lowercase().contains(t)) }.take(10)
                        if (shown.isEmpty()) T(stringResource(R.string.dl_none), size = 12.sp, colour = Colours.Text3)
                        else Grp { shown.forEachIndexed { k, b -> if (k > 0) Line(); BillTick(b, b.id in ticked, opening == b.id, counter, hi) { tick(b) } } }
                    }
                }

                for (b in ticked + (if (lines.any { it.bill == null }) listOf(null) else emptyList())) {
                    val billNo = all?.firstOrNull { it.id == b }?.number ?: "…"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionTitle(if (b == null) stringResource(R.string.cn_other_items) else stringResource(R.string.cn_items_of, billNo)) }
                        if (b != null && lines.any { it.bill == b && (it.max?.signum() ?: 0) > 0 }) LinkButton(stringResource(R.string.cn_all), { touched = true; lines = CreditMaths.returnAll(lines, b) })
                    }
                    Grp {
                        lines.withIndex().filter { it.value.bill == b }.forEachIndexed { i, (k, l) ->
                            if (i > 0) Line()
                            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(l.name, oneLine = true)
                                    val none = l.max != null && l.max.signum() <= 0
                                    T(
                                        if (none) stringResource(R.string.cn_already) else if (l.max == null) stringResource(R.string.cn_each, m2(l.price)) else stringResource(R.string.cn_can, qty(l.max) + " " + l.unit, m2(l.price)),
                                        size = 12.sp, colour = Colours.Text3,
                                    )
                                    if (batchOn && l.item in stock.data?.first.orEmpty() && (l.qty?.signum() ?: 0) > 0) Row(
                                        Modifier.heightIn(min = Size.Tap).clickable(role = Role.Button) { pickBatch = k }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        T(batchWord(l, stock.data?.second?.get(l.item).orEmpty()), size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Blue, oneLine = true)
                                        Icon(Icons.Next, contentDescription = null, tint = Colours.Blue, modifier = Modifier.size(14.dp).rotate(90f))
                                    }
                                }
                                if (l.max == null || l.max.signum() > 0)
                                    QtyStepper(l.qty, l.max, { say(ctx, ctx.getString(R.string.cn_only, qty(l.max!!) + " " + l.unit, billNo)) }) { q -> setLine(k) { it.copy(qty = q) } }
                            }
                        }
                    }
                }

                Box { ChoiceField(stringResource(R.string.cn_reason), reasonName(CreditMaths.REASONS[reason])) { pickReason = true } }
                Box { ChoiceField(stringResource(R.string.cn_settle), settleNames[settle]) { pickSettle = true } }
                if (counter) T(stringResource(R.string.cn_counter_note), size = 12.sp, colour = Colours.Text3)

                val gst = shop.data?.let(CreditMaths::gstOn) ?: false
                val s = CreditMaths.sum(lines, gst)
                BoxCol {
                    TL(stringResource(R.string.cn_returned), qty(s.qty))
                    if (gst) { TL(stringResource(R.string.cn_value), "₹" + inr(s.value)); TL("GST", "₹" + inr(s.gst)) }
                    TL(stringResource(R.string.cn_total), "₹" + inr(s.total), big = true)
                }
            }
        }
        if (pickCust) {
            BackHandler { pickCust = false }
            CustomerPick(api, { pickCust = false }, { customer(null, "") }) { id, name -> customer(id, name) }
        }
        if (pickReason) {
            BackHandler { pickReason = false }
            ChoiceSheet(stringResource(R.string.cn_reason), CreditMaths.REASONS.map { reasonName(it) }, reason, { pickReason = false }) { if (it != reason && editId != null) touched = true; reason = it; pickReason = false }
        }
        if (pickSettle) {
            BackHandler { pickSettle = false }
            // a counter sale can only be refunded
            val from = if (counter) 1 else 0
            ChoiceSheet(stringResource(R.string.cn_settle), settleNames.drop(from), settle - from, { pickSettle = false }) { if (it + from != settle && editId != null) touched = true; settle = it + from; pickSettle = false }
        }
        lines.getOrNull(pickBatch)?.let { l ->
            BackHandler { pickBatch = -1 }
            val their = stock.data?.second?.get(l.item).orEmpty().filter { it.id != null }
            // without a bill there are no "batches sold"
            val ids: List<String?> = (if (l.bill != null) listOf(CreditLine.SOLD) else emptyList()) + listOf<String?>(null) + their.map { it.id }
            ChoiceSheet(stringResource(R.string.cn_batch), ids.map { batchWord(l.copy(batch = it), their) }, ids.indexOf(l.batch).coerceAtLeast(0), { pickBatch = -1 }) { i -> setLine(pickBatch) { it.copy(batch = ids[i]) }; pickBatch = -1 }
        }
        if (leave) {
            BackHandler { leave = false }
            Dim({ leave = false }, centre = true) {
                ConfirmBox(stringResource(R.string.eb_leave_q), stringResource(R.string.cn_leave_t), stringResource(R.string.keep), stringResource(R.string.eb_leave), { leave = false }, { leave = false; onBack() })
            }
        }
        if (pass) {
            BackHandler { pass = false }
            PasscodeSheet(stringResource(R.string.eb_pass_t, no), stringResource(R.string.cn_pass_edit), passErr, tries, busy, { pass = false; passErr = null }) { save(it) }
        }
    }
}

/** Where a tracked item's goods go back: the batches the bill sold, No Batch, or one batch. */
@Composable
private fun batchWord(l: CreditMaths.Line, all: List<billingo.app.data.StockBatch>): String = when {
    l.batch == null || (l.batch == CreditLine.SOLD && l.bill == null) -> stringResource(R.string.cn_b_none)
    l.batch == CreditLine.SOLD -> stringResource(R.string.cn_b_sold)
    else -> stringResource(R.string.cn_b_to, all.firstOrNull { it.id == l.batch }?.no ?: "…")
}

/** One bill to tick (.srow.cpr): its number, date and total; a counter sale also shows its name. */
@Composable
internal fun BillTick(b: BillRow, on: Boolean, opening: Boolean, counter: Boolean, hi: Boolean, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Checkbox, onClick = onTap).padding(horizontal = 12.dp, vertical = 6.dp).semantics { contentDescription = b.number },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val box = RoundedCornerShape(6.dp)
        Box(Modifier.size(22.dp).background(if (on) Colours.Blue else Colours.Card, box).border(2.dp, if (on) Colours.Blue else Colours.Text3, box), contentAlignment = Alignment.Center) {
            if (on) Icon(Icons.Check, contentDescription = null, tint = Colours.OnColour, modifier = Modifier.size(14.dp))
        }
        Column(Modifier.weight(1f)) {
            T(b.number + (if (counter && !b.partyName.isNullOrBlank()) " · " + b.partyName else ""), oneLine = true)
            T(Format.date(b.date, hi) + " · " + stringResource(R.string.pr_bill_of, m2(n(b.total))), size = 12.sp, colour = Colours.Text3)
        }
        if (opening) T("…", colour = Colours.Text3)
    }
}
