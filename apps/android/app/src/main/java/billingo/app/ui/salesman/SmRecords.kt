package billingo.app.ui.salesman

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.AskedPayment
import billingo.app.data.Due
import billingo.app.data.OrderRow
import billingo.app.data.Update
import billingo.app.ui.home.SignOutBox
import billingo.app.ui.parties.PartyMaths
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Loading
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.load
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import java.math.BigDecimal

/* A customer, Reports, Items and Settings of the salesman's app: what was done, and what there is. */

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

/* ───────── a customer ───────── */

/** One customer: what they owe and since when, what can be done here, and one card for each visit. */
@Composable
internal fun CustomerPage(s: SmSession, d: SmSession.Data, id: String, shop: String) {
    val ctx = LocalContext.current
    val p = d.byId[id]
    // why there was no order (true) or no payment
    var whyNot by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    val dues = load(id, version = s.version) { s.server.dues(id) }
    val today = Format.todayIso()
    val visits = remember(d, dues.data) { SmMaths.visits(id, d.orders, d.pays, d.history, dues.data.orEmpty()) }
    val wait = SmMaths.waiting(d.pays, id)
    // the newest day somebody was there before today
    val lastVisit = visits.firstOrNull { it.date != today && !it.billOnly }?.date
    val ordered = SmMaths.orders(d.orders, id, today).any(SmMaths::live)
    val paid = SmMaths.pays(d.pays, id, today).any(SmMaths::taken)
    Box(Modifier.fillMaxSize()) {
        Frame(s, { CustomerTop(p?.name.orEmpty(), address(p).ifEmpty { p?.phone.orEmpty() }, { s.back() }, { dial(ctx, p?.phone.orEmpty()) }) { sheet = "more" } }) {
            Listing(s) {
                item(key = "due") { DuesCard(SmMaths.owes(p), dues.data) }
                if (wait.signum() > 0) item(key = "wait") { Note(Icons.Clock, stringResource(R.string.sm_waiting, rs(wait))) }
                d.moving[id]?.let { q -> item(key = "shift") { Note(Icons.Swap, stringResource(R.string.sm_shift_waiting, q.to.name), Nt.Blue) } }
                item(key = "acts") {
                    Column(Modifier.padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Act(stringResource(R.string.sm_take_payment), Icons.Rupee, Colours.Green, Colours.OnColour) { s.takePayment(id) }
                            Act(stringResource(R.string.sm_statement), Icons.Bill, Colours.Selected, Colours.Navy) { s.open(SmPage.Statement(id)) }
                            Act(stringResource(R.string.sm_take_order), Icons.Cart, if (look.navy) Colours.OnColour else Colours.Blue, if (look.navy) Colours.Blue else Colours.OnColour) { s.takeOrder(id) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Act(stringResource(R.string.sm_no_order), Icons.Close, Colours.LightRed, Colours.Red, low = true, on = !ordered) { whyNot = true }
                            Act(stringResource(R.string.sm_no_payment), Icons.Barred, Colours.LightOrange, Colours.Orange, low = true, on = !paid) { whyNot = false }
                        }
                    }
                }
                item(key = "sec") { Sec(stringResource(R.string.sm_visit_record)) }
                if (dues.data == null && dues.problem != null) item(key = "bad") { Note(Icons.NoWifi, why(ctx, dues.problem!!)) }
                items(visits.size, key = { visits[it].date }) { i -> VisitCard(s, visits[i], visits[i].date == today, visits[i].date == lastVisit) }
                if (visits.isEmpty()) item(key = "none") { if (dues.data == null && dues.problem == null) Loading() else Nothing(stringResource(R.string.sm_no_visits), stringResource(R.string.sm_no_visits_text)) }
            }
        }
        PopFor(whyNot) { WhySheet(s, it, id, p?.name.orEmpty()) { whyNot = null } }
        PopFor(sheet) { what ->
            SmSheet({ sheet = null }) {
                SheetTitle(p?.name.orEmpty())
                if (what == "more") {
                    @Composable fun row(text: Int, icon: ImageVector, act: () -> Unit) = SmBtn(stringResource(text), act, Modifier.fillMaxWidth(), Bk.Line, icon, big = true)
                    row(R.string.sm_remind, Icons.Chat) {
                        sheet = null
                        when {
                            SmMaths.owes(p).signum() == 0 -> say(ctx, ctx.getString(R.string.sm_no_dues))
                            p!!.phone.isBlank() -> say(ctx, ctx.getString(R.string.sm_no_phone))
                            else -> whatsApp(ctx, p.phone, PartyMaths.reminder(p.name, shop, SmMaths.owes(p)))
                        }
                    }
                    row(R.string.sm_open_map, Icons.Pin) { sheet = null; map(ctx, address(p)) }
                    row(R.string.sm_shift_other, Icons.Swap) { sheet = null; s.askShift(id) { say(ctx, ctx.getString(it)) } }
                    row(R.string.sm_details, Icons.User) { sheet = "details" }
                } else {
                    Rows(
                        { Pair2(stringResource(R.string.sm_mobile), p?.phone.orEmpty().ifBlank { "—" }) },
                        { Pair2(stringResource(R.string.sm_address), address(p).ifBlank { "—" }) },
                        { Pair2(stringResource(R.string.sm_gstin), p?.gstin.orEmpty().ifBlank { "—" }) },
                    )
                    SmBtn(stringResource(R.string.sm_ok), { sheet = null }, Modifier.fillMaxWidth(), icon = Icons.Check, big = true)
                }
            }
        }
    }
}

/** All dues on the left; on the right the same money by the age of its bills. */
@Composable
private fun DuesCard(owes: BigDecimal, bills: List<Due>?) = Shine {
    val small = wide() < 356
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            Fit(stringResource(if (owes.signum() > 0) R.string.sm_total_dues else R.string.sm_no_dues), size = 13f, weight = FontWeight.Normal, colour = Colours.Selected)
            Fit(rs(owes), size = 30f, weight = FontWeight.Bold, colour = Colours.OnColour)
            Fit(bills?.let { unpaid(it.size) }.orEmpty(), size = 13f, weight = FontWeight.Normal, colour = Colours.Selected)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(see(Colours.OnColour, 0.2f)))
        val ages = bills?.let { SmMaths.ages(it, Format.todayIso()) }
        val short = wide() < 400 && ages.orEmpty().any { it >= BigDecimal(100_000) }
        Column(Modifier.weight(1f).padding(horizontal = if (small) 10.dp else 13.dp, vertical = 7.dp)) {
            listOf("0-30", "31-60", "61-90", "90+").forEachIndexed { i, word ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(see(Colours.OnColour, 0.14f)))
                val v = ages?.get(i)
                val none = v == null || v.signum() == 0
                Row(Modifier.fillMaxWidth().heightIn(min = 33.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    W(if (short) word else stringResource(R.string.sm_age_days, word), size = if (small) 11.5.sp else 12.5.sp, colour = Colours.Selected, oneLine = true)
                    Fit(if (v == null) "—" else rs(v), Modifier.weight(1f), size = if (small) 13f else 14f, weight = if (none) FontWeight.Medium else FontWeight.SemiBold, colour = if (none) Colours.Selected else if (i == 3) Colours.BrightRed else Colours.OnColour, align = TextAlign.End)
                }
            }
        }
    }
}

/** One of the five coloured buttons. */
@Composable
private fun RowScope.Act(text: String, icon: ImageVector, fill: Color, ink: Color, low: Boolean = false, on: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val solid = fill == Colours.Green || fill == Colours.Blue
    val box = Modifier.weight(1f).heightIn(min = if (low) 56.dp else 74.dp).alpha(if (on) 1f else 0.45f)
        .then(if (solid) Modifier.shadow(7.dp, shape, ambientColor = see(fill, 0.5f), spotColor = see(fill, 0.55f)) else Modifier).clip(shape).background(fill)
        .then(if (solid) Modifier.background(Brush.verticalGradient(listOf(see(Colours.OnColour, 0.16f), see(Colours.OnColour, 0f)))) else Modifier)
        .then(if (low) Modifier.border(1.dp, see(ink, 0.23f), shape) else Modifier)
        .clickable(enabled = on, role = Role.Button, onClick = onClick).padding(horizontal = 5.dp, vertical = 7.dp)
    if (low) Row(box, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) { Ic(icon, 21.dp, ink); Fit(text, size = 14f, colour = ink) }
    else Column(box, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) { Ic(icon, 21.dp, ink); Fit(text, size = 13f, colour = ink, align = TextAlign.Center) }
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
private fun VisitCard(s: SmSession, v: SmMaths.Visit, today: Boolean, last: Boolean) = BlueCard {
    BlueHead(Icons.Calendar, Format.date(v.date, hindi()), listOf(v.beat, shortDay(SmMaths.weekday(v.date))).filter { it.isNotBlank() }.joinToString(" · ")) { if (today) Tag(stringResource(R.string.sm_today), Bg.White) else if (last) Tag(stringResource(R.string.sm_last_visit), Bg.White) }
    if (!v.billOnly) {
        if (v.orders.isEmpty()) CardRow(Icons.Cart, stringResource(R.string.sm_no_order), v.reason?.let { reasonWord(it) } ?: stringResource(R.string.sm_nothing_ordered), colour = look.s)
        v.orders.forEachIndexed { i, o -> if (i > 0) Split(); CardRow(Icons.Cart, stringResource(R.string.sm_order), o.number + " · " + itemsWord(o.items), rs(o.total), if (SmMaths.live(o)) look.t else look.s, { s.open(SmPage.Order(o.id)) }) { OrderTag(o) } }
        Split()
        if (v.pays.isEmpty()) CardRow(Icons.Rupee, stringResource(R.string.sm_no_payment), v.noPay?.let { reasonWord(it) } ?: stringResource(R.string.sm_nothing_received), colour = look.s)
        v.pays.forEachIndexed { i, p -> if (i > 0) Split(); CardRow(Icons.Rupee, stringResource(R.string.sm_payment), p.number + " · " + modeWord(p.mode), payText(p), if (SmMaths.taken(p)) look.gn else look.s, { s.open(SmPage.Payment(p.id)) }) { PayTag(p) } }
    }
    v.bills.forEachIndexed { i, b -> if (i > 0 || !v.billOnly) Split(); BillRow(b) }
}

@Composable
private fun BillRow(b: Due) = CardRow(Icons.Bill, stringResource(if (b.to == "opening") R.string.sm_old_balance else R.string.sm_bill_made), listOf(b.number, if (b.date.isBlank()) "" else Format.date(b.date, hindi())).filter { it.isNotBlank() }.joinToString(" · "), "↓ " + rs(b.balance), look.gn) { Tag(stringResource(R.string.sm_still_to_get), Bg.Wait) }

/* ───────── Reports ───────── */

@Composable
internal fun ReportsPage(s: SmSession, d: SmSession.Data) {
    val today = Format.todayIso()
    val days = remember(d) { SmMaths.beatDays(d.orders, d.pays, d.history, today, d.day != SmMaths.Day.NotStarted) }
    val lastBeat = days.firstOrNull { it.date != today }?.date
    val staff = d.beat.staff
    Frame(s, { TabTop(stringResource(R.string.sm_reports)) }, tab = SmPage.Reports) {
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
                        BlueCard {
                            BlueHead(Icons.Route, b.beat.ifBlank { stringResource(R.string.sm_beat) }, Format.date(b.date, hindi()) + " · " + shortDay(SmMaths.weekday(b.date))) { if (b.date == today) Tag(stringResource(R.string.sm_today), Bg.White) else if (b.date == lastBeat) Tag(stringResource(R.string.sm_last_beat), Bg.White) }
                            BeatRows(b, b.date == today && d.day == SmMaths.Day.Working, card = true)
                            CardLink(stringResource(R.string.sm_see_shops), true) { s.open(SmPage.BeatDay(b.date)) }
                        }
                    }
                    if (days.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_beats), stringResource(R.string.sm_no_beats_text)) }
                }
                1 -> {
                    items(d.orders.size, key = { "o" + d.orders[it].id }) { i ->
                        val o = d.orders[i]
                        ListCard(nameOf(o, d), o.number + " | " + Format.date(o.date, hindi()), { s.open(SmPage.Order(o.id)) }) { End { Amt(rs(o.total), if (SmMaths.live(o)) look.t else look.s); OrderTag(o) } }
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
                        ListCard(d.byId[p.party.id]?.name ?: p.party.name, p.number + " | " + Format.date(p.date, hindi()), { s.open(SmPage.Payment(p.id)) }) { End { Amt(payText(p), if (SmMaths.taken(p)) look.gn else look.s); PayTag(p) } }
                    }
                    if (d.pays.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_payments), stringResource(R.string.sm_no_payments_text)) }
                }
            }
        }
    }
}

/** A beat day's figures: shops visited, orders, payments, and shops without an order. */
@Composable
private fun BeatRows(b: SmMaths.DayCard, working: Boolean, card: Boolean = false) {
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
    if (card) return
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
                    ItemTile()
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
                    NameSub(name, stringResource(R.string.role_field_salesman) + " · " + set.shop)
                }
                Sec(stringResource(R.string.sm_beats))
                Rows({
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { s.open(SmPage.Shifts) }.heightIn(min = 58.dp).padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (wide() >= 375) Box(Modifier.size(36.dp).background(look.soft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Ic(Icons.Swap, 18.dp, look.acc) }
                        NameSub(stringResource(R.string.sm_shift), stringResource(R.string.sm_to_another))
                        val n = s.data?.moving?.size ?: 0
                        if (s.newAnswer) Tag(stringResource(R.string.sm_new_answer), Bg.Paid) else if (n > 0) Tag(stringResource(R.string.sm_n_pending, n), Bg.Wait)
                        Ic(Icons.Next, 18.dp, look.acc)
                    }
                })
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
                            Knob(set.fingerprintOn)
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
