package billingo.app.ui.team

import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.AttendanceRow
import billingo.app.data.PayrollRow
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.docs.modeName
import billingo.app.ui.money.AmountKeys
import billingo.app.ui.money.GuardSheet
import billingo.app.ui.money.OnceKey
import billingo.app.ui.money.Two
import billingo.app.ui.money.hindi
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.Loaded
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.T
import billingo.app.ui.parts.Tabs
import billingo.app.ui.parts.fill
import billingo.app.ui.parts.ink
import billingo.app.ui.parts.load
import billingo.app.ui.reports.Card
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.sale.SaleMaths.plain
import billingo.app.ui.salesman.SmMaths
import billingo.app.ui.salesman.map
import billingo.app.ui.salesman.shortDay
import billingo.app.ui.start.role
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.RoundingMode
import java.util.Calendar
import java.util.Locale
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Payroll (step 8.10b, design V.payr, V.sal, V.paysal, V.adv, V.staff, V.cal): the owner's own page.
 * The server works out each salary from the attendance; what is paid is saved as an expense under
 * Salary & Wages, so it also comes out of the cash or bank book.
 */

private val MODES = listOf("Cash", "UPI", "Bank transfer", "Card")

@Composable
private fun cutText(r: PayrollRow): String {
    val half = if (r.half == 1) stringResource(R.string.py_half_1) else stringResource(R.string.py_half_n, r.half)
    val parts = listOfNotNull(if (r.absent > 0) stringResource(R.string.py_absent_n, r.absent) else null, if (r.half > 0) half else null)
    return if (parts.isNotEmpty()) parts.joinToString(", ") else if (r.onRoll < r.days) stringResource(R.string.py_days_n, r.onRoll) else stringResource(R.string.py_full)
}
@Composable
private fun workOf(r: PayrollRow) = if (r.job.isNotBlank()) jobWord(r.job) else r.role?.let { role(it) } ?: ""

@Composable
fun PayrollScreen(
    api: Api, day: String?, version: Int, onBack: () -> Unit, onPerson: (id: String, month: String) -> Unit, onMonth: (id: String, month: String) -> Unit, onChanged: () -> Unit, onAdd: () -> Unit,
) {
    val hi = hindi()
    val today = Format.todayIso(); val now = today.take(7)
    var tab by rememberSaveable { mutableIntStateOf(if (day != null) 1 else 0) }
    var month by rememberSaveable { mutableStateOf(now) }
    var date by rememberSaveable { mutableStateOf(day ?: today) }
    Frame(stringResource(R.string.m_payroll), stringResource(R.string.py_only_you), onBack, foot = { Btn(stringResource(R.string.py_add_staff), onAdd, Modifier.weight(1f), Kind.Blue, Icons.Plus) }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tabs(listOf(stringResource(R.string.py_salary), stringResource(R.string.py_attendance)), tab) { tab = it }
            if (tab == 0) {
                StepBar(monthName(month, hi), { month = TeamMaths.addMonths(month, -1) }, if (month < now) ({ month = TeamMaths.addMonths(month, 1) }) else null)
                Salaries(load(month, version = version) { api.payroll(month) }) { onPerson(it, month) }
            } else {
                StepBar(shortDay(SmMaths.weekday(date)) + ", " + Format.date(date, hi), { date = TeamMaths.addDays(date, -1) }, if (date < today) ({ date = TeamMaths.addDays(date, 1) }) else null)
                Attendance(api, load(date, version = version) { api.attendance(date) }, date, hi, { onMonth(it, date.take(7)) }, onChanged)
            }
        }
    }
}

@Composable
private fun Salaries(l: Loaded<List<PayrollRow>>, onPerson: (String) -> Unit) {
    val rows = l.data
    if (rows == null) { Waiting(l); return }
    if (rows.isEmpty()) { EmptyState(Icons.Wallet, stringResource(R.string.py_none), stringResource(R.string.py_none_sub), null, null); return }
    val m = TeamMaths.month(rows)
    NavyCard(stringResource(R.string.py_left), rs(m.left)) {
        Bar(m.part, navy = true)
        T(if (m.of == 0) stringResource(R.string.py_no_due) else stringResource(R.string.py_paid_of, m.paid, m.of) + " · " + rs(m.given), size = 13.sp, colour = Colours.Selected)
        if (m.cut.signum() > 0) T(stringResource(R.string.py_after_cut, rs(m.cut)), size = 13.sp, colour = Colours.Selected)
    }
    rows.forEach { r ->
        val cut = TeamMaths.cut(r)
        PersonRow(r.name, listOf(listOf(workOf(r), cutText(r)).filter { it.isNotBlank() }.joinToString(" · ")), { onPerson(r.id) }, if (cut.signum() > 0) stringResource(R.string.py_cut, rs(cut)) else null) {
            if (r.paid == null && TeamMaths.num(r.salary).signum() == 0) { if (r.leftOn == null) Badge(stringResource(R.string.py_set), BadgeKind.Credit) else Badge(stringResource(R.string.stf_st_removed), BadgeKind.Grey) }
            else {
                T(rs(TeamMaths.net(r)), weight = FontWeight.Bold, numbers = true, oneLine = true)
                if (r.paid != null) Badge(stringResource(R.string.py_paid), BadgeKind.Paid)
                else if (TeamMaths.due(r)) T(stringResource(R.string.py_to_give), size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Red, oneLine = true)
            }
        }
    }
    Hint(stringResource(R.string.py_hint))
}

@Composable
private fun Attendance(api: Api, l: Loaded<List<AttendanceRow>>, date: String, hi: Boolean, onMonth: (String) -> Unit, onChanged: () -> Unit) {
    val rows = l.data
    if (rows == null) { Waiting(l); return }
    if (rows.isEmpty()) { EmptyState(Icons.Calendar, stringResource(R.string.py_none), stringResource(R.string.py_none_sub), null, null); return }
    val g = rememberGuard()
    val tally = TeamMaths.MARKS.map { k -> rows.count { it.mark == k } to stringResource(markLook(k).word) }.filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }
    T(tally.ifEmpty { stringResource(R.string.py_nobody_marked) }, size = 13.sp, colour = Colours.Text2)
    rows.forEach { r ->
        BoxCol(gap = 8) {
            val sub = if (r.locked) stringResource(R.string.py_locked) else if (r.startedAt != null) stringResource(R.string.py_started, SmMaths.clock(r.startedAt, hi)) else ""
            Who(r.name, listOf(jobWord(r.job), sub).filter { it.isNotBlank() }.joinToString(" · ")) { IconBtn(Icons.Calendar, stringResource(R.string.py_month_of, r.name), { onMonth(r.staffId) }, tint = Colours.Blue) }
            // the same mark again clears the day
            MarkButtons(r.mark, r.locked) { k -> g.run { api.mark(r.staffId, date, if (r.mark == k) null else k); l.reload(); onChanged() } }
        }
    }
    Hint(stringResource(R.string.py_att_hint))
}

/** One person's salary for a month: how it was worked out, the advances, and what can be done. */
@Composable
fun SalaryScreen(
    api: Api, staffId: String, month: String, version: Int, onBack: () -> Unit, onEdit: () -> Unit, onAdvance: (name: String) -> Unit, onAttendance: () -> Unit, onPay: () -> Unit, onChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    val hi = hindi()
    val list = load(version = version) { api.payroll(month) }
    val r = list.data?.firstOrNull { it.id == staffId }
    val g = rememberGuard()
    /** "salary", or an advance's id */
    var ask by rememberSaveable { mutableStateOf("") }
    var doing by rememberSaveable { mutableStateOf("") }
    val none = r != null && TeamMaths.num(r.salary).signum() == 0
    val foot: (@Composable RowScope.() -> Unit)? = when {
        r == null || r.paid != null -> null
        none -> ({ Btn(stringResource(R.string.py_set), onEdit, Modifier.weight(1f), Kind.Blue, Icons.Edit) })
        TeamMaths.due(r) -> ({ Btn(stringResource(R.string.py_pay), onPay, Modifier.weight(1f), Kind.Blue, Icons.Rupee) })
        else -> null
    }
    Box(Modifier.fillMaxSize()) {
        Frame(r?.name ?: "…", listOfNotNull(r?.let { workOf(it) }?.takeIf { it.isNotBlank() }, monthName(month, hi)).joinToString(" · "), onBack, foot = foot) {
            if (r == null) { if (list.data == null) Waiting(list) else T(stringResource(R.string.stf_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().clearOfBar(foot == null).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val paid = r.paid; val cut = TeamMaths.cut(r)
                BoxCol {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(if (paid != null) stringResource(R.string.py_paid_on, Format.date(paid.date, hi)) else stringResource(R.string.py_to_give), Modifier.weight(1f), size = 13.sp, colour = Colours.Text2)
                        if (paid != null) Badge(stringResource(R.string.py_paid), BadgeKind.Paid)
                    }
                    T(rs(TeamMaths.net(r)), size = 24.sp, weight = FontWeight.Bold, numbers = true, oneLine = true)
                }
                BoxCol {
                    Tl(stringResource(R.string.py_per_month), if (none) stringResource(R.string.py_not_set) else rs(r.salary))
                    Tl(stringResource(R.string.py_days_paid), stringResource(R.string.tm_of, TeamMaths.days(r.paidDays), r.days.toString()))
                    Tl(stringResource(R.string.py_ahl), "${r.absent} · ${r.half} · ${r.leave}")
                    Tl(stringResource(R.string.py_earned), rs(paid?.earned ?: r.earned))
                    if (paid != null && TeamMaths.num(paid.bonus).signum() > 0) Tl(stringResource(R.string.py_bonus_w), "+ " + rs(paid.bonus))
                    Tl(stringResource(R.string.py_from_adv), if (cut.signum() > 0) "− " + rs(cut) else rs(cut), if (cut.signum() > 0) Colours.Orange else Colours.Text)
                    if (paid != null) Tl(stringResource(R.string.py_mode), modeName(paid.mode))
                    if (paid != null || TeamMaths.num(r.advance) > cut) Tl(stringResource(R.string.py_adv_left), rs(if (paid != null) TeamMaths.num(r.advance) else TeamMaths.num(r.advance) - cut))
                }
                val adv = TeamMaths.open(r)
                if (adv.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.py_advances))
                    Grp {
                        adv.forEachIndexed { k, a ->
                            if (k > 0) Line()
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                    T("↑ " + rs(a.amount) + " · " + modeName(a.mode), weight = FontWeight.SemiBold, numbers = true)
                                    T(Format.date(a.date, hi) + (if (a.note.isNotBlank()) " · " + a.note else ""), size = 12.sp, colour = Colours.Text3)
                                }
                                // not once the month's salary is paid: cancel the salary first
                                if (paid == null) Box(Modifier.heightIn(min = Size.Tap).clickable(role = Role.Button) { ask = a.id }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { T(stringResource(R.string.py_cancel), size = 14.sp, weight = FontWeight.SemiBold, colour = Colours.Red) }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.leftOn == null || !none) Btn(stringResource(R.string.py_edit), onEdit, Modifier.fillMaxWidth(), Kind.Line, Icons.Edit)
                    if (r.leftOn == null) Btn(stringResource(R.string.py_give_adv), { onAdvance(r.name) }, Modifier.fillMaxWidth(), Kind.Line, Icons.Wallet)
                    Btn(stringResource(R.string.py_see_att), onAttendance, Modifier.fillMaxWidth(), Kind.Line, Icons.Calendar)
                    if (paid != null) Btn(stringResource(R.string.py_cancel_this), { ask = "salary" }, Modifier.fillMaxWidth(), Kind.Delete, Icons.Close)
                }
            }
        }
        if (ask.isNotEmpty() && r != null) {
            val salary = ask == "salary"
            val a = r.advances.firstOrNull { it.id == ask }
            val id = if (salary) r.paid?.id else a?.id
            BackHandler { ask = "" }
            Dim({ ask = "" }, centre = true, canClose = !g.busy) {
                ConfirmBox(
                    stringResource(if (salary) R.string.py_cx_salary_q else R.string.py_cx_adv_q), r.name + " · " + (if (salary) monthName(month, hi) else rs(a?.amount)) + "\n" + stringResource(R.string.py_cx_t),
                    stringResource(R.string.keep), stringResource(if (salary) R.string.py_cx_salary else R.string.py_cx_adv), { ask = "" },
                    { if (id != null) { doing = ask; ask = ""; g.run { pass -> api.cancelTeamPayment(id, pass); say(ctx, ctx.getString(if (salary) R.string.py_cx_salary_done else R.string.py_cx_adv_done)); onChanged() } } },
                )
            }
        }
        GuardSheet(g, stringResource(if (doing == "salary") R.string.py_cx_salary_q else R.string.py_cx_adv_q), stringResource(R.string.pc_cancel_text))
    }
}

/** Paid By and the date, side by side. */
@Composable
private fun HowPaid(mode: Int, onMode: () -> Unit, date: String, hi: Boolean, onDate: (String) -> Unit) = Two(
    { ChoiceField(stringResource(R.string.py_mode), modeName(MODES[mode]), onMode) },
    { DateField(stringResource(R.string.sl_date), date, hi, last = Format.todayIso(), onDate = onDate) },
)
@Composable
private fun ModeSheet(mode: Int, onClose: () -> Unit, onPick: (Int) -> Unit) { BackHandler { onClose() }; ChoiceSheet(stringResource(R.string.py_mode), MODES.map { modeName(it) }, mode, onClose, onPick) }

/** Pay Salary: what was earned, a bonus, the advance cut, and how it was given. */
@Composable
fun PaySalaryScreen(api: Api, staffId: String, month: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val list = load { api.payroll(month) }
    val r = list.data?.firstOrNull { it.id == staffId }
    val g = rememberGuard()
    val once = remember { OnceKey() }
    var bonus by rememberSaveable { mutableStateOf("") }
    var cut by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var date by rememberSaveable { mutableStateOf(Format.todayIso()) }
    var note by rememberSaveable { mutableStateOf("") }
    var pick by rememberSaveable { mutableStateOf(false) }
    var err by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(r != null) { if (r != null && cut == null) cut = TeamMaths.cut(r).let { if (it.signum() > 0) SaleMaths.plain(it) else "" } }
    val net = TeamMaths.toPay(r?.earned ?: "0", bonus, cut.orEmpty())
    val left = TeamMaths.num(r?.advance)
    fun save() {
        err = if (net.signum() < 0) ctx.getString(R.string.py_too_much) else if (TeamMaths.num(cut) > left) ctx.getString(R.string.py_only_left, rs(left)) else null
        if (err != null || r == null) return
        val body = buildJsonObject {
            put("staffId", staffId); put("month", month); put("bonus", bonus); put("advanceCut", cut.orEmpty()); put("net", net.setScale(2, RoundingMode.HALF_UP).toPlainString())
            put("mode", MODES[mode]); put("date", date); put("note", note.trim())
        }
        g.run { api.paySalary(body, once.of(body.toString())); say(ctx, ctx.getString(R.string.py_pay_done, r.name, monthName(month, hi))); onSaved() }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(r?.let { stringResource(R.string.py_pay_t, it.name) } ?: stringResource(R.string.py_pay), r?.let { monthName(month, hi) + " · " + stringResource(R.string.py_of_days, TeamMaths.days(it.paidDays), it.days) }, onBack, foot = if (r == null) null else ({ Btn(stringResource(R.string.py_pay), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })) {
            if (r == null) { Waiting(list); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NavyCard(stringResource(R.string.py_now), rs(net))
                BoxCol { Tl(stringResource(R.string.py_for_days, TeamMaths.days(r.paidDays)), rs(r.earned)) }
                Field(stringResource(R.string.py_bonus), bonus, { bonus = amount(it); err = null }, prefix = "₹", placeholder = "0", keyboard = AmountKeys)
                Field(stringResource(R.string.py_cut_adv) + (if (left.signum() > 0) stringResource(R.string.py_cut_left, rs(left)) else ""), cut.orEmpty(), { cut = amount(it); err = null }, prefix = "₹", placeholder = "0", keyboard = AmountKeys, readOnly = left.signum() == 0)
                HowPaid(mode, { pick = true }, date, hi) { date = it }
                Field(stringResource(R.string.so_note), note, { note = it.take(200) })
                Err(err)
                Hint(stringResource(R.string.py_pay_hint))
            }
        }
        if (pick) ModeSheet(mode, { pick = false }) { mode = it; pick = false }
    }
}

@Composable
fun AdvanceScreen(api: Api, staffId: String, name: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val g = rememberGuard()
    val once = remember { OnceKey() }
    var sum by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var date by rememberSaveable { mutableStateOf(Format.todayIso()) }
    var note by rememberSaveable { mutableStateOf("") }
    var pick by rememberSaveable { mutableStateOf(false) }
    var err by rememberSaveable { mutableStateOf<String?>(null) }
    fun save() {
        if (TeamMaths.num(sum).signum() <= 0) { err = ctx.getString(R.string.py_e_amount); return }
        val body = buildJsonObject { put("staffId", staffId); put("amount", sum); put("mode", MODES[mode]); put("date", date); put("note", note.trim()) }
        g.run { api.giveAdvance(body, once.of(body.toString())); say(ctx, ctx.getString(R.string.py_adv_done, rs(sum), name)); onSaved() }
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.py_give_adv), name, onBack, foot = { Btn(stringResource(R.string.py_save_adv), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) }) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(stringResource(R.string.py_amount), sum, { sum = amount(it); err = null }, prefix = "₹", placeholder = "0", keyboard = AmountKeys)
                HowPaid(mode, { pick = true }, date, hi) { date = it }
                Field(stringResource(R.string.so_note), note, { note = it.take(200) })
                Err(err)
                Hint(stringResource(R.string.py_adv_hint))
            }
        }
        if (pick) ModeSheet(mode, { pick = false }) { mode = it; pick = false }
    }
}

/** Digits and one point, two places. */
private fun amount(s: String): String { val t = s.filter { it.isDigit() || it == '.' }; val k = t.indexOf('.'); return (if (k < 0) t else t.take(k + 1) + t.drop(k + 1).replace(".", "").take(2)).take(13) }

/** Add Staff Without Login ([id] null: a helper or driver), or a person's salary, target and joining day. */
@Composable
fun StaffFormScreen(api: Api, id: String?, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val today = Format.todayIso()
    val list = load(id) { if (id == null) emptyList() else api.payroll(today.take(7)) }
    // someone who left isn't in this month's list: the month before has them
    val old = load(id, list.data != null) { if (id == null || list.data == null || list.data!!.any { it.id == id }) emptyList() else api.payroll(TeamMaths.addMonths(today.take(7), -1)) }
    val r = (list.data.orEmpty() + old.data.orEmpty()).firstOrNull { it.id == id }
    val g = rememberGuard()
    var name by rememberSaveable { mutableStateOf("") }
    var job by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var salary by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var joined by rememberSaveable { mutableStateOf(today) }
    var left by rememberSaveable { mutableStateOf<String?>(null) }
    var ready by rememberSaveable { mutableStateOf(id == null) }
    var err by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(r != null) {
        if (r != null && !ready) {
            fun m(s: String) = TeamMaths.num(s).let { if (it.signum() > 0) SaleMaths.plain(it) else "" }
            name = r.name; job = r.job; phone = r.phone; salary = m(r.salary); target = m(r.target); joined = r.joinedOn; left = r.leftOn; ready = true
        }
    }
    fun save() {
        val last = left
        err = if (name.isBlank()) ctx.getString(R.string.stf_e_name) else if (phone.isNotEmpty() && phone.length != 10) ctx.getString(R.string.py_e_phone) else if (last != null && last < joined) ctx.getString(R.string.py_e_left) else null
        if (err != null) return
        val body = buildJsonObject {
            put("name", name.trim()); put("job", job.trim()); put("phone", phone); put("salary", salary); put("target", target); put("joinedOn", joined); put("leftOn", last?.let(::JsonPrimitive) ?: JsonNull)
        }
        g.run { api.saveStaff(body, id); say(ctx, ctx.getString(R.string.sl_saved_t, name.trim())); onSaved() }
    }
    Frame(if (id == null) stringResource(R.string.py_add_staff) else r?.name ?: "…", stringResource(if (id == null) R.string.py_helper_sub else R.string.py_staff_sub), onBack, foot = if (!ready) null else ({ Btn(stringResource(R.string.py_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })) {
        if (!ready) { if (old.data != null && list.data != null && r == null) T(stringResource(R.string.stf_gone), Modifier.padding(12.dp), colour = Colours.Text2) else Waiting(if (list.data == null) list else old); return@Frame }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (r?.login != true) Field(stringResource(R.string.stf_name), name, { name = it.take(120); err = null })
            if (r?.login != true) Field(stringResource(R.string.py_work), job, { job = it.take(60) }, placeholder = stringResource(R.string.tm_helper))
            Field(stringResource(R.string.py_phone), phone, { phone = it.filter(Char::isDigit).take(10); err = null }, prefix = "+91", keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Field(stringResource(R.string.py_per_month), salary, { salary = amount(it) }, prefix = "₹", placeholder = "0", keyboard = AmountKeys)
            Field(stringResource(R.string.py_target), target, { target = amount(it) }, prefix = "₹", placeholder = "0", keyboard = AmountKeys)
            DateField(stringResource(R.string.py_joined), joined, hi) { joined = it; err = null }
            if (r != null && !r.login) {
                DateField(stringResource(R.string.py_last_day), left, hi, none = stringResource(R.string.py_not_set)) { left = it; err = null }
                if (left != null) LinkButton(stringResource(R.string.py_clear_last), { left = null })
            }
            Err(err)
        }
    }
}

/** One person's month as a calendar; a date opens that day's attendance (V.cal). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceMonthScreen(api: Api, staffId: String, month: String, version: Int, onBack: () -> Unit, onDay: (String) -> Unit) {
    val hi = hindi()
    val today = Format.todayIso()
    val list = load(version = version) { api.attendanceMonth(month) }
    val r = list.data?.firstOrNull { it.staffId == staffId }
    Frame(r?.name ?: "…", stringResource(R.string.py_attendance) + " · " + monthName(month, hi), onBack) {
        if (r == null) { if (list.data == null) Waiting(list) else T(stringResource(R.string.stf_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
        Column(Modifier.fillMaxSize().clearOfBar().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val marks = r.marks.associate { it.date to it.mark }
            val days = TeamMaths.monthDays(month)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { TeamMaths.WEEK.forEach { T(shortDay(it), Modifier.weight(1f), size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Text3, oneLine = true, align = TextAlign.Center) } }
            (List(TeamMaths.lead(month)) { 0 } + (1..days)).chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (week + List(7 - week.size) { 0 }).forEach { n ->
                        val iso = "%s-%02d".format(Locale.ROOT, month, n)
                        val open = n > 0 && iso >= r.joinedOn && iso <= today && (r.leftOn == null || iso <= r.leftOn)
                        val look = marks[iso]?.takeIf { open }?.let(::markLook)
                        val shape = RoundedCornerShape(Size.RadiusSmall)
                        Column(
                            Modifier.weight(1f).heightIn(min = 48.dp).then(if (n == 0) Modifier else Modifier.background(look?.fill ?: if (open) Colours.Card else Colours.LightSlate, shape).border(1.dp, look?.ink ?: Colours.Border, shape))
                                .then(if (open) Modifier.clickable(role = Role.Button) { onDay(iso) } else Modifier).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            if (n > 0) T(n.toString(), size = 13.sp, weight = FontWeight.SemiBold, colour = look?.ink ?: if (open) Colours.Text else Colours.Text3, numbers = true)
                            if (open) T(look?.let { stringResource(it.letter) } ?: "–", size = 12.sp, weight = FontWeight.Bold, colour = look?.ink ?: Colours.Text3)
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { TeamMaths.MARKS.forEach { k -> val l = markLook(k); Badge(stringResource(l.letter) + " = " + stringResource(l.word), l.badge) } }
            val sum = TeamMaths.monthMarks(month, r.joinedOn, r.leftOn, r.marks)
            BoxCol {
                Tl(stringResource(R.string.py_days_paid), stringResource(R.string.tm_of, TeamMaths.days(sum.paidDays), days.toString()))
                Tl(stringResource(R.string.py_ahl), "${sum.absent} · ${sum.half} · ${sum.leave}")
            }
            Hint(stringResource(R.string.py_tap_date))
        }
    }
}
