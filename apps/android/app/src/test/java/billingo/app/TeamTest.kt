package billingo.app

import billingo.app.data.BeatCustomer
import billingo.app.data.BeatRow
import billingo.app.data.BeatShift
import billingo.app.data.DayMark
import billingo.app.data.DocParty
import billingo.app.data.InviteRow
import billingo.app.data.Me
import billingo.app.data.MeUser
import billingo.app.data.Member
import billingo.app.data.Members
import billingo.app.data.OverviewStaff
import billingo.app.data.PartyFull
import billingo.app.data.PayrollRow
import billingo.app.data.Rights
import billingo.app.data.SalaryPaid
import billingo.app.data.ShiftBeat
import billingo.app.data.TeamEvent
import billingo.app.data.TeamOverview
import billingo.app.ui.home.Go
import billingo.app.ui.home.Make
import billingo.app.ui.home.MenuPlan
import billingo.app.ui.team.TeamMaths
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The staff pages (step 8.10b): who sees what, and the sums of Team Overview, Payroll and the beats. */
class TeamTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun same(want: String, got: BigDecimal) = assertEquals(0, bd(want).compareTo(got))

    // as in packages/shared/src/permissions.ts
    private val billing = Rights(setOf("business.view", "masters.view", "customers.create", "sales.view", "sales.create", "orders.view", "orders.create", "receipts.create"))
    private val manager = Rights(
        setOf(
            "business.view", "members.view", "team.view", "audit.view", "masters.view", "masters.manage", "customers.create", "statement.view", "sales.view", "sales.create", "sales.edit_all", "sales.cancel",
            "orders.view", "orders.create", "receipts.create", "receipts.manage", "purchases.view", "purchases.manage", "money.view", "money.manage", "reports.view",
        ),
    )

    @Test fun `billing staff see customers, items and the sale papers only`() {
        assertEquals(listOf(Go.Quotes, Go.SaleOrders, Go.SaleBills, Go.Challans, Go.Payments, Go.Credits), MenuPlan.lines(MenuPlan.SALES, billing))
        assertEquals(emptyList<Go>(), MenuPlan.lines(MenuPlan.PURCHASES, billing))
        assertEquals(emptyList<Go>(), MenuPlan.lines(MenuPlan.BANKING, billing))
        assertEquals(emptyList<Go>(), MenuPlan.lines(MenuPlan.TEAM, billing))
        assertEquals(listOf(Go.Items), MenuPlan.lines(MenuPlan.STOCK, billing))
        assertFalse(MenuPlan.shows(Go.Reports, billing)); assertFalse(MenuPlan.shows(Go.Gst, billing))
        // the language, the fingerprint and updates are in Settings, so everyone opens it
        assertTrue(MenuPlan.shows(Go.Settings, billing))
        assertTrue(MenuPlan.customersOnly(billing))
        val tiles = MenuPlan.tiles(billing)
        assertTrue(Make.SaleOrder in tiles); assertTrue(Make.PaymentIn in tiles)
        listOf(Make.PurchaseBill, Make.PurchaseOrder, Make.PaymentOut, Make.Expense).forEach { assertFalse(it.name, it in tiles) }
    }

    @Test fun `a manager sees everything but payroll, the owner everything`() {
        assertEquals(listOf(Go.TeamOverview, Go.Team, Go.BeatSetup), MenuPlan.lines(MenuPlan.TEAM, manager))
        assertEquals(listOf(Go.TeamOverview, Go.Team, Go.Payroll, Go.BeatSetup), MenuPlan.lines(MenuPlan.TEAM, Rights.All))
        assertTrue(MenuPlan.shows(Go.Reports, manager)); assertFalse(MenuPlan.customersOnly(manager))
    }

    @Test fun `rights - any one is enough, own papers can be changed, an old server hides nothing`() {
        assertTrue(billing("sales.cancel", "sales.create")); assertFalse(billing("sales.cancel"))
        assertTrue(billing.edits(true)); assertFalse(billing.edits(false)); assertTrue(manager.edits(false))
        val me = Me(MeUser("u", "A", "a@example.com"))
        assertTrue(Rights.of(me)("payroll.manage"))
        assertFalse(Rights.of(me.copy(permissions = listOf("sales.view")))("payroll.manage"))
    }

    @Test fun `the periods run from Monday, the 1st, and over the year`() {
        assertEquals("2026-12-24" to "2026-12-24", TeamMaths.range(TeamMaths.Per.Today, "2026-12-24"))
        assertEquals("2026-12-21" to "2026-12-24", TeamMaths.range(TeamMaths.Per.Week, "2026-12-24"))
        assertEquals("2026-12-21" to "2026-12-27", TeamMaths.range(TeamMaths.Per.Week, "2026-12-27")) // a Sunday ends its week
        assertEquals("2026-12-01" to "2026-12-24", TeamMaths.range(TeamMaths.Per.Month, "2026-12-24"))
        assertEquals("2026-12-01" to "2026-12-31", TeamMaths.range(TeamMaths.Per.Last, "2027-01-05"))
        assertEquals("2028-02-01" to "2028-02-29", TeamMaths.range(TeamMaths.Per.Last, "2028-03-31"))
        assertEquals("2025-12", TeamMaths.addMonths("2026-01", -1)); assertEquals("2027-01", TeamMaths.addMonths("2026-12", 1))
        assertEquals(1, TeamMaths.lead("2026-12")) // 1 Dec 2026 is a Tuesday
        assertEquals(6, TeamMaths.lead("2026-11")) // 1 Nov 2026 is a Sunday
        // a moment after half past six in the evening UTC is the next day in India
        assertEquals("2026-12-25", TeamMaths.day("2026-12-24T19:00:00.000Z")); assertEquals("2026-12-24", TeamMaths.day("2026-12-24T18:29:59Z")); assertEquals("2026-12-24", TeamMaths.day("2026-12-24"))
    }

    private fun man(id: String, pct: Int?, value: String, target: String = "100000", today: String? = "present", beats: List<String> = emptyList(), left: String? = null) =
        OverviewStaff(id = id, name = id, role = "field_salesman", today = today, orders = 2, ordersValue = value, collected = "500", planned = 10, plannedDone = 6, visits = 8, productive = 4, target = target, achieved = value, achievedPct = pct, beatsToday = beats, leftOn = left)
    private fun beat(id: String, staff: String?, value: String, vararg c: String) = BeatRow(id = id, name = id, staffId = staff, days = listOf(1, 4), customers = c.map { BeatCustomer(it, it) }, ordersValue = value)

    @Test fun `team overview adds up the people, best against the target first`() {
        val o = TeamOverview(
            listOf(man("a", 30, "30000"), man("b", 80, "80000", today = "absent", beats = listOf("x", "empty")), OverviewStaff(id = "p", name = "p", role = "billing_staff", today = "half", bills = 3, billsValue = "900", collected = "250"), man("gone", null, "0", target = "0", today = "absent", left = "2026-12-10")),
            listOf(beat("x", "b", "10", "g", "h"), beat("empty", "b", "5"), beat("y", "a", "90", "g")),
        )
        val v = TeamMaths.overview(o, TeamMaths.Per.Month, "2026-12-15")
        assertEquals(1 + 1, v.present); assertEquals(3, v.people)
        same("110000", v.sold); same("200000", v.goal); assertEquals(55, v.hit); same("1750", v.collected)
        assertEquals(listOf("b", "a", "gone"), v.men.map { it.id }); assertEquals(listOf("p"), v.shop.map { it.id })
        assertEquals(listOf("b" to 2), v.away.map { it.staff.id to it.customers }) // someone who left is not "absent"
        assertEquals(listOf("y", "x", "empty"), v.beats.map { it.id })
        assertEquals(15 * 100.0 / 31 * 0.6, v.behindUnder, 0.001)
        assertNull(TeamMaths.overview(o, TeamMaths.Per.Week, "2026-12-15").hit)
        assertEquals(60.0, TeamMaths.overview(o, TeamMaths.Per.Last, "2026-12-15").behindUnder, 0.001)
    }

    @Test fun `customers on no beat, only once there are beats, never a supplier`() {
        val p = listOf(PartyFull("g", "Gupta"), PartyFull("z", "Zed"), PartyFull("n", "Noor"), PartyFull("s", "Supplier", kind = "supplier"))
        assertEquals(listOf("n", "z"), TeamMaths.loose(p, listOf(beat("x", null, "0", "g"))).map { it.id })
        assertTrue(TeamMaths.loose(p, emptyList()).isEmpty())
        val b = beat("x", null, "0").copy(customers = listOf(BeatCustomer("1", "1", lastVisit = "2026-12-20"), BeatCustomer("2", "2"), BeatCustomer("3", "3", lastVisit = "2026-12-01")))
        assertEquals(listOf("2", "3", "1"), TeamMaths.waiting(b).map { it.id })
        assertNull(TeamMaths.share(bd("1"), bd("0"))); assertEquals(67, TeamMaths.share(bd("2"), bd("3")))
    }

    @Test fun `team - who works, who is invited, who left and when they worked`() {
        fun e(at: String, what: String) = TeamEvent(at, what, "billing_staff")
        val twice = listOf(e("2026-04-01T06:00:00Z", "joined"), e("2026-09-30T06:00:00Z", "removed"), e("2026-11-02T06:00:00Z", "joined"))
        val m = Members(
            listOf(Member("1", name = "Owner", role = "owner"), Member("2", name = "Pooja", role = "billing_staff", history = twice), Member("3", name = "Deepak", status = "removed", history = twice.take(2))),
            listOf(InviteRow("4", "Imran"), InviteRow("5", "Kiran", status = "cancelled", history = listOf(e("2026-11-09T06:00:00Z", "cancelled"))), InviteRow("6", "Old", status = "expired")),
        )
        val t = TeamMaths.team(m)
        assertEquals(listOf("1", "2"), t.working.map { it.id }); assertEquals(listOf("4"), t.invited.map { it.id }); assertEquals(listOf("5", "3", "6"), t.past.map { it.id })
        assertEquals(TeamMaths.State.Expired, t.past.last().state)
        assertEquals(listOf("2026-04-01" to "2026-09-30", "2026-11-02" to null), TeamMaths.periods(twice))
        assertEquals("2026-11-02", TeamMaths.since(t.working[1]))
    }

    @Test fun `an invite needs a name, a real email that is not yours, and a role`() {
        val own = "me@example.com"
        assertEquals(TeamMaths.InviteProblem.Name, TeamMaths.inviteProblem(" ", "a@b.in", "billing_staff", own))
        assertEquals(TeamMaths.InviteProblem.Email, TeamMaths.inviteProblem("A", "a@b", "billing_staff", own))
        assertEquals(TeamMaths.InviteProblem.Own, TeamMaths.inviteProblem("A", "ME@example.com", "billing_staff", own))
        assertEquals(TeamMaths.InviteProblem.Role, TeamMaths.inviteProblem("A", "a@b.in", "", own))
        assertNull(TeamMaths.inviteProblem("A", " a@b.in ", "field_salesman", own))
    }

    private fun pay(id: String, earned: String, advance: String = "0", paid: SalaryPaid? = null) = PayrollRow(id = id, name = id, salary = earned, earned = earned, advance = advance, paid = paid, days = 31, onRoll = 31, paidDays = 31.0)

    @Test fun `payroll - the advance is cut but never more than was earned`() {
        same("2000", TeamMaths.cut(pay("a", "18000", "2000"))); same("16000", TeamMaths.net(pay("a", "18000", "2000")))
        same("500", TeamMaths.cut(pay("b", "500", "2000"))); same("0", TeamMaths.net(pay("b", "500", "2000")))
        val done = pay("c", "15500", "300", SalaryPaid("s", "2026-12-24", amount = "15000", bonus = "500", advanceCut = "1000"))
        same("1000", TeamMaths.cut(done)); same("15000", TeamMaths.net(done)); assertFalse(TeamMaths.due(done))
        val m = TeamMaths.month(listOf(pay("a", "18000", "2000"), done, pay("none", "0")))
        same("16000", m.left); same("15000", m.given); same("2000", m.cut); assertEquals(1, m.paid); assertEquals(2, m.of); assertEquals(48, m.part)
        assertEquals(0, TeamMaths.month(emptyList()).part)
        same("16500", TeamMaths.toPay("18000", "500", "2000")); same("-1000", TeamMaths.toPay("1000", "", "2000"))
        assertEquals("26.5", TeamMaths.days(26.5)); assertEquals("30", TeamMaths.days(30.0))
    }

    @Test fun `a month's marks count only the days on the roll`() {
        val marks = listOf(DayMark("2026-12-05", "absent"), DayMark("2026-12-15", "absent"), DayMark("2026-12-16", "half"), DayMark("2026-12-17", "leave"), DayMark("2026-12-18", "present"))
        assertEquals(TeamMaths.MonthMarks(2, 1, 1, 28.5), TeamMaths.monthMarks("2026-12", "2026-01-01", null, marks))
        assertEquals(TeamMaths.MonthMarks(1, 1, 1, 9.5), TeamMaths.monthMarks("2026-12", "2026-12-10", "2026-12-20", marks))
        assertEquals(0.0, TeamMaths.monthMarks("2026-11", "2026-12-10", null, emptyList()).paidDays, 0.0)
    }

    @Test fun `a beat needs a name, a day and a customer, and the oldest request goes first`() {
        assertEquals(TeamMaths.BeatProblem.Name, TeamMaths.beatProblem("", setOf(1), setOf("a")))
        assertEquals(TeamMaths.BeatProblem.Days, TeamMaths.beatProblem("A", emptySet(), setOf("a")))
        assertEquals(TeamMaths.BeatProblem.Customers, TeamMaths.beatProblem("A", setOf(0), emptySet()))
        assertNull(TeamMaths.beatProblem("A", setOf(0), setOf("a")))
        fun s(id: String, status: String) = BeatShift(id, party = DocParty("p", "P"), from = ShiftBeat("x"), to = ShiftBeat("y"), status = status)
        assertEquals(listOf("1", "3"), TeamMaths.oldestFirst(listOf(s("3", "pending"), s("2", "approved"), s("1", "pending"))).map { it.id })
    }
}
