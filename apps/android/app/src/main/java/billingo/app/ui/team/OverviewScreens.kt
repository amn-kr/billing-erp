package billingo.app.ui.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.BeatRow
import billingo.app.data.OverviewStaff
import billingo.app.data.PartyFull
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.money.hindi
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.Chips
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.reports.Card
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Line
import billingo.app.ui.salesman.End
import billingo.app.ui.salesman.SmMaths
import billingo.app.ui.salesman.customersWord
import billingo.app.ui.salesman.daysWord
import billingo.app.ui.salesman.map
import billingo.app.ui.salesman.reasonWord
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal

/* Team Overview (step 8.10b, design V.tov, O.person, V.beat): how everyone is doing in a period. */

@Composable
internal fun perName(p: TeamMaths.Per) = stringResource(
    when (p) { TeamMaths.Per.Today -> R.string.tv_today; TeamMaths.Per.Week -> R.string.tv_week; TeamMaths.Per.Month -> R.string.tv_month; TeamMaths.Per.Last -> R.string.tv_last },
)
@Composable
internal fun periodText(p: TeamMaths.Per, today: String, hi: Boolean): String { val (a, b) = TeamMaths.range(p, today); return if (a == b) Format.date(a, hi) else Format.date(a, hi) + " – " + Format.date(b, hi) }
@Composable
internal fun ordersWord(n: Int) = if (n == 1) stringResource(R.string.tv_order_1) else stringResource(R.string.tv_orders_n, n)

@Composable
fun TeamOverviewScreen(api: Api, version: Int, onBack: () -> Unit, onBeat: (BeatRow, TeamMaths.Per) -> Unit, onEditBeat: (String) -> Unit, onAddLoose: () -> Unit) {
    val hi = hindi()
    val today = Format.todayIso()
    var at by rememberSaveable { mutableIntStateOf(TeamMaths.Per.Month.ordinal) }
    val per = TeamMaths.Per.entries[at]
    val (from, to) = TeamMaths.range(per, today)
    val data = load(per, version = version) { api.teamOverview(from, to) }
    val parties = load(version = version) { api.partiesFull() }
    var person by rememberSaveable { mutableStateOf<String?>(null) }
    val o = data.data
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_team_overview), periodText(per, today, hi), onBack) {
            Column(Modifier.fillMaxSize().clearOfBar().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chips(TeamMaths.Per.entries.map { perName(it) }, at) { at = it }
                if (o == null) { Waiting(data); return@Column }
                val v = remember(o, per) { TeamMaths.overview(o, per, today) }
                if (v.people == 0) { EmptyState(Icons.User, stringResource(R.string.tv_empty), stringResource(R.string.tv_empty_sub), null, null); return@Column }
                T(stringResource(R.string.tv_present, v.present, v.people), size = 13.sp, colour = Colours.Text2)
                Figures(v, per)
                v.away.forEach { a ->
                    Notice(
                        Icons.User, stringResource(R.string.tv_absent, a.staff.name),
                        if (a.customers == 1) stringResource(R.string.tv_absent_1, a.beat.name) else stringResource(R.string.tv_absent_n, a.customers, a.beat.name), stringResource(R.string.tv_change),
                    ) { onEditBeat(a.beat.id) }
                }
                LooseNotice(parties.data.orEmpty(), o.beats, onAddLoose)
                if (v.men.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.tv_salesmen))
                    v.men.forEach { s -> SalesmanCard(s, o.beats, per, v.behindUnder) { person = s.id } }
                }
                if (v.beats.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.tv_beats))
                    v.beats.forEach { b ->
                        CardBtn({ onBeat(b, per) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(b.name, weight = FontWeight.SemiBold, oneLine = true)
                                    T(b.staffName.ifBlank { stringResource(R.string.tv_nobody) } + " · " + daysWord(b.days), size = 12.sp, colour = if (b.staffId == null) Colours.Red else Colours.Text3)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    T(rs(b.ordersValue), weight = FontWeight.Bold, numbers = true, oneLine = true)
                                    T(stringResource(R.string.m_sale_orders), size = 11.sp, weight = FontWeight.SemiBold, colour = Colours.Text3, oneLine = true)
                                }
                            }
                            Shares(b.done, b.planned, b.productive, b.visits)
                        }
                    }
                }
                val why = o.reasons.filter { it.count > 0 }
                if (why.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.tv_why))
                    val most = why.maxOf { it.count }
                    BoxCol(gap = 10) {
                        why.forEach { r ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Tl(reasonWord(r.reason), if (r.count == 1) stringResource(R.string.tv_visit_1) else stringResource(R.string.tv_visits_n, r.count))
                                Bar(r.count * 100 / most)
                            }
                        }
                    }
                }
                if (v.shop.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.tv_shop))
                    v.shop.forEach { s ->
                        PersonRow(s.name, listOf(jobWord(s.job) + (if (s.bills > 0) " · " + (if (s.bills == 1) stringResource(R.string.tv_bill_1) else stringResource(R.string.tv_bills_n, s.bills)) + " " + rs(s.billsValue) else "")), { person = s.id }) { MarkBadge(s.today) }
                    }
                }
            }
        }
        val s = o?.staff?.firstOrNull { it.id == person }
        if (s != null) { BackHandler { person = null }; Dim({ person = null }) { PersonSheet(s, per, hi) { person = null } } }
    }
}

/** The four figures at the top, two and two. */
@Composable
private fun Figures(v: TeamMaths.Overview, per: TeamMaths.Per) {
    val ofPlan = TeamMaths.share(BigDecimal(v.done), BigDecimal(v.planned)); val good = TeamMaths.share(BigDecimal(v.withOrder), BigDecimal(v.visits))
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Figure(stringResource(R.string.m_sale_orders), rs(v.sold), if (v.hit != null) stringResource(R.string.tv_hit, v.hit, rs(v.goal)) else ordersWord(v.orders), v.hit)
        Figure(stringResource(R.string.tv_collected), rs(v.collected), stringResource(R.string.tv_by_team), null)
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Figure(stringResource(R.string.tv_done), stringResource(R.string.tm_of, v.done.toString(), v.planned.toString()), if (ofPlan == null) stringResource(R.string.tm_none_yet) else stringResource(R.string.tv_of_plan, ofPlan), ofPlan)
        Figure(stringResource(R.string.tv_with_order), stringResource(R.string.tm_of, v.withOrder.toString(), v.visits.toString()), if (good == null) stringResource(R.string.tm_none_yet) else stringResource(R.string.tv_brought, good), good)
    }
}
@Composable
private fun RowScope.Figure(label: String, value: String, sub: String, pct: Int?) {
    val shape = RoundedCornerShape(Size.Radius)
    Column(Modifier.weight(1f).fillMaxHeight().background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T(label, size = 12.sp, colour = Colours.Text3)
        T(value, size = if (value.length > 11) 15.sp else 18.sp, weight = FontWeight.Bold, numbers = true)
        if (pct != null) Bar(pct)
        T(sub, size = 12.sp, colour = Colours.Text3)
    }
}

@Composable
private fun Shares(done: Int, planned: Int, good: Int, visits: Int) {
    ShareRow(stringResource(R.string.tv_done), done, planned, TeamMaths.LOW_DONE)
    ShareRow(stringResource(R.string.tv_with_order), good, visits, TeamMaths.LOW_ORDER)
}

@Composable
private fun SalesmanCard(s: OverviewStaff, beats: List<BeatRow>, per: TeamMaths.Per, behindUnder: Double, onTap: () -> Unit) = CardBtn(onTap) {
    val on = beats.filter { it.staffId == s.id }.joinToString(", ") { it.name }
    Who(s.name, if (s.leftOn != null) stringResource(R.string.tv_left) else on.ifBlank { stringResource(R.string.tv_no_beat) }) { MarkBadge(s.today) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        s.achievedPct?.let { Ring(it, it < behindUnder) }
        Column(Modifier.weight(1f)) {
            T(stringResource(if (per == TeamMaths.Per.Last) R.string.tv_sales_last else R.string.tv_sales_month), size = 12.sp, colour = Colours.Text3)
            T(rs(s.achieved), size = 19.sp, weight = FontWeight.Bold, numbers = true, oneLine = true)
            T(if (TeamMaths.num(s.target).signum() > 0) stringResource(R.string.tv_of_target, rs(s.target)) else stringResource(R.string.tv_no_target), size = 12.sp, colour = Colours.Text3)
        }
    }
    Shares(s.plannedDone, s.planned, s.productive, s.visits)
    Tl(stringResource(R.string.tv_collected), rs(s.collected), Colours.Green)
}

/** One person in the chosen period (O.person). */
@Composable
private fun PersonSheet(s: OverviewStaff, per: TeamMaths.Per, hi: Boolean, onClose: () -> Unit) = Sheet("") {
    Who(s.name, jobWord(s.job) + " · " + perName(per)) { MarkBadge(s.today) }
    BoxCol {
        val field = TeamMaths.isField(s)
        val target = if (TeamMaths.num(s.target).signum() > 0) stringResource(R.string.tm_of, rs(s.achieved), rs(s.target)) else stringResource(R.string.tv_no_target)
        if (field) {
            Tl(stringResource(R.string.tv_started), SmMaths.clock(s.startedAt, hi).ifBlank { "—" } + (if (s.endedAt != null) " – " + SmMaths.clock(s.endedAt, hi) else ""))
            Tl(stringResource(R.string.tv_done), stringResource(R.string.tm_of, s.plannedDone.toString(), s.planned.toString()))
            Tl(stringResource(R.string.tv_met), s.visits.toString())
            Tl(stringResource(R.string.tv_with_order), s.productive.toString() + (s.strike?.let { " ($it%)" } ?: ""))
            Tl(stringResource(R.string.m_sale_orders), rs(s.ordersValue))
        }
        if (s.bills > 0 || !field) Tl(stringResource(R.string.tv_bills_made), s.bills.toString() + " · " + rs(s.billsValue))
        Tl(stringResource(R.string.tv_collected), rs(s.collected), Colours.Green)
        Tl2(stringResource(if (per == TeamMaths.Per.Last) R.string.tv_target_last else R.string.tv_target), target)
    }
    Btn(stringResource(R.string.close), onClose, Modifier.fillMaxWidth(), Kind.Line)
}

/** Customers nobody will visit: on no beat (looseNote). */
@Composable
internal fun LooseNotice(parties: List<PartyFull>, beats: List<BeatRow>, onAdd: () -> Unit) {
    val l = remember(parties, beats) { TeamMaths.loose(parties, beats) }
    if (l.isEmpty()) return
    Notice(Icons.User, if (l.size == 1) stringResource(R.string.bt_loose_1) else stringResource(R.string.bt_loose_n, l.size), l.take(3).joinToString(", ") { it.name } + (if (l.size > 3) "…" else ""), stringResource(R.string.bt_add), onAdd)
}

/** One beat's customers, the longest wait first (V.beat). */
@Composable
fun BeatScreen(api: Api, id: String, name: String, per: TeamMaths.Per, version: Int, onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onEdit: () -> Unit) {
    val hi = hindi()
    val (from, to) = TeamMaths.range(per, Format.todayIso())
    val data = load(version = version) { api.teamOverview(from, to) }
    val b = data.data?.beats?.firstOrNull { it.id == id }
    val can = LocalCan.current
    Frame(b?.name ?: name, b?.let { it.staffName.ifBlank { stringResource(R.string.bt_nobody) } + " · " + daysWord(it.days) }, onBack, foot = if (b == null || !can("team.view")) null else ({ Btn(stringResource(R.string.bt_edit), onEdit, Modifier.weight(1f), Kind.Soft, Icons.Edit) })) {
        if (b == null) { if (data.data == null) Waiting(data) else T(stringResource(R.string.bt_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                BoxCol(gap = 10) {
                    Tl(stringResource(R.string.m_sale_orders) + ", " + perName(per), rs(b.ordersValue))
                    Shares(b.done, b.planned, b.productive, b.visits)
                }
            }
            item { SectionTitle(customersWord(b.customers.size) + " · " + stringResource(R.string.bt_longest)) }
            items(TeamMaths.waiting(b), key = { it.id }) { c ->
                ListRow(c.name, c.lastVisit?.let { stringResource(R.string.bt_last, Format.date(TeamMaths.day(it), hi)) } ?: stringResource(R.string.bt_never), { onParty(c.id, c.name) }) {
                    T(if (c.lastVisit == null) "—" else rs(c.ordersValue), weight = FontWeight.Bold, numbers = true, oneLine = true)
                    T(if (c.reason.isNotBlank()) reasonWord(c.reason) else if (c.lastVisit == null) "" else stringResource(R.string.m_sale_orders), size = 12.sp, colour = Colours.Text3, align = TextAlign.End)
                }
            }
        }
    }
}
