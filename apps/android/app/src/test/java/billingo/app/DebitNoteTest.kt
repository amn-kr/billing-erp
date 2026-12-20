package billingo.app

import billingo.app.data.DocParty
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseLine
import billingo.app.data.PurchaseRow
import billingo.app.data.PurchaseSettlement
import billingo.app.ui.docs.DebitMaths
import java.math.BigDecimal
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Debit notes: goods returned to suppliers (step 8.7e). */
class DebitNoteTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun same(a: String, b: BigDecimal?) = assertEquals("$a = $b", 0, bd(a).compareTo(b))
    private val sup = DocParty("k", "Kanpur Cables")
    private fun line(i: String, q: String, r: String, pack: String? = null, batch: String? = null, disc: String = "0", unit: String = "PCS") =
        PurchaseLine(itemId = i, name = i, qty = q, unit = unit, rate = r, gstRate = "18", packSize = pack, batchId = batch, batchNo = batch.orEmpty(), discPct = disc)
    private fun doc(no: String, vararg l: PurchaseLine, kind: String = "bill") = PurchaseDoc(id = no, kind = kind, number = no, party = sup, taxMode = "gst", lines = l.toList())
    private fun List<DebitMaths.Line>.take(vararg q: String?) = mapIndexed { k, l -> l.copy(qty = q.getOrNull(k)?.let(::bd)) }

    @Test fun `what can go back is what was bought less what went back, by batch and pack`() {
        val bill = doc("PB-1", line("w", "40", "70"), line("s", "2", "100", "10", "b1", unit = "BOX"), line("s", "5", "10", batch = "b2"))
        val notes = listOf(doc("DN-1", line("w", "12", "70"), line("s", "7", "10", batch = "b2"), kind = "debit_note"), doc("DN-2", line("w", "9", "70"), kind = "debit_note").copy(cancelled = true))
        val l = DebitMaths.lines(bill, notes)
        same("28", l[0].max)
        // 7 pieces came back from batch b2, which had 5: the other 2 come out of the 2 boxes of 10
        same("0", l[2].max); same("1.8", l[1].max)
        assertNull(l[0].qty)
        val all = DebitMaths.returnAll(l)
        same("28", all[0].qty); assertNull(all[2].qty)
    }

    @Test fun `the bill's discount goes back with the goods, its transport doesn't`() {
        // 40 x 100 + 18% = 4720, less 472 on the bill
        val bill = doc("PB-1", line("w", "40", "100")).copy(itemsTotal = "4720", billDiscAmt = "472", billDiscount = "472", transport = "150")
        val t = DebitMaths.terms(bill, null)
        val l = DebitMaths.lines(bill, emptyList())
        same("4248", DebitMaths.totals(l.take("40"), t, true).total)
        val part = DebitMaths.totals(l.take("10"), t, true)
        same("118", part.billDiscount); same("900", part.taxable); same("162", part.tax); same("1062", part.total)
        // a percent discount stays a percent; without GST there is none
        val p = DebitMaths.terms(bill.copy(billDiscPct = "10"), null)
        same("1062", DebitMaths.totals(l.take("10"), p, true).total)
        same("900", DebitMaths.totals(l.take("10"), p, false).total)
    }

    @Test fun `rates with GST in them and reverse charge follow the bill`() {
        val bill = doc("PB-1", line("w", "10", "118", disc = "50"))
        val l = DebitMaths.lines(bill, emptyList()).take("2")
        same("59", l[0].net)
        same("118", DebitMaths.totals(l, DebitMaths.terms(bill.copy(pricesInclTax = true), null), true).total)
        same("139", DebitMaths.totals(l, DebitMaths.terms(bill, null), true).total)
        same("118", DebitMaths.totals(l, DebitMaths.terms(bill.copy(reverseCharge = true), null), true).total)
    }

    @Test fun `what comes off the bill and what stays as credit`() {
        val bill = doc("PB-1").copy(balance = "500", settlements = listOf(PurchaseSettlement(kind = "debit_note", number = "DN-1", amount = "300"), PurchaseSettlement(number = "PO-1", amount = "90")))
        assertEquals(bd("500") to bd("200"), DebitMaths.split(bd("700"), bill, null))
        // changing DN-1: its own 300 on the bill is free again
        assertEquals(bd("700") to bd("0"), DebitMaths.split(bd("700"), bill, doc("DN-1", kind = "debit_note")))
        assertEquals(bd("0") to bd("700"), DebitMaths.split(bd("700"), null, null))
    }

    @Test fun `a saved note comes back as it was, with a line the bill doesn't have`() {
        val bill = doc("PB-1", line("w", "40", "70"), line("s", "5", "10", batch = "b2"))
        val saved = doc("DN-1", line("s", "2", "9", batch = "b2"), line("x", "1", "30"), kind = "debit_note").copy(notes = "n", roundOff = false, transport = "20", sourceId = "PB-1")
        val l = DebitMaths.lines(bill, emptyList(), saved)
        assertEquals(listOf("w", "s", "x"), l.map { it.item })
        assertNull(l[0].qty); same("2", l[1].qty); same("9", l[1].rate); same("5", l[1].max); same("1", l[2].qty); assertNull(l[2].max)
        val t = DebitMaths.terms(bill, saved)
        // 18 + 30 = 48, GST 8.64, transport 20
        same("76.64", DebitMaths.totals(l, t, true).total)
        val b = DebitMaths.body("k", "PB-1", "2026-12-20", "Other", l, t, true, saved)
        assertEquals("debit_note", b["kind"]!!.jsonPrimitive.content); assertEquals("PB-1", b["againstId"]!!.jsonPrimitive.content)
        assertEquals("n", b["notes"]!!.jsonPrimitive.content); assertEquals("20", b["transport"]!!.jsonPrimitive.content); assertEquals(JsonNull, b["billDiscAmt"])
        val sent = b["lines"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("s", "x"), sent.map { it["itemId"]!!.jsonPrimitive.content })
        assertEquals("b2", sent[0]["batchId"]!!.jsonPrimitive.content); assertNull(sent[1]["batchId"])
        assertEquals(2, DebitMaths.loose(saved).size)
    }

    @Test fun `the boxes, the status choice and search`() {
        fun r(no: String, t: String, bal: String = "0", x: Boolean = false) = PurchaseRow(id = no, number = no, date = "2026-12-01", partyName = "Kanpur Cables", total = t, balance = bal, cancelled = x, against = "PB-$no")
        val rows = listOf(r("DN-1", "100"), r("DN-2", "50.50", "20"), r("DN-3", "900", x = true))
        val (v, c) = DebitMaths.summary(rows)
        same("150.50", v); assertEquals(2, c)
        fun nos(f: Int, q: String = "") = rows.filter { DebitMaths.matches(it, f, q) }.map { it.number }
        assertEquals(listOf("DN-1"), nos(1)); assertEquals(listOf("DN-2"), nos(2)); assertEquals(listOf("DN-3"), nos(3)); assertEquals(listOf("DN-2"), nos(0, "pb-dn-2"))
    }
}
