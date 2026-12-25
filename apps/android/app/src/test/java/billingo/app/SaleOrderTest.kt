package billingo.app

import billingo.app.data.AskedPayment
import billingo.app.data.DocLine
import billingo.app.data.DocParty
import billingo.app.data.ItemFull
import billingo.app.data.ListPrice
import billingo.app.data.OrderRow
import billingo.app.data.PartyFull
import billingo.app.data.PriceList
import billingo.app.data.PricedItem
import billingo.app.data.Prices
import billingo.app.data.SaleDoc
import billingo.app.data.ShopSettings
import billingo.app.ui.docs.SaleOrderMaths
import billingo.app.ui.docs.askedMessage
import billingo.app.ui.sale.BillMaths
import billingo.app.ui.sale.SaleMaths
import java.math.BigDecimal
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sale orders (step 8.10b): the lists, an order's rates, and the bill made from one. */
class SaleOrderTest {
    private val led = ItemFull(id = "led", name = "LED Bulb 9W", sale = BigDecimal("85"), gstRate = "12", unit = "PCS", stock = BigDecimal("20"))
    private val sw = ItemFull(id = "sw", name = "Switch", sale = BigDecimal("950"), gstRate = "18", unit = "PCS", packUnit = "BOX", packSize = "10", stock = BigDecimal("25"))
    private val mehta = PartyFull(id = "m", name = "Mehta", group = "Electricians")
    private fun ctx(vararg on: String) = SaleMaths.ctx(
        ShopSettings(gstEnabled = true), "09", listOf(PriceList("def", "Retail", isDefault = true), PriceList("wh", "Wholesale", groups = listOf("Electricians"))),
        Prices(listOf(PricedItem("led", mapOf("def" to ListPrice("85"), "wh" to ListPrice("80"))))), on.toList(), listOf(led, sw), listOf(mehta),
    )
    private fun same(want: String, got: BigDecimal) = assertEquals("$want ≠ $got", 0, BigDecimal(want).compareTo(got))
    private fun L(id: String, qty: String, unit: String = "PCS") = SaleOrderMaths.L(id, id, unit, qty)

    @Test fun `the boxes, the chips and the search`() {
        fun row(no: String, status: String, total: String, by: String = "Ravi", names: List<String> = listOf("LED Bulb 9W")) =
            OrderRow(id = no, number = no, date = "2026-12-24", partyName = "Gupta Electricals", total = total, status = status, cancelled = status == "cancelled", by = by, lineNames = names)
        val all = listOf(row("SO-0004", "open", "100.50"), row("SO-0003", "invoiced", "50"), row("SO-0002", "cancelled", "70"), row("SO-0001", "open", "200", by = "Pooja", names = listOf("Copper Wire")))
        val (n, v) = SaleOrderMaths.summary(all); assertEquals(2, n); same("300.50", v)
        fun found(f: Int, q: String) = all.filter { SaleOrderMaths.matches(it, f, q) }.map { it.number.takeLast(1) }.joinToString("")
        assertEquals("4321", found(0, "")); assertEquals("41", found(1, "")); assertEquals("3", found(2, "")); assertEquals("2", found(3, ""))
        assertEquals("1", found(0, "pooja")); assertEquals("1", found(0, " COPPER ")); assertEquals("432", found(0, "led")); assertEquals("3", found(0, "0003")); assertEquals("4321", found(0, "gupta"))
    }

    @Test fun `an order takes the customer's rates, and a saved line keeps its own`() {
        val c = ctx("pack_loose")
        same("80", SaleOrderMaths.rate(c, null, mehta, L("led", "1"))); same("85", SaleOrderMaths.rate(c, null, null, L("led", "1")))
        same("950", SaleOrderMaths.rate(c, null, null, L("sw", "1", "BOX"))); same("95", SaleOrderMaths.rate(c, null, null, L("sw", "1")))
        val was = SaleDoc("o", "SO-0001", lines = listOf(DocLine(itemId = "led", name = "LED", unit = "PCS", qty = "5", price = "70")))
        same("70", SaleOrderMaths.rate(c, was, mehta, L("led", "9"))); same("950", SaleOrderMaths.rate(c, was, mehta, L("sw", "1", "BOX")))
        same("241", SaleOrderMaths.total(listOf(L("a", "3"))) { BigDecimal("80.25") }) // to the whole rupee
    }

    @Test fun `an item added again adds one, a packed one starts by the box`() {
        val c = ctx("pack_loose")
        val one = SaleOrderMaths.add(c, SaleOrderMaths.add(c, emptyList(), sw), led)
        assertEquals(listOf("BOX" to "1", "PCS" to "1"), one.map { it.unit to it.qty })
        assertEquals(listOf("2", "1"), SaleOrderMaths.add(c, one, sw).map { it.qty })
        assertEquals("PCS", SaleOrderMaths.add(ctx(), emptyList(), sw).single().unit)
        assertTrue(SaleOrderMaths.short(sw, L("sw", "3", "BOX"))); assertFalse(SaleOrderMaths.short(sw, L("sw", "2", "BOX"))); assertFalse(SaleOrderMaths.short(sw.copy(kind = "service"), L("sw", "99")))
    }

    @Test fun `what is missing, and what is sent - never a rate`() {
        assertEquals(SaleOrderMaths.Problem.Customer, SaleOrderMaths.problem(null, listOf(L("led", "1")))); assertEquals(SaleOrderMaths.Problem.Items, SaleOrderMaths.problem("m", emptyList()))
        assertEquals(SaleOrderMaths.Problem.Qty, SaleOrderMaths.problem("m", listOf(L("led", "")))); assertNull(SaleOrderMaths.problem("m", listOf(L("led", "2"))))
        val b = SaleOrderMaths.body("m", "2026-12-24", " Saturday ", listOf(L("led", "2.50")))
        assertEquals("Saturday", b["note"]!!.jsonPrimitive.content); assertEquals(setOf("partyId", "date", "note", "lines"), b.keys)
        assertEquals(mapOf("itemId" to "led", "qty" to "2.5", "unit" to "PCS"), b["lines"]!!.jsonArray.single().jsonObject.mapValues { it.value.jsonPrimitive.content })
    }

    private val order = SaleDoc(
        "o1", "SO-0064", party = DocParty("m", "Mehta"), partyName = "Mehta", notes = "Deliver by Saturday", pricesInclTax = true,
        lines = listOf(DocLine(itemId = "led", name = "LED", unit = "PCS", qty = "10", price = "77", gstRate = "12"), DocLine(itemId = "sw", name = "Switch", unit = "BOX", qty = "2", price = "940", gstRate = "18"), DocLine(itemId = "lost", name = "Gone", unit = "PCS", qty = "1", price = "5")),
    )

    @Test fun `the bill from an order - its rates, its note, linked to it`() {
        val c = ctx("pack_loose"); val (d, n) = SaleMaths.billFromOrder(c, order, "2026-12-25")
        assertEquals(2, n); assertEquals("m", d.partyId); assertFalse(d.cash); assertEquals("2026-12-25", d.date); assertEquals("Deliver by Saturday", d.notes)
        assertEquals(listOf("PCS" to "10", "BOX" to "2"), d.lines.map { it.unit to it.qty }); same("77", d.lines[0].price); same("940", d.lines[1].price); same("12", d.lines[0].gst)
        assertEquals("o1" to "SO-0064", d.fromOrder)
        val body = SaleMaths.body(c, d)
        assertEquals("o1", body["fromOrderId"]!!.jsonPrimitive.content); assertEquals("true", body["pricesInclTax"]!!.jsonPrimitive.content)
        // without the link the order stays open
        assertEquals(JsonNull, SaleMaths.body(c, d.copy(fromOrder = null))["fromOrderId"])
    }

    @Test fun `rates before GST stay before GST, and an unknown customer becomes a cash sale`() {
        val c = ctx("pack_loose"); val (d, _) = SaleMaths.billFromOrder(c, order.copy(pricesInclTax = false, party = null, partyName = "Walk-In Suresh"), "2026-12-25")
        assertTrue(d.cash); assertNull(d.partyId); assertEquals("Walk-In Suresh", d.cashName)
        assertEquals("false", SaleMaths.body(c, d)["pricesInclTax"]!!.jsonPrimitive.content)
        val with = BillMaths.sale(SaleMaths.bill(c, d)); val incl = BillMaths.sale(SaleMaths.bill(c, d.copy(incl = true)))
        assertTrue(with.total > incl.total)
    }

    @Test fun `the WhatsApp receipt says when it still waits`() {
        val p = AskedPayment("1", "PI-0098", "2026-12-24", DocParty("g", "Gupta"), "6200", "UPI", "6358")
        assertEquals("Dear Gupta, we have received 6,200.00 by UPI (ref 6358) on 24/12/2026. Receipt PI-0098 (Pending confirmation). Thank you!", askedMessage(p))
        assertEquals("Dear Gupta, we have received 6,200.00 by UPI on 24/12/2026. Receipt PI-0098. Thank you!", askedMessage(p.copy(reference = "", status = "approved")))
    }
}
