package billingo.app.ui.docs

import billingo.app.data.CreditDoc
import billingo.app.data.CreditLine
import billingo.app.data.CreditRow
import billingo.app.data.Returnable
import billingo.app.data.ShopSettings
import billingo.app.ui.sale.BillMaths
import java.math.BigDecimal
import java.math.MathContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Credit notes (step 8.6e-2, design 7.4e): the list's boxes and choice, and the sums of New Credit
 * Note, kept apart from the screens so they can be tested. The sums follow the server
 * (writeCreditNote): quantity × rate with GST inside it; the server's figure is the one saved.
 */
object CreditMaths {
    private fun num(s: String?) = DocMaths.num(s)

    /* ───────── the list ───────── */

    /** Returns Value and Credit Notes (count); cancelled ones count in neither. */
    fun summary(rows: List<CreditRow>): Pair<BigDecimal, Int> =
        rows.filter { !it.cancelled }.let { l -> l.fold(BigDecimal.ZERO) { a, c -> a + num(c.total) } to l.size }

    /** All / Adjusted / Refunded / Cancelled; search by number, name or bill. */
    fun matches(c: CreditRow, f: Int, query: String): Boolean {
        val ok = when (f) { 1 -> !c.cancelled && c.settle != "refund"; 2 -> !c.cancelled && c.settle == "refund"; 3 -> c.cancelled; else -> true }
        if (!ok) return false
        val t = query.trim().lowercase()
        return t.isEmpty() || (c.number + " " + c.partyName + " " + c.against.joinToString(" ")).lowercase().contains(t)
    }

    /* ───────── the form ───────── */

    /** The server's reasons (CN_REASONS) and ways to settle: adjust, or refund by Cash / UPI / Bank transfer. */
    val REASONS = listOf("Damaged goods", "Wrong item", "Extra quantity", "Customer changed mind", "Rate difference", "Other")
    val SETTLE = listOf("adjust" to "Cash", "refund" to "Cash", "refund" to "UPI", "refund" to "Bank transfer")

    /**
     * One item that can come back. [bill] null: an item returned without a bill (added on the
     * computer), kept as it is. [batch]: [CreditLine.SOLD] = the batches the bill sold, null = No batch.
     */
    data class Line(
        val bill: String?, val item: String, val name: String, val unit: String, val max: BigDecimal?, val price: BigDecimal, val gst: String,
        val qty: BigDecimal? = null, val batch: String? = CreditLine.SOLD,
    )

    /** A ticked bill's items. Changing a saved note ([doc]): each gets its saved quantity, rate and batch, every saved line once. */
    fun lines(bill: String, can: List<Returnable>, doc: CreditDoc? = null): List<Line> {
        val mine = doc?.lines.orEmpty().filter { it.invoiceId == bill }.toMutableList()
        return can.filter { it.itemId != null }.map { r ->
            val m = mine.firstOrNull { it.itemId == r.itemId && num(it.price).compareTo(num(r.price)) == 0 } ?: mine.firstOrNull { it.itemId == r.itemId }
            if (m != null) mine.remove(m)
            Line(bill, r.itemId!!, r.name, r.unit, num(r.max), num(m?.price ?: r.price), r.gstRate, m?.let { num(it.qty) }, if (m == null) CreditLine.SOLD else m.batchId)
        }
    }

    /** The saved lines that returned an item without a bill. */
    fun loose(doc: CreditDoc): List<Line> =
        doc.lines.filter { it.invoiceId == null && it.itemId != null }.map { Line(null, it.itemId!!, it.name, it.unit, null, num(it.price), it.gstRate, num(it.qty), it.batchId) }

    /** Return All: everything that can still come back on one bill. */
    fun returnAll(lines: List<Line>, bill: String): List<Line> = lines.map { if (it.bill == bill) it.copy(qty = it.max?.takeIf { m -> m.signum() > 0 }) else it }

    data class Sum(val qty: BigDecimal, val value: BigDecimal, val gst: BigDecimal, val total: BigDecimal)

    /** Each line: quantity × rate to the paisa, its value without GST to the paisa, the GST is the rest (as the server does). */
    fun sum(lines: List<Line>, gstOn: Boolean): Sum {
        var qty = BigDecimal.ZERO; var value = BigDecimal.ZERO; var total = BigDecimal.ZERO
        for (l in lines) {
            val q = l.qty?.takeIf { it.signum() > 0 } ?: continue
            val amt = BillMaths.round2(q * l.price)
            val g = if (gstOn) num(l.gst) else BigDecimal.ZERO
            qty += q; total += amt
            value += BillMaths.round2(amt.divide(BigDecimal.ONE + g.movePointLeft(2), MathContext.DECIMAL128))
        }
        return Sum(qty, value, total - value, total)
    }

    /** GST is counted on a credit note only in a regular GST shop (not composition, not with GST off). */
    fun gstOn(s: ShopSettings): Boolean = s.gstEnabled && (s.data["reg"] as? JsonPrimitive)?.contentOrNull != "composition"

    private fun plain(v: BigDecimal) = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    /** What is sent to the server: only the items with a quantity. */
    fun body(partyId: String?, date: String, reason: String, settle: Int, lines: List<Line>): JsonObject = buildJsonObject {
        put("partyId", partyId?.let(::JsonPrimitive) ?: JsonNull); put("date", date); put("reason", reason)
        put("settle", SETTLE[settle].first); put("refundMode", SETTLE[settle].second)
        put("lines", JsonArray(lines.filter { (it.qty?.signum() ?: 0) > 0 }.map { l ->
            buildJsonObject {
                if (l.batch != CreditLine.SOLD) put("batchId", l.batch?.let(::JsonPrimitive) ?: JsonNull)
                put("invoiceId", l.bill?.let(::JsonPrimitive) ?: JsonNull); put("itemId", l.item)
                put("qty", plain(l.qty!!)); put("price", plain(l.price)); put("gstRate", l.gst)
            }
        }))
    }
}
