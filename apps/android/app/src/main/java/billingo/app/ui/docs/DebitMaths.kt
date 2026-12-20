package billingo.app.ui.docs

import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseRow
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.sale.BillMaths
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Debit notes (step 8.7e, design 7.4f): goods sent back to a supplier. The server keeps one bill
 * for each note and takes the note off that bill; what is more than the bill's dues stays as credit
 * with the supplier. The sums use the shared purchase maths; the server's figure is the one saved.
 */
object DebitMaths {
    /** The server's reasons (DN_REASONS). */
    val REASONS = listOf("Damaged goods", "Expired goods", "Wrong item sent", "Extra quantity", "Rate difference", "Other")

    /* ───────── the list ───────── */

    /** Returned To Suppliers and how many notes; cancelled ones count in neither. */
    fun summary(rows: List<PurchaseRow>): Pair<BigDecimal, Int> =
        rows.filter { !it.cancelled }.let { l -> l.fold(BigDecimal.ZERO) { a, d -> a + num(d.total) } to l.size }

    /** All / Adjusted / Unused Credit / Cancelled; search by number, supplier or bill. */
    fun matches(d: PurchaseRow, f: Int, query: String): Boolean {
        val left = num(d.balance).signum() > 0
        val ok = when (f) { 1 -> !d.cancelled && !left; 2 -> !d.cancelled && left; 3 -> d.cancelled; else -> true }
        if (!ok) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || (d.number + " " + d.partyName + " " + d.against).lowercase().contains(q)
    }

    /* ───────── the form ───────── */

    /** One item that can go back. [max] null: a saved line that is not on the bill, kept as it was. [pack]: what one [unit] holds. */
    data class Line(
        val item: String, val name: String, val hsn: String, val unit: String, val pack: BigDecimal, val max: BigDecimal?,
        val rate: BigDecimal, val disc: BigDecimal, val gst: BigDecimal, val batch: String?, val batchNo: String, val expiry: String?, val qty: BigDecimal? = null,
    ) {
        /** the rate after the line's own discount */
        val net: BigDecimal get() = rate - rate * disc.movePointLeft(2)
    }

    private fun packOf(s: String?) = num(s).takeIf { it.signum() > 0 } ?: BigDecimal.ONE

    /**
     * A bill's items, each with what can still go back: what was bought less what [others] (its other
     * debit notes that are not cancelled) already returned, counted in the item's own unit, the same
     * batch first. Changing a saved note: its quantities and rates are filled in, every saved line once.
     */
    fun lines(bill: PurchaseDoc, others: List<PurchaseDoc>, saved: PurchaseDoc? = null): List<Line> {
        class Back(val item: String?, val batch: String?, var qty: BigDecimal)
        val back = others.filter { !it.cancelled }.flatMap { d -> d.lines.map { Back(it.itemId, it.batchId, num(it.qty) * packOf(it.packSize)) } }
        val src = bill.lines.filter { it.itemId != null }
        val left = src.map { num(it.qty) * packOf(it.packSize) }.toMutableList()
        for (sameBatch in listOf(true, false)) src.forEachIndexed { k, l ->
            for (b in back) {
                if (b.item != l.itemId || (sameBatch && b.batch != l.batchId)) continue
                val take = b.qty.min(left[k])
                left[k] -= take; b.qty -= take
            }
        }
        val mine = saved?.lines.orEmpty().filter { it.itemId != null }.toMutableList()
        val out = src.mapIndexed { k, l ->
            val m = mine.firstOrNull { it.itemId == l.itemId && it.unit == l.unit && it.batchId == l.batchId } ?: mine.firstOrNull { it.itemId == l.itemId && it.unit == l.unit }
            if (m != null) mine.remove(m)
            val s = m ?: l
            Line(l.itemId!!, l.name, l.hsn, l.unit, packOf(l.packSize), left[k].divide(packOf(l.packSize), 3, RoundingMode.DOWN), num(s.rate), num(s.discPct), num(s.gstRate), s.batchId, s.batchNo, s.expiry, m?.let { num(it.qty) })
        }
        return out + mine.map(::kept)
    }

    private fun kept(l: billingo.app.data.PurchaseLine) =
        Line(l.itemId!!, l.name, l.hsn, l.unit, packOf(l.packSize), null, num(l.rate), num(l.discPct), num(l.gstRate), l.batchId, l.batchNo, l.expiry, num(l.qty))

    /** A saved note made without a bill (on the computer). */
    fun loose(saved: PurchaseDoc): List<Line> = saved.lines.filter { it.itemId != null }.map(::kept)

    fun returnAll(lines: List<Line>): List<Line> = lines.map { l -> if (l.max == null) l else l.copy(qty = l.max.takeIf { it.signum() > 0 }) }

    /** How the note is counted: as its bill was (rates with or without GST, reverse charge, the bill's discount), or as it was saved. */
    data class Terms(
        val incl: Boolean = false, val rcm: Boolean = false, val inter: Boolean = false, val roundOff: Boolean = true, val chGst: Boolean = false,
        val transport: BigDecimal = BigDecimal.ZERO, val labour: BigDecimal = BigDecimal.ZERO,
        val discPct: BigDecimal = BigDecimal.ZERO, val discAmt: BigDecimal = BigDecimal.ZERO, val discOn: BigDecimal = BigDecimal.ZERO,
    )

    private fun terms(d: PurchaseDoc) = Terms(d.pricesInclTax, d.reverseCharge, num(d.igst).signum() > 0, discPct = num(d.billDiscPct), discAmt = num(d.billDiscount), discOn = num(d.itemsTotal))

    fun terms(bill: PurchaseDoc?, saved: PurchaseDoc?): Terms = when {
        saved != null -> terms(saved).copy(roundOff = saved.roundOff, chGst = saved.chargeGst, transport = num(saved.transport), labour = num(saved.labour))
        // transport and labour paid on the bill don't come back with the goods
        bill != null -> terms(bill)
        else -> Terms()
    }

    private fun chosen(lines: List<Line>) = lines.filter { (it.qty?.signum() ?: 0) > 0 }

    private fun bill(lines: List<Line>, t: Terms, gstOn: Boolean, amt: BigDecimal?) = BillMaths.Bill(
        mode = if (gstOn) BillMaths.Mode.Gst else BillMaths.Mode.None, incl = t.incl, inter = t.inter, roundOff = t.roundOff,
        lines = chosen(lines).map { BillMaths.Line(it.qty!!, it.rate, it.disc, if (gstOn) it.gst else BigDecimal.ZERO) },
        bdiscP = t.discPct.takeIf { it.signum() > 0 }, bdisc = amt?.takeIf { it.signum() > 0 }, chTr = t.transport, chLab = t.labour, chGst = t.chGst, rcm = t.rcm,
    )

    /** A bill's discount in rupees, for the part that goes back: all of it when everything does. */
    private fun discount(lines: List<Line>, t: Terms, gstOn: Boolean): BigDecimal? {
        if (t.discPct.signum() > 0 || t.discAmt.signum() <= 0 || t.discOn.signum() <= 0) return null
        val items = BillMaths.purchase(bill(lines, t, gstOn, null)).items
        return BillMaths.round2(t.discAmt.multiply(items).divide(t.discOn, MathContext.DECIMAL128)).min(items)
    }

    fun totals(lines: List<Line>, t: Terms, gstOn: Boolean): BillMaths.Totals = BillMaths.purchase(bill(lines, t, gstOn, discount(lines, t, gstOn)))

    fun qty(lines: List<Line>): BigDecimal = chosen(lines).fold(BigDecimal.ZERO) { a, l -> a + l.qty!! }

    /** What comes off the bill, and what stays as credit with the supplier. A changed note's own share of the bill is free again. */
    fun split(total: BigDecimal, bill: PurchaseDoc?, saved: PurchaseDoc?): Pair<BigDecimal, BigDecimal> {
        if (bill == null) return BigDecimal.ZERO to total
        val own = bill.settlements.filter { it.kind == "debit_note" && saved != null && it.number == saved.number }.fold(BigDecimal.ZERO) { a, s -> a + num(s.amount) }
        val off = total.min(num(bill.balance) + own)
        return off to total - off
    }

    private fun plain(v: BigDecimal) = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    /** The body of POST / PUT /purchases for a debit note. */
    fun body(partyId: String, billId: String?, date: String, reason: String, lines: List<Line>, t: Terms, gstOn: Boolean, saved: PurchaseDoc?): JsonObject = buildJsonObject {
        put("kind", "debit_note"); put("number", ""); put("date", date); put("dueDate", JsonNull); put("partyId", partyId)
        put("supplierRef", saved?.supplierRef.orEmpty()); put("pricesInclTax", t.incl); put("roundOff", t.roundOff)
        if (saved != null && gstOn) put("chargeGst", t.chGst)
        put("billDiscPct", if (t.discPct.signum() > 0) JsonPrimitive(plain(t.discPct)) else JsonNull)
        put("billDiscAmt", discount(lines, t, gstOn)?.takeIf { it.signum() > 0 }?.let { JsonPrimitive(plain(it)) } ?: JsonNull)
        put("transport", plain(t.transport)); put("labour", plain(t.labour))
        put("lines", JsonArray(chosen(lines).map { l ->
            buildJsonObject {
                put("itemId", l.item); put("name", l.name); put("hsn", l.hsn); put("unit", l.unit); put("qty", plain(l.qty!!))
                put("rate", plain(l.rate)); put("discPct", plain(l.disc)); put("gstRate", plain(if (gstOn) l.gst else BigDecimal.ZERO))
                if (l.batch != null) put("batchId", l.batch)
            }
        }))
        put("againstId", billId?.let(::JsonPrimitive) ?: JsonNull); put("reason", reason); put("notes", saved?.notes.orEmpty())
    }
}
