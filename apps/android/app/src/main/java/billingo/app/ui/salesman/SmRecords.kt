package billingo.app.ui.salesman

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.AskedPayment
import billingo.app.data.Due
import billingo.app.data.OrderRow
import billingo.app.data.Update
import billingo.app.ui.home.SignOutBox
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Loading
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.load
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import java.math.BigDecimal

/* Customers, My Work, Items and Settings of the salesman's app: what was done, and what there is. */

@Composable
private fun OrderTag(o: OrderRow) = when {
    o.cancelled || o.status == "cancelled" -> Tag(stringResource(R.string.sm_cancelled))
    o.status == "invoiced" -> Tag(stringResource(R.string.sm_billed), Bg.Paid)
    else -> Tag(stringResource(R.string.sm_open), Bg.Info)
}

@Composable
private fun PayTag(p: AskedPayment) = when {
    p.editAllowed -> Tag(stringResource(R.string.sm_change_allowed), Bg.Info)
    p.status == "approved" -> Tag(stringResource(R.string.sm_approved), Bg.Paid)
    p.status == "rejected" -> Tag(stringResource(R.string.sm_rejected), Bg.Due)
    p.status == "deleted" -> Tag(stringResource(R.string.sm_deleted))
    else -> Tag(stringResource(R.string.sm_pending), Bg.Wait)
}

private fun payText(p: AskedPayment) = (if (SmMaths.taken(p)) "↓ " else "") + rs(p.amount)
private fun nameOf(o: OrderRow, d: SmSession.Data) = o.party?.let { d.byId[it.id]?.name ?: it.name }?.ifBlank { null } ?: o.partyName

/* ───────── Customers ───────── */

@Composable
internal fun CustomersPage(s: SmSession, d: SmSession.Data) {
    var q by rememberSaveable { mutableStateOf("") }
    val tab = s.customerTab ?: if (d.stops.isEmpty()) 1 else 0
    val all = remember(d, tab, q) {
        val base = when (tab) { 0 -> d.stops.mapNotNull { d.byId[it.id] }; 1 -> d.customers.sortedBy { it.name.lowercase() }; else -> d.customers.filter { it.balance.signum() > 0 }.sortedByDescending { it.balance } }
        val w = q.trim().lowercase()
        if (w.isEmpty()) base else base.filter { w in "${it.name} ${it.phone.replace(" ", "")} ${address(it)}".lowercase() || (w.any(Char::isDigit) && w.replace(" ", "") in it.phone.replace(" ", "")) }
    }
    Frame(s, { TabTop(stringResource(R.string.sm_customers)) }, tab = SmPage.Customers) {
        Listing(s) {
            item(key = "q") { Search(q, stringResource(R.string.sm_search_customer), { q = it }) }
            item(key = "t") { Seg(listOf(stringResource(R.string.sm_today_tab), stringResource(R.string.sm_all), stringResource(R.string.sm_with_dues)), tab) { s.customerTab = it } }
            item(key = "n") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    W(if (all.size == 1) stringResource(R.string.sm_customer_1) else stringResource(R.string.sm_customers_n, all.size), Modifier.weight(1f), size = 14.sp, colour = look.s, oneLine = true)
                    W(stringResource(R.string.sm_to_get_amt, rs(all.fold(BigDecimal.ZERO) { a, p -> a + SmMaths.owes(p) })), size = 14.sp, weight = FontWeight.SemiBold, colour = look.gn, oneLine = true)
                }
            }
            items(all.size, key = { all[it].id }) { i ->
                val p = all[i]
                val v = SmMaths.owes(p)
                ListCard(p.name, address(p), { s.open(SmPage.Customer(p.id)) }) { Amt(toGet(v), if (v.signum() > 0) look.gn else look.s, weight = if (v.signum() > 0) FontWeight.SemiBold else FontWeight.Medium) }
            }
            if (all.isEmpty()) item(key = "none") { if (q.isBlank()) Nothing(stringResource(R.string.sm_no_customers), "") else Nothing(stringResource(R.string.sm_not_found), stringResource(R.string.sm_not_found_text)) }
        }
    }
}

/** One customer: what they owe, and one card for each visit. */
@Composable
internal fun CustomerPage(s: SmSession, d: SmSession.Data, id: String) {
    val ctx = LocalContext.current
    val p = d.byId[id]
    var none by rememberSaveable { mutableStateOf<String?>(null) }
    val dues = load(id, version = s.version) { s.server.dues(id) }
    val today = Format.todayIso()
    val visits = remember(d, dues.data) { SmMaths.visits(id, d.orders, d.pays, d.history, dues.data.orEmpty()) }
    val wait = SmMaths.waiting(d.pays, id)
    val owes = SmMaths.owes(p)
    // the newest day somebody was there before today
    val lastVisit = visits.firstOrNull { it.date != today && !it.billOnly }?.date
    val noOrder = visits.firstOrNull { it.date == today && it.orders.isEmpty() && it.pays.isEmpty() }?.reason
    val doneToday = visits.any { it.date == today && !it.billOnly }
    Box(Modifier.fillMaxSize()) {
        Frame(s, { CustomerTop(p?.name.orEmpty(), address(p).ifEmpty { p?.phone.orEmpty() }, null, { s.back() }) { dial(ctx, p?.phone.orEmpty()) } }, foot = {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                SmBtn(stringResource(R.string.sm_take_payment), { s.payOnly(id) }, Modifier.weight(1f), Bk.Soft, Icons.Rupee)
                SmBtn(stringResource(R.string.sm_take_order), { s.reach(id) }, Modifier.weight(1f), icon = Icons.Cart)
            }
        }) {
            Listing(s) {
                item(key = "due") {
                    Money(stringResource(if (owes.signum() > 0) R.string.sm_to_get else R.string.sm_no_dues), Format.inr(owes, paise = false)) { dues.data?.let { if (it.isNotEmpty()) W(unpaid(it.size), size = 13.sp, colour = Colours.Selected) } }
                }
                if (wait.signum() > 0) item(key = "wait") { Note(Icons.Clock, stringResource(R.string.sm_waiting, rs(wait))) }
                item(key = "acts") {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        SmBtn(stringResource(R.string.sm_statement), { s.open(SmPage.Statement(id)) }, Modifier.weight(1f), Bk.Soft, Icons.Bill)
                        if (!doneToday) SmBtn(stringResource(R.string.sm_no_order), { none = id }, Modifier.weight(1f), Bk.Soft, Icons.Close)
                    }
                }
                if (noOrder != null) item(key = "no") { Note(Icons.Close, stringResource(R.string.sm_no_order_today, reasonWord(noOrder))) }
                item(key = "sec") { Sec(stringResource(R.string.sm_visit_record)) }
                if (dues.data == null && dues.problem != null) item(key = "bad") { Note(Icons.NoWifi, why(ctx, dues.problem!!)) }
                items(visits.size, key = { visits[it].date }) { i -> VisitCard(s, visits[i], visits[i].date == today, visits[i].date == lastVisit) }
                if (visits.isEmpty()) item(key = "none") { if (dues.data == null && dues.problem == null) Loading() else Nothing(stringResource(R.string.sm_no_visits), stringResource(R.string.sm_no_visits_text)) }
            }
        }
        PopFor(none) { NoOrderSheet(s, it, p?.name.orEmpty()) { none = null } }
    }
}

/** A card's coloured head: the icon, the date and the day. */
@Composable
private fun CardHead(icon: ImageVector, date: String, beat: String, tag: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().background(look.soft).padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Ic(icon, 20.dp, look.acc)
    NameSub(Format.date(date, hindi()), weekdayName(date) + (if (beat.isBlank()) "" else " · $beat"), 16.sp, FontWeight.Bold)
    tag()
}

/** One line of a visit or beat card. */
@Composable
private fun CardRow(icon: ImageVector, name: String, sub: String, amount: String = "", colour: Color = look.t, onClick: (() -> Unit)? = null, tag: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(horizontal = 14.dp).heightIn(min = 58.dp).padding(vertical = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (wide() >= 375) Box(Modifier.size(36.dp).background(look.soft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Ic(icon, 18.dp, if (colour == look.t) look.acc else colour) }
    NameSub(name, sub)
    if (amount.isNotEmpty()) End { Amt(amount, colour); tag?.invoke() }
}

@Composable
private fun Split() = Box(Modifier.padding(horizontal = 14.dp)) { Line() }

@Composable
private fun VisitCard(s: SmSession, v: SmMaths.Visit, today: Boolean, last: Boolean) = Column(Modifier.fillMaxWidth().surface(20.dp)) {
    CardHead(Icons.Calendar, v.date, v.beat) { if (today) Tag(stringResource(R.string.sm_today), Bg.White) else if (last) Tag(stringResource(R.string.sm_last_visit), Bg.White) }
    if (!v.billOnly) {
        if (v.orders.isEmpty()) CardRow(Icons.Cart, stringResource(R.string.sm_no_order), v.reason?.let { reasonWord(it) } ?: stringResource(R.string.sm_nothing_ordered), colour = look.s)
        v.orders.forEachIndexed { i, o -> if (i > 0) Split(); CardRow(Icons.Cart, stringResource(R.string.sm_order), o.number + " · " + itemsWord(o.items), rs(o.total), if (SmMaths.live(o)) look.t else look.s, { s.open(SmPage.Order(o.id)) }) { OrderTag(o) } }
        Split()
        if (v.pays.isEmpty()) CardRow(Icons.Rupee, stringResource(R.string.sm_no_payment), stringResource(R.string.sm_nothing_received), colour = look.s)
        v.pays.forEachIndexed { i, p -> if (i > 0) Split(); CardRow(Icons.Rupee, stringResource(R.string.sm_payment), p.number + " · " + modeWord(p.mode), payText(p), if (SmMaths.taken(p)) look.gn else look.s, { s.open(SmPage.Payment(p.id)) }) { PayTag(p) } }
    }
    v.bills.forEachIndexed { i, b -> if (i > 0 || !v.billOnly) Split(); BillRow(b) }
}

@Composable
private fun BillRow(b: Due) = CardRow(Icons.Bill, stringResource(if (b.to == "opening") R.string.sm_old_balance else R.string.sm_bill_made), listOf(b.number, if (b.date.isBlank()) "" else Format.date(b.date, hindi())).filter { it.isNotBlank() }.joinToString(" · "), "↓ " + rs(b.balance), look.gn) { Tag(stringResource(R.string.sm_still_to_get), Bg.Wait) }

/* ───────── My Work ───────── */

@Composable
internal fun WorkPage(s: SmSession, d: SmSession.Data) {
    val today = Format.todayIso()
    val days = remember(d) { SmMaths.beatDays(d.orders, d.pays, d.history, today, d.day != SmMaths.Day.NotStarted) }
    val lastBeat = days.firstOrNull { it.date != today }?.date
    val staff = d.beat.staff
    Frame(s, { TabTop(stringResource(R.string.sm_my_work)) }, tab = SmPage.Work) {
        Listing(s) {
            val target = SmMaths.num(staff?.target)
            if (target.signum() > 0) item(key = "target") {
                val pc = staff?.achievedPct ?: 0
                Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { W(stringResource(R.string.sm_month_target), Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold); W(stringResource(R.string.sm_pct_done, pc), size = 14.sp, weight = FontWeight.SemiBold, colour = look.gn, oneLine = true) }
                    Bar(pc / 100f)
                    Row { W(rs(staff?.achieved ?: "0"), Modifier.weight(1f), size = 12.sp, colour = look.s); W(rs(target), size = 12.sp, colour = look.s) }
                }
            }
            item(key = "tabs") { Seg(listOf(stringResource(R.string.sm_beats), stringResource(R.string.sm_orders), stringResource(R.string.sm_payments)), s.workTab) { s.workTab = it } }
            when (s.workTab) {
                0 -> {
                    items(days.size, key = { "b" + days[it].date }) { i ->
                        val b = days[i]
                        Column(Modifier.fillMaxWidth().surface(20.dp)) {
                            CardHead(Icons.Route, b.date, b.beat) { if (b.date == today) Tag(stringResource(R.string.sm_today), Bg.White) else if (b.date == lastBeat) Tag(stringResource(R.string.sm_last_beat), Bg.White) }
                            BeatRows(b, b.date == today && d.day == SmMaths.Day.Working)
                            Line()
                            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { s.open(SmPage.BeatDay(b.date)) }.heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                                W(stringResource(R.string.sm_see_shops), size = 14.sp, weight = FontWeight.SemiBold, colour = look.acc); Ic(Icons.Next, 17.dp, look.acc)
                            }
                        }
                    }
                    if (days.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_beats), stringResource(R.string.sm_no_beats_text)) }
                }
                1 -> {
                    items(d.orders.size, key = { "o" + d.orders[it].id }) { i ->
                        val o = d.orders[i]
                        ListCard(nameOf(o, d), o.number + " | " + Format.date(o.date, hindi()), { s.open(SmPage.Order(o.id)) }, wide() >= 375) { End { Amt(rs(o.total), if (SmMaths.live(o)) look.t else look.s); OrderTag(o) } }
                    }
                    if (d.orders.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_orders), stringResource(R.string.sm_no_orders_text)) }
                }
                else -> {
                    item(key = "sum") {
                        fun of(st: String) = rs(d.pays.filter { it.status == st }.fold(BigDecimal.ZERO) { a, p -> a + SmMaths.num(p.amount) })
                        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            W(stringResource(R.string.sm_pending_amt, of("pending")), Modifier.weight(1f), size = 14.sp, colour = look.s)
                            W(stringResource(R.string.sm_approved_amt, of("approved")), size = 14.sp, weight = FontWeight.SemiBold, colour = look.gn)
                        }
                    }
                    items(d.pays.size, key = { "p" + d.pays[it].id }) { i ->
                        val p = d.pays[i]
                        ListCard(d.byId[p.party.id]?.name ?: p.party.name, p.number + " | " + Format.date(p.date, hindi()), { s.open(SmPage.Payment(p.id)) }, wide() >= 375) { End { Amt(payText(p), if (SmMaths.taken(p)) look.gn else look.s); PayTag(p) } }
                    }
                    if (d.pays.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_payments), stringResource(R.string.sm_no_payments_text)) }
                }
            }
        }
    }
}

/** A beat day's figures: shops visited, orders, payments, and shops without an order. */
@Composable
private fun BeatRows(b: SmMaths.DayCard, working: Boolean) {
    val left = b.planned - b.done
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            W(stringResource(R.string.sm_visited_n, b.done, b.planned), Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold)
            if (left > 0) W(stringResource(if (working) R.string.sm_n_left else R.string.sm_n_missed, left), size = 14.sp, weight = FontWeight.Medium, colour = look.s, oneLine = true)
        }
        Bar(if (b.planned == 0) 0f else b.done / b.planned.toFloat())
    }
    Line()
    val n = b.orders.size
    CardRow(Icons.Cart, stringResource(R.string.sm_orders), if (n == 1) stringResource(R.string.sm_order_count_1) else stringResource(R.string.sm_order_count_n, n), rs(SmMaths.total(b.orders)), if (n > 0) look.t else look.s)
    Split()
    val wait = b.pays.filter { it.status == "pending" }.fold(BigDecimal.ZERO) { a, p -> a + SmMaths.num(p.amount) }
    CardRow(
        Icons.Rupee, stringResource(R.string.sm_payments),
        if (wait.signum() > 0) stringResource(R.string.sm_pending_amt, rs(wait)) else stringResource(if (b.pays.isEmpty()) R.string.sm_nothing_received else R.string.sm_all_approved),
        (if (b.pays.isEmpty()) "" else "↓ ") + rs(SmMaths.received(b.pays)), if (b.pays.isEmpty()) look.s else look.gn,
    )
    Split()
    CardRow(Icons.Close, stringResource(R.string.sm_no_order), stringResource(R.string.sm_shops_no_order), "${b.noOrder}", look.s)
}

/** One beat day, shop by shop. */
@Composable
internal fun BeatDayPage(s: SmSession, d: SmSession.Data, date: String) {
    val b = remember(d, date) { SmMaths.dayCard(date, d.orders, d.pays, d.history) }
    val working = date == Format.todayIso() && d.day == SmMaths.Day.Working
    Frame(s, { BackTop(b.beat.ifBlank { stringResource(R.string.sm_beat) }, stringResource(R.string.sm_beat) + " | " + Format.date(date, hindi())) { s.back() } }) {
        Listing(s) {
            item(key = "sum") { Column(Modifier.fillMaxWidth().surface(20.dp)) { BeatRows(b, working) } }
            item(key = "sec") { Sec(stringResource(R.string.sm_shop_by_shop)) }
            items(b.shops.size, key = { b.shops[it].partyId }) { i ->
                val x = b.shops[i]
                val sub = when {
                    x.orders.isNotEmpty() -> stringResource(if (x.pays.isEmpty()) R.string.sm_order else R.string.sm_order_and_payment)
                    x.reason != null -> reasonWord(x.reason)
                    x.pays.isNotEmpty() -> stringResource(R.string.sm_payment)
                    else -> stringResource(if (working) R.string.sm_still_to_visit else R.string.sm_not_visited)
                }
                val name = d.byId[x.partyId]?.name ?: x.orders.firstOrNull()?.partyName ?: x.pays.firstOrNull()?.party?.name ?: stringResource(R.string.sm_removed_customer)
                ListCard(name, sub, { if (x.partyId in d.byId) s.open(SmPage.Customer(x.partyId)) }) {
                    End {
                        if (x.orders.isNotEmpty()) Amt(rs(SmMaths.total(x.orders)))
                        if (x.pays.isNotEmpty()) Amt("↓ " + rs(SmMaths.received(x.pays)), look.gn)
                        if (x.orders.isEmpty() && x.pays.isEmpty()) Amt(if (x.seen) stringResource(R.string.sm_no_order) else "—", look.s, 14.sp, FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PartyLink(s: SmSession, d: SmSession.Data, id: String?, name: String) = ListCard(d.byId[id]?.name ?: name, address(d.byId[id]), { if (id != null && id in d.byId) s.open(SmPage.Customer(id)) }) { Ic(Icons.Next, 20.dp, look.t) }

/** A sale order; an open one can be changed. */
@Composable
internal fun OrderPage(s: SmSession, d: SmSession.Data, id: String) {
    val ctx = LocalContext.current
    val row = d.orders.firstOrNull { it.id == id }
    val doc = load(id, version = s.version) { s.server.saleOrder(id) }
    val o = doc.data
    val no = row?.number ?: o?.number.orEmpty()
    val date = row?.date ?: o?.date.orEmpty()
    Frame(s, { BackTop(stringResource(R.string.sm_sale_order), if (date.isBlank()) no else no + " | " + Format.date(date, hindi())) { s.back() } }, foot = if (o == null) null else ({
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val p = d.byId[o.party?.id]
            SmBtn(stringResource(R.string.sm_share), {
                val lines = o.lines.joinToString("\n") { "${it.name}: ${qtyText(SmMaths.num(it.qty))} ${it.unit} × ₹${Format.inr(it.price)}" }
                whatsApp(ctx, p?.phone.orEmpty(), "Dear ${p?.name ?: o.partyName}, " + orderText(o.number, o.total, o.date) + "\n\n$lines\n\nThank you!")
            }, Modifier.weight(1f), Bk.Soft, Icons.Share)
            if (row != null && SmMaths.live(row) && row.status == "open" && p != null) SmBtn(stringResource(R.string.sm_change_order), { s.edit(o) }, Modifier.weight(1f), icon = Icons.Edit)
        }
    })) {
        Scroll {
            Money(stringResource(R.string.sm_order_total), Format.inr(row?.total ?: o?.total ?: "0", paise = false)) { if (row != null) OrderTag(row) }
            if (row != null && row.invoiceNo.isNotBlank()) Note(Icons.Bill, stringResource(R.string.sm_bill_from, row.invoiceNo), Nt.Blue)
            PartyLink(s, d, row?.party?.id ?: o?.party?.id, row?.partyName ?: o?.partyName.orEmpty())
            Sec(stringResource(R.string.sm_items))
            if (o == null) { if (doc.problem != null) { Note(Icons.NoWifi, why(ctx, doc.problem!!)); SmBtn(stringResource(R.string.try_again), doc::reload, Modifier.fillMaxWidth(), Bk.Line) } else Loading() }
            else Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
                o.lines.forEachIndexed { i, l ->
                    if (i > 0) Line()
                    Column(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { W(l.name, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold, oneLine = true); Amt(rs(l.amount), size = 14.sp) }
                        W("${qtyText(SmMaths.num(l.qty))} ${l.unit} × ${rs(l.price)}", size = 12.sp, colour = look.s)
                    }
                }
            }
            if (!o?.notes.isNullOrBlank()) Note(Icons.Edit, o!!.notes, Nt.Blue)
        }
    }
}

/** A payment the salesman took, and what the owner said to it. */
@Composable
internal fun PaymentPage(s: SmSession, d: SmSession.Data, id: String) {
    val ctx = LocalContext.current
    val p = d.pays.firstOrNull { it.id == id }
    if (p == null) { Frame(s, { BackTop(stringResource(R.string.sm_payment_in), "") { s.back() } }) { Nothing(stringResource(R.string.sm_not_found), "") }; return }
    val refused = p.status == "rejected"
    Frame(s, { BackTop(stringResource(R.string.sm_payment_in), p.number + " | " + Format.date(p.date, hindi())) { s.back() } }, foot = when {
        p.editAllowed -> ({ SmBtn(stringResource(R.string.sm_change_payment), { s.edit(p) }, Modifier.fillMaxWidth(), icon = Icons.Edit, big = true) })
        SmMaths.taken(p) -> ({
            val party = d.byId[p.party.id]
            SmBtn(stringResource(R.string.sm_send_receipt), { whatsApp(ctx, party?.phone ?: p.party.phone.orEmpty(), "Dear ${party?.name ?: p.party.name}, " + paidText(p.number, p.amount, p.mode, p.reference, p.date, p.status == "pending") + " Thank you!") }, Modifier.fillMaxWidth(), Bk.Soft, Icons.Chat, big = true)
        })
        else -> null
    }) {
        Scroll {
            Money(stringResource(if (refused) R.string.sm_not_accepted else R.string.sm_received), Format.inr(p.amount, paise = false)) { PayTag(if (p.editAllowed) p.copy(editAllowed = false) else p) }
            if (refused && p.note.isNotBlank()) Note(Icons.Close, stringResource(R.string.sm_owner_reason, p.note), Nt.Red)
            if (p.editAllowed) Note(Icons.Edit, stringResource(R.string.sm_change_once), Nt.Blue) else if (p.status == "pending") Note(Icons.Clock, stringResource(R.string.sm_goes_down))
            PartyLink(s, d, p.party.id, p.party.name)
            val rows = buildList<@Composable () -> Unit> {
                add { Pair2(stringResource(R.string.sm_received_in), modeWord(p.mode)) }
                if (p.reference.isNotBlank()) add { Pair2(stringResource(if (p.mode == "Cheque") R.string.sm_cheque_no else R.string.sm_ref_no), p.reference) }
                p.allocations.forEach { a -> add { Pair2(if (a.to == "opening") stringResource(R.string.sm_old_balance) else stringResource(R.string.sm_for_bill, a.number), rs(a.amount)) } }
                val advance = SmMaths.num(p.amount) - p.allocations.fold(BigDecimal.ZERO) { t, a -> t + SmMaths.num(a.amount) }
                if (advance.signum() > 0) add { Pair2(stringResource(R.string.sm_advance), rs(advance)) }
            }
            Rows(*rows.toTypedArray())
        }
    }
}

/* ───────── Items ───────── */

@Composable
internal fun ItemsPage(s: SmSession, d: SmSession.Data) {
    var q by rememberSaveable { mutableStateOf("") }
    val list = remember(d, q, s.itemTab) { d.shop.items.filter { (s.itemTab == 0 || (it.kind == "goods" && it.stock.signum() > 0)) && (q.isBlank() || matches(it, q)) } }
    Frame(s, { TabTop(stringResource(R.string.sm_items)) }, tab = SmPage.Items) {
        Listing(s) {
            item(key = "q") { Search(q, stringResource(R.string.sm_search_item), { q = it }) }
            item(key = "t") { Seg(listOf(stringResource(R.string.sm_all), stringResource(R.string.sm_in_stock)), s.itemTab) { s.itemTab = it } }
            items(list.size, key = { list[it].id }) { k ->
                val i = list[k]
                val unit = unitOf(d, i)
                val pk = SaleMaths.pack(i)?.takeIf { d.shop.packOn && it.first != unit }
                Row(Modifier.fillMaxWidth().surface().heightIn(min = 64.dp).padding(start = 8.dp, end = 12.dp, top = 7.dp, bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemTile(i.name)
                    NameSub(i.name, rs(SaleMaths.priceFor(d.shop, i, null, unit)) + (if (unit.isBlank()) "" else " " + stringResource(R.string.sm_per, unit)) + (pk?.let { " · 1 ${it.first} = ${qtyText(it.second)}" } ?: ""))
                    if (i.kind == "goods") End {
                        if (i.stock.signum() > 0) Amt(qtyText(i.stock) + " " + unit)
                        if (i.stock.signum() <= 0) Tag(stringResource(R.string.sm_out_of_stock), Bg.Due) else if (i.level != "ok") Tag(stringResource(R.string.sm_low_stock), Bg.Wait)
                    }
                }
            }
            if (list.isEmpty()) item(key = "none") { if (q.isBlank()) Nothing(stringResource(R.string.sm_no_items), stringResource(R.string.sm_no_items_text)) else Nothing(stringResource(R.string.sm_not_found), stringResource(R.string.sm_not_found_text)) }
        }
    }
}

/* ───────── Settings ───────── */

@Composable
internal fun SettingsPage(s: SmSession, set: SmSettings) {
    var out by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Frame(s, { TabTop(stringResource(R.string.sm_settings)) }, tab = SmPage.Settings) {
            Scroll {
                val name = s.data?.beat?.staff?.name?.ifBlank { null } ?: set.name
                Row(Modifier.fillMaxWidth().surface().padding(horizontal = 13.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Letters(name, 42.dp, plain = true)
                    NameSub(name, stringResource(R.string.role_field_salesman) + " · " + set.shop)
                }
                Sec(stringResource(R.string.sm_theme))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemeCard(stringResource(R.string.sm_light), false, !set.navy, Modifier.weight(1f)) { set.onNavy(false) }
                    ThemeCard(stringResource(R.string.sm_navy), true, set.navy, Modifier.weight(1f)) { set.onNavy(true) }
                }
                Sec(stringResource(R.string.sm_language))
                Seg(listOf("English", "हिंदी"), if (hindi()) 1 else 0) { set.onLanguage(if (it == 1) "hi" else "en") }
                Sec(stringResource(R.string.sm_app))
                Rows(
                    if (set.fingerprintAvailable) ({
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(role = Role.Switch) { set.onFingerprint(!set.fingerprintOn) }.semantics { toggleableState = if (set.fingerprintOn) ToggleableState.On else ToggleableState.Off }, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            W(stringResource(R.string.sm_fingerprint), Modifier.weight(1f), weight = FontWeight.SemiBold)
                            Box(Modifier.size(46.dp, 28.dp).background(if (set.fingerprintOn) Colours.Green else Colours.Text3, CircleShape).padding(3.dp), contentAlignment = if (set.fingerprintOn) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).background(Colours.OnColour, CircleShape)) }
                        }
                    }) else null,
                    {
                        val u = set.update
                        SettingRow(
                            stringResource(if (u is Update.Available) R.string.download_update else R.string.check_update),
                            when (u) { is Update.Available -> "v" + u.version; Update.Checking -> "…"; Update.Latest -> stringResource(R.string.latest_version); is Update.Failed -> stringResource(R.string.sm_no_net); else -> "v" + set.version },
                            if (u is Update.Available) look.gn else look.s,
                        ) { if (u is Update.Available) set.onDownload(u.download) else set.onCheckUpdate() }
                    },
                    if (set.canChangeCompany) ({ SettingRow(stringResource(R.string.change_company), "", look.s, set.onChangeCompany) }) else null,
                )
                SmBtn(stringResource(R.string.sign_out), { out = true }, Modifier.fillMaxWidth(), Bk.Line)
            }
        }
        Pop(out) { SignOutBox({ out = false }) { out = false; set.onSignOut() } }
    }
}

@Composable
private fun SettingRow(name: String, value: String, colour: Color, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(role = Role.Button, onClick = onClick), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    W(name, Modifier.weight(1f), weight = FontWeight.SemiBold)
    if (value.isEmpty()) Ic(Icons.Next, 18.dp, look.s) else W(value, size = 14.sp, weight = FontWeight.Medium, colour = colour)
}

/** A small picture of the theme and its name. */
@Composable
private fun ThemeCard(name: String, navy: Boolean, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val l = look
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(l.card).border(if (on) 3.dp else 2.dp, if (!on) l.line else if (l.navy) Colours.OnColour else Colours.Blue, shape).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(140f / 120f).clip(RoundedCornerShape(12.dp))) {
            val k = size.width / 140f
            fun box(c: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0f) = drawRoundRect(c, Offset(x * k, y * k), Size(w * k, h * k), CornerRadius(r * k))
            fun dot(c: Color, x: Float, y: Float) = drawCircle(c, 6 * k, Offset(x * k, y * k))
            val ink = if (navy) Colours.OnColour else Colours.Text
            val line = if (navy) see(Colours.OnColour, 0.27f) else Colours.Border
            box(if (navy) Colours.Navy else Colours.Page, 0f, 0f, 140f, 120f); box(if (navy) Colours.Blue else Colours.Navy, 0f, 0f, 140f, 38f)
            box(Colours.OnColour, 12f, 10f, 46f, 6f, 3f); box(see(Colours.OnColour, 0.6f), 12f, 21f, 28f, 4f, 2f)
            drawCircle(Colours.BrightGreen, 9 * k, Offset(118 * k, 19 * k), style = Stroke(3 * k))
            box(line, 18f, 50f, 2f, 62f); dot(if (navy) Colours.BrightGreen else Colours.Green, 19f, 52f); box(ink, 32f, 49f, 50f, 5f, 2.5f)
            box(Colours.OnColour, 32f, 63f, 96f, 32f, 8f); drawRoundRect(line, Offset(32 * k, 63 * k), Size(96 * k, 32 * k), CornerRadius(8 * k), style = Stroke(k))
            box(Colours.Text, 39f, 69f, 40f, 5f, 2.5f); box(Colours.Blue, 39f, 80f, 82f, 9f, 4.5f); dot(if (navy) Colours.OnColour else Colours.Blue, 19f, 77f)
            dot(if (navy) Colours.Navy else Colours.Page, 19f, 107f); drawCircle(line, 6 * k, Offset(19 * k, 107 * k), style = Stroke(2 * k)); box(ink, 32f, 104f, 44f, 5f, 2.5f)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            W(name, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold, oneLine = true)
            Box(Modifier.size(20.dp).border(if (on) 6.dp else 2.dp, if (!on) l.s else if (l.navy) Colours.BrightGreen else Colours.Blue, CircleShape))
        }
    }
}
