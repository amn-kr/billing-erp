package billingo.app.ui.salesman

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.BeatPlan
import billingo.app.data.BeatShift
import billingo.app.data.PartyFull
import billingo.app.data.ShiftBeat
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import java.math.BigDecimal

/* Beats: every beat of the week with its customers, one beat's month, and asking to move a customer. */

/** "Every Tuesday", "Mon, Wed" or "Every Day" */
@Composable
internal fun daysWord(days: List<Int>): String = when (days.size) {
    0 -> stringResource(R.string.sm_no_day)
    7 -> stringResource(R.string.sm_every_day)
    1 -> stringResource(R.string.sm_every, stringArrayResource(R.array.sm_days)[days[0]])
    else -> { val w = stringArrayResource(R.array.sm_days_short); days.sortedBy { (it + 6) % 7 }.joinToString(", ") { w[it] } }
}

@Composable internal fun customersWord(n: Int) = if (n == 1) stringResource(R.string.sm_customer_1) else stringResource(R.string.sm_customers_n, n)

@Composable
private fun Dues(p: PartyFull?) { val v = SmMaths.owes(p); Amt(toGet(v), if (v.signum() > 0) look.gn else look.s, 14.sp, if (v.signum() > 0) FontWeight.SemiBold else FontWeight.Medium) }

/** "12 Customers" on the left, "↓ To Get ₹x" on the right. */
@Composable
private fun CountLine(left: String, people: List<PartyFull>) = Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    W(left, Modifier.weight(1f), size = 14.sp, colour = look.s, oneLine = true)
    W(stringResource(R.string.sm_to_get_amt, rs(people.fold(BigDecimal.ZERO) { a, p -> a + SmMaths.owes(p) })), size = 14.sp, weight = FontWeight.SemiBold, colour = look.gn, oneLine = true)
}

@Composable
internal fun BeatsPage(s: SmSession, d: SmSession.Data) {
    // each tab keeps its own words
    var find by rememberSaveable { mutableStateOf("") }
    var q by rememberSaveable { mutableStateOf("") }
    Frame(s, { TabTop(stringResource(R.string.sm_beats)) }, tab = SmPage.Beats) {
        Listing(s) {
            item(key = "t") { Seg(listOf(stringResource(R.string.sm_my_beats), stringResource(R.string.sm_all_customers)), s.beatsTab) { s.beatsTab = it } }
            if (s.beatsTab == 0) {
                item(key = "find") { Search(find, stringResource(R.string.sm_find_beat), { find = it }) }
                myBeats(s, d, find)
            } else {
                item(key = "q") {
                    Search(q, stringResource(R.string.sm_search_customer), { q = it }, end = {
                        val on = s.onlyDues
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.size(44.dp).background(if (on) (if (look.navy) Colours.OnColour else Colours.Blue) else Color.Transparent, shape).clickable(role = Role.Switch) { s.onlyDues = !on }
                                .semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off },
                            contentAlignment = Alignment.Center,
                        ) { Ic(Icons.Filter, 21.dp, if (!on) look.s else if (look.navy) Colours.Blue else Colours.OnColour, stringResource(R.string.sm_only_dues)) }
                    })
                }
                val all = d.customers.filter { (!s.onlyDues || it.balance.signum() > 0) && said(it, q) }.sortedBy { it.name.lowercase() }
                item(key = "n") { CountLine(if (s.onlyDues) stringResource(R.string.sm_with_dues_n, all.size) else customersWord(all.size), all) }
                items(all.size, key = { all[it].id }) { i -> ListCard(all[i].name, address(all[i]), { s.open(SmPage.Customer(all[i].id)) }) { Dues(all[i]) } }
                if (all.isEmpty()) item(key = "none") { if (q.isBlank()) Nothing(stringResource(R.string.sm_no_customers), "") else Nothing(stringResource(R.string.sm_not_found), stringResource(R.string.sm_not_found_text)) }
            }
        }
    }
}

private fun said(p: PartyFull, q: String): Boolean {
    val w = q.trim().lowercase()
    val digits = p.phone.replace(" ", "")
    return w.isEmpty() || w in "${p.name} $digits ${address(p)}".lowercase() || (w.any(Char::isDigit) && w.replace(" ", "") in digits)
}

private fun LazyListScope.myBeats(s: SmSession, d: SmSession.Data, find: String) {
    val w = find.trim().lowercase()
    val today = SmMaths.weekday(Format.todayIso())
    val week = SmMaths.week(d.all.beats).filter { (_, b) -> w.isEmpty() || (b != null && w in b.name.lowercase()) }
    items(week.size, key = { "w${week[it].first}:${week[it].second?.id}" }) { i ->
        val (day, b) = week[i]
        if (b == null) Row(
            Modifier.fillMaxWidth().border(1.dp, look.line, RoundedCornerShape(18.dp)).heightIn(min = 62.dp).padding(horizontal = 13.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
        ) { DayChip(day, day == today); W(stringResource(R.string.sm_no_beat_day), Modifier.weight(1f), colour = look.s, oneLine = true) }
        else ListCard(b.name, customersWord(d.people(b).size), { s.open(SmPage.Plan(b.id)) }, start = { DayChip(day, day == today) }) {
            if (day == today) Tag(stringResource(R.string.sm_today), Bg.Info)
            Ic(Icons.Next, 20.dp, look.t)
        }
    }
    // a customer that was searched for, with the beat they are on
    val found = if (w.isEmpty()) emptyList() else d.all.beats.flatMap { b -> d.people(b).filter { said(it, find) }.map { b to it } }
    items(found.size, key = { "f${found[it].first.id}:${found[it].second.id}" }) { i ->
        val (b, p) = found[i]
        ListCard(p.name, b.name + " · " + daysWord(b.days), { s.open(SmPage.Customer(p.id)) }) { Ic(Icons.Next, 20.dp, look.t) }
    }
    if (d.all.beats.isEmpty()) item(key = "nobeat") { Nothing(stringResource(R.string.sm_no_my_beats), stringResource(R.string.sm_no_my_beats_text)) }
    else if (week.isEmpty() && found.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_not_found), stringResource(R.string.sm_not_found_text)) }
}

/** The short name of a week day in a square; today's is filled. */
@Composable
private fun DayChip(day: Int, today: Boolean) {
    val fill = if (!today) look.soft else if (look.navy) Colours.OnColour else Colours.Blue
    val ink = if (!today) look.acc else if (look.navy) Colours.Blue else Colours.OnColour
    Box(Modifier.size(42.dp).background(fill, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Fit(if (day < 0) "–" else shortDay(day), size = 13f, weight = FontWeight.Bold, colour = ink) }
}

/* ───────── one beat ───────── */

@Composable
internal fun PlanPage(s: SmSession, d: SmSession.Data, id: String) {
    val b = d.all.beats.firstOrNull { it.id == id }
    val people = b?.let { d.people(it) }.orEmpty()
    Frame(s, { BackTop(b?.name.orEmpty(), if (b == null) "" else stringResource(R.string.sm_beat) + " | " + daysWord(b.days)) { s.back() } }, tab = SmPage.Beats) {
        Listing(s, gap = 0.dp) {
            if (b == null) { item(key = "none") { Nothing(stringResource(R.string.sm_not_found), "") }; return@Listing }
            item(key = "month") { MonthCard(b, d.all.before) }
            item(key = "n") { Box(Modifier.padding(top = 15.dp, bottom = 7.dp)) { CountLine(customersWord(people.size), people) } }
            items(people.size, key = { people[it].id }) { i ->
                val p = people[i]
                RailRow(i == 0, i == people.lastIndex, false, { s.open(SmPage.Customer(p.id)) }, dot = { Dot(look.dot, look.line) { W("${i + 1}", size = 13.sp, weight = FontWeight.Bold, colour = look.s) } }) {
                    NameSub(p.name, d.moving[p.id]?.let { stringResource(R.string.sm_shift_pending, it.to.name) } ?: address(p))
                    Dues(p)
                }
            }
            if (people.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_customers), "") }
        }
    }
}

/** This month up to today: visits, sale, payments, and the sale next to the same days of the month before. */
@Composable
private fun MonthCard(b: BeatPlan, before: String) = Shine {
    val m = b.month
    val hi = hindi()
    val part = if (m.planned == 0) 0f else m.done / m.planned.toFloat()
    val soft = Colours.Selected
    Column(Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 14.dp, bottom = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            W(stringResource(R.string.sm_month_progress), Modifier.weight(1f), weight = FontWeight.SemiBold, colour = Colours.OnColour)
            W(Format.date(Format.todayIso(), hi).substringAfter(' '), size = 13.sp, colour = soft, oneLine = true)
        }
        Box(Modifier.padding(top = 9.dp, bottom = 6.dp).fillMaxWidth().height(6.dp).background(see(Colours.OnColour, 0.18f), RoundedCornerShape(3.dp))) {
            if (part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceAtMost(1f)).background(Colours.BrightGreen, RoundedCornerShape(3.dp)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            W(stringResource(R.string.sm_visits_done, m.done, m.planned), Modifier.weight(1f), size = 13.sp, colour = soft)
            W("${Math.round(part * 100)}%", size = 13.sp, weight = FontWeight.SemiBold, colour = Colours.BrightGreen)
        }
        val shape = RoundedCornerShape(18.dp)
        val line = see(Colours.OnColour, 0.16f)
        Column(Modifier.padding(top = 11.dp, bottom = 10.dp).fillMaxWidth().background(see(Colours.OnColour, 0.11f), shape).border(1.dp, line, shape)) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Part(stringResource(R.string.sm_sale_orders), rs(m.ordersValue), if (m.orders == 1) stringResource(R.string.sm_order_count_1) else stringResource(R.string.sm_order_count_n, m.orders))
                Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                Part(stringResource(R.string.sm_payment_received), rs(m.collected), if (m.payments == 1) stringResource(R.string.sm_pay_count_1) else stringResource(R.string.sm_pay_count_n, m.payments), Colours.BrightGreen)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Row(Modifier.height(IntrinsicSize.Min)) {
                Part(stringResource(R.string.sm_shops_ordered), stringResource(R.string.sm_x_of_y, m.ordered, m.shops), stringResource(R.string.sm_this_month))
                Box(Modifier.width(1.dp).fillMaxHeight().background(line))
                Part(stringResource(R.string.sm_no_order), if (m.noOrder == 1) stringResource(R.string.sm_visit_1) else stringResource(R.string.sm_visits_n, m.noOrder), stringResource(R.string.sm_visited_no_order))
            }
        }
        if (before.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            W(stringResource(R.string.sm_sale_till, Format.date(before, hi).substringBeforeLast(' '), rs(m.before)), Modifier.weight(1f), size = 13.sp, colour = soft)
            val ch = SmMaths.change(m.ordersValue, m.before)
            if (ch != null && ch != 0) W(stringResource(if (ch > 0) R.string.sm_pct_more else R.string.sm_pct_less, kotlin.math.abs(ch)), size = 13.sp, weight = FontWeight.SemiBold, colour = if (ch > 0) Colours.BrightGreen else Colours.OnColour, oneLine = true)
        }
    }
}

@Composable
private fun RowScope.Part(label: String, value: String, under: String, colour: Color = Colours.OnColour) = Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 9.dp)) {
    Fit(label, size = 12f, weight = FontWeight.Normal, colour = Colours.Selected)
    Fit(value, size = 18f, weight = FontWeight.Bold, colour = colour)
    Fit(under, size = 12f, weight = FontWeight.Normal, colour = Colours.Selected)
}

/* ───────── moving a customer to another beat: the salesman asks, the owner decides ───────── */

/** From one beat to the other, with their days. */
@Composable
private fun FromTo(from: ShiftBeat, to: ShiftBeat) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    @Composable fun beat(label: String, b: ShiftBeat) = Column(Modifier.weight(1f)) {
        W(label, size = 12.sp, colour = look.s); W(b.name, weight = FontWeight.SemiBold); W(daysWord(b.days), size = 12.sp, colour = look.s)
    }
    beat(stringResource(R.string.sm_from), from); Ic(Icons.Next, 20.dp, look.acc); beat(stringResource(R.string.sm_to), to)
}

@Composable
internal fun ShiftsPage(s: SmSession, d: SmSession.Data) {
    val ctx = LocalContext.current
    var back by remember { mutableStateOf<BeatShift?>(null) }
    val all = d.shifts.sortedByDescending { it.status == "pending" }
    val n = d.moving.size
    LaunchedEffect(d) { s.sawAnswers() }
    Box(Modifier.fillMaxSize()) {
        Frame(s, { BackTop(stringResource(R.string.sm_requests), if (n == 0) stringResource(R.string.sm_nothing_pending) else stringResource(R.string.sm_n_pending, n)) { s.back() } }, foot = {
            SmBtn(stringResource(R.string.sm_new_request), {
                if (d.all.beats.size < 2) say(ctx, ctx.getString(R.string.sm_one_beat)) else s.newShift(d.beat.beats.firstOrNull { t -> d.all.beats.any { it.id == t.id } }?.id ?: d.all.beats[0].id)
            }, Modifier.fillMaxWidth(), icon = Icons.Plus, big = true)
        }) {
            Listing(s) {
                item(key = "note") { Note(Icons.Swap, stringResource(R.string.sm_moves_after), Nt.Blue) }
                items(all.size, key = { all[it].id }) { i -> ShiftCard(s, d, all[i]) { back = all[i] } }
                if (all.isEmpty()) item(key = "none") { Nothing(stringResource(R.string.sm_no_requests), stringResource(R.string.sm_no_requests_text)) }
            }
        }
        PopFor(back) { q ->
            SmSheet({ back = null }, s.busy) {
                SheetTitle(stringResource(R.string.sm_take_back_q))
                W(stringResource(R.string.sm_stays_in, q.party.name, q.from.name), colour = look.s)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    SmBtn(stringResource(R.string.sm_take_back), { s.withdraw(q.id, { back = null; s.refresh(); say(ctx, why(ctx, it)) }) { back = null; say(ctx, ctx.getString(R.string.sm_taken_back)) } }, Modifier.weight(1f), Bk.Red, big = true, busy = s.busy)
                    SmBtn(stringResource(R.string.sm_keep_it), { back = null }, Modifier.weight(1f), big = true)
                }
            }
        }
    }
}

@Composable
private fun ShiftCard(s: SmSession, d: SmSession.Data, q: BeatShift, onTakeBack: () -> Unit) = BlueCard {
    val ctx = LocalContext.current
    BlueHead(null, d.byId[q.party.id]?.name ?: q.party.name, stringResource(R.string.sm_asked_on, Format.date(q.date, hindi()))) {
        when (q.status) { "approved" -> Tag(stringResource(R.string.sm_approved), Bg.Paid); "rejected" -> Tag(stringResource(R.string.sm_rejected), Bg.Due); else -> Tag(stringResource(R.string.sm_pending), Bg.Wait) }
    }
    FromTo(q.from, q.to)
    W(stringResource(R.string.sm_reason_is, reasonWord(q.reason) + (if (q.note.isBlank()) "" else " · " + q.note)), Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), size = 13.sp, colour = look.s)
    when (q.status) {
        "approved" -> q.startsOn?.let { on -> Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) { Note(Icons.Check, stringResource(R.string.sm_in_beat_from, q.to.name, Format.date(on, hindi())), Nt.Green) } }
        "rejected" -> {
            Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) { Note(Icons.Close, stringResource(R.string.sm_owner_reason, q.decideNote.ifBlank { "—" }), Nt.Red) }
            CardLink(stringResource(R.string.sm_ask_again), true) { s.askShift(q.party.id, q) { say(ctx, ctx.getString(it)) } }
        }
        else -> CardLink(stringResource(R.string.sm_take_back_request), false, onTakeBack)
    }
}

@Composable
internal fun ShiftNewPage(s: SmSession, d: SmSession.Data) {
    val ctx = LocalContext.current
    val f = s.shift ?: return
    var choose by remember { mutableStateOf<Boolean?>(null) } // true: the beat it moves to
    val from = d.all.beats.firstOrNull { it.id == f.from }
    val to = d.all.beats.firstOrNull { it.id == f.to }
    val n = f.parties.size
    fun send() {
        val miss = when {
            to == null -> R.string.sm_choose_new_beat
            n == 0 -> R.string.sm_choose_a_customer
            f.reason.isEmpty() -> R.string.sm_choose_reason
            f.reason == SmMaths.SHIFT.last() && f.note.isBlank() -> R.string.sm_write_reason
            else -> 0
        }
        if (miss != 0) return say(ctx, ctx.getString(miss))
        s.sendShift({ say(ctx, why(ctx, it)) }) { k -> say(ctx, if (k == 1) ctx.getString(R.string.sm_request_sent) else ctx.getString(R.string.sm_requests_sent, k)) }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(s, { BackTop(stringResource(R.string.sm_shift), stringResource(R.string.sm_to_another)) { s.back() } }, foot = if (imeOpen()) null else ({
            SmBtn(if (n > 1) stringResource(R.string.sm_send_n, n) else stringResource(R.string.sm_send_owner), ::send, Modifier.fillMaxWidth(), icon = Icons.Check, big = true, busy = s.busy)
        })) {
            Scroll {
                Rows({ BeatRow(stringResource(R.string.sm_from_beat), from) { choose = false } }, { BeatRow(stringResource(R.string.sm_to_beat), to) { choose = true } })
                Row(Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    W(stringResource(R.string.sm_choose_customers), Modifier.weight(1f), size = 14.sp, colour = look.s)
                    W(stringResource(R.string.sm_n_chosen, n), size = 14.sp, weight = FontWeight.SemiBold, colour = if (n > 0) look.gn else look.s)
                }
                val people = from?.let { d.people(it) }.orEmpty()
                if (people.isEmpty()) Nothing(stringResource(R.string.sm_no_customers), "")
                else Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
                    people.forEachIndexed { i, p ->
                        if (i > 0) Line()
                        val waits = p.id in d.moving
                        val on = p.id in f.parties
                        Row(
                            Modifier.fillMaxWidth().alpha(if (waits) 0.6f else 1f).clickable(enabled = !waits, role = Role.Checkbox) { s.shift = f.copy(parties = if (on) f.parties - p.id else f.parties + p.id) }
                                .semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }.heightIn(min = 56.dp).padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
                        ) { Tick(on); NameSub(p.name, address(p)); if (waits) Tag(stringResource(R.string.sm_pending), Bg.Wait) }
                    }
                }
                Sec(stringResource(R.string.sm_reason))
                Reasons(SmMaths.SHIFT, f.reason) { s.shift = f.copy(reason = it) }
                Write(f.note, { s.shift = f.copy(note = it.take(200)) }, stringResource(R.string.sm_note_optional))
                Note(Icons.Clock, stringResource(R.string.sm_shift_note))
            }
        }
        PopFor(choose) { isTo ->
            SmSheet({ choose = null }) {
                SheetTitle(stringResource(if (isTo) R.string.sm_to_which else R.string.sm_from_which))
                d.all.beats.filter { !isTo || it.id != f.from }.forEach { b ->
                    ListCard(b.name, daysWord(b.days) + " · " + customersWord(d.people(b).size), {
                        s.shift = if (isTo) f.copy(to = b.id) else if (b.id == f.from) f else f.copy(from = b.id, parties = emptySet(), to = if (f.to == b.id) "" else f.to)
                        choose = null
                    }) { Ic(if ((if (isTo) f.to else f.from) == b.id) Icons.Check else Icons.Next, 20.dp, look.acc) }
                }
            }
        }
    }
}

@Composable
private fun BeatRow(label: String, b: BeatPlan?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 58.dp).padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { W(label, size = 12.5.sp, colour = look.s); W(b?.name ?: stringResource(R.string.sm_choose_beat), weight = FontWeight.SemiBold, oneLine = true) }
    if (b != null) W(daysWord(b.days), size = 13.sp, colour = look.s, oneLine = true)
    Ic(Icons.Next, 18.dp, look.acc)
}
