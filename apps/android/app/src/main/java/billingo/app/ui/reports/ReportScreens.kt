package billingo.app.ui.reports

import android.app.DatePickerDialog
import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BatchSold
import billingo.app.data.BatchStock
import billingo.app.data.ExpenseRow
import billingo.app.data.ExpiryStock
import billingo.app.data.MoneyAccount
import billingo.app.data.PartyActivity
import billingo.app.data.PartyBalance
import billingo.app.data.PartyItems
import billingo.app.data.ReportParty
import billingo.app.data.Statement
import billingo.app.ui.docs.PartyField
import billingo.app.ui.money.Two
import billingo.app.ui.money.hindi
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.LocalClose
import billingo.app.ui.theme.LocalFont
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.TL
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/** Every report's name, by its key in the web's catalogue. */
internal val TITLES = mapOf(
    "sale" to R.string.rn_sale, "purchase" to R.string.rn_purchase, "daybook" to R.string.rn_daybook, "alltx" to R.string.rn_alltx, "pnl" to R.string.rn_pnl, "billpl" to R.string.rn_billpl,
    "aging" to R.string.rn_aging, "cashflow" to R.string.rn_cashflow, "trial" to R.string.rn_trial, "bs" to R.string.rn_bs,
    "pstmt" to R.string.rn_pstmt, "ppl" to R.string.rn_ppl, "allp" to R.string.rn_allp, "pitem" to R.string.rn_pitem, "spp" to R.string.rn_spp, "spg" to R.string.rn_spg,
    "stock" to R.string.rn_stock, "batch" to R.string.rn_batch, "expiry" to R.string.rn_expiry, "batchsale" to R.string.rn_batchsale, "iparty" to R.string.rn_iparty, "ipl" to R.string.rn_ipl, "cpl" to R.string.rn_cpl,
    "low" to R.string.rn_low, "sdet" to R.string.rn_sdet, "idet" to R.string.rn_idet, "spcat" to R.string.rn_spcat, "sscat" to R.string.rn_sscat, "idisc" to R.string.rn_idisc,
    "bstmt" to R.string.rn_bstmt, "disc" to R.string.rn_disc, "f27eq" to R.string.rn_f27eq, "tcsr" to R.string.rn_tcsr, "tdsp" to R.string.rn_tdsp, "tdsr" to R.string.rn_tdsr,
    "expl" to R.string.rn_expl, "expc" to R.string.rn_expc, "expi" to R.string.rn_expi, "ords" to R.string.rn_ords, "ordi" to R.string.rn_ordi, "loan" to R.string.rn_loan,
)

/** Where a tap in a report goes, with the period being looked at ([per], [from], [to]). */
class ReportLinks(
    val report: (key: String, arg: String, name: String, per: Int, from: String, to: String) -> Unit,
    val item: (id: String, name: String) -> Unit,
    val expense: (id: String, number: String) -> Unit,
    /** a statement entry's document: its type ("Sale", "Payment-In", …), id and number */
    val doc: (type: String, id: String, number: String) -> Unit,
)

/**
 * Reports (design 7.4h rlist): search, and the web's 8 sections; the 12 built ones first, the others
 * with "Soon" (they are being built on the web).
 */
@Composable
fun ReportsScreen(features: List<String>, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    val soon = stringResource(R.string.rp_soon)
    val english = remember(ctx) { ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(java.util.Locale.ENGLISH) }) }
    // found by its name in the phone's language or in English
    val list = ReportMaths.list(features, q) { k -> TITLES.getValue(k).let { listOf(ctx.getString(it), english.getString(it)) } }
    Frame(stringResource(R.string.m_reports), null, onBack) {
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Field(null, q, { q = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.rp_search), leading = Icons.Search) }
            if (list.isEmpty()) item { BoxCol { T(stringResource(R.string.rp_none), Modifier.fillMaxWidth().padding(vertical = 12.dp), weight = FontWeight.Bold, align = androidx.compose.ui.text.style.TextAlign.Center) } }
            items(list, key = { it.first }) { (section, keys) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(section))
                    Grp {
                        keys.forEachIndexed { i, k ->
                            val built = k in ReportMaths.BUILT
                            if (i > 0) Line()
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { if (built) onOpen(k) else android.widget.Toast.makeText(ctx, soon, android.widget.Toast.LENGTH_LONG).show() }.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                T(stringResource(TITLES.getValue(k)), Modifier.weight(1f), weight = FontWeight.SemiBold)
                                if (built) Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp)) else Badge(stringResource(R.string.soon), BadgeKind.Grey)
                            }
                        }
                    }
                }
            }
        }
    }
}

private class Expenses(val all: List<ExpenseRow>, val accounts: List<MoneyAccount>)

/** What a report is made from, as the server sent it. */
private suspend fun fetch(api: Api, key: String, party: String, from: String, to: String, today: String): Any = when (key) {
    "pstmt" -> api.statement(party, from, to)
    "pitem" -> api.partyItems(party, from, to)
    "allp" -> api.allParties()
    "ppl", "spp", "spg" -> api.partyActivity(from, to)
    "batch" -> api.batchStock()
    "expiry" -> api.expiryStock(today)
    "batchsale" -> api.batchSales(from, to)
    else -> coroutineScope { val a = async { api.accounts() }; Expenses(api.expenses(), a.await()) }
}

/** The id of a document that a statement names by its number; null when it is not there any more. */
internal suspend fun docId(api: Api, type: String, no: String): String? = when (type) {
    "Sale" -> api.bills().firstOrNull { it.number == no }?.id
    "Purchase" -> api.purchaseBills().firstOrNull { it.number == no }?.id
    "Payment-In" -> api.receipts().firstOrNull { it.number == no }?.id
    "Payment-Out" -> api.paymentsMade().firstOrNull { it.number == no }?.id
    "Credit note" -> api.creditNotes().firstOrNull { it.number == no }?.id
    "Debit note" -> api.debitNotes().firstOrNull { it.number == no }?.id
    else -> null
}

/** A statement's PDF or Excel, in the style the shop chose (Settings › Print › Statement style). */
internal suspend fun statementFile(ctx: Context, api: Api, s: Statement, excel: Boolean): Pair<File, String> = coroutineScope {
    val shopQ = async { api.shop() }
    val ledger = ((api.settings().data["print"] as? JsonObject)?.get("stmt") as? JsonPrimitive)?.contentOrNull == "accounting"
    val shop = shopQ.await()
    val name = ReportFiles.shopName(shop)
    val file = if (excel) ReportFiles.excel(ctx, if (ledger) ReportMaths.ledgerGrid(s, name) else ReportMaths.statementGrid(s, name), s.party.name)
    else ReportFiles.pdf(ctx, if (ledger) ReportMaths.ledgerSheet(s) else ReportMaths.statement(s, { _, _ -> "" }) { it }.sheet, shop)
    file to ReportMaths.statementMessage(s, name)
}

/**
 * A report (design 7.4h rep): its choices, the summary boxes, one card a line and the totals, with PDF,
 * Excel and WhatsApp at the bottom. [arg]: the party, group or category it was opened with.
 */
@Composable
fun ReportScreen(api: Api, key: String, arg: String, argName: String, startPer: Int, startFrom: String, startTo: String, version: Int, features: List<String>, itemOptions: JsonObject?, onBack: () -> Unit, links: ReportLinks) {
    val ctx = LocalContext.current
    val hi = hindi()
    val scope = rememberCoroutineScope()
    val today = Format.todayIso()
    val byParty = key == "pstmt" || key == "pitem"
    val asOn = key in ReportMaths.AS_ON
    val spends = key.startsWith("exp") && key != "expiry"

    // expense reports open on this month, the others on this year (design 7.4h)
    var per by rememberSaveable { mutableIntStateOf(if (startPer >= 0) startPer else if (spends) 0 else 3) }
    val first = remember { if (startPer >= 0) startFrom to startTo else ReportMaths.period(per, today) }
    var from by rememberSaveable { mutableStateOf(first.first) }
    var to by rememberSaveable { mutableStateOf(first.second) }
    var party by rememberSaveable { mutableStateOf(if (byParty) arg else "") }
    var partyName by rememberSaveable { mutableStateOf(if (byParty) argName else "") }
    /** the group, category, item or supplier chosen; "" = all */
    var one by rememberSaveable { mutableStateOf(if (byParty) "" else arg) }
    var account by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableIntStateOf(0) }
    var more by rememberSaveable { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }

    val parties = if (byParty) load(version = version) { api.reportParties() } else null
    val chosen = parties?.data?.let { l -> l.firstOrNull { it.id == party } ?: ReportMaths.firstParty(l, key == "pitem") }
    val pid = chosen?.id ?: party
    val got = if (byParty && pid.isEmpty()) null else load(key, pid, if (asOn || spends) "" else from, if (asOn || spends) "" else to, version = version) { fetch(api, key, pid, from, to, today) }
    val raw = got?.data
    val look = remember(features, itemOptions) {
        fun s(k: String) = (itemOptions?.get(k) as? JsonPrimitive)?.contentOrNull ?: "month"
        BatchLook(features, (itemOptions?.get("labels") as? JsonObject).orEmpty().mapNotNull { (k, x) -> (x as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap(), s("expFormat"), s("mfgFormat"))
    }
    val span = ReportMaths.span(from, to)
    val pick = one.ifEmpty { null }
    val conf = LocalConfiguration.current
    @Suppress("UNCHECKED_CAST")
    val view = remember(raw, span, one, account, type, more, conf) {
        val w = Words { id, a -> ctx.getString(id, *a) }
        val date = { d: String -> Format.date(d, hi) }
        if (raw == null) null else when (key) {
            "pstmt" -> ReportMaths.statement(raw as Statement, w, date)
            "pitem" -> ReportMaths.items(raw as PartyItems, "no_category" !in features, span, w)
            "allp" -> ReportMaths.parties(raw as List<PartyBalance>, type, pick, more, today, w)
            "ppl" -> ReportMaths.profit(raw as List<PartyActivity>, pick, span, w)
            "spp" -> ReportMaths.byParty(raw as List<PartyActivity>, type, span, w)
            "spg" -> ReportMaths.byGroup(raw as List<PartyActivity>, span, w)
            "batch" -> ReportMaths.batches(raw as List<BatchStock>, more, look, today, w)
            "expiry" -> ReportMaths.expiry(raw as ExpiryStock, more, pick, look, today, w)
            "batchsale" -> ReportMaths.batchSales(raw as List<BatchSold>, pick, look, span, w)
            else -> {
                val x = raw as Expenses
                val l = ReportMaths.inPeriod(x.all, from, to)
                when (key) {
                    "expl" -> ReportMaths.expenses(l, x.accounts, pick, account.ifEmpty { null }, span, w, date)
                    "expc" -> ReportMaths.expenseCategories(l, x.accounts, span, w)
                    else -> ReportMaths.expenseItems(l, pick, span, w)
                }
            }
        }
    }
    // what [one] can be: its name and value, "" (all) first
    val all = stringResource(when (key) { "expl", "expi" -> R.string.ex_all_cats; "expiry" -> R.string.rp_all_suppliers; "batchsale" -> R.string.rp_all_items; else -> R.string.rp_all_groups })
    @Suppress("UNCHECKED_CAST")
    val ones: List<Pair<String, String>> = remember(raw, all, one) {
        val l = if (raw == null) emptyList() else when (key) {
            "allp" -> (raw as List<PartyBalance>).map { it.group to it.group }
            "ppl" -> (raw as List<PartyActivity>).filter { !it.sup }.map { it.group to it.group }
            "expl", "expi" -> (raw as Expenses).all.map { it.category to it.category }
            "expiry" -> (raw as ExpiryStock).rows.filter { it.supplierId != null }.map { it.supplier to it.supplierId!! }
            "batchsale" -> (raw as List<BatchSold>).map { it.item to it.itemId }
            else -> emptyList()
        }
        listOf(all to "") + ReportMaths.byName(l.filter { it.first.isNotBlank() }.distinctBy { it.second }) { it.first }
    }
    val pers = listOf(R.string.st_month, R.string.st_last, R.string.rp_quarter, R.string.rp_year, R.string.rp_all, R.string.st_custom).map { stringResource(it) }
    val types = listOf(R.string.rn_allp, R.string.p_customers, R.string.p_suppliers).map { stringResource(it) }
    val bals = listOf(R.string.rp_any_bal, R.string.rp_receive, R.string.rp_pay, R.string.st_settled).map { stringResource(it) }
    val soons = listOf(if (key == "expiry") R.string.rp_all_soon else R.string.rp_all_batches, R.string.rp_expired, R.string.rp_f30, R.string.rp_f60, R.string.rp_f90).map { stringResource(it) }

    fun period(p: Int) {
        if (p < 5) { per = p; ReportMaths.period(p, today).let { from = it.first; to = it.second }; return }
        // Custom: the start date, then the end date (Android's own calendar); an open end starts at this year
        val year = ReportMaths.period(3, today)
        val f0 = if (from == ReportMaths.START) year.first else from
        val t0 = if (to == ReportMaths.END) today else to
        val (y, m, d) = f0.split("-").map { it.toInt() }
        DatePickerDialog(ctx, { _, fy, fm, fd ->
            val f = "%04d-%02d-%02d".format(java.util.Locale.ROOT, fy, fm + 1, fd)
            val (ty, tm, td) = maxOf(f, t0).split("-").map { it.toInt() }
            DatePickerDialog(ctx, { _, yy, mm, dd -> per = 5; from = f; to = maxOf(f, "%04d-%02d-%02d".format(java.util.Locale.ROOT, yy, mm + 1, dd)) }, ty, tm - 1, td).show()
        }, y, m - 1, d).show()
    }
    fun make(what: String) {
        val v = view ?: return
        if (busy.isNotEmpty()) return
        busy = what
        scope.launch {
            try {
                val excel = what == "excel"
                val (file, text) = if (raw is Statement) statementFile(ctx, api, raw, excel)
                else api.shop().let { shop -> (if (excel) ReportFiles.excel(ctx, ReportFiles.grid(v.sheet, shop), v.sheet.sub) else ReportFiles.pdf(ctx, v.sheet, shop)) to "" }
                if (!ReportFiles.send(ctx, file, what == "wa", if (what == "wa") text else "")) say(ctx, ctx.getString(R.string.pdf_no_app))
            } catch (e: CancellationException) { throw e } catch (e: ApiError) { say(ctx, why(ctx, e)) } catch (_: Exception) { say(ctx, ctx.getString(R.string.rp_file_failed)) } finally { busy = "" }
        }
    }
    fun open(k: String) {
        val a = k.substringBefore("|"); val b = k.substringAfter("|", "")
        when (key) {
            "pstmt" -> scope.launch { try { docId(api, a, b)?.let { links.doc(a, it, b) } } catch (e: ApiError) { say(ctx, why(ctx, e)) } }
            "ppl", "allp", "spp" -> links.report("pstmt", k, "", if (asOn) -1 else per, from, to)
            "spg" -> links.report("allp", k, "", -1, "", "")
            "expc" -> links.report("expl", k, "", per, from, to)
            "expl" -> links.expense(a, b)
            "batch", "expiry", "batchsale" -> links.item(a, b)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Frame(
            stringResource(TITLES.getValue(key)),
            if (asOn) stringResource(R.string.rp_as_on, Format.date(today, hi)) else if (from == ReportMaths.START) stringResource(R.string.rp_all) else Format.date(from, hi) + " – " + Format.date(to, hi),
            onBack,
            foot = {
                // a small phone, or large text: no icon and other shares, so every word stays on one line
                val tight = conf.screenWidthDp / conf.fontScale < 350
                Btn(stringResource(R.string.rp_pdf), { make("pdf") }, Modifier.weight(1f), Kind.Soft, busy = busy == "pdf")
                Btn(stringResource(R.string.st_excel), { make("excel") }, Modifier.weight(if (tight) 1.18f else 1f), Kind.Soft, busy = busy == "excel")
                Btn(stringResource(R.string.rp_wa), { make("wa") }, Modifier.weight(if (tight) 2f else 1.6f), Kind.Green, if (tight) null else Icons.Chat, busy = busy == "wa")
            },
        ) {
            if (parties != null && parties.data == null) { Waiting(parties); return@Frame }
            if (byParty && pid.isEmpty()) { Box(Modifier.padding(12.dp)) { EmptyState(Icons.User, stringResource(R.string.rp_no_party), stringResource(R.string.rp_no_party_sub), null, null) }; return@Frame }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "choices") {
                    val fields = listOfNotNull<@Composable () -> Unit>(
                        if (asOn) null else ({ ChoiceField(null, pers[per]) { sheet = "per" } }),
                        if (key == "allp" || key == "spp") ({ ChoiceField(null, types[type]) { sheet = "type" } }) else null,
                        if (key in setOf("allp", "ppl", "expl", "expi", "expiry", "batchsale")) ({ ChoiceField(null, ones.firstOrNull { it.second == one }?.first ?: one.ifEmpty { all }) { sheet = "one" } }) else null,
                        if (key == "allp") ({ ChoiceField(null, bals[more]) { sheet = "more" } }) else null,
                        if (key == "expl") ({ ChoiceField(null, (raw as? Expenses)?.accounts?.firstOrNull { it.id == account }?.let { a -> if (a.cash) stringResource(R.string.m_cash) else a.name } ?: stringResource(R.string.rp_all_accounts)) { sheet = "account" } }) else null,
                        if (key == "expiry" || (key == "batch" && look.exp)) ({ ChoiceField(null, soons[more]) { sheet = "more" } }) else null,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (byParty) PartyField(chosen?.name ?: partyName, stringResource(R.string.rp_pick_party), stringResource(R.string.rp_pick_party), null, true) { sheet = "party" }
                        fields.chunked(2).forEach { l -> if (l.size == 2) Two(l[0], l[1]) else l[0]() }
                    }
                }
                if (got == null || view == null) { if (got != null) item { Waiting(got) }; return@LazyColumn }
                item(key = "sum") { SumBoxes(view.sum) }
                if (view.rows.isEmpty()) item(key = "none") { BoxCol { T(view.empty.ifEmpty { stringResource(R.string.rp_nothing) }, Modifier.fillMaxWidth().padding(vertical = 12.dp), weight = FontWeight.Bold, align = androidx.compose.ui.text.style.TextAlign.Center) } }
                itemsIndexed(view.rows) { _, r ->
                    ListRow(r.name, r.sub, r.key?.let { k -> { open(k) } }) {
                        T(r.value, weight = FontWeight.Bold, colour = r.tone.ink(), numbers = true)
                        if (r.word.isNotEmpty()) T(r.word, size = 11.sp, weight = FontWeight.SemiBold, colour = if (r.tone == Tone.Plain) Colours.Text3 else r.tone.ink(), numbers = true)
                    }
                }
                if (view.rows.isNotEmpty() || key == "pstmt" || key == "expiry") item(key = "total") { BoxCol { view.tot.forEachIndexed { i, x -> TL(x.label, x.value, x.tone.ink(), big = i == view.tot.size - 1) } } }
                if (view.note.isNotEmpty()) item(key = "note") { T(view.note, Modifier.padding(horizontal = 2.dp), size = 12.sp, colour = Colours.Text3) }
            }
        }
        if (sheet.isNotEmpty()) {
            BackHandler { sheet = "" }
            val shut = { sheet = "" }
            when (sheet) {
                "per" -> ChoiceSheet(stringResource(R.string.rp_period), pers, per, shut) { sheet = ""; period(it) }
                "type" -> ChoiceSheet(stringResource(R.string.rp_type), types, type, shut) { sheet = ""; type = it }
                "more" -> ChoiceSheet(stringResource(if (key == "allp") R.string.p_balance else R.string.rp_expiry), if (key == "allp") bals else soons, more, shut) { sheet = ""; more = it }
                "one" -> ChoiceSheet(stringResource(when (key) { "expl", "expi" -> R.string.ex_cat; "expiry" -> R.string.supplier; "batchsale" -> R.string.rp_item; else -> R.string.rp_group }), ones.map { it.first }, ones.indexOfFirst { it.second == one }, shut) { sheet = ""; one = ones[it].second }
                "account" -> {
                    val acc = (raw as? Expenses)?.accounts.orEmpty()
                    ChoiceSheet(stringResource(R.string.rp_paid_from), listOf(stringResource(R.string.rp_all_accounts)) + acc.map { if (it.cash) stringResource(R.string.m_cash) else it.name }, acc.indexOfFirst { it.id == account } + 1, shut) { sheet = ""; account = if (it == 0) "" else acc[it - 1].id }
                }
                "party" -> PartyPick(parties?.data.orEmpty(), shut) { sheet = ""; party = it.id; partyName = it.name }
            }
        }
    }
}

private fun Tone.ink() = when (this) { Tone.Good -> Colours.Green; Tone.Bad -> Colours.Red; Tone.Warn -> Colours.Orange; Tone.Soft -> Colours.Text3; Tone.Plain -> Colours.Text }

/** The 2 or 3 boxes at the top (.dsum, .dsum.three); when a word or an amount would not fit its box, they become lines, so nothing is cut. */
@Composable
private fun SumBoxes(l: List<Fig>) = BoxWithConstraints {
    val measure = rememberTextMeasurer()
    val three = l.size > 2
    val small = if (three) 11.sp else 12.sp
    val large = if (three) 15.sp else 17.sp
    val pad = if (three) 8.dp else 10.dp
    val font = LocalFont.current
    val room = with(LocalDensity.current) { ((maxWidth - 8.dp * (l.size - 1)) / l.size - pad * 2 - 3.dp).toPx() }
    val fits = l.all { f ->
        measure.measure(f.label, TextStyle(fontSize = small, fontWeight = FontWeight.SemiBold, fontFamily = font)).size.width <= room &&
            measure.measure(f.value, TextStyle(fontSize = large, fontWeight = FontWeight.Bold, fontFamily = font, fontFeatureSettings = "tnum")).size.width <= room
    }
    if (!fits) { BoxCol { l.forEach { TL(it.label, it.value, it.tone.ink()) } }; return@BoxWithConstraints }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        l.forEach { f ->
            val shape = RoundedCornerShape(Size.Radius)
            Column(Modifier.weight(1f).background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(horizontal = pad, vertical = 8.dp)) {
                T(f.label, size = small, weight = FontWeight.SemiBold, colour = Colours.Text2, oneLine = true)
                T(f.value, size = large, weight = FontWeight.Bold, colour = f.tone.ink(), numbers = true, oneLine = true)
            }
        }
    }
}

/** Choose a party for a report: customers and suppliers together, found by name or mobile. */
@Composable
private fun PartyPick(all: List<ReportParty>, onClose: () -> Unit, onPick: (ReportParty) -> Unit) {
    var q by remember { mutableStateOf("") }
    Dim(onClose) {
        val close = LocalClose.current
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(stringResource(R.string.rp_pick_party)) {
                Field(null, q, { q = it }, Modifier.fillMaxWidth(), placeholder = stringResource(R.string.p_search), leading = Icons.Search)
                val t = q.trim().lowercase()
                val shown = remember(all, t) { ReportMaths.byName(all.filter { t.isEmpty() || it.name.lowercase().contains(t) || it.phone.contains(t) }) { it.name } }
                if (shown.isEmpty()) T(stringResource(R.string.p_none), size = 13.sp, colour = Colours.Text3)
                else {
                    val shape = RoundedCornerShape(Size.Radius)
                    LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().background(Colours.Card, shape).border(1.dp, Colours.Border, shape)) {
                        itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                            if (i > 0) Line()
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { close { onPick(p) } }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T(p.name, Modifier.weight(1f), oneLine = true)
                                T(stringResource(if (p.sup) R.string.supplier else R.string.customer), size = 12.sp, colour = Colours.Text3)
                            }
                        }
                    }
                }
            }
        }
    }
}
