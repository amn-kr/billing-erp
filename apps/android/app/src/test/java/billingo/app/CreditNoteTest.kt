package billingo.app

import billingo.app.data.Api
import billingo.app.data.CreditDoc
import billingo.app.data.CreditLine
import billingo.app.data.CreditRow
import billingo.app.data.Returnable
import billingo.app.ui.docs.CreditMaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** Credit notes (step 8.6e-2, design 7.4e): the sums, what can come back, changing a saved one, what is sent, and the list. */
class CreditNoteTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun same(a: String, b: BigDecimal) = assertEquals("$a = $b", 0, bd(a).compareTo(b))
    private val can = listOf(
        Returnable("wire", "Copper Wire", "PCS", sold = "10", max = "10", price = "118.00", gstRate = "18.00"),
        Returnable("bulb", "LED Bulb", "PCS", sold = "5", max = "0", price = "99.99", gstRate = "12.00"),
        Returnable("tape", "Tape", "PCS", sold = "8", max = "3", price = "33.33", gstRate = "18.00"),
        Returnable(null, "Old Line", "PCS", sold = "1", max = "1", price = "5", gstRate = "0"),
    )

    @Test fun `the rate has GST inside it, worked out line by line as the server does`() {
        val l = CreditMaths.lines("b1", can)
        assertEquals(3, l.size) // a line without an item can't be returned
        val s = CreditMaths.sum(listOf(l[0].copy(qty = bd("2")), l[1], l[2].copy(qty = bd("1.5"))), true)
        // 236.00 → 200.00 + 36.00; 1.5 × 33.33 = 50.00 (49.995) → 42.37 + 7.63
        same("3.5", s.qty); same("286.00", s.total); same("242.37", s.value); same("43.63", s.gst)
        val off = CreditMaths.sum(listOf(l[0].copy(qty = bd("2"))), false)
        same("236", off.value); same("0", off.gst)
    }

    @Test fun `Return All takes only what can still come back, on that bill only`() {
        val l = CreditMaths.lines("b1", can) + CreditMaths.lines("b2", can)
        val r = CreditMaths.returnAll(l, "b1")
        same("10", r[0].qty!!); assertNull(r[1].qty); same("3", r[2].qty!!)
        assertEquals(listOf(null, null, null), r.drop(3).map { it.qty })
    }

    @Test fun `changing a saved one keeps its quantity, rate and batch, each saved line once`() {
        val doc = Api.JSON.decodeFromString(
            CreditDoc.serializer(),
            """{"id":"c","number":"CN-0005","date":"2026-11-14","partyId":"p","reason":"Rate difference","settle":"refund","refundMode":"UPI","lines":[
              {"batchId":null,"invoiceId":"b1","itemId":"wire","name":"Copper Wire","unit":"PCS","qty":"2.000","price":"100.00","gstRate":"18"},
              {"batchId":"x9","invoiceId":"b1","itemId":"tape","name":"Tape","unit":"PCS","qty":"1.000","price":"33.33","gstRate":"18"},
              {"invoiceId":null,"itemId":"nut","name":"Nut","unit":"PCS","qty":"4.000","price":"2.00","gstRate":"18"}]}""",
        )
        // the same item twice on the bill: the saved line goes to one of them
        val l = CreditMaths.lines("b1", can + can[0].copy(price = "100.00"), doc) + CreditMaths.loose(doc)
        same("2", l[0].qty!!); same("100", l[0].price); assertNull(l[0].batch)
        assertEquals("x9", l[2].batch)
        assertNull(l[3].qty)
        assertNull(l[4].bill); same("4", l[4].qty!!); assertEquals(CreditLine.SOLD, l[4].batch)
    }

    @Test fun `what is sent - only items with a quantity, the batch only when one was chosen`() {
        val l = CreditMaths.lines("b1", can)
        val b = CreditMaths.body("p", "2026-11-14", "Wrong item", 0, listOf(l[0].copy(qty = bd("2.000")), l[1], l[2].copy(qty = bd("1"), batch = null)))
        assertEquals(
            """{"partyId":"p","date":"2026-11-14","reason":"Wrong item","settle":"adjust","refundMode":"Cash","lines":[{"invoiceId":"b1","itemId":"wire","qty":"2","price":"118","gstRate":"18.00"},{"batchId":null,"invoiceId":"b1","itemId":"tape","qty":"1","price":"33.33","gstRate":"18.00"}]}""",
            b.toString(),
        )
        val counter = CreditMaths.body(null, "2026-11-14", "Other", 3, emptyList()).toString()
        assertEquals("""{"partyId":null,"date":"2026-11-14","reason":"Other","settle":"refund","refundMode":"Bank transfer","lines":[]}""", counter)
    }

    @Test fun `the boxes, the status choice and search`() {
        fun r(no: String, total: String, settle: String = "adjust", x: Boolean = false, bill: String = "INV-0090") =
            CreditRow(id = no, number = no, date = "2026-11-14", partyName = "Mehta Traders", settle = settle, against = listOf(bill), total = total, cancelled = x)
        val rows = listOf(r("CN-0003", "500.50"), r("CN-0002", "236.00", "refund", bill = "INV-0098"), r("CN-0001", "999.00", x = true))
        val (value, count) = CreditMaths.summary(rows)
        same("736.50", value); assertEquals(2, count)
        fun nos(f: Int, q: String = "") = rows.filter { CreditMaths.matches(it, f, q) }.map { it.number }
        assertEquals(3, nos(0).size)
        assertEquals(listOf("CN-0003"), nos(1)); assertEquals(listOf("CN-0002"), nos(2)); assertEquals(listOf("CN-0001"), nos(3))
        assertEquals(listOf("CN-0002"), nos(0, "inv-0098"))
    }
}
