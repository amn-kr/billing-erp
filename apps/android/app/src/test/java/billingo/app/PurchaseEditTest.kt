package billingo.app

import billingo.app.data.ItemFull
import billingo.app.data.PartyFull
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseLine
import billingo.app.data.PurchaseSettlement
import billingo.app.data.DocParty
import billingo.app.data.Prices
import billingo.app.data.ShopSettings
import billingo.app.ui.sale.PurMaths
import billingo.app.ui.sale.SaleMaths
import java.math.BigDecimal
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** New and Edit Purchase Bill (step 8.7b, design 7.4f): the rates, what stops a save, the dues and what is sent. */
class PurchaseEditTest {
    private fun b(s: String) = BigDecimal(s)
    private fun same(a: String, v: BigDecimal) = assertEquals("$a = $v", 0, b(a).compareTo(v))
    private val wire = ItemFull(id = "w", name = "Wire", sale = b("90"), purchase = b("70"), gstRate = "18", unit = "PCS", stock = b("5"))
    private val syrup = ItemFull(id = "s", name = "Syrup", purchase = b("100"), gstRate = "12", unit = "PCS", packUnit = "BOX", packSize = "10", trackBatch = true, stock = b("30"))
    private val sup = PartyFull(id = "k", name = "Kanpur Cables", kind = "supplier", gstin = "09ABCDE1234F1Z5", balance = b("-500"), creditDays = 15)
    private val far = PartyFull(id = "d", name = "Delhi Wires", kind = "supplier", state = "07")
    private fun ctx(vararg on: String, rcm: Boolean = false) = SaleMaths.ctx(
        ShopSettings(true, JsonObject(mapOf("rcm" to JsonPrimitive(rcm), "chGst" to JsonPrimitive(true), "tcs" to JsonPrimitive(true)))), "09", emptyList(), Prices(emptyList()), on.toList(), listOf(wire, syrup), listOf(sup, far),
    )
    private fun draft(c: SaleMaths.Ctx, vararg l: Pair<ItemFull, String>): SaleMaths.Draft {
        val d = SaleMaths.Draft(date = "2026-12-20", partyId = "k", chgOk = true, pur = PurMaths.Pur())
        return d.copy(lines = l.map { (i, q) -> SaleMaths.newLine(c, d, i).copy(qty = q) })
    }

    @Test fun `a line starts at the last purchase price, by the pack when packs are on`() {
        val c = ctx("pack_loose")
        val d = draft(c, wire to "1", syrup to "1")
        same("70", d.lines[0].price); assertEquals("BOX", d.lines[1].unit); same("100", d.lines[1].price)
        same("10", SaleMaths.rateFor(c, d, syrup, "PCS"))
    }

    @Test fun `GST is added to the rate unless the rates include it, and another state is IGST`() {
        val c = ctx()
        val d = draft(c, wire to "40")
        val t = SaleMaths.totals(c, d)
        same("2800", t.taxable); same("252", t.cgst); same("3304", t.total)
        same("2800", SaleMaths.totals(c, d.copy(pur = PurMaths.Pur(incl = true))).total)
        same("504", SaleMaths.totals(c, d.copy(partyId = "d")).igst)
    }

    @Test fun `GST on charges is asked on each bill, and reverse charge stays out of the total`() {
        val c = ctx(rcm = true)
        assertTrue(c.rcm)
        val d = draft(c, wire to "40").copy(chTr = "100")
        // the shop's setting is for sales; here the supplier's paper decides
        same("3404", SaleMaths.totals(c, d).total)
        same("3422", SaleMaths.totals(c, d.copy(pur = PurMaths.Pur(chGst = true))).total)
        val r = SaleMaths.totals(c, d.copy(pur = PurMaths.Pur(rcm = true)))
        same("2900", r.total); same("504", r.tax)
    }

    @Test fun `a final rate above the rate becomes the rate, never a minus discount`() {
        val l = draft(ctx(), wire to "1").lines[0]
        val up = SaleMaths.withFinal(l, b("80"), buying = true)
        same("80", up.price); same("0", up.disc)
        same("63", SaleMaths.finalRate(SaleMaths.withFinal(l, b("63"), buying = true)))
        assertTrue(SaleMaths.withFinal(l, b("33.33"), buying = true).disc.scale() <= 6)
    }

    @Test fun `what stops a save, in the web's order`() {
        val c = ctx("batch_no")
        val d = draft(c, wire to "1", syrup to "2")
        assertEquals(SaleMaths.Problem.NoParty, PurMaths.problem(c, d.copy(partyId = null, cash = true))!!.first)
        assertEquals(SaleMaths.Problem.NoItems, PurMaths.problem(c, d.copy(lines = emptyList()))!!.first)
        assertEquals(SaleMaths.Problem.NoQty to "Wire", PurMaths.problem(c, draft(c, wire to "0")))
        assertEquals(SaleMaths.Problem.NoRate to "Wire", PurMaths.problem(c, d.copy(lines = d.lines.map { it.copy(price = BigDecimal.ZERO) })))
        assertEquals(SaleMaths.Problem.NoBatch to "Syrup", PurMaths.problem(c, d))
        assertNull(PurMaths.problem(c, d.copy(lines = d.lines.map { it.copy(batchNo = "B1") })))
        // the feature off: no batch is asked
        assertNull(PurMaths.problem(ctx(), d))
    }

    @Test fun `due date follows the supplier's credit days until chosen, and a cash bill is paid in full`() {
        val c = ctx()
        val d = draft(c, wire to "40")
        assertEquals("2027-01-04", PurMaths.due(c, d))
        assertEquals("2027-01-31", PurMaths.due(c, d.copy(pur = PurMaths.Pur(due = "2027-01-31"))))
        assertEquals("2026-12-20", PurMaths.due(c, d.copy(pur = PurMaths.Pur(due = "2026-12-01"))))
        assertEquals("2026-12-20", PurMaths.due(c, d.copy(cash = true)))
        assertTrue(PurMaths.payParts(d, b("3304")).isEmpty())
        same("3304", b(PurMaths.payParts(d.copy(cash = true), b("3304")).single().amount))
        // another supplier: the rates stay, the chosen due date goes
        val o = SaleMaths.withParty(c, d.copy(pur = PurMaths.Pur(due = "2027-01-31")), far)
        assertNull(o.pur!!.due); same("70", o.lines[0].price)
    }

    @Test fun `the body sent to the server`() {
        val c = ctx("batch_no", "exp_date", "mrp", "pack_loose")
        val d = draft(c, syrup to "2").let { x ->
            x.copy(lines = x.lines.map { it.copy(batchNo = " B-2412 ", expiry = "2027-03-31", mrp = "150") }, payTouched = true, pays = listOf(SaleMaths.Pay("UPI", "200", "u1"), SaleMaths.Pay("Cash", "100")),
                pur = PurMaths.Pur(ref = " KC/1 ", refDate = "2026-12-18", chGst = true))
        }
        val j = PurMaths.body(c, d)
        fun s(k: String) = j[k]!!.jsonPrimitive.content
        assertEquals("bill", s("kind")); assertEquals("", s("number")); assertEquals("KC/1", s("supplierRef")); assertEquals("2026-12-18", s("supplierDate")); assertEquals("true", s("chargeGst")); assertEquals("false", s("pricesInclTax"))
        val l = j["lines"]!!.jsonArray[0].jsonObject
        assertEquals("B-2412", l["batchNo"]!!.jsonPrimitive.content); assertEquals("2027-03-31", l["expiry"]!!.jsonPrimitive.content); assertEquals("150", l["batchMrp"]!!.jsonPrimitive.content)
        // 224 in all: the second payment is cut to what is left
        assertEquals(listOf("200", "24"), j["payments"]!!.jsonArray.map { it.jsonObject["amount"]!!.jsonPrimitive.content })
        assertEquals(JsonNull, PurMaths.body(c, draft(c, wire to "1"))["supplierDate"])
        assertFalse("batchNo" in PurMaths.body(c, draft(c, wire to "1"))["lines"]!!.jsonArray[0].jsonObject)
    }

    private val saved = PurchaseDoc(
        id = "p", number = "PB-0002", supplierRef = "KC/9", supplierDate = "2026-12-01", date = "2026-12-02", dueDate = "2026-12-30", party = DocParty("k", "Kanpur Cables"), reverseCharge = false, chargeGst = true,
        pricesInclTax = true, roundOff = false, billDiscPct = "2.00", transport = "50.00", total = "1000.00", balance = "300.00", settledElsewhere = "200.00", notes = "n",
        lines = listOf(PurchaseLine("w", "Wire", "8.000", "PCS", "118.00", "5.000000", "896.80", gstRate = "18.00"), PurchaseLine("s", "Syrup", "1.000", "BOX", "100.00", "0", "100.00", gstRate = "12.00", packSize = "10.000", batchNo = "B1", expiry = "2027-03-31")),
        settlements = listOf(PurchaseSettlement("payment", "PO-1", "2026-12-02", "UPI", "500.00", "r", "acc", true), PurchaseSettlement("payment", "PO-2", "2026-12-05", "Cash", "200.00")),
    )

    @Test fun `a saved bill opens as it was and goes back the same`() {
        val c = ctx("batch_no", "pack_loose")
        val d = PurMaths.fromSaved(c, saved).first!!
        assertEquals("2026-12-30", PurMaths.due(c, d)); assertEquals("2", d.bdiscP)
        val j = PurMaths.body(c, d)
        for ((k, v) in mapOf("supplierRef" to "KC/9", "supplierDate" to "2026-12-01", "dueDate" to "2026-12-30", "chargeGst" to "true", "pricesInclTax" to "true", "roundOff" to "false", "billDiscPct" to "2", "transport" to "50", "notes" to "n"))
            assertEquals(k, v, j[k]!!.jsonPrimitive.content)
        // only the payment made with the bill is the bill's; its account stays
        val p = j["payments"]!!.jsonArray.single().jsonObject
        assertEquals("500", p["amount"]!!.jsonPrimitive.content); assertEquals("acc", p["accountId"]!!.jsonPrimitive.content)
        // what is owed leaves out this bill's own 300, then counts it as it stands now
        same("-200", SaleMaths.before(d, sup)); same("300", SaleMaths.dues(d, b("1000")))
        assertEquals(listOf("Gone"), PurMaths.fromSaved(c, saved.copy(lines = listOf(PurchaseLine("x", "Gone")))).second)
        // a supplier closed since is still on the bill
        val closed = saved.copy(party = DocParty("z", "Old Supplier"))
        assertEquals("Old Supplier", SaleMaths.party(PurMaths.withSupplier(c, closed), PurMaths.fromSaved(c, closed).first!!)!!.name)
    }

    @Test fun `less than was sold takes stock below zero, and only then asks`() {
        val c = ctx("pack_loose")
        val d = PurMaths.fromSaved(c, saved).first!!
        assertTrue(PurMaths.short(c, d).isEmpty())
        // 5 in stock with 8 from this bill: 3 of them are sold, so 2 is not enough
        val less = d.copy(lines = d.lines.map { if (it.itemId == "w") it.copy(qty = "2") else it })
        val (i, q) = PurMaths.short(c, less).single()
        assertEquals("Wire", i.name); same("-1", q)
        // the item taken off the bill altogether
        same("-3", PurMaths.short(c, d.copy(lines = d.lines.drop(1))).single().second)
    }

    // 8.7c: purchase orders

    private fun order(c: SaleMaths.Ctx, vararg l: Pair<ItemFull, String>) = draft(c, *l).let { it.copy(pur = PurMaths.Pur(order = true, notes = "n")) }

    @Test fun `an order needs no rate or batch, is expected in five days and sends no money`() {
        val c = ctx("batch_no", rcm = true)
        val d = order(c, syrup to "2").let { o -> o.copy(lines = o.lines.map { it.copy(price = BigDecimal.ZERO) }) }
        assertNull(PurMaths.problem(c, d))
        assertEquals(SaleMaths.Problem.NoParty, PurMaths.problem(c, d.copy(partyId = null))!!.first)
        assertEquals(SaleMaths.Problem.NoQty, PurMaths.problem(c, order(c, wire to "0"))!!.first)
        val j = PurMaths.body(c, d)
        assertEquals("order", j["kind"]!!.jsonPrimitive.content); assertEquals("2026-12-25", j["dueDate"]!!.jsonPrimitive.content)
        assertTrue(j["payments"]!!.jsonArray.isEmpty())
        for (k in listOf("supplierDate", "reverseCharge", "fromOrderId")) assertFalse(k, k in j)
        assertFalse("batchNo" in j["lines"]!!.jsonArray[0].jsonObject)
        // another supplier keeps the date chosen by hand
        val chosen = d.copy(pur = d.pur!!.copy(due = "2027-01-02"))
        assertEquals("2027-01-02", PurMaths.due(c, SaleMaths.withParty(c, chosen, far)))
    }

    private val savedOrder = PurchaseDoc(
        id = "o", kind = "order", number = "ORD-0001", supplierRef = "Q/7", date = "2026-12-02", dueDate = "2026-12-01", party = DocParty("k", "Kanpur Cables"), status = "open", pricesInclTax = true, transport = "50.00", total = "944.00",
        lines = listOf(PurchaseLine("w", "Wire", "8.000", "PCS", "118.00", "5.000000", "896.80", gstRate = "18.00"), PurchaseLine("x", "Gone", "1.000")),
    )

    @Test fun `a saved order goes back the same, and is never asked about stock`() {
        val c = ctx()
        val d = PurMaths.fromSaved(c, savedOrder.copy(lines = savedOrder.lines.take(1))).first!!
        assertTrue(d.pur!!.order); assertTrue(PurMaths.short(c, d.copy(lines = emptyList())).isEmpty())
        val j = PurMaths.body(c, d)
        assertEquals("order", j["kind"]!!.jsonPrimitive.content); assertEquals("2026-12-01", j["dueDate"]!!.jsonPrimitive.content)
        assertEquals("Q/7", j["supplierRef"]!!.jsonPrimitive.content); assertEquals("50", j["transport"]!!.jsonPrimitive.content)
    }

    @Test fun `convert to bill brings the items and rates, and the bill names its order`() {
        val c = ctx("batch_no")
        val (d, gone) = PurMaths.billFromOrder(c, savedOrder, "2026-12-20")
        assertEquals(listOf("Gone"), gone)
        val l = d.lines.single()
        assertEquals("8", l.qty); same("118", l.price); same("5", l.disc)
        assertFalse(d.pur!!.order); assertEquals("k", d.partyId)
        val j = PurMaths.body(c, d)
        assertEquals("bill", j["kind"]!!.jsonPrimitive.content); assertEquals("o", j["fromOrderId"]!!.jsonPrimitive.content)
        // due by the supplier's credit days, and the goods' total is the order's
        assertEquals("2027-01-04", j["dueDate"]!!.jsonPrimitive.content)
        same("897", SaleMaths.totals(c, d).total)
        assertNull(PurMaths.billFromOrder(c, savedOrder.copy(party = DocParty("z", "Closed")), "2026-12-20").first.partyId)
    }

    @Test fun `the orders list counts only open orders`() {
        fun r(no: String, st: String, x: Boolean = false) = billingo.app.data.PurchaseRow(no, no, date = "2026-12-01", partyName = "Kanpur", total = "100", status = st, cancelled = x)
        val rows = listOf(r("ORD-1", "open"), r("ORD-2", "received"), r("ORD-3", "cancelled", true))
        val (n, v) = billingo.app.ui.docs.PurchaseMaths.orderSummary(rows)
        assertEquals(1, n); same("100", v)
        for ((f, no) in listOf(1 to "ORD-1", 2 to "ORD-2", 3 to "ORD-3")) assertEquals(no, rows.single { billingo.app.ui.docs.PurchaseMaths.orderMatches(it, f, "kanpur") }.number)
        assertEquals(1, rows.count { billingo.app.ui.docs.PurchaseMaths.orderMatches(it, 0, "ord-2") })
    }
}
