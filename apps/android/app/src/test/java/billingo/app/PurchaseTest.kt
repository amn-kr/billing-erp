package billingo.app

import billingo.app.data.Api
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseRow
import billingo.app.ui.docs.DocMaths
import billingo.app.ui.docs.PurchaseMaths
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

/** Purchase Bills (step 8.7a, design 7.4f): the boxes, the status choice, search, badges and the page's figures. */
class PurchaseTest {
    private val today = "2026-11-16"
    private fun same(a: String, b: BigDecimal) = assertEquals("$a = $b", 0, BigDecimal(a).compareTo(b))
    private fun r(no: String, date: String, total: String, balance: String, ref: String = "", due: String? = null, x: Boolean = false) =
        PurchaseRow(id = no, number = no, supplierRef = ref, date = date, dueDate = due, partyName = "Kanpur Cables", total = total, balance = balance, cancelled = x)
    private val rows = listOf(
        r("PB-0031", "2026-11-10", "60119.00", "60119.00", "KC/2026/884", due = "2026-11-12"),
        r("PB-0030", "2026-11-05", "500.50", "200.25", due = "2026-12-05"),
        r("PB-0029", "2026-10-02", "6608.00", "0.00"),
        r("PB-0028", "2026-11-01", "999.00", "0.00", x = true),
    )

    @Test fun `this month and still to pay leave out cancelled bills`() {
        val (bought, dues) = PurchaseMaths.summary(rows, today)
        same("60619.50", bought); same("60319.25", dues)
    }

    @Test fun `the choice and search, also by the supplier's bill number`() {
        fun nos(f: Int, q: String = "") = rows.filter { PurchaseMaths.matches(it, f, q) }.map { it.number }
        assertEquals(4, nos(0).size)
        assertEquals(listOf("PB-0031", "PB-0030"), nos(1)); assertEquals(listOf("PB-0029"), nos(2)); assertEquals(listOf("PB-0028"), nos(3))
        assertEquals(listOf("PB-0031"), nos(0, " kc/2026/884 ")); assertEquals(4, nos(0, "kanpur").size)
    }

    @Test fun `badges`() = assertEquals(
        listOf(DocMaths.State.Overdue(4), DocMaths.State.PartPaid, DocMaths.State.Paid, DocMaths.State.Cancelled),
        rows.map { PurchaseMaths.state(it, today) },
    )

    @Test fun `the page reads what the server sends`() {
        val json = """{"id":"p","kind":"bill","number":"PB-0031","supplierRef":"KC/2026/884","supplierDate":null,"chargeGst":false,"reverseCharge":true,"date":"2026-11-10","dueDate":"2026-11-25",
          "party":{"id":"k","name":"Kanpur Cables","gstin":"","gstType":"regular","phone":""},"taxMode":"gst","billDiscPct":null,"transport":"100.00","labour":"50.50","total":"1150.50","balance":"650.50","source":"PO-0011","sourceId":"o",
          "lines":[{"batchId":"b","batchNo":"B-2410","mfg":null,"expiry":"2027-03-31","batchMrp":null,"id":"l","itemId":"i","name":"Wire","hsn":"","qty":"10.000","unit":"PCS","packSize":null,"rate":"100.00","discPct":"0","gstRate":"18","amount":"1000.00"}],
          "settlements":[{"kind":"payment","number":"PM-0018","date":"2026-11-12","mode":"UPI","amount":"500.00","ref":"","accountId":null,"atBill":false}]}"""
        val d = Api.JSON.decodeFromString(PurchaseDoc.serializer(), json)
        same("150.50", PurchaseMaths.charges(d)); same("500", PurchaseMaths.paid(d)); same("0", PurchaseMaths.paid(d.copy(cancelled = true)))
        assertEquals("B-2410", d.lines[0].batchNo); assertEquals("PO-0011", d.source)
    }
}
