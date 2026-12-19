package billingo.app

import billingo.app.data.CommissionAgent
import billingo.app.data.CommissionBill
import billingo.app.data.CommissionReturn
import billingo.app.data.CommissionRule
import billingo.app.data.Payout
import billingo.app.ui.docs.CommissionMaths
import billingo.app.ui.docs.CommissionMaths.Kind
import java.math.BigDecimal
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Agent commission (step 8.6f, design 7.4e): the list, an agent's ledger and the rules by category. */
class CommissionTest {
    private fun same(want: String, got: BigDecimal) = assertEquals("$want but was $got", 0, BigDecimal(want).compareTo(got))

    private val raju = CommissionAgent(
        id = "r", name = "Raju Kumar", phone = "9876543210", comm = "983.00", ret = "4.00", earned = "551.00", paid = "420.00", due = "131.00",
        invoices = listOf(
            CommissionBill("a", "INV-0090", "2026-09-28", "Mehta Traders", "420.00", 1.0, "420.00"),
            CommissionBill("b", "INV-0098", "2026-10-05", "Mehta Traders", "416.00", 0.0, "0.00"),
            CommissionBill("c", "INV-0101", "2026-11-03", "Shree Stores", "151.00", 0.89, "131.00", listOf(CommissionReturn("CN-0003", "2026-11-13", "Notebook", "4.00"))),
        ),
        payouts = listOf(Payout("CP-0007", "2026-10-02", "Cash", "", "420.00")),
    )
    private val done = CommissionAgent(id = "d", name = "Suresh", phone = "9811111111", paid = "50.00", earned = "50.00", due = "0.00", payouts = listOf(Payout("CP-0008", "2026-11-09", "UPI", "", "50.00")))
    private val over = CommissionAgent(id = "o", name = "Amit", due = "-30.00")

    @Test fun `payable now, paid this month, the choice and search`() {
        val all = listOf(raju, done, over)
        val (due, paid) = CommissionMaths.summary(all, "2026-11-22")
        same("101", due); same("50", paid)
        fun names(f: Int, q: String = "") = all.filter { CommissionMaths.matches(it, f, q) }.map { it.name }
        assertEquals(listOf("Raju Kumar", "Suresh", "Amit"), names(0))
        assertEquals(listOf("Raju Kumar"), names(1))
        // someone who was paid too much is not "No Dues"
        assertEquals(listOf("Suresh"), names(2))
        assertEquals(listOf("Raju Kumar"), names(0, "raju"))
        assertEquals(listOf("Raju Kumar"), names(0, "98765 43210"))
    }

    @Test fun `the ledger, newest first, adds up to what is earned and waiting`() {
        val l = CommissionMaths.ledger(raju)
        assertEquals(listOf("CN-0003", "INV-0101", "INV-0098", "CP-0007", "INV-0090"), l.map { it.number })
        assertEquals(listOf(Kind.Return, Kind.Part, Kind.Pending, Kind.Paid, Kind.Earned), l.map { it.kind })
        assertEquals(listOf(null, "c", "b", null, "a"), l.map { it.billId })
        same("131", l[1].earned)
        same("432", CommissionMaths.waiting(raju))
        same("0", CommissionMaths.waiting(done))
    }

    @Test fun `on one day the payment is above the return and the bill`() {
        val e = raju.copy(invoices = listOf(CommissionBill("a", "INV-1", "2026-11-03", returns = listOf(CommissionReturn("CN-1", "2026-11-03")))), payouts = listOf(Payout("CP-1", "2026-11-03")))
        assertEquals(listOf("CP-1", "CN-1", "INV-1"), CommissionMaths.ledger(e).map { it.number })
    }

    @Test fun `rules show every category and only the changed ones are sent`() {
        val saved = listOf(CommissionRule("Wires", "fixed", "20.00"), CommissionRule("Lighting", "percent", "5"), CommissionRule("Old", "none", "0"))
        val rows = CommissionMaths.ruleRows(listOf("Lighting", "Switches", "Wires", ""), saved)
        assertEquals(listOf("Lighting" to "5", "Old" to "", "Switches" to "", "Wires" to "20"), rows.map { it.category to it.value })
        assertTrue(CommissionMaths.changed(rows, saved).isEmpty())
        val now = rows.map {
            when (it.category) {
                "Lighting" -> it.copy(value = "") // emptied: no commission
                "Switches" -> it.copy(kind = "percent", value = "2.5")
                "Old" -> it.copy(kind = "fixed", value = "0") // ₹0 a unit is no commission, as before
                else -> it
            }
        }
        assertEquals(listOf(CommissionRule("Lighting", "none", "0"), CommissionRule("Switches", "percent", "2.5")), CommissionMaths.changed(now, saved))
    }

    @Test fun `the server's answer is read, also what the phone doesn't use`() {
        val json = Json { ignoreUnknownKeys = true }
        val e = json.decodeFromString(CommissionAgent.serializer(), """{"id":"r","name":"Raju","phone":"","city":"","partyId":null,"partyBalance":null,"bills":1,"business":"100.00","comm":"5.00","ret":"0.00","earned":"2.50","paid":"0.00","due":"2.50","invoices":[{"id":"a","number":"INV-1","date":"2026-11-03","partyName":"X","total":"100.00","comm":"5.00","ret":"0.00","f":0.5,"earned":"2.50","returns":[{"cn":"CN-1","date":"2026-11-04","inv":"INV-1","item":"Y","qty":1,"amt":"0.00","reason":"Other"}]}],"payouts":[]}""")
        assertEquals(listOf(Kind.Return, Kind.Part), CommissionMaths.ledger(e).map { it.kind })
    }
}
