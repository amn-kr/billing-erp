package billingo.app.data

import kotlinx.serialization.Serializable

/* Staff work (step 8.10b): the server's answers, named as in packages/shared/src/team.ts. */

@Serializable
data class OverviewStaff(
    val id: String, val name: String, val job: String = "", val role: String? = null, val leftOn: String? = null,
    /** today's mark: present, half, absent, leave; null = not marked */
    val today: String? = null, val startedAt: String? = null, val endedAt: String? = null,
    val orders: Int = 0, val ordersValue: String = "0", val bills: Int = 0, val billsValue: String = "0", val collected: String = "0",
    val planned: Int = 0, val plannedDone: Int = 0, val visits: Int = 0, val productive: Int = 0, val strike: Int? = null, val coverage: Int? = null,
    /** the month, against the monthly target */
    val target: String = "0", val achieved: String = "0", val achievedPct: Int? = null,
    val beatsToday: List<String> = emptyList(),
)

@Serializable
data class BeatCustomer(
    val id: String, val name: String, val phone: String = "", val lastVisit: String? = null, val visits: Int = 0, val orders: Int = 0,
    val ordersValue: String = "0", val collected: String = "0", val reason: String = "",
)

@Serializable
data class BeatRow(
    val id: String, val name: String, val staffId: String? = null, val staffName: String = "", /** 0 = Sunday … 6 */ val days: List<Int> = emptyList(),
    val customers: List<BeatCustomer> = emptyList(), val planned: Int = 0, val done: Int = 0, val coverage: Int? = null, val visits: Int = 0, val productive: Int = 0,
    val strike: Int? = null, val ordersValue: String = "0", val collected: String = "0",
)

@Serializable
data class ReasonCount(val reason: String, val count: Int = 0)

@Serializable
data class TeamOverview(val staff: List<OverviewStaff> = emptyList(), val beats: List<BeatRow> = emptyList(), val reasons: List<ReasonCount> = emptyList())

/** One thing that happened to a person: invited, joined, cancelled, expired, role or removed. */
@Serializable
data class TeamEvent(val at: String, val what: String, val role: String = "", val from: String = "")

@Serializable
data class Member(
    val id: String, val userId: String = "", val name: String, val email: String = "", val role: String = "", val status: String = "active",
    val lastLoginAt: String? = null, val joinedAt: String = "", /** also works in another shop: the password isn't this owner's to reset */ val inOtherShops: Boolean = false,
    val history: List<TeamEvent> = emptyList(),
)

/** [status]: waiting, cancelled or expired */
@Serializable
data class InviteRow(val id: String, val name: String, val email: String = "", val role: String = "", val expiresAt: String = "", val status: String = "waiting", val history: List<TeamEvent> = emptyList())

@Serializable
data class Members(val members: List<Member> = emptyList(), val invites: List<InviteRow> = emptyList())

/** Shown once, never kept on the phone. */
@Serializable
data class TempPassword(val temporaryPassword: String, val expiresAt: String = "")

@Serializable
data class SalaryPaid(val id: String, val date: String, val mode: String = "Cash", val amount: String = "0", val bonus: String = "0", val advanceCut: String = "0", val number: String = "", val earned: String = "0")

@Serializable
data class AdvanceRow(val id: String, val date: String, val mode: String = "Cash", val amount: String = "0", val note: String = "", val number: String = "")

@Serializable
data class PayrollRow(
    val id: String, val name: String, val phone: String = "", val job: String = "", val role: String? = null, val login: Boolean = false,
    val salary: String = "0", val target: String = "0", val joinedOn: String = "", val leftOn: String? = null,
    val days: Int = 0, val onRoll: Int = 0, val absent: Int = 0, val half: Int = 0, val leave: Int = 0, val paidDays: Double = 0.0, val earned: String = "0",
    /** given and not yet cut from a salary */
    val advance: String = "0", val paid: SalaryPaid? = null, val advances: List<AdvanceRow> = emptyList(),
)

@Serializable
data class AttendanceRow(
    val staffId: String, val name: String, val job: String = "", val mark: String? = null, val startedAt: String? = null, val endedAt: String? = null,
    /** the month's salary is paid, so the day can't change */
    val locked: Boolean = false,
)

@Serializable
data class DayMark(val date: String, val mark: String)

@Serializable
data class AttendanceMonthRow(val staffId: String, val name: String, val job: String = "", val joinedOn: String = "", val leftOn: String? = null, val marks: List<DayMark> = emptyList())
