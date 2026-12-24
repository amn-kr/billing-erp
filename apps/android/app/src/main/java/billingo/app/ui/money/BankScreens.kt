package billingo.app.ui.money

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BankEntry
import billingo.app.data.BookEntry
import billingo.app.data.MoneyAccount
import billingo.app.ui.docs.DangerRow
import billingo.app.ui.docs.DocSum
import billingo.app.ui.docs.ViewHead
import billingo.app.ui.parties.DateField
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ButtonRow
import billingo.app.ui.parts.Chips
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.CodeKeys
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Bank And Cash (design 7.4g aclist): Cash In Hand and In Banks, search, All Accounts / Banks / Cash,
 * each account with its balance. The top button is Transfer Money. An account opens its book.
 */
@Composable
fun AccountsScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (MoneyAccount) -> Unit, onNew: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val list = load(version = version) { api.accounts() }
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var move by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.ac_all), stringResource(R.string.ac_banks), stringResource(R.string.pm_cash))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.ac_title), onBack = onBack, right = {
            IconBtn(Icons.Swap, stringResource(R.string.ac_transfer), { if (list.data != null) { if (list.data!!.none { !it.cash }) say(ctx, ctx.getString(R.string.mo_need_bank)) else move = true } })
        }, foot = { Btn(stringResource(R.string.ac_add), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus) }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    fun sum(cash: Boolean) = all.filter { it.cash == cash }.fold(BigDecimal.ZERO) { a, x -> a + n(x.balance) }
                    DocSum(stringResource(R.string.m_cash) to "₹" + m2(sum(true)), stringResource(R.string.ac_in_banks) to "₹" + m2(sum(false)), if (sum(false).signum() < 0) Colours.Red else Colours.Text)
                }
                item { SearchAndChoice(query, { query = it }, names[f]) { pick = true } }
                val shown = all.filter { a -> (f == 0 || a.cash == (f == 2)) && query.trim().lowercase().let { q -> q.isEmpty() || (a.name + " " + a.accountNo).lowercase().contains(q) } }
                if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { a ->
                    ListRow(accountName(a), accountSub(a), { onOpen(a) }) {
                        T("₹" + m2(n(a.balance)), weight = FontWeight.Bold, numbers = true, oneLine = true, colour = if (n(a.balance).signum() < 0) Colours.Red else Colours.Text)
                        if (a.cash) Badge(stringResource(R.string.pm_cash), BadgeKind.Paid) else if (a.isDefault) Badge(stringResource(R.string.ac_upi), BadgeKind.Info) else Badge(stringResource(R.string.pm_bank), BadgeKind.Grey)
                    }
                }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.ac_title), names, f, { pick = false }) { f = it; pick = false }
        }
        if (move) list.data?.let { TransferSheet(api, it, null, null, { move = false }) { move = false; onChanged() } }
    }
}

/** What a book entry is, in the phone's words (the server's are English). */
@Composable
private fun entryKind(e: BookEntry): String {
    val into = n(e.amt).signum() > 0
    return when (e.src) {
        "payment" -> stringResource(if (into) R.string.bk_in else R.string.bk_out)
        "sales_document" -> stringResource(if (into) R.string.bk_in else R.string.bk_refund_out)
        "purchase_document" -> stringResource(if (into) R.string.bk_refund_in else R.string.bk_out)
        "expense" -> stringResource(R.string.bk_expense, e.kind.substringAfter(" · ", e.kind))
        "cheque" -> stringResource(if (e.kind == "Cheque bounce charges") R.string.bk_bounce else R.string.bk_cheque)
        "commission_payout" -> stringResource(R.string.bk_commission)
        "bank_entry" -> when (e.kind) {
            "Cash deposited", "Cash withdrawn", "Transfer" -> stringResource(if (into) R.string.bk_tr_in else R.string.bk_tr_out)
            "Cash excess on count" -> stringResource(R.string.bk_excess)
            "Cash short on count" -> stringResource(R.string.bk_short)
            "Commission paid" -> stringResource(R.string.bk_commission)
            else -> e.kind
        }
        else -> e.kind
    }
}

/** The server's name for the cash account, in the phone's language. */
@Composable
private fun otherAccount(name: String) = if (name.equals("Cash in hand", ignoreCase = true)) stringResource(R.string.m_cash) else name

/** Who or where: the party, or the other account of a transfer. */
@Composable
private fun entryWho(e: BookEntry): String = when {
    e.src != "bank_entry" -> e.party
    e.party.startsWith("From ") -> stringResource(R.string.bk_from, otherAccount(e.party.removePrefix("From ")))
    e.party.startsWith("To ") -> stringResource(R.string.bk_to, otherAccount(e.party.removePrefix("To ")))
    e.kind.startsWith("Cash ") && e.kind.endsWith("on count") -> ""
    else -> e.party
}

/**
 * An account's book (design 7.4g cashbook and bankbook): the balance, This Month / Last Month / All,
 * ↓ Money In and ↑ Money Out, and every entry, newest first, with the balance after it. An entry
 * opens what made it. Cash has Count Cash; ⋮ edits or deletes a bank, or sets cash's opening balance.
 * [id] null: cash in hand.
 */
@Composable
fun AccountScreen(api: Api, id: String?, version: Int, onBack: () -> Unit, onEdit: (id: String) -> Unit, onOpen: (BookEntry) -> Unit, onChanged: () -> Unit, onGone: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val today = Format.todayIso()
    val accounts = load(version = version) { api.accounts() }
    val a = accounts.data?.firstOrNull { if (id == null) it.cash else it.id == id }
    val book = load(a?.id, version = version) { a?.let { api.book(it.id) } }
    var per by rememberSaveable { mutableIntStateOf(0) }
    /** the open sheet: menu, move, count, del, or a hand entry's id ("entry:…") */
    var sheet by rememberSaveable { mutableStateOf("") }
    val g = rememberGuard()
    Box(Modifier.fillMaxSize()) {
        Frame(
            if (a == null) stringResource(if (id == null) R.string.m_cash else R.string.ac_bank) else accountName(a), a?.let { accountSub(it) }, onBack,
            right = { if (a != null) IconBtn(Icons.Dots, stringResource(R.string.more_options), { sheet = "menu" }) },
            foot = if (a == null) null else ({
                if (a.cash) Btn(stringResource(R.string.ac_count), { sheet = "count" }, Modifier.weight(1f), Kind.Soft, Icons.Check)
                Btn(stringResource(R.string.ac_transfer), { if (accounts.data.orEmpty().none { !it.cash }) say(ctx, ctx.getString(R.string.mo_need_bank)) else sheet = "move" }, Modifier.weight(1f), Kind.Blue, Icons.Swap)
            }),
        ) {
            if (a == null) { if (accounts.loading || accounts.problem != null) Waiting(accounts) else T(stringResource(R.string.ac_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            val b = book.data
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    val bal = n(a.balance)
                    ViewHead(stringResource(if (a.cash) R.string.ac_cash_now else R.string.ac_balance), "₹" + m2(bal), if (bal.signum() < 0) Colours.Red else Colours.Text) { if (a.isDefault && !a.cash) Badge(stringResource(R.string.ac_upi), BadgeKind.Info) }
                }
                item { Chips(listOf(stringResource(R.string.sm_this_month), stringResource(R.string.ac_last_month), stringResource(R.string.ac_all_time)), per) { per = it } }
                if (b == null) { item { Waiting(book) }; return@LazyColumn }
                val rows = b.entries.filter { MoneyMaths.inPeriod(it.date, MoneyMaths.Period.entries[per], today) }.asReversed()
                item {
                    val (tin, tout) = MoneyMaths.inOut(rows)
                    DocSum(stringResource(R.string.ac_in) to "₹" + m2(tin), stringResource(R.string.ac_out) to "₹" + m2(tout), Colours.Red, Colours.Green)
                }
                if (rows.isEmpty()) item { EmptyState(Icons.Rupee, stringResource(R.string.ac_none), stringResource(R.string.ac_none_sub), null, null) }
                items(rows, key = { it.key }) { e ->
                    val v = n(e.amt)
                    val into = v.signum() > 0
                    ListRow(entryKind(e), listOf(e.doc + " | " + Format.date(e.date, hi), entryWho(e)).filter { it.isNotBlank() }.joinToString(" · "), { if (e.src == "bank_entry") sheet = "entry:" + e.sourceId else onOpen(e) }) {
                        T((if (into) "↓ " else "↑ ") + m2(v.abs()), weight = FontWeight.Bold, numbers = true, oneLine = true, colour = if (into) Colours.Green else Colours.Red)
                        T(stringResource(R.string.ac_bal, m2(n(e.run))), size = 11.sp, weight = FontWeight.SemiBold, colour = Colours.Text3, numbers = true, oneLine = true)
                    }
                }
            }
        }
        if (a == null) return@Box
        val done = { sheet = ""; onChanged() }
        when {
            sheet == "menu" -> {
                BackHandler { sheet = "" }
                Dim({ sheet = "" }) {
                    Sheet(stringResource(R.string.more_options)) {
                        Grp {
                            MenuRow(Icons.Edit, stringResource(if (a.cash) R.string.ac_opening else R.string.ac_edit), null) { sheet = ""; onEdit(a.id) }
                            if (!a.cash) { Line(); DangerRow(Icons.Trash, stringResource(R.string.ac_delete)) { sheet = "del" } }
                        }
                    }
                }
            }
            sheet == "del" -> {
                BackHandler { sheet = "" }
                Dim({ sheet = "" }, centre = true, canClose = !g.busy) {
                    // the server refuses an account with entries, and says so
                    ConfirmBox(stringResource(R.string.pr_delete_q, a.name), stringResource(R.string.ac_delete_t), stringResource(R.string.keep), stringResource(R.string.pr_yes_delete), { sheet = "" }, {
                        g.run { try { api.removeAccount(a.id) } finally { sheet = "" }; say(ctx, ctx.getString(R.string.ac_deleted, a.name)); onGone() }
                    })
                }
            }
            sheet == "move" -> TransferSheet(api, accounts.data.orEmpty(), a.id, null, { sheet = "" }, done)
            sheet == "count" -> CountCash(api, n(a.balance), { sheet = "" }, done)
            sheet.startsWith("entry:") -> EntrySheet(api, sheet.removePrefix("entry:"), accounts.data.orEmpty(), { sheet = "" }, done)
        }
    }
}

/**
 * Transfer Money (design 7.4g trf): from, to, amount, date and a note; the line under it says what
 * happens (deposit cash, withdraw cash, bank to bank). [edit]: a saved transfer being changed.
 */
@Composable
private fun TransferSheet(api: Api, accounts: List<MoneyAccount>, start: String?, edit: BankEntry?, onClose: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val cash = accounts.firstOrNull { it.cash }
    val bank = MoneyMaths.usualBank(accounts)
    var from by remember { mutableStateOf(accounts.firstOrNull { it.id == (edit?.accountId ?: start) } ?: cash) }
    var to by remember { mutableStateOf(if (edit != null) accounts.firstOrNull { it.id == edit.toAccountId } else if (from?.cash == true) bank else cash) }
    var amount by remember { mutableStateOf(edit?.let { MoneyMaths.plain(n(it.amount)) } ?: "") }
    var date by remember { mutableStateOf(edit?.date ?: Format.todayIso()) }
    var note by remember { mutableStateOf(edit?.note ?: "") }
    var pick by remember { mutableStateOf("") }
    val g = rememberGuard()
    val key = remember { OnceKey() }
    val kind = MoneyMaths.moveKind(from, to)
    val fromName = accountName(from)
    val toName = accountName(to)
    fun save() {
        if (kind == null) { say(ctx, ctx.getString(R.string.tm_two)); return }
        if (n(amount).signum() <= 0) { say(ctx, ctx.getString(R.string.ex_need_amt)); return }
        val body = buildJsonObject {
            put("kind", kind); put("date", date); put("amount", MoneyMaths.plain(n(amount))); put("fromId", from!!.id); put("toId", to!!.id); put("note", note.trim())
            if (edit != null) { put("reference", edit.reference); put("number", edit.number) }
        }
        g.run { pass -> api.saveBankEntry(body, key.of(body.toString()), edit?.id, pass); say(ctx, ctx.getString(R.string.tm_done, m2(n(amount)), fromName, toName)); onDone() }
    }
    FormSheet(if (edit == null) stringResource(R.string.ac_transfer) else stringResource(R.string.tm_edit, edit.number), stringResource(R.string.tm_save), onClose, { save() }, g.busy) {
        Two({ ChoiceField(stringResource(R.string.tm_from), fromName) { pick = "from" } }, { ChoiceField(stringResource(R.string.tm_to), toName) { pick = "to" } })
        Two({ Field(stringResource(R.string.ex_amt), amount, { amount = MoneyMaths.typed(it) }, placeholder = "0", prefix = "₹", bold = true, keyboard = AmountKeys) }, { DateField(stringResource(R.string.sl_date), date, hi, "") { date = it } })
        Field(stringResource(R.string.cm_note), note, { note = it.take(200) }, placeholder = stringResource(R.string.sl_optional), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        T(stringResource(when (kind) { "deposit" -> R.string.tm_deposit; "withdraw" -> R.string.tm_withdraw; "transfer" -> R.string.tm_banks; else -> R.string.tm_two }), size = 12.sp, colour = if (kind == null) Colours.Red else Colours.Text3)
    }
    if (pick.isNotEmpty()) {
        BackHandler { pick = "" }
        val on = if (pick == "from") from else to
        ChoiceSheet(stringResource(if (pick == "from") R.string.tm_from else R.string.tm_to), accounts.map { accountName(it) }, accounts.indexOf(on), { pick = "" }) { if (pick == "from") from = accounts[it] else to = accounts[it]; pick = "" }
    }
    GuardSheet(g, stringResource(R.string.eb_pass_t, edit?.number ?: ""), stringResource(R.string.mo_pass_edit))
}

/** Count Cash (design 7.4g ccount): what the books say, what is really there; a short or excess is saved in the cash book. */
@Composable
private fun CountCash(api: Api, books: BigDecimal, onClose: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var counted by remember { mutableStateOf(MoneyMaths.plain(books.max(BigDecimal.ZERO))) }
    var busy by remember { mutableStateOf(false) }
    val key = remember { OnceKey() }
    val diff = n(counted) - books
    fun save() {
        if (counted.toBigDecimalOrNull() == null) { say(ctx, ctx.getString(R.string.cc_need)); return }
        if (busy) return
        busy = true
        val date = Format.todayIso()
        scope.launch {
            try {
                val r = api.countCash(MoneyMaths.plain(n(counted)), date, key.of(counted + date + books))
                val d = n(r.diff)
                say(ctx, if (r.match) ctx.getString(R.string.cc_match) else ctx.getString(if (d.signum() > 0) R.string.cc_excess_ok else R.string.cc_short_ok, m2(d.abs())))
                onDone()
            } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { busy = false }
        }
    }
    FormBox(stringResource(R.string.ac_count), stringResource(R.string.cc_books, m2(books)), stringResource(R.string.cancel), stringResource(R.string.cc_save), onClose, { save() }, busy) {
        Field(stringResource(R.string.cc_actual), counted, { counted = MoneyMaths.typed(it) }, placeholder = "0", prefix = "₹", bold = true, keyboard = AmountKeys)
        if (counted.isNotEmpty()) when (diff.signum()) {
            0 -> Note(stringResource(R.string.cc_match), good = true)
            1 -> Note(stringResource(R.string.cc_excess, m2(diff)))
            else -> Note(stringResource(R.string.cc_short, m2(diff.abs())))
        }
    }
}

/** An entry typed by hand: its details, Edit for a transfer, and Cancel Entry (as on the web; the server says when it can't be changed). */
@Composable
private fun EntrySheet(api: Api, id: String, accounts: List<MoneyAccount>, onClose: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val entry = load(id) { api.bankEntry(id) }
    var edit by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    val g = rememberGuard()
    val e = entry.data
    if (edit && e != null) { TransferSheet(api, accounts, null, e, onClose, onDone); return }
    BackHandler { onClose() }
    Dim(onClose, canClose = !g.busy) {
        Sheet(e?.number ?: "…", close = { IconBtn(Icons.Close, stringResource(R.string.close), onClose) }) {
            if (e == null) { Waiting(entry); return@Sheet }
            fun acc(x: String?) = accounts.firstOrNull { it.id == x }
            BoxCol {
                TL(stringResource(R.string.ex_amt), "₹" + m2(n(e.amount)))
                TL(stringResource(R.string.sl_date), Format.date(e.date, hi))
                if (e.toAccountId != null) { AccountTL(stringResource(R.string.tm_from), accountName(acc(e.accountId))); AccountTL(stringResource(R.string.tm_to), accountName(acc(e.toAccountId))) }
                else AccountTL(stringResource(R.string.en_account), accountName(acc(e.accountId)))
                if (e.reference.isNotBlank()) TL(stringResource(R.string.pr_ref), e.reference)
                if (e.note.isNotBlank()) TL(stringResource(R.string.cm_note), e.note)
            }
            ButtonRow {
                Btn(stringResource(R.string.en_cancel), { ask = true }, Modifier.weight(1f), Kind.Delete)
                if (e.toAccountId != null) Btn(stringResource(R.string.en_edit), { if (e.locked.isNotBlank()) say(ctx, e.locked) else edit = true }, Modifier.weight(1f), Kind.Soft, Icons.Edit)
            }
        }
    }
    if (ask && e != null) {
        BackHandler { ask = false }
        Dim({ ask = false }, centre = true, canClose = !g.busy) {
            ConfirmBox(stringResource(R.string.mo_cancel_q, e.number), stringResource(R.string.en_cancel_t), stringResource(R.string.keep), stringResource(R.string.mo_yes_cancel), { ask = false }, {
                g.run { pass -> try { api.cancelBankEntry(e.id, pass) } finally { ask = false }; say(ctx, ctx.getString(R.string.mo_cancelled, e.number)); onDone() }
            })
        }
    }
    GuardSheet(g, stringResource(R.string.mo_cancel_q, e?.number ?: ""), stringResource(R.string.mo_pass_cancel))
}

/** Add / Edit Bank Account (design 7.4g acnew); for cash only the opening balance and its date, as on the web. */
@Composable
fun AccountFormScreen(api: Api, editId: String?, onBack: () -> Unit, onSaved: (id: String, name: String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val accounts = load { api.accounts() }
    val a = accounts.data?.firstOrNull { it.id == editId }
    val cash = a?.cash == true
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(BANK_TYPES[0].first) }
    var no by remember { mutableStateOf("") }
    var ifsc by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(Format.todayIso()) }
    var upi by remember { mutableStateOf(false) }
    var filled by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<ApiError?>(null) }
    LaunchedEffect(accounts.data) {
        val all = accounts.data ?: return@LaunchedEffect
        if (filled) return@LaunchedEffect
        filled = true
        if (a == null) { upi = all.none { !it.cash }; return@LaunchedEffect }
        name = a.name; if (a.sub.isNotBlank()) type = a.sub; no = a.accountNo; ifsc = a.ifsc; branch = a.branch
        opening = if (n(a.openingBalance).signum() == 0) "" else MoneyMaths.plain(n(a.openingBalance)); date = a.openingDate ?: date; upi = a.isDefault
    }
    fun err(field: String) = wrong?.takeIf { it.field == field }?.message
    fun save() {
        if (busy) return
        if (!cash && name.isBlank()) { say(ctx, ctx.getString(R.string.ac_need_name)); return }
        busy = true; wrong = null
        val body = buildJsonObject {
            put("name", name.trim()); put("sub", type); put("accountNo", no); put("ifsc", ifsc); put("branch", branch.trim())
            put("openingBalance", MoneyMaths.plain(n(opening))); put("openingDate", date); put("isDefault", upi)
        }
        scope.launch {
            try { val r = api.saveAccount(body, editId); onSaved(r.id, r.name) } catch (e: ApiError) { wrong = e; if (e.field == null) say(ctx, why(ctx, e)) } finally { busy = false }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId == null) R.string.ac_add else if (cash) R.string.ac_opening else R.string.ac_edit), onBack = onBack, foot = {
            Btn(stringResource(R.string.cc_save), { save() }, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = busy)
        }) {
            if (!filled) { Waiting(accounts); return@Frame }
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!cash) {
                    Field(stringResource(R.string.ac_name), name, { name = it.take(80) }, placeholder = stringResource(R.string.ac_name_ph), error = err("name"), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    ChoiceField(stringResource(R.string.ac_type), BANK_TYPES.firstOrNull { it.first == type }?.let { stringResource(it.second) } ?: type) { pick = true }
                    Field(stringResource(R.string.ac_no), no, { v -> no = v.filter { it.isDigit() }.take(18) }, error = err("accountNo"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field("IFSC", ifsc, { v -> ifsc = v.uppercase().filter { it in '0'..'9' || it in 'A'..'Z' }.take(11) }, Modifier.weight(1f), CodeKeys, placeholder = "HDFC0001234", error = err("ifsc"))
                        Field(stringResource(R.string.ac_branch), branch, { branch = it.take(120) }, Modifier.weight(1f), KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                    }
                }
                // an overdraft can open below zero
                Two({ Field(stringResource(R.string.pr_opening), opening, { v -> opening = (if (v.startsWith("-")) "-" else "") + MoneyMaths.typed(v) }, placeholder = "0", prefix = "₹", bold = true, keyboard = AmountKeys) }, { DateField(stringResource(R.string.ac_as_on), date, hi, "") { date = it } })
                if (!cash) SwitchRow(stringResource(R.string.ac_upi_sw), upi) { upi = it }
            }
        }
        if (pick) {
            BackHandler { pick = false }
            ChoiceSheet(stringResource(R.string.ac_type), BANK_TYPES.map { stringResource(it.second) }, BANK_TYPES.indexOfFirst { it.first == type }, { pick = false }) { type = BANK_TYPES[it].first; pick = false }
        }
    }
}
