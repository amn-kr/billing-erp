package billingo.app.ui.docs

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import billingo.app.data.CommissionAgent
import billingo.app.data.CommissionRule
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"

private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun n(s: String?) = DocMaths.num(s)
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun amount(v: String) = v.filter { it.isDigit() || it == '.' }.take(12)

/** To Pay, No Dues, or To Recover (more was paid than is earned: goods came back later). */
@Composable
private fun DueBadge(due: BigDecimal) = when (due.signum()) {
    1 -> Badge(stringResource(R.string.cm_to_pay), BadgeKind.Due)
    0 -> Badge(stringResource(R.string.cm_no_dues), BadgeKind.Grey)
    else -> Badge(stringResource(R.string.cm_recover), BadgeKind.Credit)
}

/**
 * Commission (design 7.4e cmlist): ↑ Payable Now and Paid This Month, search, the choice (All,
 * Payable, No Dues), each agent with their mobile, what is payable and its word. The gear opens
 * Commission Rules; Add Agent is at the bottom.
 */
@Composable
fun CommissionScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (CommissionAgent) -> Unit, onChanged: () -> Unit) {
    val list = load(version = version) { api.commission() }
    val today = Format.todayIso()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var add by rememberSaveable { mutableStateOf(false) }
    var rules by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.p_all), stringResource(R.string.cm_payable), stringResource(R.string.cm_no_dues))
    Box(Modifier.fillMaxSize()) {
        Frame(
            stringResource(R.string.m_commission), onBack = onBack,
            right = { IconBtn(Icons.Gear, stringResource(R.string.cm_rules), { rules = true }) },
            foot = { Btn(stringResource(R.string.cm_add), { add = true }, Modifier.weight(1f), Kind.Blue, Icons.Plus) },
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (due, paid) = CommissionMaths.summary(all, today)
                    DocSum(stringResource(R.string.cm_sum_due) to "₹" + m2(due), stringResource(R.string.cm_sum_paid) to "₹" + m2(paid), aColour = if (due.signum() > 0) Colours.Red else Colours.Text)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { CommissionMaths.matches(it, f, query) }
                if (shown.isEmpty()) item {
                    if (all.isEmpty()) EmptyState(Icons.User, stringResource(R.string.cm_none), stringResource(R.string.cm_none_sub), null, null)
                    else EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null)
                }
                items(shown, key = { it.id }) { e ->
                    ListRow(e.name, listOfNotNull(e.phone.takeIf { it.isNotBlank() }?.let { "+91 $it" }, e.city.takeIf { it.isNotBlank() }).joinToString(" · "), { onOpen(e) }) {
                        T(m2(n(e.due).abs()), weight = FontWeight.Bold, numbers = true, oneLine = true)
                        DueBadge(n(e.due))
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.cm_show), names, f, { pick = false }) { f = it; pick = false }
        }
        if (add) {
            BackHandler { add = false }
            AgentSheet(api, null, { add = false }) { add = false; onChanged() }
        }
        if (rules) {
            BackHandler { rules = false }
            RulesSheet(api) { rules = false }
        }
    }
}

/** Earned, Paid and ↑ Payable in three boxes (.dsum.three); one under another when a figure is too long for a box. */
@Composable
private fun ThreeSums(parts: List<Triple<String, String, androidx.compose.ui.graphics.Color>>) {
    if (parts.any { it.second.length > 9 }) { BoxCol { parts.forEach { (k, v, c) -> TL(k, v, c) } }; return }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEach { (k, v, c) ->
            val shape = RoundedCornerShape(Size.Radius)
            Column(Modifier.weight(1f).fillMaxHeight().background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(horizontal = 8.dp, vertical = 8.dp)) {
                T(k, size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Text2, oneLine = true)
                T(v, size = 14.sp, weight = FontWeight.Bold, colour = c, numbers = true, oneLine = true)
            }
        }
    }
}

/** How a payout was paid: Cash, UPI, Bank, or Adjusted In Account. */
@Composable
private fun payoutMode(mode: String) = if (mode.startsWith("Adjust")) stringResource(R.string.cm_adjusted) else modeName(mode)

/**
 * An agent's page (design 7.4e cmview): Earned, Paid and ↑ Payable, what is still waiting on the
 * customers, their own account, and the Ledger: commission on each bill (opens the bill), deductions
 * for returns (open the credit note) and payments. Pay ₹… at the bottom; ⋮ has Edit Agent.
 */
@Composable
fun AgentScreen(
    api: Api, id: String, name: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onBill: (id: String, number: String) -> Unit, onCredit: (id: String, number: String) -> Unit, onChanged: () -> Unit,
) {
    val hi = hindi()
    val one = load(version = version) { api.commission().firstOrNull { it.id == id } }
    // the credit notes' ids, so a deduction can open its note; without them the row just doesn't open
    val notes = load(version = version) { try { api.creditNotes() } catch (_: ApiError) { emptyList() } }
    var menu by rememberSaveable { mutableStateOf(false) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var pay by rememberSaveable { mutableStateOf(false) }
    val e = one.data
    val due = n(e?.due)
    Box(Modifier.fillMaxSize()) {
        Frame(
            e?.name ?: name, e?.phone?.takeIf { it.isNotBlank() }?.let { "+91 $it" }, onBack,
            right = { if (e != null) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) },
            foot = if (e == null || due.signum() <= 0) null else ({
                Btn(stringResource(R.string.cm_pay_x, m2(due)), { pay = true }, Modifier.weight(1f), Kind.Blue, Icons.Rupee)
            }),
        ) {
            if (e == null) { if (one.loading || one.problem != null) Waiting(one) else T(stringResource(R.string.cm_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ThreeSums(listOf(
                        Triple(stringResource(R.string.cm_earned), "₹" + m2(n(e.earned)), Colours.Text),
                        Triple(stringResource(R.string.cm_paid), "₹" + m2(n(e.paid)), Colours.Text),
                        if (due.signum() < 0) Triple(stringResource(R.string.cm_recover_up), "₹" + m2(due.abs()), Colours.Orange)
                        else Triple(stringResource(R.string.cm_payable_up), "₹" + m2(due), if (due.signum() > 0) Colours.Red else Colours.Text),
                    ))
                }
                val wait = CommissionMaths.waiting(e)
                if (wait.signum() > 0) item { T(stringResource(R.string.cm_wait, m2(wait)), size = 12.sp, colour = Colours.Text3) }
                val party = e.partyId
                if (party != null) item {
                    val b = n(e.partyBalance)
                    Grp {
                        MenuRow(Icons.User, stringResource(R.string.cm_account), when (b.signum()) { 1 -> stringResource(R.string.cm_owes, m2(b)); 0 -> stringResource(R.string.cm_no_dues); else -> stringResource(R.string.cm_advance, m2(b.abs())) }) { onParty(party, e.name) }
                    }
                }
                item { SectionTitle(stringResource(R.string.cm_ledger)) }
                val rows = CommissionMaths.ledger(e)
                if (rows.isEmpty()) item { T(stringResource(R.string.cm_no_bills), size = 14.sp, colour = Colours.Text2) }
                else item {
                    Grp {
                        rows.forEachIndexed { k, x ->
                            if (k > 0) Line()
                            val note = if (x.kind == CommissionMaths.Kind.Return) notes.data?.firstOrNull { it.number == x.number } else null
                            LedgerRow(x, hi, when {
                                x.billId != null -> ({ onBill(x.billId, x.number) })
                                note != null -> ({ onCredit(note.id, note.number) })
                                else -> null
                            })
                        }
                    }
                }
            }
        }
        if (menu && e != null) {
            BackHandler { menu = false }
            Dim({ menu = false }) { Sheet(stringResource(R.string.more_options)) { Grp { MenuRow(Icons.Edit, stringResource(R.string.cm_edit), null) { menu = false; edit = true } } } }
        }
        if (edit && e != null) {
            BackHandler { edit = false }
            AgentSheet(api, e, { edit = false }) { edit = false; onChanged() }
        }
        if (pay && e != null) {
            BackHandler { pay = false }
            PaySheet(api, e, { pay = false }) { pay = false; onChanged() }
        }
    }
}

/** One line of the Ledger (.srow.cpr): what it is, "INV-0107 | 14 Nov 2026 · Mehta Electricals", the amount and its word. */
@Composable
private fun LedgerRow(x: CommissionMaths.Entry, hi: Boolean, onTap: (() -> Unit)?) {
    val ret = x.kind == CommissionMaths.Kind.Return
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).then(if (onTap != null) Modifier.clickable(role = Role.Button, onClick = onTap) else Modifier).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            T(stringResource(when (x.kind) { CommissionMaths.Kind.Paid -> R.string.cm_l_paid; CommissionMaths.Kind.Return -> R.string.cm_l_return; else -> R.string.cm_l_bill }), oneLine = true)
            T(x.number + " | " + Format.date(x.date, hi), size = 12.sp, colour = Colours.Text3, oneLine = true)
            val other = if (x.kind == CommissionMaths.Kind.Paid) payoutMode(x.other) else x.other
            if (other.isNotBlank()) T(other, size = 12.sp, colour = Colours.Text3, oneLine = true)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T((if (ret) "−" else "") + m2(x.amount), weight = FontWeight.Bold, colour = if (ret) Colours.Red else Colours.Text, numbers = true, oneLine = true)
            when (x.kind) {
                CommissionMaths.Kind.Paid -> Badge(stringResource(R.string.cm_b_paid), BadgeKind.Info)
                CommissionMaths.Kind.Return -> Badge(stringResource(R.string.cm_b_cut), BadgeKind.Due)
                CommissionMaths.Kind.Pending -> Badge(stringResource(R.string.cm_b_wait), BadgeKind.Credit)
                CommissionMaths.Kind.Part -> Badge(stringResource(R.string.cm_b_part, m2(x.earned)), BadgeKind.Credit)
                CommissionMaths.Kind.Earned -> Badge(stringResource(R.string.cm_earned), BadgeKind.Paid)
            }
        }
    }
}

/**
 * Pay Agent (design 7.4e cmpay): ↑ Amount (everything payable, can be less), Paid By and a note.
 * "Adjust In Their Account" (as on the web) takes it off what the agent owes the shop.
 */
@Composable
private fun PaySheet(api: Api, e: CommissionAgent, onClose: () -> Unit, onPaid: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val owes = n(e.partyBalance).max(BigDecimal.ZERO)
    // adjusting needs an account with dues in it
    val modes = listOfNotNull("Adjust".takeIf { e.partyId != null && owes.signum() > 0 }, "Cash", "UPI", "Bank transfer")
    var amount by rememberSaveable { mutableStateOf(CommissionMaths.plain(n(e.due))) }
    var mode by rememberSaveable { mutableStateOf(modes[0]) }
    var note by rememberSaveable { mutableStateOf("") }
    var pick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    // the one-time key: the same for every try of the same payment, a new one when it was changed
    var sent by remember { mutableStateOf("" to "") }
    val words = modes.map { if (it == "Adjust") stringResource(R.string.cm_adjust) else modeName(it) }

    fun save() {
        if (busy) return
        val amt = n(amount)
        if (amt.signum() <= 0) { err = ctx.getString(R.string.cm_need_amt); return }
        if (amt > n(e.due)) { err = ctx.getString(R.string.cm_too_much, m2(n(e.due))); return }
        val body = buildJsonObject { put("referrerId", e.id); put("amount", CommissionMaths.plain(amt)); put("mode", mode); put("note", note.trim()) }
        if (sent.first != body.toString()) sent = body.toString() to UUID.randomUUID().toString()
        busy = true; err = null
        scope.launch {
            try {
                api.payCommission(body, sent.second)
                say(ctx, ctx.getString(R.string.cm_paid_ok, e.name))
                onPaid()
            } catch (x: ApiError) { err = why(ctx, x) } finally { busy = false }
        }
    }

    Dim({ onClose() }, canClose = !busy) {
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(stringResource(R.string.cm_pay_to, e.name), close = { IconBtn(Icons.Close, stringResource(R.string.close), { if (!busy) onClose() }) }) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(stringResource(R.string.cm_amount), amount, { amount = amount(it); err = null }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), placeholder = "0", prefix = "₹", bold = true, error = err)
                    ChoiceField(stringResource(R.string.cm_paid_by), words[modes.indexOf(mode).coerceAtLeast(0)]) { pick = true }
                    if (mode == "Adjust") {
                        val extra = n(amount) - owes
                        T(stringResource(R.string.cm_adjust_sub, m2(owes)) + (if (extra.signum() > 0) " " + stringResource(R.string.cm_adjust_extra, m2(extra)) else ""), size = 12.sp, colour = Colours.Text3)
                    }
                    Field(stringResource(R.string.cm_note), note, { note = it.take(200) }, placeholder = stringResource(R.string.sl_optional), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
                Btn(stringResource(R.string.cm_save_pay), { save() }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Check, busy = busy)
            }
        }
    }
    if (pick) {
        BackHandler { pick = false }
        ChoiceSheet(stringResource(R.string.cm_paid_by), words, modes.indexOf(mode).coerceAtLeast(0), { pick = false }) { mode = modes[it]; pick = false }
    }
}

/** Add Agent / Edit Agent (design 7.4e elForm): name, mobile and city. */
@Composable
private fun AgentSheet(api: Api, e: CommissionAgent?, onClose: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(e?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(e?.phone ?: "") }
    var city by rememberSaveable { mutableStateOf(e?.city ?: "") }
    var problem by remember { mutableStateOf<ApiError?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun err(f: String) = problem?.takeIf { it.field == f || (f == "name" && it.field != "phone") }?.let { why(ctx, it) }
    Dim({ onClose() }, canClose = !busy) {
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(stringResource(if (e == null) R.string.cm_add else R.string.cm_edit), close = { IconBtn(Icons.Close, stringResource(R.string.close), { if (!busy) onClose() }) }) {
                Field(stringResource(R.string.sx_elec_name), name, { name = it.take(120); problem = null }, error = err("name"), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field(stringResource(R.string.gd_phone), phone, { phone = it.filter { ch -> ch.isDigit() }.take(10); problem = null }, Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Phone), error = err("phone"))
                    Field(stringResource(R.string.sx_city), city, { city = it.take(80) }, Modifier.weight(1f), KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                }
                Btn(stringResource(R.string.pf_save), {
                    if (busy) return@Btn
                    busy = true
                    scope.launch {
                        val body = buildJsonObject { put("name", name.trim()); put("phone", phone); put("city", city.trim()) }
                        try {
                            if (e == null) api.addReferrer(body) else api.updateReferrer(e.id, body)
                            say(ctx, ctx.getString(R.string.pf_saved, name.trim()))
                            onSaved()
                        } catch (x: ApiError) { problem = x } finally { busy = false }
                    }
                }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Check, busy = busy)
            }
        }
    }
}

private val RULES = listOf("none", "percent", "fixed")

/**
 * Commission Rules (design 7.4e cmrules): each item category with No Commission, % Of Sale Price or
 * ₹ Per Unit, and its value. Used when a bill has a referral; only the changed ones are saved.
 */
@Composable
private fun RulesSheet(api: Api, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = load { api.catalogue().categories.map { it.name } to api.commissionRules() }
    var saved by remember { mutableStateOf<List<CommissionRule>>(emptyList()) }
    var rows by remember { mutableStateOf<List<CommissionMaths.RuleRow>?>(null) }
    var pick by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(data.data) { data.data?.let { (cats, r) -> saved = r; rows = CommissionMaths.ruleRows(cats, r) } }
    fun set(k: Int, f: (CommissionMaths.RuleRow) -> CommissionMaths.RuleRow) { rows = rows?.mapIndexed { i, r -> if (i == k) f(r) else r } }
    val words = listOf(stringResource(R.string.cm_r_none), stringResource(R.string.sx_pct), stringResource(R.string.sx_per_unit))

    Dim({ onClose() }, canClose = !busy) {
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(stringResource(R.string.cm_rules), close = { IconBtn(Icons.Close, stringResource(R.string.close), { if (!busy) onClose() }) }) {
                T(stringResource(R.string.cm_rules_sub), size = 12.sp, colour = Colours.Text3)
                val list = rows
                if (list == null) { Waiting(data); return@Sheet }
                if (list.isEmpty()) { T(stringResource(R.string.cm_no_cats), Modifier.padding(vertical = 8.dp), colour = Colours.Text2); return@Sheet }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    list.forEachIndexed { k, r ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(r.category, size = 14.sp, weight = FontWeight.Bold, oneLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1.7f)) { ChoiceField(null, words[RULES.indexOf(r.kind).coerceAtLeast(0)]) { pick = k } }
                                if (r.kind == "none") Box(Modifier.weight(1f))
                                else Field(null, r.value, { v -> set(k) { it.copy(value = amount(v)) } }, Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Decimal), placeholder = "0", bold = true)
                            }
                        }
                    }
                }
                Btn(stringResource(R.string.cm_save_rules), {
                    if (busy) return@Btn
                    busy = true
                    scope.launch {
                        try {
                            for (r in CommissionMaths.changed(list, saved)) { api.setCommissionRule(r); saved = saved.filter { it.category != r.category } + r }
                            say(ctx, ctx.getString(R.string.cm_rules_saved))
                            onClose()
                        } catch (x: ApiError) { say(ctx, why(ctx, x)) } finally { busy = false }
                    }
                }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Check, busy = busy)
            }
        }
    }
    val k = pick
    val row = rows?.getOrNull(k)
    if (row != null) {
        BackHandler { pick = -1 }
        ChoiceSheet(row.category, words, RULES.indexOf(row.kind).coerceAtLeast(0), { pick = -1 }) { i -> set(k) { it.copy(kind = RULES[i], value = if (i == 0) "" else it.value) }; pick = -1 }
    }
}
