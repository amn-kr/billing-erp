package billingo.app.ui.money

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.Cheque
import billingo.app.data.MoneyAccount
import billingo.app.ui.docs.DocSum
import billingo.app.ui.docs.LinkTL
import billingo.app.ui.docs.PartyCard
import billingo.app.ui.docs.ViewHead
import billingo.app.ui.parties.DateField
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
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.TL
import billingo.app.ui.theme.Colours
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun ChequeBadge(status: String) = when (status) {
    "cleared" -> Badge(stringResource(R.string.cq_cleared), BadgeKind.Paid)
    "bounced" -> Badge(stringResource(R.string.cq_bounced), BadgeKind.Due)
    else -> Badge(stringResource(R.string.cq_pending), BadgeKind.Credit)
}

/**
 * Cheques (design 7.4g cqlist): ↓ To Clear and ↑ Issued, Pending; search; All, Pending, Cleared or
 * Bounced. As on the web a cheque goes straight from pending to cleared: it has no "deposited" step.
 */
@Composable
fun ChequesScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (Cheque) -> Unit) {
    val hi = hindi()
    val list = load(version = version) { api.cheques() }
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.cq_all), stringResource(R.string.cq_pending), stringResource(R.string.cq_cleared), stringResource(R.string.cq_bounced))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_cheques), onBack = onBack) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val s = MoneyMaths.chequeSummary(all)
                    DocSum(stringResource(R.string.cq_to_clear, s.toClear) to "₹" + m2(s.inAmount), stringResource(R.string.cq_issued_pending) to "₹" + m2(s.outAmount))
                }
                item { SearchAndChoice(query, { query = it }, names[f]) { pick = true } }
                val shown = all.filter { MoneyMaths.chequeMatches(it, f, query) }
                if (all.isEmpty()) item { EmptyState(Icons.Rupee, stringResource(R.string.cq_none), stringResource(R.string.cq_none_sub), null, null) }
                else if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { c ->
                    ListRow(c.party.ifBlank { c.number }, stringResource(R.string.cq_no, c.ref.ifBlank { "—" }) + " | " + Format.date(c.date, hi) + " · " + stringResource(if (c.received) R.string.cq_received else R.string.cq_issued), { onOpen(c) }) {
                        T(m2(n(c.amount)), weight = FontWeight.Bold, numbers = true, oneLine = true)
                        ChequeBadge(c.status)
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.m_cheques), names, f, { pick = false }) { f = it; pick = false }
        }
    }
}

/**
 * A cheque (design 7.4g cqview): its amount and state, the party, the payment it belongs to (opens),
 * and what the bank did. Pending: Mark Bounced or Mark Cleared. Cleared or bounced: Undo.
 */
@Composable
fun ChequeScreen(
    api: Api, id: String, version: Int, onBack: () -> Unit, onParty: (id: String, name: String) -> Unit,
    /** [what]: in (payment received), out (payment made) or ex (expense) */
    onDoc: (what: String, id: String, number: String) -> Unit, onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val row = load(id, version = version) { api.cheques().firstOrNull { it.id == id } }
    val accounts = load { api.accounts() }
    var act by rememberSaveable { mutableStateOf("") }
    val g = rememberGuard()
    val c = row.data
    val no = c?.ref?.ifBlank { c.number } ?: ""

    fun openDoc(q: Cheque) {
        scope.launch {
            try {
                val (what, doc) = if (q.received) "in" to api.receipts().firstOrNull { it.number == q.number }?.id
                    else api.paymentsMade().firstOrNull { it.number == q.number }?.id?.let { "out" to it } ?: ("ex" to api.expenses().firstOrNull { it.number == q.number && it.src == "ex" }?.id)
                if (doc == null) say(ctx, ctx.getString(R.string.pr_gone)) else onDoc(what, doc, q.number)
            } catch (e: ApiError) { say(ctx, why(ctx, e)) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Frame(
            stringResource(R.string.cq_no, no), c?.date?.let { Format.date(it, hi) }, onBack,
            foot = if (c == null) null else ({
                if (c.status == "pending") {
                    Btn(stringResource(R.string.cq_mark_bounced), { act = "bounce" }, Modifier.weight(1f), Kind.Delete)
                    Btn(stringResource(R.string.cq_mark_cleared), { act = "clear" }, Modifier.weight(1f), Kind.Green)
                } else Btn(stringResource(R.string.cq_undo), { act = "undo" }, Modifier.weight(1f), Kind.Line, busy = g.busy)
            }),
        ) {
            if (c == null) { if (row.loading || row.problem != null) Waiting(row) else T(stringResource(R.string.cq_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(if (c.received) R.string.cq_from_customer else R.string.cq_given), "₹" + m2(n(c.amount)), if (c.received) Colours.Green else Colours.Red) { ChequeBadge(c.status) }
                if (c.party.isNotBlank()) PartyCard(c.party, c.partyId?.let { p -> { onParty(p, c.party) } })
                BoxCol {
                    TL(stringResource(R.string.sm_cheque_no), c.ref.ifBlank { "—" })
                    LinkTL(stringResource(R.string.cq_payment), c.number) { openDoc(c) }
                    if (c.against.isNotBlank()) TL(stringResource(R.string.cq_against), c.against)
                    val a = accounts.data?.firstOrNull { it.id == c.accountId }
                    if (a != null) AccountTL(stringResource(if (c.status == "bounced") R.string.ac_bank else if (c.received) R.string.cq_deposited_in else R.string.px_from), accountName(a))
                    c.statusDate?.let { TL(stringResource(if (c.status == "bounced") R.string.cq_bounced_on else R.string.cq_cleared_on), Format.date(it, hi)) }
                    if (c.status == "bounced") {
                        TL(stringResource(R.string.cq_charges), "₹" + m2(n(c.charges)), Colours.Red)
                        if (c.note.isNotBlank()) TL(stringResource(R.string.cq_reason), c.note)
                    }
                }
                if (c.status == "bounced" && c.partyId != null) Note(stringResource(if (c.received) R.string.cq_owes_again else R.string.cq_you_owe, c.party))
            }
        }
        if (c != null && (act == "clear" || act == "bounce")) {
            val banks = accounts.data
            if (banks == null) LaunchedEffect(Unit) { say(ctx, ctx.getString(R.string.mo_wait)); act = "" }
            else if (banks.none { !it.cash }) LaunchedEffect(Unit) { say(ctx, ctx.getString(R.string.mo_need_bank)); act = "" }
            else ChequeAct(api, c, act == "bounce", banks, { act = "" }) { act = ""; onChanged() }
        }
        if (c != null && act == "undo") {
            BackHandler { act = "" }
            Dim({ act = "" }, centre = true, canClose = !g.busy) {
                ConfirmBox(stringResource(R.string.cq_undo_q), stringResource(R.string.cq_undo_t), stringResource(R.string.keep), stringResource(R.string.cq_undo), { act = "" }, {
                    g.run { pass -> try { api.undoCheque(c.id, pass) } finally { act = "" }; say(ctx, ctx.getString(R.string.cq_undone, no)); onChanged() }
                }, danger = false)
            }
        }
        GuardSheet(g, stringResource(R.string.cq_undo_q), stringResource(R.string.mo_pass_edit))
    }
}

/** Mark Cleared (which bank, and when) or Cheque Bounced? (design 7.4g cqbnc: also the bank's charges and the reason). */
@Composable
private fun ChequeAct(api: Api, c: Cheque, bounce: Boolean, accounts: List<MoneyAccount>, onClose: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val banks = accounts.filter { !it.cash }
    var bank by remember { mutableStateOf(MoneyMaths.usualBank(accounts)!!) }
    var date by remember { mutableStateOf(Format.todayIso()) }
    var charges by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val no = c.ref.ifBlank { c.number }
    fun save() {
        if (busy) return
        busy = true
        val body = buildJsonObject { put("accountId", bank.id); put("date", date); if (bounce) { put("charges", charges.ifBlank { "0" }); put("note", reason.trim()) } }
        scope.launch {
            try {
                if (bounce) api.bounceCheque(c.id, body) else api.clearCheque(c.id, body)
                say(ctx, if (bounce) ctx.getString(R.string.cq_bounced_ok, no) else ctx.getString(R.string.cq_cleared_ok, no, bank.name))
                onDone()
            } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { busy = false }
        }
    }
    val fields: @Composable () -> Unit = {
        ChoiceField(stringResource(if (bounce) R.string.ac_bank else if (c.received) R.string.cq_deposited_in else R.string.px_from), bank.name) { pick = true }
        DateField(stringResource(R.string.sl_date), date, hi, "") { date = it }
    }
    if (bounce) FormBox(
        stringResource(R.string.cq_bounced_q), if (c.partyId != null) stringResource(R.string.cq_bounce_t, c.number) else "", stringResource(R.string.go_back), stringResource(R.string.cq_mark_bounced), onClose, { save() }, busy, danger = true,
    ) {
        fields()
        Field(stringResource(R.string.cq_bank_charges), charges, { charges = MoneyMaths.typed(it) }, placeholder = "0", prefix = "₹", keyboard = AmountKeys)
        Field(stringResource(R.string.cq_reason), reason, { reason = it.take(200) }, placeholder = stringResource(R.string.cq_reason_ph), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
    } else FormSheet(stringResource(R.string.cq_no, no) + " · ₹" + m2(n(c.amount)), stringResource(R.string.cq_mark_cleared), onClose, { save() }, busy) {
        fields()
        T(stringResource(if (c.received) R.string.cq_clear_in else R.string.cq_clear_out), size = 12.sp, colour = Colours.Text3)
    }
    if (pick) {
        BackHandler { pick = false }
        ChoiceSheet(stringResource(R.string.ac_bank), banks.map { it.name }, banks.indexOf(bank), { pick = false }) { bank = banks[it]; pick = false }
    }
}
