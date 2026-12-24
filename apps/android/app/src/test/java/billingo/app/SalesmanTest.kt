package billingo.app

import billingo.app.data.AskedPart
import billingo.app.data.AskedPayment
import billingo.app.data.BeatDay
import billingo.app.data.BeatHistory
import billingo.app.data.BeatPlan
import billingo.app.data.BeatShift
import billingo.app.data.BeatVisit
import billingo.app.data.DocParty
import billingo.app.data.Due
import billingo.app.data.ItemFull
import billingo.app.data.MyBeat
import billingo.app.data.MyBeatRow
import billingo.app.data.MyStop
import billingo.app.data.OrderRow
import billingo.app.data.ShiftBeat
import billingo.app.ui.salesman.Receipt
import billingo.app.ui.salesman.SmMaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

/** The field salesman's sums and lists (step 8.10b-3). */
class SalesmanTest {
    private fun order(no: String, party: String, date: String, total: String, invoice: String = "", status: String = "open", items: List<String> = emptyList(), at: String = "") =
        OrderRow(no, no, date, DocParty(party, party), party, total, itemIds = items, status = status, cancelled = status == "cancelled", invoiceNo = invoice, at = at)
    private fun pay(no: String, party: String, date: String, amount: String, status: String = "pending", to: List<Pair<String, String>> = emptyList(), mode: String = "Cash") =
        AskedPayment(no, no, date, DocParty(party, party), amount, mode, allocations = to.map { AskedPart(it.first, it.second) }, status = status)
    private fun due(no: String, date: String, balance: String) = Due(no, number = no, date = date, total = balance, balance = balance)
    private fun eq(a: String, b: BigDecimal) = assertEquals(0, BigDecimal(a).compareTo(b))

    @Test
    fun `the clock shows Indian time in both languages`() {
        assertEquals("10:05 am", SmMaths.clock("2026-12-22T04:35:00.000Z", false))
        assertEquals("10:05 सुबह", SmMaths.clock("2026-12-22T04:35:00.000Z", true))
        assertEquals("12:00 am", SmMaths.clock("2026-12-21T18:30:00Z", false))
        assertEquals("6:15 pm", SmMaths.clock("2026-12-22T12:45:09.123Z", false))
        assertEquals("", SmMaths.clock(null, false)); assertEquals("", SmMaths.clock("", false))
        assertEquals(2, SmMaths.weekday("2026-12-22"))
    }

    @Test
    fun `the day and its stops`() {
        val b = MyBeat(beats = listOf(MyBeatRow("1", "A", listOf(MyStop("x"), MyStop("y"))), MyBeatRow("2", "B", listOf(MyStop("y"), MyStop("gone"), MyStop("z")))))
        assertEquals(listOf("x", "y", "z"), SmMaths.stops(b, setOf("x", "y", "z")).map { it.id })
        assertEquals(SmMaths.Day.NotStarted, SmMaths.day(b))
        assertEquals(SmMaths.Day.Working, SmMaths.day(b.copy(startedAt = "t")))
        assertEquals(SmMaths.Day.Ended, SmMaths.day(b.copy(startedAt = "t", endedAt = "u")))
    }

    @Test
    fun `one card for each visit, with the bill made from its order`() {
        val h = BeatHistory(days = listOf(BeatDay("2026-12-08", listOf("Station Road"), listOf("khan"))), visits = listOf(BeatVisit("khan", "2026-12-01", "Money problem"), BeatVisit("other", "2026-12-08", "Shop closed")))
        val v = SmMaths.visits(
            "khan", listOf(order("SO-2", "khan", "2026-12-08", "100", "INV-9"), order("SO-3", "other", "2026-12-08", "5")),
            listOf(pay("PI-1", "khan", "2026-12-08", "40"), pay("PI-2", "khan", "2026-12-15", "10")), h,
            // the bill was made two days after the order; the second has no order of this salesman
            listOf(due("INV-9", "2026-12-10", "100"), due("INV-5", "2026-11-20", "7")),
        )
        assertEquals(listOf("2026-12-15", "2026-12-08", "2026-12-01", "2026-11-20"), v.map { it.date })
        assertEquals(listOf("INV-9"), v[1].bills.map { it.number })
        assertEquals("Station Road", v[1].beat); assertEquals("PI-1", v[1].pays.single().number)
        assertEquals("Money problem", v[2].reason); assertFalse(v[2].billOnly)
        assertTrue(v[3].billOnly)
    }

    @Test
    fun `a beat day counts planned shops, others that ordered, and shops without an order`() {
        val h = BeatHistory(days = listOf(BeatDay("2026-12-22", listOf("R"), listOf("a")), BeatDay("2026-12-15", listOf("R"), listOf("a", "b", "c", "d"))), visits = listOf(BeatVisit("c", "2026-12-15", "Shop closed")))
        val orders = listOf(order("1", "a", "2026-12-15", "100"), order("2", "z", "2026-12-15", "50"), order("3", "d", "2026-12-15", "9", status = "cancelled"))
        val pays = listOf(pay("p", "b", "2026-12-15", "20"), pay("q", "a", "2026-12-15", "5", "rejected"))
        val d = SmMaths.dayCard("2026-12-15", orders, pays, h)
        assertEquals(listOf("a", "b", "c", "d", "z"), d.shops.map { it.partyId })
        assertEquals(4, d.planned); assertEquals(3, d.done); assertEquals(2, d.noOrder)
        eq("150", SmMaths.total(d.orders)); eq("20", SmMaths.received(d.pays))
        assertEquals(listOf("2026-12-15"), SmMaths.beatDays(orders, pays, h, "2026-12-22", false).map { it.date })
        assertEquals(listOf("2026-12-22", "2026-12-15"), SmMaths.beatDays(orders, pays, h, "2026-12-22", true).map { it.date })
    }

    @Test
    fun `order sums, rounding and stock`() {
        fun line(q: String, r: String, unit: String = "Pcs") = SmMaths.Line("i", "I", unit, BigDecimal(q), BigDecimal(r))
        eq("37.50", SmMaths.amount(line("2.5", "15")))
        eq("38", SmMaths.orderTotal(listOf(line("2.5", "15")))); eq("0", SmMaths.orderTotal(emptyList()))
        val i = ItemFull("i", "Soap", unit = "Pcs", packUnit = "Box", packSize = "48", stock = BigDecimal("50"))
        assertFalse(SmMaths.moreThanStock(i, line("1", "1", "Box"))); assertTrue(SmMaths.moreThanStock(i, line("2", "1", "Box"))); assertFalse(SmMaths.moreThanStock(i, line("50", "1")))
        assertFalse(SmMaths.moreThanStock(i.copy(kind = "service"), line("99", "1")))
        val o = listOf(order("1", "a", "2026-12-01", "1", items = listOf("x", "y")), order("2", "a", "2026-12-08", "1", items = listOf("z", "y")), order("3", "b", "2026-12-09", "1", items = listOf("w")))
        assertEquals(listOf("z", "y", "x"), SmMaths.before(o, "a")); assertEquals(listOf("x", "y"), SmMaths.before(o, "a", "2"))
    }

    @Test
    fun `money waiting for the owner is not asked for twice`() {
        val dues = listOf(due("INV-1", "2026-12-01", "3200"), due("INV-2", "2026-12-15", "2664"))
        val pays = listOf(pay("p", "a", "2026-12-20", "4000", to = listOf("INV-1" to "3200", "INV-2" to "800")), pay("q", "a", "2026-12-20", "99", "approved", listOf("INV-2" to "99")), pay("r", "b", "2026-12-20", "5", to = listOf("INV-2" to "5")))
        val open = SmMaths.open(dues, pays, "a")
        assertEquals(listOf("INV-2"), open.map { it.to }); eq("1864", SmMaths.sum(open)); eq("4000", SmMaths.waiting(pays, "a"))
        // while that payment is being changed its money is free again
        eq("5864", SmMaths.sum(SmMaths.open(dues, pays, "a", "p"))); eq("0", SmMaths.waiting(pays, "a", "p"))
    }

    @Test
    fun `why there was no payment is a visit of its own`() {
        val h = BeatHistory(noPayments = listOf(BeatVisit("khan", "2026-12-15", "Will pay online")))
        val v = SmMaths.visits("khan", emptyList(), emptyList(), h, emptyList()).single()
        assertEquals("Will pay online", v.noPay); assertNull(v.reason); assertFalse(v.billOnly)
    }

    @Test
    fun `dues by the age of their bills`() {
        val d = listOf(due("a", "2026-12-22", "1"), due("b", "2026-11-22", "2"), due("c", "2026-11-21", "4"), due("d", "2026-10-23", "8"), due("e", "2026-10-22", "16"), due("f", "2026-09-23", "32"), due("g", "2026-09-22", "64"), due("h", "", "128"))
        assertEquals(listOf(3, 12, 48, 192), SmMaths.ages(d, "2026-12-22").map { it.toInt() })
        assertEquals(1, SmMaths.daysBetween("2026-02-28", "2026-03-01"))
    }

    @Test
    fun `a payment in two or three ways`() {
        fun p(m: String, a: String = "") = SmMaths.Part(m, a)
        val total = BigDecimal("5000")
        // the first way holds the rest; typed itself, the last one does
        assertEquals(listOf("3000", "2000"), SmMaths.rest(listOf(p("Cash", "5000"), p("UPI", "2000")), 1, total).map { it.amount })
        assertEquals(listOf("1000", "4000"), SmMaths.rest(listOf(p("Cash", "1000"), p("UPI", "2000")), 0, total).map { it.amount })
        assertEquals(listOf("", "6000"), SmMaths.rest(listOf(p("Cash", "5000"), p("UPI", "6000")), 1, total).map { it.amount })
        // bills are filled in order, across the ways; what is left over is advance
        val to = SmMaths.share(listOf("A" to BigDecimal("3500"), "B" to BigDecimal("1000")), listOf(p("Cash", "3000"), p("UPI", "2000")))
        assertEquals(listOf(listOf("A" to 3000), listOf("A" to 500, "B" to 1000)), to.map { l -> l.map { it.first to it.second.toInt() } })
    }

    @Test
    fun `the receipt for the customer`() {
        fun of(vararg p: AskedPayment) = Receipt.of(p.toList(), "Sharma Traders", "98390 10010", "Khan Super Mart")
        val cash = pay("PI-0096", "k", "2026-12-22", "4000.00").copy(by = "Ravi Kumar")
        val one = of(cash)
        assertEquals(Receipt("Sharma Traders", "98390 10010", "PI-0096", "22 Dec 2026", "Khan Super Mart", "Cash", one.amount, "Ravi Kumar", false), one)
        eq("4000", one.amount)
        assertEquals("The shop will confirm this payment.", one.note)
        // paid in two ways: one receipt with both numbers and the whole money
        val two = of(cash, pay("PI-0097", "k", "2026-12-22", "3000.50", mode = "UPI"))
        assertEquals("PI-0096, PI-0097", two.numbers)
        assertEquals("Cash ₹4,000, UPI ₹3,000.50", two.by)
        eq("7000.50", two.amount)
        // confirmed only when the owner approved every part
        assertFalse(of(cash.copy(status = "approved"), cash).confirmed)
        assertEquals("Confirmed by the shop.", of(cash.copy(status = "approved")).note)
        assertEquals("Cheque No. 004512", of(cash.copy(mode = "Cheque", reference = " 004512 ")).by)
        assertEquals("Bank Transfer", of(cash.copy(mode = "Bank transfer", reference = "N1")).by)
        // a salesman without a name: never their email
        assertEquals("Salesman", of(cash.copy(by = "ravi@shop.example")).receivedBy)
        assertEquals("k", Receipt.of(listOf(cash), "", "", "").from)
    }

    @Test
    fun `the week, the month before and new answers`() {
        val a = BeatPlan("a", "A", listOf(2, 5)); val b = BeatPlan("b", "B", listOf(2)); val c = BeatPlan("c", "C")
        assertEquals(listOf(1 to null, 2 to "a", 2 to "b", 3 to null, 4 to null, 5 to "a", 6 to null, 0 to null, -1 to "c"), SmMaths.week(listOf(a, b, c)).map { it.first to it.second?.id })
        assertEquals(-25, SmMaths.change("75", "100")); assertEquals(33, SmMaths.change("400", "300")); assertNull(SmMaths.change("5", "0"))
        val s = BeatShift("1", party = DocParty("x", "X"), from = ShiftBeat("a"), to = ShiftBeat("b"))
        assertFalse(SmMaths.newAnswer(listOf(s), "")); assertTrue(SmMaths.newAnswer(listOf(s.copy(decidedAt = "2026-12-22T05:00:00.000Z")), "")); assertFalse(SmMaths.newAnswer(listOf(s.copy(decidedAt = "2026-12-22T05:00:00.000Z")), "2026-12-22T05:00:00.000Z"))
    }

    @Test
    fun `quick amounts`() {
        fun q(vararg b: String) = SmMaths.quick(b.mapIndexed { i, x -> due("$i", "2026-12-01", x) }).map { it.toInt() }
        assertEquals(listOf(2000, 5000, 7900, 12460), q("7900", "4560"))
        assertEquals(listOf(500, 960), q("960"))
        assertEquals(listOf(500, 1000, 2000, 5000), q())
        assertEquals(listOf(2000, 3200, 5000, 5864), q("3200", "2664"))
    }

    @Test
    fun `typed money keeps one dot and two paise`() {
        assertEquals("12345", SmMaths.typed("12,345")); assertEquals("0.5", SmMaths.typed(".5")); assertEquals("10.25", SmMaths.typed("10.2.59"))
        assertEquals("", SmMaths.typed("0")); assertEquals("5", SmMaths.typed("05"))
    }

    @Test
    fun `reasons, permissions of the web and every word in both languages`() {
        val shared = File("../../../packages/shared/src/team.ts").readText()
        fun listed(name: String) = Regex("'([^']+)'").findAll(Regex("$name = \\[(.*?)]", RegexOption.DOT_MATCHES_ALL).find(shared)!!.groupValues[1]).map { it.groupValues[1] }.toList()
        assertEquals(SmMaths.REASONS, listed("NO_ORDER_REASONS")); assertEquals(SmMaths.NO_PAY, listed("NO_PAYMENT_REASONS")); assertEquals(SmMaths.SHIFT, listed("SHIFT_REASONS"))
        fun keys(f: String) = Regex("name=\"(sm_\\w+)\"").findAll(File("src/main/res/$f/strings.xml").readText()).map { it.groupValues[1] }.toList()
        assertEquals(keys("values"), keys("values-hi")); assertNull(keys("values").groupBy { it }.values.firstOrNull { it.size > 1 })
    }
}
