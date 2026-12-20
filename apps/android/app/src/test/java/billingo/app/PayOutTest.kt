package billingo.app

import billingo.app.data.Due
import billingo.app.data.PaidBill
import billingo.app.data.PaymentMade
import billingo.app.data.PurchaseRow
import billingo.app.data.ReceiptAlloc
import billingo.app.data.ReceiptDoc
import billingo.app.ui.docs.PurchaseMaths
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Payments made to suppliers (step 8.7d). */
class PayOutTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun same(a: String, b: BigDecimal) = assertEquals(0, bd(a).compareTo(b))
    private fun p(no: String, date: String, amt: String, mode: String = "Cash", ref: String = "", bill: String? = null, cancelled: Boolean = false) =
        PaymentMade(id = no, number = no, date = date, partyName = "Kanpur Cable", mode = mode, ref = ref, amount = amt, cancelled = cancelled, bills = listOfNotNull(bill?.let { PaidBill(it, amt) }))

    @Test fun `the boxes, the mode choice and search`() {
        val rows = listOf(p("PO-0004", "2026-12-20", "500.50", "UPI", "UTR 77"), p("PO-0003", "2026-12-02", "1000", bill = "PB-0009"), p("PO-0002", "2026-12-01", "900", cancelled = true), p("PO-0001", "2026-11-30", "70", "Cheque", "000123"))
        val bills = listOf(PurchaseRow(id = "a", number = "PB-1", date = "2026-12-01", total = "300", balance = "120.25"), PurchaseRow(id = "b", number = "PB-2", date = "2026-12-01", total = "300", balance = "300", cancelled = true))
        val (month, still) = PurchaseMaths.paySummary(rows, bills, "2026-12-20")
        same("1500.50", month); same("120.25", still)
        fun nos(f: Int, q: String = "") = rows.filter { PurchaseMaths.payMatches(it, f, q) }.map { it.number }
        assertEquals(4, nos(0).size)
        assertEquals(listOf("PO-0003"), nos(1))
        assertEquals(listOf("PO-0004"), nos(2))
        assertEquals(listOf("PO-0001"), nos(4))
        assertEquals(listOf("PO-0002"), nos(5))
        assertEquals(listOf("PO-0004"), nos(0, "utr 77"))
        assertEquals(listOf("PO-0003"), nos(0, "pb-0009"))
    }

    private val dues = listOf(Due("a", balance = "100"), Due("b", balance = "200"))
    private val saved = ReceiptDoc(id = "x", number = "PO-1", date = "2026-12-01", amount = "150", mode = "UPI", accountId = "hdfc", allocations = listOf(ReceiptAlloc("a", "30"), ReceiptAlloc("b", "110")))

    @Test fun `a changed payment keeps its own split until the amount or a tick changes`() {
        val keep = PurchaseMaths.paySplit(dues, setOf("a", "b"), bd("150.00"), saved)
        assertEquals(listOf("a" to bd("30"), "b" to bd("110")), keep.to); same("10", keep.advance)
        val more = PurchaseMaths.paySplit(dues, setOf("a", "b"), bd("160"), saved)
        assertEquals(listOf("a" to bd("100"), "b" to bd("60")), more.to); same("0", more.advance)
        assertEquals(listOf("b" to bd("150")), PurchaseMaths.paySplit(dues, setOf("b"), bd("150"), saved).to)
        assertEquals(listOf("a" to bd("100"), "b" to bd("50")), PurchaseMaths.paySplit(dues, setOf("a", "b"), bd("150"), null).to)
    }

    @Test fun `a changed payment keeps its bank account while the mode stays`() {
        assertEquals("hdfc", PurchaseMaths.keepAccount(saved, "UPI"))
        assertNull(PurchaseMaths.keepAccount(saved, "Bank transfer"))
        assertNull(PurchaseMaths.keepAccount(null, "UPI"))
    }
}
