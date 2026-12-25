package billingo.app.ui.docs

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
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.Cancelled
import billingo.app.data.ItemFull
import billingo.app.data.OrderRow
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.items.ScanScreen
import billingo.app.ui.items.qtyUnit
import billingo.app.ui.money.GuardSheet
import billingo.app.ui.money.OnceKey
import billingo.app.ui.money.hindi
import billingo.app.ui.money.m2
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.Chips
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
import billingo.app.ui.reports.Card
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.MenuRow
import billingo.app.ui.sale.MenuRows
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.sale.SaleMaths.plain
import billingo.app.ui.sale.Stepper
import billingo.app.ui.sale.TL
import billingo.app.ui.sale.shopLists
import billingo.app.ui.salesman.End
import billingo.app.ui.salesman.Search
import billingo.app.ui.salesman.matches
import billingo.app.ui.team.clearOfBar
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import kotlinx.coroutines.delay

@Composable
private fun StateBadge(o: SaleOrderMaths.State) = when (o) {
    SaleOrderMaths.State.Open -> Badge(stringResource(R.string.so_open), BadgeKind.Info)
    SaleOrderMaths.State.Billed -> Badge(stringResource(R.string.so_billed), BadgeKind.Paid)
    SaleOrderMaths.State.Cancelled -> Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey, struck = true)
}

/** Sale Orders (step 8.10b, design V.sos): what customers asked for; the salesmen's orders arrive here by themselves. */
@Composable
fun SaleOrdersScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (OrderRow) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.saleOrders() }
    val hi = hindi()
    val can = LocalCan.current
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    // a salesman may take an order while the page is open: asked again every half minute, as on the web
    LaunchedEffect(Unit) { while (true) { delay(30_000); if (!list.loading && list.problem == null) list.reload() } }
    val make = can("orders.create")
    Frame(stringResource(R.string.m_sale_orders), stringResource(R.string.so_sub), onBack, foot = if (!make) null else ({
        Btn(stringResource(R.string.so_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
    })) {
        LazyColumn(Modifier.fillMaxSize().clearOfBar(!make), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val all = list.data
            if (all == null) { item { Waiting(list) }; return@LazyColumn }
            item {
                val (count, value) = SaleOrderMaths.summary(all)
                DocSum(stringResource(R.string.so_open_n) to count.toString(), stringResource(R.string.so_open_value) to "₹" + m2(value))
            }
            item { Field(null, query, { query = it }, placeholder = stringResource(R.string.so_search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search)) }
            item { Chips(listOf(stringResource(R.string.p_all), stringResource(R.string.so_f_open), stringResource(R.string.so_f_billed), stringResource(R.string.b_cancelled)), f) { f = it } }
            val shown = all.filter { SaleOrderMaths.matches(it, f, query) }
            if (shown.isEmpty()) item {
                if (all.isEmpty()) EmptyState(Icons.Cart, stringResource(R.string.so_none), stringResource(R.string.so_none_sub), if (make) stringResource(R.string.so_new) else null, if (make) onNew else null)
                else EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null)
            }
            items(shown, key = { it.id }) { o ->
                val st = SaleOrderMaths.state(o)
                val by = if (o.by.isNotBlank()) "\n" + stringResource(R.string.so_taken, o.by) else ""
                ListRow(o.partyName, o.number + " | " + Format.date(o.date, hi) + by, { onOpen(o) }) {
                    T("₹" + m2(DocMaths.num(o.total)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = st == SaleOrderMaths.State.Cancelled)
                    StateBadge(st)
                }
            }
        }
    }
}

/**
 * A sale order's page (design V.so): the total and its state, the bill it became, the customer, the
 * items with what is in stock, who took it and the note. An open one becomes a bill; ⋮ has Edit
 * (own orders, or with the right to change others'), Cancel and Delete.
 */
@Composable
fun SaleOrderScreen(
    api: Api, id: String, number: String, version: Int, onBack: () -> Unit, onParty: (id: String, name: String) -> Unit,
    onEdit: () -> Unit, onConvert: () -> Unit, onChanged: () -> Unit, onGone: () -> Unit,
) {
    val ctx = LocalContext.current
    val hi = hindi()
    val can = LocalCan.current
    val doc = load(version = version) { api.saleOrder(id) }
    val row = load(version = version) { api.saleOrders().firstOrNull { it.id == id } }
    val items = load(version = version) { api.itemsFull() }
    val g = rememberGuard()
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf("") }
    var doing by rememberSaveable { mutableStateOf("") }
    val d = doc.data; val r = row.data
    val st = r?.let(SaleOrderMaths::state)
    val open = st == SaleOrderMaths.State.Open
    val edit = open && can("orders.create") && can.edits(r?.mine == true)
    val cancel = open && can("sales.cancel")
    val delete = r != null && st != SaleOrderMaths.State.Billed && can("sales.cancel")

    fun go(what: String) {
        doing = what; ask = ""
        g.run { pass ->
            if (what == "cancel") { api.cancelSale(id, pass); say(ctx, ctx.getString(R.string.so_cancelled, number)); onChanged() }
            else { api.deleteSale(id, pass); say(ctx, ctx.getString(R.string.so_deleted, number)); onGone() }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(
            d?.number ?: number, d?.date?.takeIf { it.isNotBlank() }?.let { Format.date(it, hi) }, onBack,
            right = { if (edit || cancel || delete) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) },
            foot = if (!open || !can("sales.create")) null else ({ Btn(stringResource(R.string.qt_convert), onConvert, Modifier.weight(1f), Kind.Blue, Icons.Bill) }),
        ) {
            if (d == null) { Waiting(doc); return@Frame }
            if (r == null || st == null) { Waiting(row); return@Frame }
            Column(Modifier.fillMaxSize().clearOfBar(!open || !can("sales.create")).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(Size.Radius)
                Column(Modifier.fillMaxWidth().background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { T(stringResource(R.string.so_total), Modifier.weight(1f), size = 13.sp, colour = Colours.Text2); StateBadge(st) }
                    T("₹" + m2(DocMaths.num(d.total)), size = 24.sp, weight = FontWeight.Bold, numbers = true, oneLine = true)
                    if (r.invoiceNo.isNotBlank()) T(stringResource(R.string.so_bill, r.invoiceNo), size = 13.sp, colour = Colours.Green)
                }
                ListRow(r.partyName, d.party?.phone?.takeIf { it.isNotBlank() }?.let { "+91 $it" } ?: "", d.party?.let { p -> { onParty(p.id, p.name) } }) { if (d.party != null) Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp)) }
                SectionTitle(stringResource(R.string.so_items))
                Grp {
                    d.lines.forEachIndexed { k, l ->
                        if (k > 0) Line()
                        val i = items.data?.firstOrNull { it.id == l.itemId }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                T(l.name, weight = FontWeight.SemiBold)
                                T(Format.qty(l.qty) + " " + l.unit + " × ₹" + m2(DocMaths.num(l.price)), size = 12.sp, colour = Colours.Text3)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                T("₹" + m2(DocMaths.num(l.amount)), weight = FontWeight.Bold, numbers = true, oneLine = true)
                                if (open && i != null && i.kind != "service") T(
                                    stringResource(R.string.so_stock, qtyUnit(i.stock, i.unit)), size = 12.sp,
                                    colour = if (SaleOrderMaths.short(i, SaleOrderMaths.L(i.id, l.name, l.unit, l.qty))) Colours.Red else Colours.Text3,
                                )
                            }
                        }
                    }
                }
                BoxCol {
                    if (r.by.isNotBlank()) TL(stringResource(R.string.so_taken_by), r.by)
                    if (d.notes.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        T(stringResource(R.string.so_note_l), size = 14.sp)
                        T(d.notes, Modifier.weight(1f), size = 14.sp, weight = FontWeight.Bold, align = TextAlign.End)
                    }
                    TL(stringResource(R.string.sl_total), "₹" + m2(DocMaths.num(d.total)), big = true)
                }
                T(stringResource(R.string.so_hint), size = 12.sp, colour = Colours.Text3)
            }
        }
        if (menu) {
            BackHandler { menu = false }
            Dim({ menu = false }) {
                Sheet(stringResource(R.string.more_options)) {
                    MenuRows(
                        edit to { MenuRow(Icons.Edit, stringResource(R.string.so_edit), null) { menu = false; onEdit() } },
                        cancel to { DangerRow(Icons.Close, stringResource(R.string.so_cancel)) { menu = false; ask = "cancel" } },
                        delete to { DangerRow(Icons.Trash, stringResource(R.string.so_delete)) { menu = false; ask = "delete" } },
                    )
                }
            }
        }
        if (ask.isNotEmpty()) {
            BackHandler { ask = "" }
            val c = ask == "cancel"
            Dim({ ask = "" }, centre = true) {
                ConfirmBox(
                    stringResource(if (c) R.string.so_cancel_q else R.string.so_delete_q, number), stringResource(if (c) R.string.so_cancel_text else R.string.so_delete_text),
                    stringResource(R.string.keep), stringResource(if (c) R.string.so_cancel else R.string.so_delete), { ask = "" }, { go(ask) },
                )
            }
        }
        GuardSheet(g, stringResource(if (doing == "cancel") R.string.so_cancel_q else R.string.so_delete_q, number), stringResource(if (doing == "cancel") R.string.pc_cancel_text else R.string.so_pass_delete))
    }
}

/**
 * New Sale Order / Edit Sale Order (design V.sonew): the customer, the items with this customer's
 * rate and what is in stock, and a note. The server gives the rates, the date and the number.
 */
@Composable
fun SaleOrderFormScreen(api: Api, features: List<String>, editId: String?, startParty: String?, onBack: () -> Unit, onSaved: (id: String, number: String) -> Unit) {
    val ctx = LocalContext.current
    val shop = load { shopLists(api, features) }
    val was = load(editId) { editId?.let { api.saleOrder(it) } }
    val hi = hindi()
    val today = remember { Format.todayIso() }
    // only shown; the server gives the real number when the order is saved
    val next = load(editId) { if (editId == null) api.nextSaleNumber(today, "order") else null }
    val g = rememberGuard()
    val once = remember { OnceKey() }
    var party by remember { mutableStateOf(startParty) }
    var lines by remember { mutableStateOf(listOf<SaleOrderMaths.L>()) }
    var note by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(editId == null) }
    var start by remember { mutableStateOf<Any?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(was.data) {
        val d = was.data
        if (d != null && !ready) {
            party = d.party?.id; note = d.notes
            lines = d.lines.mapNotNull { l -> l.itemId?.let { SaleOrderMaths.L(it, l.name, l.unit, SaleMaths.plain(DocMaths.num(l.qty))) } }
            ready = true
        }
    }
    LaunchedEffect(ready) { if (ready && start == null) start = Triple(party, lines, note) }
    val c = shop.data
    val p = c?.parties?.firstOrNull { it.id == party }
    fun leave() { if (start != null && start != Triple(party, lines, note)) sheet = "leave" else onBack() }
    BackHandler(enabled = sheet.isEmpty()) { leave() }

    fun save() {
        err = when (SaleOrderMaths.problem(party, lines)) {
            SaleOrderMaths.Problem.Customer -> ctx.getString(R.string.so_need_customer)
            SaleOrderMaths.Problem.Items -> ctx.getString(R.string.so_need_item)
            SaleOrderMaths.Problem.Qty -> ctx.getString(R.string.so_need_qty)
            null -> null
        }
        val to = party
        if (err != null || to == null) return
        val body = SaleOrderMaths.body(to, was.data?.date?.takeIf { it.isNotBlank() } ?: Format.todayIso(), note, lines)
        g.run { pass ->
            val s = api.saveOrder(body, once.of(body.toString()), editId, pass)
            say(ctx, ctx.getString(R.string.sl_saved_t, s.number)); onSaved(s.id, s.number)
        }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (editId == null) R.string.so_new else R.string.so_edit_t), if (editId == null) next.data?.let { it.number + " | " + Format.date(today, hi) } else was.data?.let { it.number + " | " + Format.date(it.date, hi) }, ::leave, foot = {
            Btn(stringResource(R.string.so_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy)
        }) {
            if (c == null) { Waiting(shop); return@Frame }
            if (!ready) { Waiting(was); return@Frame }
            fun rate(l: SaleOrderMaths.L) = SaleOrderMaths.rate(c, was.data, p, l)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PartyField(p?.name ?: party?.let { "…" }, stringResource(R.string.sl_choose_customer), stringResource(R.string.sl_choose_customer), p?.takeIf { it.balance.signum() > 0 }?.let { "↓ ₹" + m2(it.balance) }, true) { sheet = "party" }
                if (lines.isNotEmpty()) Grp {
                    lines.forEachIndexed { k, l ->
                        if (k > 0) Line()
                        val i = SaleMaths.item(c, l.itemId)
                        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(l.name, weight = FontWeight.SemiBold)
                                    T("₹" + m2(rate(l)) + (if (i != null && i.kind != "service") " · " + stringResource(R.string.so_stock, qtyUnit(i.stock, i.unit)) else ""), size = 12.sp, colour = if (SaleOrderMaths.short(i, l)) Colours.Red else Colours.Text3)
                                }
                                IconBtn(Icons.Trash, stringResource(R.string.so_remove), { lines = lines.filterIndexed { x, _ -> x != k } }, tint = Colours.Red)
                            }
                            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.width(132.dp)) { Stepper(l.qty) { q -> lines = lines.mapIndexed { x, o -> if (x == k) o.copy(qty = q) else o } } }
                                val units = i?.let { SaleMaths.units(c, it) }.orEmpty()
                                if (units.size > 1) LinkButton(l.unit, { val n = units[(units.indexOf(l.unit) + 1) % units.size]; lines = lines.mapIndexed { x, o -> if (x == k) o.copy(unit = n) else o } })
                                else T(l.unit, size = 13.sp, colour = Colours.Text2)
                                T("₹" + m2(SaleOrderMaths.amount(l.qty, rate(l))), Modifier.weight(1f), weight = FontWeight.Bold, numbers = true, oneLine = true, align = TextAlign.End)
                            }
                        }
                    }
                }
                AddButton(stringResource(R.string.sl_add_item)) { sheet = "item" }
                Field(stringResource(R.string.so_note), note, { note = it.take(500) }, placeholder = stringResource(R.string.so_note_ph))
                err?.let { T(it, size = 13.sp, weight = FontWeight.SemiBold, colour = Colours.Red) }
                if (lines.isNotEmpty()) BoxCol {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(stringResource(R.string.sl_total), Modifier.weight(1f), size = 17.sp, weight = FontWeight.Bold)
                        T("₹" + m2(SaleOrderMaths.total(lines, ::rate)), size = 19.sp, weight = FontWeight.Bold, numbers = true, oneLine = true)
                    }
                }
                T(stringResource(R.string.so_hint2), size = 12.sp, colour = Colours.Text3)
            }
        }
        when (sheet) {
            "party" -> { BackHandler { sheet = "" }; CustomerPick(api, { sheet = "" }) { id, _ -> party = id; err = null; sheet = "" } }
            "item" -> if (c != null) { BackHandler { sheet = "" }; OrderItemPick(c.items, { sheet = "" }, { sheet = "scan" }) { i -> lines = SaleOrderMaths.add(c, lines, i); err = null; sheet = "" } }
            "scan" -> { BackHandler { sheet = "" }; ScanScreen({ sheet = "" }) { code ->
                sheet = ""
                val i = c?.items?.firstOrNull { it.code.isNotBlank() && it.code.equals(code.trim(), ignoreCase = true) }
                if (c != null && i != null) lines = SaleOrderMaths.add(c, lines, i) else say(ctx, ctx.getString(R.string.i_none))
            } }
            "leave" -> { BackHandler { sheet = "" }; Dim({ sheet = "" }, centre = true) {
                ConfirmBox(stringResource(R.string.so_leave_q), stringResource(R.string.so_leave_t), stringResource(R.string.keep), stringResource(R.string.so_leave), { sheet = "" }, { sheet = ""; onBack() })
            } }
        }
        GuardSheet(g, was.data?.number.orEmpty(), stringResource(R.string.so_pass_edit))
    }
}

/** A dashed button that adds a line (.addbtn). */
@Composable
internal fun AddButton(text: String, onTap: () -> Unit) {
    val shape = RoundedCornerShape(Size.Radius)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).background(Colours.Card, shape)
            .drawBehind { drawRoundRect(Colours.Blue, cornerRadius = CornerRadius(Size.Radius.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) }
            .clickable(role = Role.Button, onClick = onTap).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Plus, contentDescription = null, tint = Colours.Blue, modifier = Modifier.size(18.dp))
        T(text, weight = FontWeight.SemiBold, colour = Colours.Blue)
    }
}

/** An item for the order: by name, brand or code, or with the camera. */
@Composable
private fun OrderItemPick(all: List<ItemFull>, onClose: () -> Unit, onScan: () -> Unit, onPick: (ItemFull) -> Unit) {
    var q by remember { mutableStateOf("") }
    Dim(onClose) {
        Box(Modifier.imePadding()) {
            Sheet(stringResource(R.string.sl_add_item), close = { IconBtn(Icons.Close, stringResource(R.string.close), onClose) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field(null, q, { q = it }, Modifier.weight(1f), leading = Icons.Search, placeholder = stringResource(R.string.pm_search))
                    IconBtn(Icons.Scan, stringResource(R.string.sc_title), onScan)
                }
                val t = q.trim().lowercase()
                val shown = all.filter { t.isEmpty() || it.name.lowercase().contains(t) || it.code.lowercase().contains(t) || it.brand.lowercase().contains(t) }.sortedBy { it.name.lowercase() }
                val shape = RoundedCornerShape(Size.Radius)
                Box(Modifier.fillMaxWidth().heightIn(max = 380.dp).border(1.dp, Colours.Border, shape)) {
                    if (shown.isEmpty()) T(stringResource(R.string.i_none), Modifier.padding(12.dp), weight = FontWeight.Bold)
                    LazyColumn {
                        items(shown, key = { it.id }) { i ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { onPick(i) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T(i.name, Modifier.weight(1f), weight = FontWeight.SemiBold, oneLine = true)
                                if (i.kind != "service") T(qtyUnit(i.stock, i.unit), size = 13.sp, colour = Colours.Text2, numbers = true)
                            }
                        }
                    }
                }
            }
        }
    }
}
