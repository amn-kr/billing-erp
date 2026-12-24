package billingo.app.ui.salesman

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import billingo.app.R
import billingo.app.data.MyStop
import billingo.app.data.PartyFull
import billingo.app.ui.items.ScanScreen
import billingo.app.ui.parties.StatementScreen
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Loading
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.load
import billingo.app.ui.parts.still
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import java.math.BigDecimal

/** What Settings needs from the app around it. */
class SmSettings(
    val shop: String, val name: String, val version: String, val update: billingo.app.data.Update, val navy: Boolean,
    val fingerprintAvailable: Boolean, val fingerprintOn: Boolean, val canChangeCompany: Boolean,
    val onNavy: (Boolean) -> Unit, val onLanguage: (String) -> Unit, val onFingerprint: (Boolean) -> Unit,
    val onCheckUpdate: () -> Unit, val onDownload: (String) -> Unit, val onChangeCompany: () -> Unit, val onSignOut: () -> Unit,
)

private val TABS = setOf(SmPage.Beat, SmPage.Beats, SmPage.Reports, SmPage.Items, SmPage.Settings)

/**
 * The field salesman's own app (step 8.10b-3; reference/design/mobile-salesman.html, final 22 Dec
 * 2026), shown instead of Home: today's beat as a route, all the beats, the customer's page with the
 * order and the payment, one card for each visit and each beat day.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesmanApp(s: SmSession, set: SmSettings, offline: Boolean, waking: Boolean, onLater: () -> Unit) {
    val palette = if (set.navy) Navy else Light
    val now = s.pages.last()
    val ctx = LocalContext.current
    val ime = WindowInsets.isImeVisible
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(enabled = s.pages.size > 1 || ime) { if (ime) { focus.clearFocus(); keyboard?.hide() } else s.back() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { s.wake() }

    // the phone's clock and battery: white on the navy pages, dark on the white ones
    val window = (ctx as? android.app.Activity)?.window
    val own = now == SmPage.Scan || now is SmPage.Statement
    val white = !own && (set.navy || (now == SmPage.Beat && s.data != null))
    SideEffect { window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).let { it.isAppearanceLightStatusBars = !white; it.isAppearanceLightNavigationBars = own || !set.navy } } }
    DisposableEffect(window) { onDispose { window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).let { it.isAppearanceLightStatusBars = true; it.isAppearanceLightNavigationBars = true } } } }

    val holder = rememberSaveableStateHolder()
    val live = s.pages.mapIndexed { i, p -> "$i:$p" }
    val seen = remember { mutableSetOf<String>() }
    SideEffect { seen.filter { it !in live }.forEach { holder.removeState(it); seen.remove(it) }; seen.addAll(live) }

    CompositionLocalProvider(LocalLook provides palette) {
        AnimatedContent(
            (s.pages.size - 1) to now, Modifier.fillMaxSize().ground(),
            transitionSpec = {
                val move = tween<androidx.compose.ui.unit.IntOffset>(300, easing = FastOutSlowInEasing)
                val a = initialState; val b = targetState
                val t = when {
                    a.second in TABS && b.second in TABS -> fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                    b.first >= a.first -> slideInHorizontally(move) { it } togetherWith slideOutHorizontally(move) { -it / 4 }
                    else -> slideInHorizontally(move) { -it / 4 } togetherWith slideOutHorizontally(move) { it }
                }
                t.targetContentZIndex = b.first.toFloat()
                t
            },
            contentKey = { "${it.first}:${it.second}" }, label = "salesman",
        ) { (depth, page) ->
            val here = s.pages.lastIndex == depth && s.pages.last() == page
            Box(Modifier.fillMaxSize().still(!here)) {
                holder.SaveableStateProvider("$depth:$page") {
                    val d = s.data
                    when {
                        page == SmPage.Settings -> SettingsPage(s, set)
                        page == SmPage.Scan -> ScanScreen({ s.back() }) { code ->
                            val hit = d?.shop?.items?.firstOrNull { it.code.equals(code, ignoreCase = true) }
                            s.back()
                            if (hit != null) s.scanned = hit.id else say(ctx, ctx.getString(R.string.sm_no_code, code))
                        }
                        d == null -> FirstLoad(s, page, waking)
                        page == SmPage.Beat -> BeatPage(s, d, offline)
                        page == SmPage.Beats -> BeatsPage(s, d)
                        page is SmPage.Plan -> PlanPage(s, d, page.id)
                        page == SmPage.Reports -> ReportsPage(s, d)
                        page == SmPage.Items -> ItemsPage(s, d)
                        page is SmPage.Customer -> CustomerPage(s, d, page.id, set.shop)
                        page is SmPage.BeatDay -> BeatDayPage(s, d, page.date)
                        page is SmPage.Order -> OrderPage(s, d, page.id)
                        page is SmPage.Payment -> PaymentPage(s, d, page.id)
                        page is SmPage.Receipt -> ReceiptPage(s, d, page)
                        page is SmPage.Statement -> StatementScreen(s.server, page.id, d.byId[page.id]?.name.orEmpty(), { s.back() }, onLater)
                        page == SmPage.Pad -> OrderPad(s, d)
                        page == SmPage.Pay -> PayPage(s, d)
                        page == SmPage.Shifts -> ShiftsPage(s, d)
                        page == SmPage.ShiftNew -> ShiftNewPage(s, d)
                    }
                }
            }
        }
    }
}

/** The first answer is on its way, or did not come. */
@Composable
private fun FirstLoad(s: SmSession, page: SmPage, waking: Boolean) = Frame(s, { TabTop(stringResource(when (page) { SmPage.Beats -> R.string.sm_beats; SmPage.Reports -> R.string.sm_reports; SmPage.Items -> R.string.sm_items; else -> R.string.sm_today })) }, tab = page) {
    Column(Modifier.fillMaxSize().padding(side()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val p = s.problem
        if (p != null && !s.loading) {
            Nothing(stringResource(if (p.status == 0) R.string.offline_title else R.string.sm_not_loaded), why(LocalContext.current, p))
            SmBtn(stringResource(R.string.try_again), s::refresh, Modifier.fillMaxWidth(), big = true)
        } else {
            if (waking) Note(Icons.Clock, stringResource(R.string.waking_text), Nt.Blue)
            Loading()
        }
    }
}

/* ───────── Today ───────── */

/** "Gupta Lane, Kanpur": a customer's address on one line. */
internal fun address(p: PartyFull?): String = listOfNotNull(p?.billing?.line, p?.billing?.city).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")

@Composable
internal fun reasonWord(r: String): String = when (r) {
    "Shop closed" -> stringResource(R.string.sm_r_closed)
    "Owner not there" -> stringResource(R.string.sm_r_owner)
    "Has enough stock" -> stringResource(R.string.sm_r_stock)
    "Money problem" -> stringResource(R.string.sm_r_money)
    "Buys from someone else" -> stringResource(R.string.sm_r_other)
    "Rate is high" -> stringResource(R.string.sm_r_rate)
    "Come later" -> stringResource(R.string.sm_r_later)
    "Will pay next visit" -> stringResource(R.string.sm_r_next)
    "Will pay online" -> stringResource(R.string.sm_r_online)
    "Bill does not match" -> stringResource(R.string.sm_r_bill)
    "Shop is nearer to that beat" -> stringResource(R.string.sm_q_near)
    "Shop is closed on this day" -> stringResource(R.string.sm_q_closed)
    "Customer asked for that day" -> stringResource(R.string.sm_q_asked)
    "This beat has too many shops" -> stringResource(R.string.sm_q_many)
    "Shop has moved" -> stringResource(R.string.sm_q_moved)
    "Other reason" -> stringResource(R.string.sm_q_other)
    else -> r
}

@Composable internal fun shortDay(day: Int) = stringArrayResource(R.array.sm_days_short)[day]
@Composable internal fun weekdayName(iso: String) = stringArrayResource(R.array.sm_days)[SmMaths.weekday(iso)]
@Composable internal fun toGet(v: BigDecimal) = if (v.signum() > 0) "↓ " + rs(v) else stringResource(R.string.sm_no_dues)
@Composable internal fun duesLine(v: BigDecimal) = if (v.signum() > 0) stringResource(R.string.sm_to_get_amt, rs(v)) else stringResource(R.string.sm_no_dues)
/** "Stop 4 · ↓ To Get ₹7,900" */
@Composable
internal fun stopLine(d: SmSession.Data, id: String): String {
    val i = d.stops.indexOfFirst { it.id == id }
    return (if (i >= 0) stringResource(R.string.sm_stop_n, i + 1) + " · " else "") + duesLine(SmMaths.owes(d.byId[id]))
}

@Composable
private fun BeatPage(s: SmSession, d: SmSession.Data, offline: Boolean) {
    val ctx = LocalContext.current
    var more by rememberSaveable { mutableStateOf<String?>(null) }
    var none by rememberSaveable { mutableStateOf<String?>(null) }
    var end by rememberSaveable { mutableStateOf(false) }
    val started = stringResource(R.string.sm_day_started)
    fun start() = s.clock(true, { say(ctx, why(ctx, it)) }) { say(ctx, started) }
    val todo = s.todo()
    val next = todo.firstOrNull().takeIf { d.day == SmMaths.Day.Working }
    val l = look
    val inside = Modifier.padding(horizontal = 20.dp)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val moved by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    Box(Modifier.fillMaxSize()) {
        Frame(s, {}, tab = SmPage.Beat) {
            Listing(s, PaddingValues(bottom = 18.dp), 0.dp, list) {
                item(key = "hero") { Hero(d, d.stops.size - todo.size) }
                item(key = "head") {
                    // the page's round top over the navy hero
                    Column(Modifier.fillMaxWidth().then(if (l.navy) Modifier else Modifier.background(Colours.Navy).background(l.ground, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))).padding(start = 20.dp, end = 20.dp, top = if (l.navy) 4.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (offline || s.problem != null) Note(Icons.NoWifi, if (offline || s.problem?.status == 0) stringResource(R.string.offline_text) else why(ctx, s.problem!!))
                        if (d.stops.isEmpty()) {
                            Nothing(stringResource(R.string.sm_no_shops), stringResource(R.string.sm_no_shops_text))
                            SmBtn(stringResource(R.string.sm_choose_customer), { s.root(SmPage.Beats); s.beatsTab = 1 }, Modifier.fillMaxWidth(), icon = Icons.User, big = true)
                        }
                        if (d.day == SmMaths.Day.NotStarted) SmBtn(stringResource(R.string.sm_start_day), ::start, Modifier.fillMaxWidth().padding(top = 4.dp), kind = if (d.stops.isEmpty()) Bk.Line else Bk.Main, icon = Icons.Check, big = true, busy = s.busy)
                        if (d.day == SmMaths.Day.Ended) Note(Icons.Check, stringResource(R.string.sm_ended_at, SmMaths.clock(d.beat.endedAt, hindi())), Nt.Blue)
                        Box(Modifier.height(4.dp))
                    }
                }
                items(d.stops.size, key = { d.stops[it].id }) { i ->
                    val x = d.stops[i]
                    val p = d.byId[x.id]!!
                    val last = i == d.stops.lastIndex && d.day != SmMaths.Day.Working
                    Box(inside) { if (x.id == next) NextStop(s, p, i, last, onMore = { more = x.id }) else Stop(s, d, x, p, i, last) }
                }
                item(key = "end") {
                    Column(inside) {
                        if (d.day == SmMaths.Day.Working) RailRow(first = d.stops.isEmpty(), last = true, ok = false, onClick = { end = true }, dot = { Dot(l.dot, l.line) { Ic(Icons.Clock, 15.dp, l.s) } }) {
                            NameSub(stringResource(R.string.sm_end_day), if (d.stops.isEmpty()) "" else if (todo.isEmpty()) stringResource(R.string.sm_all_done) else stringResource(R.string.sm_shops_left, todo.size))
                            Ic(Icons.Next, 20.dp, l.t)
                        }
                        if (d.day == SmMaths.Day.Ended) Skip(stringResource(R.string.sm_start_again), ::start)
                    }
                }
            }
        }
        // the page scrolls under the phone's clock: a navy strip keeps the clock readable
        if (moved) Box(Modifier.fillMaxWidth().background(Colours.Navy).statusBarsPadding())
        PopFor(more) { id ->
            val p = d.byId[id]
            SmSheet({ more = null }) {
                SheetTitle(p?.name.orEmpty(), oneLine = true)
                SmBtn(stringResource(R.string.sm_no_order_or_closed), { more = null; none = id }, Modifier.fillMaxWidth(), Bk.Line, Icons.Close, big = true)
                SmBtn(stringResource(R.string.sm_payment_only), { more = null; s.takePayment(id) }, Modifier.fillMaxWidth(), Bk.Line, Icons.Rupee, big = true)
                SmBtn(stringResource(R.string.sm_call), { more = null; dial(ctx, p?.phone.orEmpty()) }, Modifier.fillMaxWidth(), Bk.Line, Icons.Phone, big = true)
                SmBtn(stringResource(R.string.sm_bills_old), { more = null; s.open(SmPage.Customer(id)) }, Modifier.fillMaxWidth(), Bk.Line, Icons.Bill, big = true)
            }
        }
        PopFor(none) { id -> WhySheet(s, true, id, d.byId[id]?.name.orEmpty()) { none = null } }
        Pop(end) { EndSheet(s, d, todo.size) { end = false } }
    }
}

@Composable
private fun Hero(d: SmSession.Data, done: Int) {
    val staff = d.beat.staff
    val n = d.stops.size
    val first = staff?.name.orEmpty().trim().substringBefore(' ')
    val hour = remember(d) { java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata")).get(java.util.Calendar.HOUR_OF_DAY) }
    val hello = stringResource(if (hour < 12) R.string.sm_morning else if (hour < 17) R.string.sm_afternoon else R.string.sm_evening, first).trimEnd(' ', ',')
    val today = Format.todayIso()
    val part by animateFloatAsState(if (n == 0) 0f else done / n.toFloat(), tween(500), label = "ring")
    Box(Modifier.fillMaxWidth().then(if (look.navy) Modifier else Modifier.navyShine())) {
        StreetMap()
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = if (look.navy) 14.dp else 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    W(hello, size = 13.sp, weight = FontWeight.Medium, colour = Colours.Selected, oneLine = true)
                    val title = if (d.beat.beats.isEmpty()) stringResource(R.string.sm_no_beat) else d.beat.beats.joinToString(", ") { it.name }
                    W(title, Modifier.padding(top = 3.dp, bottom = 5.dp), size = if (title.length > 16) 22.sp else 28.sp, weight = FontWeight.Bold, colour = Colours.OnColour)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ic(Icons.Calendar, 15.dp, Colours.Selected)
                        W(weekdayName(today) + ", " + Format.date(today, hindi()), size = 13.sp, weight = FontWeight.Medium, colour = Colours.Selected, oneLine = true)
                    }
                }
                if (n > 0) Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { ring(part) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        W("$done", size = 22.sp, weight = FontWeight.Bold, colour = Colours.OnColour)
                        W(stringResource(R.string.sm_of_n, n), size = 11.sp, colour = Colours.Selected, oneLine = true)
                    }
                }
            }
            val shape = RoundedCornerShape(18.dp)
            Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(IntrinsicSize.Min).background(see(Colours.OnColour, 0.11f), shape).border(1.dp, see(Colours.OnColour, 0.16f), shape).padding(vertical = 11.dp)) {
                Figure(stringResource(R.string.sm_orders_today), rs(staff?.ordersToday ?: "0"), Colours.OnColour)
                Box(Modifier.width(1.dp).fillMaxHeight().background(see(Colours.OnColour, 0.16f)))
                Figure(stringResource(R.string.sm_collected_today), rs(staff?.collectedToday ?: "0"), Colours.BrightGreen)
            }
        }
    }
}

@Composable
private fun RowScope.Figure(label: String, amount: String, colour: Color) = Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
    Fit(label, size = 12f, weight = FontWeight.Normal, colour = Colours.Selected)
    Fit(amount, size = 19f, weight = FontWeight.Bold, colour = colour)
}

@Composable
internal fun Dot(fill: Color, edge: Color, content: @Composable () -> Unit) = Box(Modifier.size(31.dp).background(fill, CircleShape).border(2.dp, edge, CircleShape), contentAlignment = Alignment.Center) { content() }

/** The line of the route down the left side. */
@Composable
private fun Modifier.rail(first: Boolean, last: Boolean, ok: Boolean): Modifier {
    val c = if (ok) look.gn else look.line
    return drawBehind {
        val top = if (first) size.height / 2 else 0f
        val bottom = if (last) size.height / 2 else size.height
        drawRect(c, Offset(14.dp.toPx(), top), Size(3.dp.toPx(), bottom - top))
    }
}

@Composable
internal fun RailRow(first: Boolean, last: Boolean, ok: Boolean, onClick: () -> Unit, dot: @Composable () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).rail(first, last, ok).heightIn(min = 57.dp).padding(vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
) { dot(); content() }

@Composable
private fun Stop(s: SmSession, d: SmSession.Data, x: MyStop, p: PartyFull, i: Int, last: Boolean) {
    val l = look
    val today = Format.todayIso()
    val orders = SmMaths.orders(d.orders, x.id, today).filter(SmMaths::live)
    val pays = SmMaths.pays(d.pays, x.id, today).filter(SmMaths::taken)
    val done = s.isDone(x.id)
    val ok = orders.isNotEmpty() || pays.isNotEmpty() || x.done == "order" || x.done == "payment"
    val at = SmMaths.clock(orders.firstOrNull()?.at ?: pays.firstOrNull()?.createdAt ?: d.history.visits.firstOrNull { it.partyId == x.id && it.date == today }?.at, hindi())
    val tail = if (at.isEmpty()) "" else " · $at"
    RailRow(i == 0, last, ok, { s.open(SmPage.Customer(x.id)) }, dot = {
        when {
            ok -> Dot(l.gn, l.gn) { Ic(Icons.Check, 16.dp, if (l.navy) Colours.Navy else Colours.OnColour) }
            done -> Dot(Colours.LightSlate, l.line) { Ic(Icons.Close, 15.dp, Colours.Text2) }
            else -> Dot(l.dot, l.line) { W("${i + 1}", size = 13.sp, weight = FontWeight.Bold, colour = l.s) }
        }
    }) {
        when {
            orders.isNotEmpty() -> { NameSub(p.name, stringResource(if (pays.isNotEmpty()) R.string.sm_order_and_payment else R.string.sm_order) + tail); Amt(rs(SmMaths.total(orders)), size = 14.sp) }
            pays.isNotEmpty() -> { NameSub(p.name, stringResource(R.string.sm_payment) + tail); Amt("↓ " + rs(SmMaths.received(pays)), l.gn, 14.sp) }
            done -> { NameSub(p.name, (if (x.reason.isBlank()) "" else reasonWord(x.reason)) + tail); Amt(stringResource(R.string.sm_no_order), l.s, 14.sp, FontWeight.Medium) }
            else -> { NameSub(p.name, address(p)); SmMaths.owes(p).let { v -> Amt(toGet(v), if (v.signum() > 0) l.gn else l.s, 14.sp, if (v.signum() > 0) FontWeight.SemiBold else FontWeight.Medium) } }
        }
    }
}

@Composable internal fun unpaid(n: Int) = if (n == 1) stringResource(R.string.sm_unpaid_1) else stringResource(R.string.sm_unpaid_n, n)

/** The shop to go to now, as a raised white card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextStop(s: SmSession, p: PartyFull, i: Int, last: Boolean, onMore: () -> Unit) {
    val l = look
    Row(Modifier.fillMaxWidth().rail(i == 0, last, false), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        val fill = if (l.navy) Colours.OnColour else Colours.Blue
        Box(Modifier.padding(top = 26.dp).size(31.dp).drawBehind { drawCircle(see(fill, 0.18f), 21.5.dp.toPx()) }.background(fill, CircleShape), contentAlignment = Alignment.Center) { W("${i + 1}", size = 13.sp, weight = FontWeight.Bold, colour = if (l.navy) Colours.Blue else Colours.OnColour) }
        Island {
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.weight(1f).padding(top = 7.dp, bottom = 9.dp).shadow(14.dp, shape, ambientColor = see(if (l.navy) Colours.Text else Colours.Blue, 0.4f), spotColor = see(if (l.navy) Colours.Text else Colours.Blue, 0.45f))
                    .clip(shape).background(Colours.Card).border(1.dp, Colours.Selected, shape).padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { s.open(SmPage.Customer(p.id)) }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        W(stringResource(R.string.sm_next_stop), size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Blue, oneLine = true)
                        W(p.name, size = 17.sp, weight = FontWeight.Bold, oneLine = true)
                        address(p).let { if (it.isNotEmpty()) W(it, size = 12.5.sp, colour = Colours.Text3, oneLine = true) }
                    }
                }
                val owes = SmMaths.owes(p)
                val bills = load(p.id, version = s.version) { s.server.dues(p.id) }.data?.size ?: 0
                FlowRow(
                    Modifier.fillMaxWidth().background(if (owes.signum() > 0) Colours.LightGreen else Colours.LightSlate, RoundedCornerShape(13.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (owes.signum() > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            W(stringResource(R.string.sm_to_get), size = 12.sp, weight = FontWeight.Medium, colour = Colours.Green)
                            W(rs(owes), size = 16.sp, weight = FontWeight.Bold, colour = Colours.Green, oneLine = true)
                        }
                        if (bills > 0) W(unpaid(bills), Modifier.align(Alignment.CenterVertically), size = 12.sp, weight = FontWeight.Medium, colour = Colours.Text2)
                    } else W(stringResource(R.string.sm_no_dues), size = 12.sp, weight = FontWeight.Medium, colour = Colours.Text2)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmBtn(stringResource(R.string.sm_reached), { s.reach(p.id) }, Modifier.weight(1f))
                    IcBtn(Icons.Dots, stringResource(R.string.sm_more), onMore, 50.dp)
                }
            }
        }
    }
}

@Composable
private fun EndSheet(s: SmSession, d: SmSession.Data, left: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val today = Format.todayIso()
    val orders = d.orders.filter { it.date == today && SmMaths.live(it) }
    val pays = d.pays.filter { it.date == today && SmMaths.taken(it) }
    val ended = stringResource(R.string.sm_day_ended)
    val n = d.stops.size
    SmSheet(onClose, s.busy) {
        SheetTitle(stringResource(R.string.sm_end_q), (listOf(stringResource(R.string.sm_started_at, SmMaths.clock(d.beat.startedAt, hindi()))) + d.beat.beats.map { it.name }).joinToString(" · "))
        Rows(
            if (n > 0) ({ Pair2(stringResource(R.string.sm_shops_done), stringResource(R.string.sm_x_of_y, n - left, n)) }) else null,
            { Pair2(stringResource(R.string.sm_orders_n, orders.size), rs(SmMaths.total(orders))) },
            { Pair2(stringResource(R.string.sm_cash_with_you), rs(SmMaths.received(pays.filter { it.mode == "Cash" })), Colours.Green) },
            { Pair2(stringResource(R.string.sm_other_money), rs(SmMaths.received(pays.filter { it.mode != "Cash" })), Colours.Green) },
        )
        if (left > 0) Note(Icons.User, stringResource(R.string.sm_not_visited_n, left))
        SmBtn(stringResource(R.string.sm_end_day), { s.clock(false, { say(ctx, why(ctx, it)) }) { onClose(); say(ctx, ended) } }, Modifier.fillMaxWidth(), icon = Icons.Check, big = true, busy = s.busy)
        Skip(stringResource(R.string.sm_keep_working), onClose)
    }
}
