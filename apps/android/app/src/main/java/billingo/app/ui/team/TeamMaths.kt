package billingo.app.ui.team

import billingo.app.data.AdvanceRow
import billingo.app.data.BeatRow
import billingo.app.data.BeatShift
import billingo.app.data.DayMark
import billingo.app.data.InviteRow
import billingo.app.data.Member
import billingo.app.data.Members
import billingo.app.data.OverviewStaff
import billingo.app.data.PartyFull
import billingo.app.data.PayrollRow
import billingo.app.data.TeamEvent
import billingo.app.data.TeamOverview
import billingo.app.ui.docs.DocMaths
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.salesman.SmMaths
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * The sums and rules of the staff pages (step 8.10b), the same as the web's pages in
 * apps/web/src/features/team and packages/shared/src/team.ts. The server works out salaries, visits
 * and shares; here is only what the pages add up from its answers.
 */
object TeamMaths {
    private val ZERO: BigDecimal = BigDecimal.ZERO
    fun num(s: String?): BigDecimal = DocMaths.num(s)
    private fun <T> List<T>.total(of: (T) -> String): BigDecimal = fold(ZERO) { a, x -> a + num(of(x)) }

    /** Monday first, as they are shown; 0 = Sunday */
    val WEEK = listOf(1, 2, 3, 4, 5, 6, 0)
    val MARKS = listOf("present", "half", "absent", "leave")

    /* ───────── dates ───────── */

    fun addDays(iso: String, n: Int): String = SaleMaths.addDays(iso, n)
    fun monthDays(m: String): Int = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply { clear(); set(m.take(4).toInt(), m.substring(5, 7).toInt() - 1, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
    /** "2026-01" and −1 → "2025-12" */
    fun addMonths(m: String, n: Int): String { val k = m.take(4).toInt() * 12 + m.substring(5, 7).toInt() - 1 + n; return "%04d-%02d".format(Locale.ROOT, k / 12, k % 12 + 1) }
    /** the day in India of a moment the server gives ("2026-12-24T19:00:00Z" → 2026-12-25); a plain date stays as it is */
    fun day(at: String?): String {
        if (at == null || at.length <= 10) return at.orEmpty()
        return try {
            val t = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(at.take(19))!!
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(t)
        } catch (_: Exception) { at.take(10) }
    }

    enum class Per { Today, Week, Month, Last }
    /** Today; Monday to today; the 1st to today; all of last month. */
    fun range(p: Per, today: String): Pair<String, String> = when (p) {
        Per.Today -> today to today
        Per.Week -> addDays(today, -((SmMaths.weekday(today) + 6) % 7)) to today
        Per.Month -> today.take(8) + "01" to today
        Per.Last -> { val m = addMonths(today.take(7), -1); "$m-01" to "%s-%02d".format(Locale.ROOT, m, monthDays(m)) }
    }

    /** A share as a whole number, or null when there is nothing to take it of (shared `share`). */
    fun share(part: BigDecimal, whole: BigDecimal): Int? = if (whole.signum() > 0) part.movePointRight(2).divide(whole, 0, java.math.RoundingMode.HALF_UP).toInt() else null

    /* ───────── Team Overview ───────── */

    data class Away(val staff: OverviewStaff, val beat: BeatRow, val customers: Int)
    data class Overview(
        val present: Int, val people: Int, val sold: BigDecimal, val orders: Int, val goal: BigDecimal, /** only for This Month */ val hit: Int?, val collected: BigDecimal,
        val done: Int, val planned: Int, val withOrder: Int, val visits: Int,
        /** who goes to customers, best against the target first; everyone else */
        val men: List<OverviewStaff>, val shop: List<OverviewStaff>, val away: List<Away>, val beats: List<BeatRow>,
        /** below this share of the target a salesman is behind for the day of the month */
        val behindUnder: Double,
    )
    fun isField(s: OverviewStaff): Boolean = s.role == "field_salesman" || s.visits > 0 || s.planned > 0
    /** visits done or with an order are low below these */
    const val LOW_DONE = 60
    const val LOW_ORDER = 45

    fun overview(o: TeamOverview, p: Per, today: String): Overview {
        val men = o.staff.filter(::isField).sortedWith(compareByDescending<OverviewStaff> { it.achievedPct ?: -1 }.thenByDescending { num(it.achieved) })
        val here = o.staff.filter { it.leftOn == null }
        val sold = o.staff.total { it.ordersValue }
        val goal = men.total { it.target }
        val away = here.filter { it.today == "absent" }.mapNotNull { s ->
            val own = o.beats.filter { it.id in s.beatsToday && it.customers.isNotEmpty() }
            own.firstOrNull()?.let { b -> Away(s, b, own.flatMap { it.customers }.distinctBy { it.id }.size) }
        }
        return Overview(
            present = here.count { it.today == "present" || it.today == "half" }, people = here.size,
            sold = sold, orders = o.staff.sumOf { it.orders }, goal = goal, hit = if (p == Per.Month) share(sold, goal) else null, collected = o.staff.total { it.collected },
            done = o.staff.sumOf { it.plannedDone }, planned = o.staff.sumOf { it.planned }, withOrder = o.staff.sumOf { it.productive }, visits = o.staff.sumOf { it.visits },
            men = men, shop = o.staff.filterNot(::isField), away = away, beats = o.beats.sortedByDescending { num(it.ordersValue) },
            behindUnder = (if (p == Per.Last) 100.0 else today.substring(8).toInt() * 100.0 / monthDays(today.take(7))) * 0.6,
        )
    }

    /** Customers on no beat; none while the shop has no beats at all. */
    fun loose(parties: List<PartyFull>, beats: List<BeatRow>): List<PartyFull> {
        if (beats.isEmpty()) return emptyList()
        val on = beats.flatMap { b -> b.customers.map { it.id } }.toSet()
        return parties.filter { it.kind != "supplier" && it.id !in on }.sortedBy { it.name.lowercase() }
    }

    /** A beat's customers, never visited first, then the longest wait. */
    fun waiting(b: BeatRow): List<billingo.app.data.BeatCustomer> = b.customers.sortedBy { it.lastVisit ?: "" }

    /* ───────── Team ───────── */

    /** Someone on the Team page: a member, or an invite. */
    data class Someone(val id: String, val name: String, val email: String, val role: String, val state: State, val history: List<TeamEvent>, val member: Member? = null)
    enum class State { Working, Invited, Removed, Cancelled, Expired }
    data class Team(val working: List<Someone>, val invited: List<Someone>, val past: List<Someone>)

    fun team(m: Members): Team {
        fun of(x: Member) = Someone(x.id, x.name, x.email, x.role, if (x.status == "active") State.Working else State.Removed, x.history, x)
        fun of(i: InviteRow) = Someone(i.id, i.name, i.email, i.role, when (i.status) { "waiting" -> State.Invited; "expired" -> State.Expired; else -> State.Cancelled }, i.history)
        val (on, off) = m.members.map(::of).partition { it.state == State.Working }
        val (wait, closed) = m.invites.map(::of).partition { it.state == State.Invited }
        return Team(on, wait, (off + closed).sortedByDescending { s -> s.history.maxOfOrNull { it.at } ?: "" })
    }
    /** When someone worked here: each joining with its leaving (null = still working), oldest first. */
    fun periods(h: List<TeamEvent>): List<Pair<String, String?>> {
        val out = mutableListOf<Pair<String, String?>>()
        for (e in h.sortedBy { it.at }) when (e.what) {
            "joined" -> out += day(e.at) to null
            "removed" -> if (out.isNotEmpty() && out.last().second == null) out[out.lastIndex] = out.last().first to day(e.at)
        }
        return out
    }
    fun since(s: Someone): String = periods(s.history).lastOrNull()?.first ?: day(s.member?.joinedAt)

    enum class InviteProblem { Name, Email, Own, Role }
    fun inviteProblem(name: String, email: String, role: String, own: String): InviteProblem? = when {
        name.isBlank() -> InviteProblem.Name
        !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email.trim()) -> InviteProblem.Email
        email.trim().equals(own, ignoreCase = true) -> InviteProblem.Own
        role.isEmpty() -> InviteProblem.Role
        else -> null
    }

    /* ───────── Payroll ───────── */

    /** What comes off a salary for advances: never more than was earned. */
    fun cut(r: PayrollRow): BigDecimal = r.paid?.let { num(it.advanceCut) } ?: num(r.advance).min(num(r.earned))
    /** What is given: the salary paid, or what is earned less the advance. */
    fun net(r: PayrollRow): BigDecimal = r.paid?.let { num(it.amount) } ?: (num(r.earned) - cut(r))
    fun due(r: PayrollRow): Boolean = r.paid == null && num(r.earned).signum() > 0

    data class Month(val left: BigDecimal, val given: BigDecimal, val cut: BigDecimal, val paid: Int, val of: Int) {
        /** the share of the money already given, for the bar */
        val part: Int get() = share(given, given + left) ?: 0
    }
    fun month(rows: List<PayrollRow>): Month {
        val due = rows.filter(::due); val paid = rows.filter { it.paid != null }
        val cuts = due.fold(ZERO) { a, r -> a + cut(r) }
        return Month(due.total { it.earned } - cuts, paid.fold(ZERO) { a, r -> a + num(r.paid?.amount) }, cuts, paid.size, paid.size + due.size)
    }
    /** Pay Salary: earned + bonus − the advance cut. */
    fun toPay(earned: String, bonus: String, cut: String): BigDecimal = num(earned) + num(bonus) - num(cut)
    /** this month's advances, the newest first */
    fun open(r: PayrollRow): List<AdvanceRow> = r.advances.sortedByDescending { it.date }

    /** 26.5 → "26.5", 30.0 → "30" */
    fun days(d: Double): String = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()

    data class MonthMarks(val absent: Int, val half: Int, val leave: Int, val paidDays: Double)
    /** One person's month, as shared salaryFor counts it: only absent and half days cut the days paid. */
    fun monthMarks(m: String, joined: String, left: String?, marks: List<DayMark>): MonthMarks {
        val end = "%s-%02d".format(Locale.ROOT, m, monthDays(m))
        val from = maxOf(joined, "$m-01"); val to = if (left != null && left < end) left else end
        val on = if (from > to) 0 else to.substring(8).toInt() - from.substring(8).toInt() + 1
        val inside = marks.filter { it.date in from..to }
        fun n(k: String) = inside.count { it.mark == k }
        return MonthMarks(n("absent"), n("half"), n("leave"), on - n("absent") - n("half") / 2.0)
    }
    /** Empty boxes before the 1st in a grid that starts on Monday. */
    fun lead(m: String): Int = (SmMaths.weekday("$m-01") + 6) % 7

    /* ───────── beats ───────── */

    enum class BeatProblem { Name, Days, Customers }
    fun beatProblem(name: String, days: Set<Int>, customers: Set<String>): BeatProblem? = when {
        name.isBlank() -> BeatProblem.Name
        days.isEmpty() -> BeatProblem.Days
        customers.isEmpty() -> BeatProblem.Customers
        else -> null
    }
    /** Approve All: the oldest request first, as they came. */
    fun oldestFirst(l: List<BeatShift>): List<BeatShift> = l.filter { it.status == "pending" }.reversed()
}
