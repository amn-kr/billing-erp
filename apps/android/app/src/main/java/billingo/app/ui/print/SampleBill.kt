package billingo.app.ui.print

import billingo.app.ui.sale.BillMaths
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The example bill of Settings › Print And Invoice: the web's sampleDoc (features/print/sample.ts), made of
 * names nobody could take for a real customer or item. The shop's own details come from its profile.
 */
object SampleBill {
    /** name, quantity, unit, rate before tax */
    private val ITEMS = listOf(listOf("Item 1", "2", "Pcs", "100"), listOf("Item 2", "5", "Nos", "40"), listOf("Item 3", "1", "Pcs", "250"), listOf("Item 4", "3", "Nos", "75"))
    private const val RATE = "18"
    private const val RECEIVED = "500"

    private fun two(v: BigDecimal) = v.setScale(2, RoundingMode.HALF_UP)
    private fun text(v: BigDecimal) = two(v).toPlainString()

    fun doc(gst: Boolean, state: String, hideCols: List<String> = emptyList()): PDoc {
        val lines = ITEMS.mapIndexed { i, (name, qty, unit, rate) ->
            val r = BigDecimal(rate)
            val taxable = two(BigDecimal(qty) * r)
            val tax = if (gst) two(taxable * BigDecimal(RATE) / BigDecimal(100)) else BigDecimal.ZERO
            PLine(
                batch = "", name = name, code = "ITEM-00${i + 1}", hsn = "9999", brand = "Brand A", series = "Series 1", cat = "Category A", grp = "Group A", qty = qty, unit = unit,
                mrp = text(r * BigDecimal("1.2")), list = text(r * BigDecimal("1.1")), whole = text(r * BigDecimal("0.95")),
                price = text(r), discPct = "0", gst = if (gst) RATE else "0", taxable = text(taxable), tax = text(tax), amount = text(taxable + tax),
            )
        }
        val taxable = lines.sumOf { BigDecimal(it.taxable) }
        val tax = lines.sumOf { BigDecimal(it.tax) }
        val total = (taxable + tax).setScale(0, RoundingMode.HALF_UP)
        val half = two(tax.divide(BigDecimal(2)))
        val balance = total - BigDecimal(RECEIVED)
        return PDoc(
            kind = "invoice", number = "SAMPLE-001", date = "2026-04-01", dueDate = null, mode = "cash", taxMode = if (gst) "gst" else "none", placeOfSupply = state, cancelled = false,
            partyName = "ABC Traders", partyCity = "Sample address, City", partyPhone = "", partyGstin = if (gst) "00AAAAA0000A0Z0" else "", partyAddress = "Sample address", partyPin = "000000", partyState = state,
            tl = TallyRefs(challanNo = "001", poNo = "PO-001", poDate = "2026-03-30", transport = "Sample Transport", deliveryDate = "2026-04-02"),
            refs = listOf("Challan no." to "001"), description = "Sample description.", notes = "", lines = lines,
            billDiscount = "0.00", taxable = text(taxable), cgst = text(half), sgst = text(tax - half), igst = "0.00", tcs = "0.00", transport = "0.00", labour = "0.00", bankCharge = "0.00",
            roundAmount = text(total - taxable - tax), total = text(total), words = BillMaths.amountInWords(total),
            received = text(BigDecimal(RECEIVED)), payMode = "UPI", balance = text(balance), partyBalance = text(balance + BigDecimal(1000)), upi = "example@upi", hideCols = hideCols,
        )
    }
}
