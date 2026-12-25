package billingo.app.ui.team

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BeatRow
import billingo.app.data.BeatShift
import billingo.app.data.OverviewStaff
import billingo.app.data.PartyFull
import billingo.app.data.Route
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.money.FormBox
import billingo.app.ui.money.hindi
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ButtonRow
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Due
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.Loaded
import billingo.app.ui.parts.T
import billingo.app.ui.parts.Tabs
import billingo.app.ui.parts.load
import billingo.app.ui.reports.Card
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Line
import billingo.app.ui.salesman.Search
import billingo.app.ui.salesman.SmMaths
import billingo.app.ui.salesman.customersWord
import billingo.app.ui.salesman.daysWord
import billingo.app.ui.salesman.map
import billingo.app.ui.salesman.reasonWord
import billingo.app.ui.theme.Colours
import java.util.Calendar
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/* Beat Setup (step 8.10b, design V.beats, V.beatf, V.addl): who goes where, on which days, and the salesmen's requests. */

@Composable
fun BeatSetupScreen(api: Api, version: Int, onBack: () -> Unit, onBeat: (BeatRow) -> Unit, onAddLoose: () -> Unit, onChanged: () -> Unit, start: Int = 0, onNew: () -> Unit) {
    val hi = hindi()
    val today = Format.todayIso()
    val (from, to) = TeamMaths.range(TeamMaths.Per.Month, today)
    val data = load(version = version) { api.teamOverview(from, to) }
    val shifts = load(version = version) { api.shifts() }
    val parties = load(version = version) { api.partiesFull() }
    var tab by rememberSaveable { mutableIntStateOf(start) }
    var day by rememberSaveable { mutableIntStateOf(SmMaths.weekday(today)) }
    var reject by remember { mutableStateOf<BeatShift?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var askAll by rememberSaveable { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    val waiting = TeamMaths.oldestFirst(shifts.data.orEmpty())
    val waits = waiting.size
    // one after the other, the oldest first; it stops at the first one the server refuses and says how many went through
    fun approveAll() {
        if (all) return
        all = true
        scope.launch {
            var done = 0
            try { for (r in waiting) { api.approveShift(r.id); done++ }; say(ctx, ctx.getString(R.string.bt_all_done, done)) }
            catch (e: ApiError) { say(ctx, (if (done > 0) ctx.getString(R.string.bt_all_done, done) + " " else "") + why(ctx, e)) }
            finally { all = false; onChanged() }
        }
    }
    val beats = data.data?.beats
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_beat_setup), stringResource(R.string.bt_sub), onBack, foot = if (tab != 0) null else ({ Btn(stringResource(R.string.bt_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus) })) {
            Column(Modifier.fillMaxSize().clearOfBar(tab != 0).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tabs(listOf(stringResource(R.string.bt_beats, beats?.size ?: 0), stringResource(R.string.bt_the_week), stringResource(R.string.bt_requests, waits)), tab) { tab = it }
                if (tab == 2) { Requests(api, shifts, hi, all, { askAll = true }, { reject = it }, onChanged); return@Column }
                if (beats == null) { Waiting(data); return@Column }
                if (tab == 0) {
                    if (waits > 0) Notice(Icons.Clock, if (waits == 1) stringResource(R.string.bt_wait_1) else stringResource(R.string.bt_wait_n, waits), stringResource(R.string.bt_to_move), stringResource(R.string.rq_see)) { tab = 2 }
                    LooseNotice(parties.data.orEmpty(), beats, onAddLoose)
                    if (beats.isEmpty()) EmptyState(Icons.Route, stringResource(R.string.bt_none), stringResource(R.string.bt_none_sub), stringResource(R.string.bt_new), onNew)
                    beats.forEach { b ->
                        CardBtn({ onBeat(b) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    T(b.name, weight = FontWeight.SemiBold, oneLine = true)
                                    T(b.staffName.ifBlank { stringResource(R.string.bt_nobody) } + " · " + customersWord(b.customers.size), size = 12.sp, colour = if (b.staffId == null) Colours.Red else Colours.Text3)
                                }
                                Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp))
                            }
                            DayChips(b.days)
                        }
                    }
                } else {
                    DayChips(listOf(day)) { day = it }
                    val l = beats.filter { day in it.days }
                    if (l.isEmpty()) EmptyState(Icons.Calendar, stringResource(R.string.bt_no_day), stringResource(R.string.bt_no_day_sub), null, null)
                    l.forEach { b ->
                        PersonRow(b.staffName.ifBlank { stringResource(R.string.bt_nobody_yet) }, listOf(b.name), { onBeat(b) }) {
                            T(b.customers.size.toString(), weight = FontWeight.Bold, numbers = true)
                            T(stringResource(R.string.bt_customers), size = 12.sp, colour = Colours.Text3, oneLine = true)
                        }
                    }
                }
            }
        }
        if (askAll) {
            BackHandler { askAll = false }
            Dim({ askAll = false }, centre = true) {
                ConfirmBox(stringResource(R.string.bt_all_q, waits), stringResource(R.string.bt_req_hint), stringResource(R.string.keep), stringResource(R.string.bt_all), { askAll = false }, { askAll = false; approveAll() }, danger = false)
            }
        }
        reject?.let { r -> RejectShift(api, r, { reject = null }, onChanged) }
    }
}

@Composable
private fun Requests(api: Api, l: Loaded<List<BeatShift>>, hi: Boolean, all: Boolean, onAll: () -> Unit, onReject: (BeatShift) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    val rows = l.data
    if (rows == null) { Waiting(l); return }
    val waits = TeamMaths.oldestFirst(rows)
    if (waits.size > 1) Btn(stringResource(R.string.bt_all), onAll, Modifier.fillMaxWidth(), Kind.Soft, Icons.Check, busy = all)
    if (rows.isEmpty()) EmptyState(Icons.Check, stringResource(R.string.bt_no_req), stringResource(R.string.bt_no_req_sub), null, null)
    rows.forEach { r ->
        BoxCol(gap = 8) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T(r.party.name, weight = FontWeight.SemiBold, oneLine = true)
                    T(listOf(r.by, Format.date(r.date, hi)).filter { it.isNotBlank() }.joinToString(" | "), size = 12.sp, colour = Colours.Text3)
                }
                when (r.status) {
                    "pending" -> Badge(stringResource(R.string.bt_waiting), BadgeKind.Credit)
                    "approved" -> Badge(stringResource(R.string.rq_approved), BadgeKind.Paid)
                    else -> Badge(stringResource(R.string.rq_rejected), BadgeKind.Due)
                }
            }
            Tl2(stringResource(R.string.bt_from), r.from.name + " · " + daysWord(r.from.days))
            Tl2(stringResource(R.string.bt_to), r.to.name + " · " + daysWord(r.to.days))
            Tl2(stringResource(R.string.rq_reason), reasonWord(r.reason))
            if (r.note.isNotBlank()) T(r.note, size = 12.sp, colour = Colours.Text3)
            if (r.status == "pending") {
                if (TeamMaths.num(r.balance).signum() > 0) Tl(stringResource(R.string.bt_dues), "↓ " + rs(r.balance), Colours.Green)
                ButtonRow {
                    Btn(stringResource(R.string.rq_reject), { onReject(r) }, Modifier.weight(1f), Kind.Line, Icons.Close)
                    Btn(stringResource(R.string.rq_approve), { if (!all) g.run { api.approveShift(r.id); say(ctx, ctx.getString(R.string.bt_ok_done, r.party.name, r.to.name)); onChanged() } }, Modifier.weight(1f), Kind.Green, Icons.Check)
                }
            } else if (r.status == "approved" && r.startsOn != null) Tl(stringResource(R.string.bt_starts), Format.date(r.startsOn, hi))
            else if (r.decideNote.isNotBlank()) Tl2(stringResource(R.string.bt_answer), r.decideNote)
        }
    }
    Hint(stringResource(R.string.bt_req_hint))
}

@Composable
private fun RejectShift(api: Api, r: BeatShift, onClose: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var note by rememberSaveable { mutableStateOf("") }
    FormBox(
        stringResource(R.string.bt_no_q), stringResource(R.string.bt_stays, r.party.name, r.from.name), stringResource(R.string.keep), stringResource(R.string.rq_reject), onClose,
        { g.run { api.rejectShift(r.id, note.trim()); say(ctx, ctx.getString(R.string.bt_no_done)); onClose(); onChanged() } }, g.busy, danger = true,
    ) { Field(stringResource(R.string.rq_why), note, { note = it.take(200) }) }
}

/** Sunil Yadav (Field Salesman) */
@Composable
private fun withJob(s: OverviewStaff) = jobWord(s.job).let { if (it.isBlank()) s.name else s.name + " (" + it + ")" }

/** New Beat / Edit Beat. */
@Composable
fun BeatFormScreen(api: Api, id: String?, onBack: () -> Unit, onRemoved: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val (from, to) = TeamMaths.range(TeamMaths.Per.Month, Format.todayIso())
    val data = load { api.teamOverview(from, to) }
    val parties = load { api.partiesFull() }
    val g = rememberGuard()
    var name by remember { mutableStateOf("") }
    var staff by remember { mutableStateOf<String?>(null) }
    var days by remember { mutableStateOf(setOf<Int>()) }
    var chosen by remember { mutableStateOf(listOf<String>()) }
    var ready by remember { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf("") }
    val o = data.data
    val b = o?.beats?.firstOrNull { it.id == id }
    val people = o?.staff.orEmpty().filter { it.leftOn == null }
    LaunchedEffect(o) {
        if (o != null && !ready) {
            if (b != null) { name = b.name; staff = b.staffId; days = b.days.toSet(); chosen = b.customers.map { it.id } } else staff = people.firstOrNull { it.role == "field_salesman" }?.id
            ready = true
        }
    }
    fun save() {
        err = when (TeamMaths.beatProblem(name, days, chosen.toSet())) {
            TeamMaths.BeatProblem.Name -> ctx.getString(R.string.bt_e_name)
            TeamMaths.BeatProblem.Days -> ctx.getString(R.string.bt_e_days)
            TeamMaths.BeatProblem.Customers -> ctx.getString(R.string.bt_e_customers)
            null -> null
        }
        if (err == null) g.run { api.saveBeat(beatBody(name.trim(), staff, days, chosen), id); say(ctx, ctx.getString(R.string.sl_saved_t, name.trim())); onSaved() }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(if (id == null) R.string.bt_new else R.string.bt_edit), stringResource(R.string.bt_from_today), onBack, foot = if (!ready) null else ({ Btn(stringResource(R.string.bt_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })) {
            val all = parties.data
            if (!ready || o == null) { Waiting(data); return@Frame }
            if (all == null) { Waiting(parties); return@Frame }
            if (id != null && b == null) { T(stringResource(R.string.bt_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            val t = q.trim().lowercase()
            // a customer already on the beat always shows, even one that isn't in the list any more
            val shown = all.filter { it.kind != "supplier" && (t.isEmpty() || it.name.lowercase().contains(t) || it.phone.contains(t) || it.billing?.city.orEmpty().lowercase().contains(t)) }.sortedBy { it.name.lowercase() }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                item {
                    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field(stringResource(R.string.bt_name), name, { name = it.take(80); err = null }, placeholder = "Station Road")
                        ChoiceField(stringResource(R.string.bt_salesman), people.firstOrNull { it.id == staff }?.let { withJob(it) } ?: stringResource(R.string.bt_nobody_yet)) { sheet = "who" }
                        Lab(stringResource(R.string.bt_days))
                        DayChips(days) { d -> days = if (d in days) days - d else days + d; err = null }
                        Err(err)
                        Field(stringResource(R.string.bt_chosen, chosen.size), q, { q = it }, placeholder = stringResource(R.string.bt_find), leading = Icons.Search)
                    }
                }
                items(shown, key = { it.id }) { p -> PickRow(p, p.id in chosen) { chosen = if (p.id in chosen) chosen - p.id else chosen + p.id; err = null } }
                if (id != null) item { Btn(stringResource(R.string.bt_remove), { sheet = "remove" }, Modifier.padding(top = 12.dp).fillMaxWidth(), Kind.Delete, Icons.Trash) }
            }
        }
        if (sheet == "who") {
            BackHandler { sheet = "" }
            ChoiceSheet(stringResource(R.string.bt_salesman), listOf(stringResource(R.string.bt_nobody_yet)) + people.map { withJob(it) }, people.indexOfFirst { it.id == staff } + 1, { sheet = "" }) { staff = people.getOrNull(it - 1)?.id; sheet = "" }
        }
        if (sheet == "remove" && id != null) {
            BackHandler { sheet = "" }
            Dim({ sheet = "" }, centre = true, canClose = !g.busy) {
                ConfirmBox(stringResource(R.string.stf_remove_q, b?.name.orEmpty()), stringResource(R.string.bt_remove_t), stringResource(R.string.keep), stringResource(R.string.bt_remove_a), { sheet = "" }, { g.run { api.removeBeat(id); say(ctx, ctx.getString(R.string.stf_removed, b?.name.orEmpty())); sheet = ""; onRemoved() } })
            }
        }
    }
}

private fun beatBody(name: String, staff: String?, days: Collection<Int>, parties: List<String>) = buildJsonObject {
    put("name", name); put("staffId", staff?.let(::JsonPrimitive) ?: JsonNull)
    put("days", JsonArray(days.map { JsonPrimitive(it) })); put("partyIds", JsonArray(parties.distinct().map { JsonPrimitive(it) }))
}

/** A customer with a tick box, on the white list of the form. */
@Composable
private fun PickRow(p: PartyFull, on: Boolean, onTap: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).background(Colours.Card).border(0.5.dp, Colours.Border).clickable(role = Role.Checkbox, onClick = onTap).semantics { selected = on }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val shape = RoundedCornerShape(5.dp)
        Box(Modifier.size(22.dp).background(if (on) Colours.Blue else Colours.Card, shape).border(if (on) 0.dp else 2.dp, Colours.Text3, shape), contentAlignment = Alignment.Center) {
            if (on) Icon(Icons.Check, contentDescription = null, tint = Colours.OnColour, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f)) {
            T(p.name, weight = FontWeight.SemiBold, oneLine = true)
            p.billing?.city?.takeIf { it.isNotBlank() }?.let { T(it, size = 12.sp, colour = Colours.Text3, oneLine = true) }
        }
    }

/** Customers on no beat, put on one of the beats. */
@Composable
fun AddToBeatScreen(api: Api, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val (from, to) = TeamMaths.range(TeamMaths.Per.Month, Format.todayIso())
    val data = load { api.teamOverview(from, to) }
    val parties = load { api.partiesFull() }
    val g = rememberGuard()
    val beats = data.data?.beats.orEmpty()
    var pick by rememberSaveable { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf(listOf<String>()) }
    var err by remember { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }
    val beat = beats.firstOrNull { it.id == pick } ?: beats.singleOrNull()
    fun save() {
        err = if (beat == null) ctx.getString(R.string.bt_e_beat) else if (chosen.isEmpty()) ctx.getString(R.string.bt_e_customers) else null
        if (beat != null && err == null) g.run { api.saveBeat(beatBody(beat.name, beat.staffId, beat.days, beat.customers.map { it.id } + chosen), beat.id); say(ctx, ctx.getString(R.string.bt_added, chosen.size, beat.name)); onSaved() }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.bt_add_t), stringResource(R.string.bt_add_sub), onBack, foot = { Btn(stringResource(R.string.bt_add_a), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) }) {
            if (data.data == null) { Waiting(data); return@Frame }
            val all = parties.data
            if (all == null) { Waiting(parties); return@Frame }
            val loose = remember(all, beats) { TeamMaths.loose(all, beats) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                item {
                    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChoiceField(stringResource(R.string.bt_beat), beat?.let { it.name + " · " + daysWord(it.days) } ?: stringResource(R.string.bt_choose)) { open = true }
                        Err(err)
                        Lab(stringResource(R.string.bt_chosen, chosen.size))
                    }
                }
                items(loose, key = { it.id }) { p -> PickRow(p, p.id in chosen) { chosen = if (p.id in chosen) chosen - p.id else chosen + p.id; err = null } }
            }
        }
        if (open) { BackHandler { open = false }; ChoiceSheet(stringResource(R.string.bt_beat), beats.map { it.name + " · " + daysWord(it.days) }, beats.indexOf(beat), { open = false }) { pick = beats[it].id; err = null; open = false } }
    }
}
