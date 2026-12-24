package billingo.app.ui.money

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import billingo.app.data.ExpenseRow
import billingo.app.data.MoneyAccount
import billingo.app.ui.docs.DangerRow
import billingo.app.ui.docs.DocSum
import billingo.app.ui.docs.NoDate
import billingo.app.ui.docs.ViewHead
import billingo.app.ui.docs.modeName
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.NewGroupSheet
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.CodeKeys
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.IconTap
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.SwitchRow
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.MenuRow
import billingo.app.ui.sale.SaleMaths.plain
import billingo.app.ui.sale.TL
import billingo.app.ui.theme.Colours
import java.math.BigDecimal
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Expenses (design 7.4g exlist): ↑ Spent This Month and GST Input Credit, search, the category choice,
 * each expense with "EXP-0014 | 15 Nov 2026". The gear opens Expense Categories. Money taken out in
 * the cash or bank book for the shop, salary or bank charges is listed too, as on the web.
 */
@Composable
fun ExpensesScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (ExpenseRow) -> Unit, onNew: () -> Unit) {
    val hi = hindi()
    val today = Format.todayIso()
    val list = load(version = version) { api.expenses() }
    val settings = load { api.settings() }
    var query by rememberSaveable { mutableStateOf("") }
    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf(false) }
    val allWord = stringResource(R.string.ex_all_cats)
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_expenses), onBack = onBack, right = { IconBtn(Icons.Gear, stringResource(R.string.ex_cats), { manage = true }) }, foot = {
            Btn(stringResource(R.string.ex_add), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
        }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (spent, gst) = MoneyMaths.expenseSummary(all, today)
                    val second = if (settings.data?.gstEnabled == false) stringResource(R.string.ex_entries_month) to all.count { it.date.take(7) == today.take(7) }.toString() else stringResource(R.string.ex_gst_credit) to "₹" + m2(gst)
                    DocSum(stringResource(R.string.ex_month) to "₹" + m2(spent), second, aColour = Colours.Red)
                }
                item { SearchAndChoice(query, { query = it }, cat ?: allWord) { pick = true } }
                val shown = all.filter { MoneyMaths.expenseMatches(it, cat, query) }
                if (all.isEmpty()) item { EmptyState(Icons.Wallet, stringResource(R.string.ex_none), stringResource(R.string.ex_none_sub), null, null) }
                else if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.src + it.id }) { x ->
                    ListRow(x.payee.ifBlank { x.category }, x.number + " | " + Format.date(x.date, hi), { onOpen(x) }) {
                        T("↑ " + m2(n(x.total)), weight = FontWeight.Bold, numbers = true, oneLine = true)
                        Badge(x.category, BadgeKind.Grey)
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            val names = remember(list.data) { list.data.orEmpty().map { it.category }.distinct().sorted() }
            ChoiceSheet(stringResource(R.string.ex_cat), listOf(allWord) + names, names.indexOf(cat) + 1, { pick = false }) { cat = if (it == 0) null else names[it - 1]; pick = false }
        }
        if (manage) CategoriesSheet(api, list.data.orEmpty()) { manage = false }
    }
}

/** Expense Categories (design 7.4g excat): each one's entries and total, and a new one added at the foot. */
@Composable
private fun CategoriesSheet(api: Api, rows: List<ExpenseRow>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cats = load { api.expenseCategories() }
    val by = remember(rows) { MoneyMaths.byCategory(rows) }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun add() {
        val v = name.trim()
        if (v.isEmpty()) { say(ctx, ctx.getString(R.string.ex_need_name)); return }
        busy = true
        scope.launch {
            try { api.addExpenseCategory(v); name = ""; cats.reload(); say(ctx, ctx.getString(R.string.ex_cat_added, v)) } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { busy = false }
        }
    }
    BackHandler { onClose() }
    Dim(onClose, canClose = !busy) {
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(stringResource(R.string.ex_cats), close = { IconBtn(Icons.Close, stringResource(R.string.close), onClose) }) {
                T(stringResource(R.string.ex_cats_sub), size = 12.sp, colour = Colours.Text3)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    val list = cats.data
                    if (list == null) Waiting(cats) else Grp {
                        list.forEachIndexed { k, c ->
                            if (k > 0) Line()
                            val x = by[c.name]
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(c.name)
                                    T(if (x == null) stringResource(R.string.ex_not_used) else if (x.first == 1) stringResource(R.string.ex_entry) else stringResource(R.string.ex_entries, x.first), size = 12.sp, colour = Colours.Text3)
                                }
                                T(if (x == null) "—" else "₹" + m2(x.second), weight = FontWeight.Bold, numbers = true)
                            }
                        }
                    }
                }
                Field(stringResource(R.string.ex_new_cat).removePrefix("+ "), name, { name = it.take(60) }, placeholder = stringResource(R.string.ex_cat_ph), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                Btn(stringResource(R.string.pf_add), { if (!busy) add() }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Plus, busy = busy)
            }
        }
    }
}

/**
 * An expense (design 7.4g exview): ↑ Amount Spent, who was paid and from where (opens that book), its
 * lines with the GST in each, and the totals. ⋮ has Edit Expense and Cancel Expense. One entered in
 * a cash or bank book can be cancelled here; the server hides a cancelled one, so its page closes.
 */
@Composable
fun ExpenseScreen(api: Api, id: String, number: String, version: Int, onBack: () -> Unit, onAccount: (MoneyAccount) -> Unit, onEdit: () -> Unit, onGone: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val row = load(id, version = version) { api.expenses().firstOrNull { it.id == id } }
    val accounts = load(version = version) { api.accounts() }
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    val g = rememberGuard()
    val x = row.data
    val acct = accounts.data?.firstOrNull { it.id == x?.accountId }
    Box(Modifier.fillMaxSize()) {
        Frame(number, x?.date?.let { Format.date(it, hi) }, onBack, right = { if (x != null) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) }) {
            if (x == null) { if (row.loading || row.problem != null) Waiting(row) else T(stringResource(R.string.ex_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(R.string.ex_amount), "₹" + m2(n(x.total)), Colours.Red) { Badge(x.category, BadgeKind.Grey) }
                BoxCol {
                    TL(stringResource(R.string.ex_paid_to), x.payee.ifBlank { x.category })
                    if (x.src == "ex") TL(stringResource(R.string.ex_paid_by), modeName(x.mode))
                    if (acct != null) AccountTL(stringResource(R.string.px_from), accountName(acct)) { onAccount(acct) }
                    if (x.reference.isNotBlank()) TL(stringResource(R.string.ex_ref), x.reference)
                    if (x.supplierGstin.isNotBlank()) TL(stringResource(R.string.ex_gstin), x.supplierGstin)
                }
                SectionTitle(stringResource(R.string.ex_lines))
                Grp {
                    x.lines.forEachIndexed { k, l ->
                        if (k > 0) Line()
                        val rate = BigDecimal.valueOf(l.gst)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            T("${k + 1}", size = 12.sp, colour = Colours.Text3)
                            Column(Modifier.weight(1f)) {
                                T(l.name.ifBlank { x.category })
                                T(if (rate.signum() == 0) stringResource(R.string.ex_no_gst) else "GST " + MoneyMaths.plain(rate) + "% · ₹" + m2(MoneyMaths.totals(listOf(n(l.amt) to rate), x.reverseCharge).gst), size = 12.sp, colour = Colours.Text3)
                            }
                            T("₹" + m2(n(l.amt)), weight = FontWeight.Bold, numbers = true)
                        }
                    }
                }
                Figures(n(x.total), n(x.gst), x.reverseCharge)
                if (x.notes.isNotBlank()) T(x.notes, size = 13.sp, colour = Colours.Text2)
            }
        }
        if (menu && x != null) {
            BackHandler { menu = false }
            Dim({ menu = false }) {
                Sheet(stringResource(R.string.more_options)) {
                    Grp {
                        if (x.src == "ex") { MenuRow(Icons.Edit, stringResource(R.string.ex_edit), null) { menu = false; if (x.locked.isNotBlank()) say(ctx, x.locked) else onEdit() }; Line() }
                        DangerRow(Icons.Close, stringResource(R.string.ex_cancel)) { menu = false; ask = true }
                    }
                }
            }
        }
        if (ask && x != null) {
            BackHandler { ask = false }
            Dim({ ask = false }, centre = true, canClose = !g.busy) {
                ConfirmBox(stringResource(R.string.mo_cancel_q, number), stringResource(if (x.mode == "Cheque") R.string.ex_cancel_cheque else R.string.ex_cancel_t, m2(n(x.total)), accountName(acct)), stringResource(R.string.keep), stringResource(R.string.mo_yes_cancel), { ask = false }, {
                    g.run { pass ->
                        // the passcode's pad takes the question's place
                        try { if (x.src == "ex") api.cancelExpense(x.id, pass) else api.cancelBankEntry(x.id, pass) } finally { ask = false }
                        say(ctx, ctx.getString(R.string.mo_cancelled, number)); onGone()
                    }
                })
            }
        }
        GuardSheet(g, stringResource(R.string.mo_cancel_q, number), stringResource(R.string.mo_pass_cancel))
    }
}

/** Amount, GST and Total (design .tl). The GST is inside the total; under reverse charge the shop pays it on top, to the government. */
@Composable
private fun Figures(total: BigDecimal, gst: BigDecimal, reverse: Boolean) = BoxCol {
    if (gst.signum() > 0) {
        TL(stringResource(R.string.ex_before_gst), "₹" + m2(if (reverse) total else total - gst))
        TL(stringResource(R.string.ex_gst_credit), "₹" + m2(gst))
    }
    TL(stringResource(R.string.ex_total), "₹" + m2(total), big = gst.signum() > 0)
    if (reverse && gst.signum() > 0) T(stringResource(R.string.ex_reverse_note), size = 12.sp, colour = Colours.Text3)
}

/** One line being typed; [qty] is kept from the web (the phone asks only for the amount). */
private data class Draft(val name: String = "", val amt: String = "", val gst: String = "0", val qty: String = "1", val key: Long = System.nanoTime())

/**
 * New Expense / Edit Expense (design 7.4g exnew): the number and date, category, who was paid, how
 * and from which account, the lines with GST inside the amount, and the totals. Supplier GSTIN and
 * reverse charge as on the web, only for a shop with GST.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseFormScreen(api: Api, editId: String?, onBack: () -> Unit, onSaved: (id: String, number: String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    var no by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Format.todayIso()) }
    var catId by remember { mutableStateOf<String?>(null) }
    var payee by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("Cash") }
    var acct by remember { mutableStateOf<String?>(null) }
    var ref by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var reverse by remember { mutableStateOf(false) }
    var lines by remember { mutableStateOf(listOf(Draft())) }
    var filled by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    /** the open choice: cat, newcat, mode, acct, or a line's GST ("gst:0") */
    var sheet by remember { mutableStateOf("") }
    val g = rememberGuard()
    val once = remember { OnceKey() }

    val saved = load(editId) { editId?.let { id -> api.expenses().firstOrNull { it.id == id } } }
    val cats = load { api.expenseCategories() }
    val accounts = load { api.accounts() }
    val settings = load { api.settings() }
    val parties = load { api.partiesFull() }
    val gstOn = settings.data?.gstEnabled == true
    val rcmOn = (settings.data?.data?.get("rcm") as? JsonPrimitive)?.booleanOrNull == true
    val all = accounts.data.orEmpty()
    val cash = all.firstOrNull { it.cash }
    val bank = MoneyMaths.usualBank(all) ?: cash

    LaunchedEffect(saved.data) {
        val x = saved.data ?: return@LaunchedEffect
        if (filled) return@LaunchedEffect
        no = x.number; date = x.date; catId = x.categoryId; payee = x.payee; mode = x.mode; acct = x.accountId; ref = x.reference; note = x.notes; gstin = x.supplierGstin; reverse = x.reverseCharge
        lines = x.lines.map { Draft(it.name, MoneyMaths.plain(n(it.amt)), MoneyMaths.plain(BigDecimal.valueOf(it.gst)), it.qty) }.ifEmpty { listOf(Draft()) }
        filled = true
    }
    LaunchedEffect(editId) { if (editId == null) try { no = api.nextExpenseNumber().number } catch (_: ApiError) {} }
    // until one is chosen: cash in hand, or the usual bank
    val from = all.firstOrNull { it.id == acct } ?: if (mode == "Cash") cash else bank
    val totals = MoneyMaths.totals(lines.map { n(it.amt) to if (gstOn) n(it.gst) else BigDecimal.ZERO }, gstOn && reverse)

    fun change(k: Int, l: Draft) { touched = true; lines = lines.mapIndexed { i, o -> if (i == k) l else o } }
    fun save() {
        val c = catId
        if (c == null) { say(ctx, ctx.getString(R.string.ex_need_cat)); sheet = "cat"; return }
        val used = lines.filter { n(it.amt).signum() > 0 || it.name.isNotBlank() }
        if (used.none { n(it.amt).signum() > 0 }) { say(ctx, ctx.getString(R.string.ex_need_amt)); return }
        if (used.any { n(it.amt).signum() <= 0 }) { say(ctx, ctx.getString(R.string.ex_need_each)); return }
        if (mode == "Cheque" && ref.isBlank()) { say(ctx, ctx.getString(R.string.pr_need_cheque)); return }
        // the account is shown before it is saved, so nobody pays from one they didn't see
        if (from == null || settings.data == null) { say(ctx, ctx.getString(R.string.mo_wait)); return }
        val body = buildJsonObject {
            put("categoryId", c); put("date", date); put("payee", payee.trim()); put("reference", ref.trim()); put("notes", note.trim()); put("mode", mode); put("accountId", from.id)
            if (gstOn) { put("supplierGstin", gstin.trim()); put("reverseCharge", reverse) }
            if (editId != null) put("number", no)
            put("lines", JsonArray(used.map { l -> buildJsonObject { put("name", l.name.trim()); put("qty", l.qty); put("rate", MoneyMaths.plain(MoneyMaths.rate(n(l.amt), n(l.qty)))); put("gst", l.gst); put("amt", MoneyMaths.plain(n(l.amt))) } }))
        }
        g.run { pass -> val r = api.saveExpense(body, once.of(body.toString()), editId, pass); onSaved(r.id, r.number) }
    }

    val close = { if (touched) leave = true else onBack() }
    BackHandler(enabled = touched && !leave && !WindowInsets.isImeVisible) { leave = true }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId != null) R.string.ex_edit else R.string.ex_new), onBack = close, foot = {
            Btn(stringResource(R.string.ex_save), { save() }, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy)
        }) {
            if (editId != null && saved.data == null) { if (saved.loading || saved.problem != null) Waiting(saved) else T(stringResource(R.string.ex_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            if (cats.data == null) { Waiting(cats); return@Frame }
            if (accounts.data == null) { Waiting(accounts); return@Frame }
            if (settings.data == null) { Waiting(settings); return@Frame }
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NoDate(stringResource(R.string.ex_no), no, date, hi) { date = it; touched = true }
                Column {
                    ChoiceField(stringResource(R.string.ex_cat), cats.data?.firstOrNull { it.id == catId }?.name ?: stringResource(R.string.ex_choose_cat)) { sheet = "cat" }
                    LinkButton(stringResource(R.string.ex_new_cat), { sheet = "newcat" })
                }
                Field(stringResource(R.string.ex_paid_to), payee, { v ->
                    payee = v.take(120); touched = true
                    // a supplier's own name brings their GSTIN, as on the web
                    parties.data?.firstOrNull { it.kind == "supplier" && it.name.equals(v.trim(), ignoreCase = true) }?.gstin?.takeIf { it.isNotBlank() }?.let { gstin = it }
                }, placeholder = stringResource(R.string.ex_paid_to_ph), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                Two({ ChoiceField(stringResource(R.string.ex_paid_by), modeName(mode)) { sheet = "mode" } }, { ChoiceField(stringResource(R.string.px_from), accountName(from)) { sheet = "acct" } })
                Field(stringResource(if (mode == "Cheque") R.string.sm_cheque_no else R.string.ex_ref), ref, { ref = it.take(80); touched = true }, placeholder = stringResource(if (mode == "Cheque") R.string.sm_cheque_no else R.string.sl_optional), keyboard = CodeKeys.copy(capitalization = KeyboardCapitalization.None))
                SectionTitle(stringResource(R.string.ex_lines))
                lines.forEachIndexed { k, l ->
                    key(l.key) {
                        BoxCol(gap = 8) {
                            Field(stringResource(R.string.ex_item), l.name, { change(k, l.copy(name = it.take(200))) }, placeholder = stringResource(R.string.ex_item_ph), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                trailing = if (lines.size > 1) ({ IconTap(Icons.Close, stringResource(R.string.ex_remove_line), { touched = true; lines = lines.filterIndexed { i, _ -> i != k } }) }) else null)
                            val amount = @Composable { Field(stringResource(if (gstOn && !reverse) R.string.ex_amt_gst else R.string.ex_amt), l.amt, { change(k, l.copy(amt = MoneyMaths.typed(it))) }, placeholder = "0", prefix = "₹", bold = true, keyboard = AmountKeys) }
                            if (gstOn) Two(amount) { ChoiceField(stringResource(R.string.ex_gst_rate), if (n(l.gst).signum() == 0) stringResource(R.string.ex_no_gst) else l.gst + "%") { sheet = "gst:$k" } } else amount()
                        }
                    }
                }
                LinkButton(stringResource(R.string.ex_add_line), { touched = true; lines = lines + Draft() })
                if (gstOn) {
                    Field(stringResource(R.string.ex_gstin), gstin, { v -> gstin = v.uppercase().filter { it in '0'..'9' || it in 'A'..'Z' }.take(15); touched = true }, placeholder = stringResource(R.string.ex_gstin_ph), keyboard = CodeKeys)
                    if (rcmOn || reverse) SwitchRow(stringResource(R.string.ex_reverse), reverse) { reverse = it; touched = true }
                }
                Field(stringResource(R.string.cm_note), note, { note = it.take(500); touched = true }, placeholder = stringResource(R.string.sl_optional), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                Figures(totals.total, totals.gst, gstOn && reverse)
            }
        }
        if (sheet.isNotEmpty() && sheet != "newcat") BackHandler { sheet = "" }
        when {
            sheet == "cat" -> ChoiceSheet(stringResource(R.string.ex_cat), cats.data.orEmpty().map { it.name }, cats.data.orEmpty().indexOfFirst { it.id == catId }, { sheet = "" }) { catId = cats.data.orEmpty()[it].id; touched = true; sheet = "" }
            sheet == "newcat" -> {
                BackHandler { sheet = "" }
                NewGroupSheet({ sheet = "" }, stringResource(R.string.ex_new_cat).removePrefix("+ "), stringResource(R.string.ex_cat_name), stringResource(R.string.ex_cat_ph)) { name ->
                    scope.launch { try { val c = api.addExpenseCategory(name); cats.reload(); catId = c.id; touched = true; sheet = ""; say(ctx, ctx.getString(R.string.ex_cat_added, name)) } catch (e: ApiError) { say(ctx, why(ctx, e)) } }
                }
            }
            // as on the web: Cash is paid from cash in hand, anything else from a bank
            sheet == "mode" -> ChoiceSheet(stringResource(R.string.ex_paid_by), MoneyMaths.MODES.map { modeName(it) }, MoneyMaths.MODES.indexOf(mode), { sheet = "" }) {
                val m = MoneyMaths.MODES[it]
                acct = if (m == "Cash") cash?.id else if (from?.cash != false) bank?.id else from.id
                mode = m; touched = true; sheet = ""
            }
            sheet == "acct" -> ChoiceSheet(stringResource(R.string.px_from), all.map { accountName(it) }, all.indexOf(from), { sheet = "" }) {
                val a = all[it]
                if (a.cash) mode = "Cash" else if (mode == "Cash") mode = "UPI"
                acct = a.id; touched = true; sheet = ""
            }
            sheet.startsWith("gst:") -> {
                val k = sheet.removePrefix("gst:").toInt()
                val rates = MoneyMaths.GST
                ChoiceSheet(stringResource(R.string.ex_gst_rate), rates.map { if (it == 0) stringResource(R.string.ex_no_gst) else "$it%" }, rates.indexOfFirst { n(lines[k].gst).compareTo(BigDecimal(it)) == 0 }, { sheet = "" }) { change(k, lines[k].copy(gst = "${rates[it]}")); sheet = "" }
            }
        }
        if (leave) {
            BackHandler { leave = false }
            Dim({ leave = false }, centre = true) {
                ConfirmBox(stringResource(R.string.eb_leave_q), stringResource(R.string.ex_leave_t), stringResource(R.string.keep), stringResource(R.string.eb_leave), { leave = false }, { leave = false; onBack() })
            }
        }
        GuardSheet(g, stringResource(R.string.eb_pass_t, no), stringResource(R.string.mo_pass_edit))
    }
}
