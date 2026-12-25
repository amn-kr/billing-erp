package billingo.app.ui.print

import billingo.app.ui.sale.BillMaths
import java.math.BigDecimal
import kotlin.math.floor
import kotlin.math.max

/*
 * The "Tally" layout on the phone: the web's boxed Tally invoice (apps/web/src/features/print/Tally.tsx
 * and the .tl… rules in print.css), box for box in CSS pixels. Every page repeats the whole header;
 * pages before the last end with "continued to page number N"; only the last carries the totals.
 * Every amount comes from the saved bill.
 *
 * Bold (owner, 24 Dec 2026): only the title, the shop's name (30% smaller than in Classic), the two
 * table headings, the bill's Total row and the signature line.
 */

private const val INK = 0xFF151B2E.toInt()
private const val SOFT = 0xFF5B6478.toInt()
/** a batch line under an item's name (the web's td small) */
private const val BATCH = 0xFF66708A.toInt()
/** the web's light line between table rows */
private const val LIGHT = 0xFFE8EAF2.toInt()
private const val STAMP = 0xFFEF4444.toInt()
private const val SIDE = 8f
/** app.css table{font-size:13px}, and .92em of it for headings and the HSN table */
private const val CELL = 13f
private const val HEAD = CELL * 0.92f

/** the narrowest the item names may get before the whole page is printed smaller instead */
private const val NAME_MIN = 150f

private val TMON = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** "01 Apr 2026", as on the approved picture (the web's dMon) */
internal fun dMon(iso: String?): String {
    val p = iso.orEmpty().take(10).split("-")
    if (p.size != 3 || p.any { it.isEmpty() }) return ""
    return "${p[2]} ${TMON.getOrElse((p[1].toIntOrNull() ?: 0) - 1) { "" }} ${p[0]}"
}

/** Math.round(n * 100) / 100 on a plain number, as the web's paper rounds: one bill prints the same paise from both apps. */
private fun webR2(n: Double): BigDecimal = BigDecimal.valueOf(Math.round(n * 100), 2)

/** One row of the HSN table: an HSN code at one GST rate, after the bill discount (the web's hsnRows). */
internal data class HsnRow(val hsn: String, val rate: BigDecimal, val tv: BigDecimal, val tx: BigDecimal)

internal fun hsnRows(d: PDoc): List<HsnRow> {
    val dec = PFmt::dec
    val value = dec(d.taxable) + if (d.chargeGst) dec(d.transport) + dec(d.labour) else BigDecimal.ZERO
    val tv = BillMaths.spread(value, d.lines.map { dec(it.taxable) })
    val tx = BillMaths.spread(dec(d.cgst) + dec(d.sgst) + dec(d.igst), d.lines.map { dec(it.tax) })
    val out = linkedMapOf<String, HsnRow>()
    d.lines.forEachIndexed { i, l ->
        val rate = dec(l.gst)
        val k = "${l.hsn}|${rate.stripTrailingZeros().toPlainString()}"
        val r = out[k] ?: HsnRow(l.hsn, rate, BigDecimal.ZERO, BigDecimal.ZERO)
        out[k] = r.copy(tv = r.tv + tv[i], tx = r.tx + tx[i])
    }
    return out.values.map { it.copy(tv = PFmt.r2(it.tv), tx = PFmt.r2(it.tx)) }
}

/** How many rows each page gets (the web's tallySplit.ts): the tail never splits from the last page. */
internal fun splitPages(heights: List<Float>, rows: Float, cont: Float, tail: Float): List<Int> {
    val out = mutableListOf<Int>()
    var i = 0
    while (i < heights.size && heights.drop(i).sum() + tail > rows) {
        var used = 0f
        var n = 0
        while (i + n < heights.size && used + heights[i + n] <= rows - cont) { used += heights[i + n]; n++ }
        // one row taller than a whole page still goes somewhere
        if (n == 0) n = 1
        out += n
        i += n
    }
    out += heights.size - i
    return out
}

/** One item column: heading lines, the width it asks for (null: the rest), its side, and its text. */
private class TCol(val k: String, val head: List<String>, val w: Float?, val n: Boolean = false, val v: (PLine, Int) -> String)

/** A piece of text in one style. [ratio] 0: the font's own line height, as in the web's tables. */
private class Style(val px: Float, val bold: Boolean = false, val argb: Int = INK, val italic: Boolean = false, val ratio: Float = 1.35f) {
    // browsers round the font's ascent and descent to whole pixels
    val asc = Math.round(px * 0.9052734f).toFloat()
    val desc = Math.round(px * 0.2119141f).toFloat()
    val lh = if (ratio == 0f) asc + desc else px * ratio
    /** from the top of the line to its baseline */
    val base = floor((lh - asc - desc) / 2) + asc
}

/** The same page, [k] times smaller. */
private fun shrink(p: Page, k: Float, w: Float, h: Float) = Page(w, h).apply {
    p.ops.mapTo(ops) { op ->
        when (op) {
            is TextOp -> op.copy(x = op.x / k, y = op.y / k, px = op.px / k, spacing = op.spacing / k)
            is LineOp -> op.copy(x1 = op.x1 / k, y1 = op.y1 / k, x2 = op.x2 / k, y2 = op.y2 / k, w = op.w / k)
            is FrameOp -> op.copy(x = op.x / k, y = op.y / k, w = op.w / k, h = op.h / k, r = op.r / k, stroke = op.stroke / k)
            is FillOp -> op.copy(x = op.x / k, y = op.y / k, w = op.w / k, h = op.h / k, r = op.r / k)
        }
    }
}

/**
 * The bill in the Tally layout. Its columns and boxes need about an A4 sheet: on a smaller one (A5, a sheet
 * on its side) everything prints smaller, only as much as it must, so that no column or amount is cut.
 */
internal fun tally(d: PDoc, o: PrintOpts, biz: Biz, ink: Ink, copy: String): List<Page> {
    val (w, h) = o.size
    var k = 1f
    while (true) {
        val pages = tallyAt(d, o, biz, ink, copy, k, k >= 3f)
        if (pages != null) return if (k == 1f) pages else pages.map { shrink(it, k, w, h) }
        k += 0.05f
    }
}

/** The layout on a sheet [k] times the real one; null when it does not fit there (never null with [must]). */
private fun tallyAt(d: PDoc, o: PrintOpts, biz: Biz, ink: Ink, copy: String, k: Float, must: Boolean): List<Page>? {
    val pw = o.size.first * k
    val ph = o.size.second * k
    val pad = (Opts.MARGIN_PX[o.margin] ?: 30f) * k
    val fs = Opts.TEXT_PX[o.textSize] ?: 12f
    val c = argbOf(o.color)
    val lay = Lay(ink, fs)
    val dec = PFmt::dec
    val m = { v: BigDecimal -> PFmt.money(v, o.grouping) }
    val g = d.taxMode == "gst"
    val dc = d.kind == "challan"
    val q = d.kind == "quotation"
    val inter = dec(d.igst).signum() > 0
    fun show(b: String) = b !in o.hide
    val name = biz.name.ifBlank { "My Business" }
    val sign = o.sign.ifEmpty { "Authorised Signatory" }
    fun state(code: String) = if (code.isEmpty()) "" else "${stateName(code)}, Code : $code"
    val hundred = BigDecimal(100)

    val label = Style(fs * 0.88f, argb = SOFT)
    val body = Style(fs)
    val small = Style(fs * 0.92f)
    val cell = Style(CELL, ratio = 0f)
    val th = Style(HEAD, bold = true, ratio = 0f)

    val left = pad + 1
    val wIn = pw - 2 * pad - 2

    // ---- drawing helpers
    fun width(s: String, st: Style) = ink.width(s, st.px, st.bold)
    fun lines(s: String, st: Style, w: Float) = if (s.isEmpty()) emptyList() else lay.wrap(s, st.px, st.bold, w)
    fun one(p: Page, s: String, x: Float, top: Float, st: Style) { if (s.isNotEmpty()) p.ops += TextOp(s, x, top + st.base, st.px, if (st.bold) 700 else 400, st.argb, italic = st.italic) }
    /** a paragraph: left, centred or right in [w]; nothing at all when empty */
    fun para(s: String, st: Style, w: Float, align: Char = 'l', nowrap: Boolean = false): Blk {
        val ls = if (nowrap) listOf(s).filter { it.isNotEmpty() } else lines(s, st, w)
        return Blk(ls.size * st.lh) { p, x, y ->
            ls.forEachIndexed { i, l ->
                val lx = when (align) { 'c' -> x + (w - width(l, st)) / 2; 'r' -> x + w - width(l, st); else -> x }
                one(p, l, lx, y + i * st.lh, st)
            }
        }
    }
    fun stack(vararg b: Blk?) = lay.stack(b.filterNotNull().map { 0f to it })
    fun gap(h: Float) = Blk(h) { _, _, _ -> }
    fun across(p: Page, x1: Float, x2: Float, y: Float, argb: Int = c) = lay.line(p, x1, y, x2, y, argb)
    fun down(p: Page, x: Float, y1: Float, y2: Float) = lay.line(p, x, y1, x, y2, c)

    // ---- the header, the same on every page
    val half = wIn / 2
    fun address(line: String, city: String, pin: String) = (line.split("\n") + listOf(city, pin).filter { it.isNotEmpty() }.joinToString(", ")).map { it.trim() }.filter { it.isNotEmpty() }
    val lw = half - 2 * SIDE
    /** GSTIN/UIN and State, in two columns */
    fun kv(gstin: String, st: String): Blk {
        fun row(k: String, v: String): Blk { val b = para(": $v", small, lw - 62); return Blk(max(small.lh, b.h)) { p, x, y -> one(p, k, x, y, small); b.draw(p, x + 62, y) } }
        return stack(if (g && gstin.isNotEmpty()) row("GSTIN/UIN", gstin) else null, if (st.isNotEmpty()) row("State", st) else null)
    }
    fun party(lbl: String, who: String, addr: List<String>, gstin: String, st: String) = stack(
        para(lbl, label, lw), para(who, Style(fs * 1.08f), lw), *addr.map { para(it, small, lw) }.toTypedArray(),
        if (addr.isEmpty() && d.partyPhone.isNotEmpty()) para("Phone: ${d.partyPhone}", small, lw) else null, kv(gstin, st),
    )
    val buyAddr = address(d.partyAddress, d.partyCity, d.partyPin)
    val buyState = state(d.partyState.ifEmpty { if (g) d.placeOfSupply else "" })
    val shop = stack(
        if (o.showName) para(name, Style((Opts.NAME_PX[o.nameSize] ?: 20f) * 0.7f, bold = true), lw) else null,
        *(if (o.showAddr) address(biz.address, biz.city, biz.pin) else emptyList()).map { para(it, small, lw) }.toTypedArray(),
        if (o.showPhone && biz.phone.isNotEmpty()) para("Phone: ${biz.phone}", small, lw) else null,
        if (o.showEmail && biz.email.isNotEmpty()) para("Email: ${biz.email}", small, lw) else null,
        if (o.firm.isNotEmpty()) para("Firm Name: ${o.firm}", small, lw) else null,
        kv(biz.gstin, state(biz.stateCode)),
    )
    val sides = listOf(
        shop,
        d.ship.let { s -> val l = if (dc) "Consignee (Deliver to)" else "Consignee (Ship to)"
            if (s == null) party(l, d.partyName, buyAddr, d.partyGstin, buyState) else party(l, s.name, s.address.split("\n").map { it.trim() }.filter { it.isNotEmpty() }, s.gstin, state(s.state)) },
        party("Buyer (Bill to)", d.partyName, buyAddr, d.partyGstin, buyState),
    )
    val t = d.tl
    val terms = if (d.mode == "cash") "Cash" + (if (d.payMode.isNotEmpty()) " · ${d.payMode}" else "") else "Credit" + (if (!d.dueDate.isNullOrEmpty()) " · Due ${dMon(d.dueDate)}" else "")
    val meta = buildList {
        if (!d.hideNo) add((if (dc) "Challan No." else if (q) "Quotation No." else if (d.kind == "credit_note") "Credit Note No." else "Invoice No.") to (d.dcNo ?: d.number))
        add("Dated" to dMon(d.date) + (if (d.time.isNotEmpty()) " · ${d.time}" else ""))
        add(if (dc) "Reference" to (d.dcSub.getOrNull(1) ?: "") else "Challan No." to t.challanNo)
        add(if (q) "Valid Till" to dMon(d.dueDate) else "Mode/Terms of Payment" to (if (dc) "" else terms))
        add("Buyer's Order No." to t.poNo); add("Dated" to dMon(t.poDate))
        add("Quotation No." to (if (q) "" else t.quote)); add(if (g) "E-way Bill No." to t.ewb else "Other References" to "")
        add("Dispatched through" to t.transport); add("Vehicle / Bilty No." to t.vehicle)
        add("Delivery Date" to dMon(t.deliveryDate)); add(if (g) "Place of Supply" to "${stateName(d.placeOfSupply)} (${d.placeOfSupply})" else "Destination" to d.partyCity)
        if (size % 2 == 1) add("" to "")
    }
    val mw = (half - 1) / 2
    val boxes = meta.mapIndexed { i, (k, v) -> val w = mw - 2 * SIDE - (if (i % 2 == 0) 1 else 0); stack(para(k, label, w), para(v, body, w)) }.chunked(2)
    val boxH = boxes.map { r -> max(37f, r.maxOf { it.h } + 9f) }
    val delivery = stack(para("Terms of Delivery", label, half - 1 - 2 * SIDE), para(t.deliveryTerms, body, half - 1 - 2 * SIDE))
    val sideH = sides.mapIndexed { i, b -> b.h + 10f + (if (i < sides.size - 1) 1 else 0) }
    val topH = max(sideH.sum(), boxH.sum() + max(44f, delivery.h + 8f)) + 1f
    fun header(p: Page, y: Float) {
        var yy = y
        sides.forEachIndexed { i, b ->
            b.draw(p, left + SIDE, yy + 5)
            yy += sideH[i]
            if (i < sides.size - 1) across(p, left, left + half, yy - 0.5f)
        }
        val x = left + half
        down(p, x + 0.5f, y, y + topH - 1)
        yy = y
        boxes.forEachIndexed { i, r ->
            r.forEachIndexed { j, b -> b.draw(p, x + 1 + j * mw + SIDE, yy + 4) }
            down(p, x + 1 + mw - 0.5f, yy, yy + boxH[i])
            yy += boxH[i]
            across(p, x + 1, left + wIn, yy - 0.5f)
        }
        delivery.draw(p, x + 1 + SIDE, yy + 4)
        across(p, left, left + wIn, y + topH - 0.5f)
    }

    // ---- the item table
    val anyDisc = !dc && d.lines.any { dec(it.discPct).signum() > 0 }
    fun qn(l: PLine) = dec(l.qty).let { if (it.signum() == 0) BigDecimal.ONE else it }
    fun plain(v: BigDecimal) = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
    val rate = { l: PLine ->
        val disc = dec(l.discPct)
        val v = dec(if (g) l.taxable else l.amount)
        // 100% off: there is no price before the discount to work back to
        val rest = if (disc.signum() > 0 && disc < hundred) 1 - disc.toDouble() / 100 else 1.0
        m(webR2(v.toDouble() / qn(l).toDouble() / rest))
    }
    val cols = buildList {
        add(TCol("sl", listOf("Sl", "No."), 28f) { _, i -> "${i + 1}" })
        add(TCol("name", listOf("Description of Goods"), null) { l, _ -> l.name })
        if (g) add(TCol("hsn", listOf("HSN/SAC"), 68f) { l, _ -> l.hsn })
        if (g && !dc) add(TCol("gst", listOf("GST", "Rate"), 44f, true) { l, _ -> "${plain(dec(l.gst))} %" })
        add(TCol("qty", listOf("Quantity"), 72f, true) { l, _ -> "${PFmt.qty(l.qty)} ${l.unit}" })
        if (!dc) {
            if (g) add(TCol("incl", listOf("Rate", "(Incl. of Tax)"), 72f, true) { l, _ -> m(webR2(dec(l.amount).toDouble() / qn(l).toDouble())) })
            add(TCol("rate", listOf("Rate"), if (g) 64f else 76f, true) { l, _ -> rate(l) })
        }
        add(TCol("per", listOf("per"), 38f) { l, _ -> l.unit })
        if (anyDisc) add(TCol("disc", listOf("Disc.", "%"), 44f, true) { l, _ -> if (dec(l.discPct).signum() > 0) "${plain(PFmt.r2(dec(l.discPct)))} %" else "" })
        if (!dc) add(TCol("amount", listOf("Amount"), 92f, true) { l, _ -> m(dec(if (g) l.taxable else l.amount)) })
    }
    val nameCol = cols.indexOfFirst { it.k == "name" }
    val qtyCol = cols.indexOfFirst { it.k == "qty" }
    val amtCol = cols.indexOfFirst { it.k == "amount" }
    val texts = d.lines.mapIndexed { i, l -> cols.map { it.v(l, i) } }

    // the last page's own rows: description, the sum, discount, taxes, charges, round off
    class Extra(val label: String, val amount: String, val less: Boolean = false)
    val sum = d.lines.fold(BigDecimal.ZERO) { a, l -> a + dec(if (g) l.taxable else l.amount) }
    val qty = d.lines.fold(BigDecimal.ZERO) { a, l -> a + dec(l.qty) }
    val extras = if (dc) emptyList() else buildList {
        fun put(lbl: String, v: String) { if (dec(v).signum() != 0) add(Extra(lbl, m(dec(v)))) }
        if (dec(d.billDiscount).signum() != 0) add(Extra("Discount", "(-)" + m(dec(d.billDiscount)), less = true))
        if (g) { if (inter) add(Extra("IGST", m(dec(d.igst)))) else { add(Extra("CGST", m(dec(d.cgst)))); add(Extra("SGST", m(dec(d.sgst)))) } }
        put("TCS", d.tcs); put("Transport Charge", d.transport); put("Labour Charge", d.labour); put("Bank Comm.", d.bankCharge)
        dec(d.roundAmount).let { if (it.signum() != 0) add(Extra("Round Off", "(${if (it.signum() > 0) "+" else "-"})${m(it.abs())}")) }
    }
    val big = Style(CELL * 1.15f, bold = true, ratio = 0f)
    val total = Style(CELL, bold = true, ratio = 0f)
    val totalText = (if (d.showCurrency) "₹ " else "") + m(dec(d.total))
    val qtyText = if (o.totalQty) PFmt.qty(qty.toPlainString()) else ""

    // widths as the browser shares them: what each column asks for, never less than its text; the name gets the rest
    fun words(s: String, st: Style) = s.split(" ").maxOfOrNull { width(it, st) } ?: 0f
    fun edge(i: Int) = (if (i == 0) 0f else 0.5f) + (if (i == cols.size - 1) 0f else 0.5f)
    val least = cols.mapIndexed { i, col ->
        val cells = texts.maxOfOrNull { if (col.n) width(it[i], cell) else words(it[i], cell) } ?: 0f
        val foot = when (i) { qtyCol -> width(qtyText, total); amtCol -> maxOf(width(totalText, big), width(m(sum), cell), extras.maxOfOrNull { width(it.amount, cell) } ?: 0f); else -> 0f }
        max(maxOf(col.head.maxOf { width(it, th) }, cells, foot) + 10f + edge(i), if (col.k == "name") NAME_MIN else 0f)
    }
    if (!must && least.sum() > wIn) return null
    val asked = cols.mapIndexed { i, col -> max(col.w ?: least[i], least[i]) }
    val cw = if (asked.sum() <= wIn) asked.mapIndexed { i, w -> if (i == nameCol) w + wIn - asked.sum() else w } else {
        // no room (A5): the columns that asked for more than their text give it back, each in the same share
        val over = asked.sum() - wIn
        val spare = asked.indices.sumOf { (asked[it] - least[it]).toDouble() }.toFloat()
        val k = if (spare > 0) (1 - over / spare).coerceIn(0f, 1f) else 0f
        asked.indices.map { least[it] + (asked[it] - least[it]) * k }
    }
    val cx = cw.runningFold(left) { a, w -> a + w }
    fun inner(i: Int) = cw[i] - 10f - edge(i)
    fun cellX(i: Int) = cx[i] + 5f + (if (i == 0) 0f else 0.5f)

    val heads = cols.mapIndexed { i, col -> stack(*col.head.map { para(it, th, inner(i), 'c', nowrap = true) }.toTypedArray()) }
    val headH = heads.maxOf { it.h } + 8.5f
    /** a table row: its cells' blocks, the space above and under the text; the line above it is half its own */
    class Row(val cells: Map<Int, Blk>, val above: Float = 3f, under: Float = 3f, edges: Float = 1f) { val h = (cells.values.maxOfOrNull { it.h } ?: 0f) + above + under + edges }
    val batch = Style(CELL * 0.85f, argb = BATCH, ratio = 0f)
    val rows = d.lines.mapIndexed { r, l ->
        Row(cols.indices.associateWith { i ->
            val col = cols[i]
            val b = para(texts[r][i], cell, inner(i), if (col.n) 'r' else if (col.k == "sl") 'c' else 'l', nowrap = col.n)
            if (i == nameCol && l.batch.isNotEmpty()) stack(b, para(l.batch, batch, inner(i))) else b
        })
    }
    val slant = Style(CELL, italic = true, ratio = 0f)
    val after = buildList {
        if (o.description && d.description.isNotEmpty()) add(Row(mapOf(nameCol to para(d.description, Style(HEAD, italic = true, ratio = 0f), inner(nameCol)))))
        if (!dc) add(Row(mapOf(amtCol to para(m(sum), cell, inner(amtCol), 'r', true)), above = 6f))
        extras.forEach { e ->
            // "Less :" stands 6 px further from "Discount" than a space
            val lbl = para(e.label, slant, inner(nameCol), 'r', true)
            val less = if (e.less) Blk(lbl.h) { p, x, y -> lbl.draw(p, x, y); one(p, "Less :", x + inner(nameCol) - width(" " + e.label, slant) - 6f - width("Less :", slant), y, slant) } else lbl
            add(Row(mapOf(nameCol to less, amtCol to para(e.amount, slant, inner(amtCol), 'r', true))))
        }
    }
    val sumRow = if (dc) -1 else if (o.description && d.description.isNotEmpty()) 1 else 0
    val totalRow = Row(buildMap {
        put(nameCol, para("Total", total, inner(nameCol), 'r', true))
        put(qtyCol, para(qtyText, total, inner(qtyCol), 'r', true))
        if (amtCol >= 0) put(amtCol, para(totalText, big, inner(amtCol), 'r', true))
    }, 5f, 5f, 0.5f)

    // ---- under the table, on the last page
    /** the HSN-wise tax table: columns share the width in the proportion of their text */
    fun hsnTable(list: List<HsnRow>): Blk {
        val hc = Style(HEAD, ratio = 0f)
        val two = BigDecimal(2)
        val tax = dec(d.cgst) + dec(d.sgst) + dec(d.igst)
        fun halfOf(v: BigDecimal) = m(webR2(v.toDouble() / 2))
        val groups = if (inter) listOf("IGST") else listOf("CGST", "SGST/UTGST")
        val data = list.map { r ->
            listOf(r.hsn, m(r.tv)) + (if (inter) listOf(PFmt.pct(r.rate.toPlainString()), m(r.tx)) else PFmt.pct(r.rate.divide(two).toPlainString()).let { listOf(it, halfOf(r.tx), it, halfOf(r.tx)) }) + m(r.tx)
        } + listOf(listOf("Total", m(dec(d.taxable))) + (if (inter) listOf("", m(dec(d.igst))) else listOf("", m(dec(d.cgst)), "", m(dec(d.sgst)))) + m(tax))
        val n = data[0].size
        val headLines = listOf(listOf("HSN/SAC"), listOf("Taxable", "Value")) + groups.flatMap { listOf(listOf("Rate"), listOf("Amount")) } + listOf(listOf("Total", "Tax Amount"))
        val want = (0 until n).map { i -> maxOf(headLines[i].maxOf { width(it, th) }, data.maxOf { width(it[i], hc) }) + 12f + (if (i == 0 || i == n - 1) 0.5f else 1f) }
        val w = want.map { it * wIn / want.sum() }
        val hx = w.runningFold(0f) { a, v -> a + v }
        val rh = hc.lh + 7f
        val h = (data.size + 2) * rh + 1f
        return Blk(h) { p, x, y ->
            fun mid(s: String, a: Int, b: Int, top: Float, st: Style) = one(p, s, x + (hx[a] + hx[b] - width(s, st)) / 2 + (if (a == 0) -0.25f else 0f) + (if (b == n) 0.25f else 0f), top, st)
            for (r in 0..data.size + 2) when (r) {
                // only the grouped headings have a line between their two rows
                1 -> across(p, x + hx[2], x + hx[n - 1], y + 0.5f + rh)
                else -> across(p, x, x + wIn, y + 0.5f + r * rh)
            }
            for (i in 1 until n) down(p, x + hx[i], y + (if (i < n - 1 && i > 2 && i % 2 == 1) 0.5f + rh else 0.5f), y + h - 0.5f)
            one(p, "HSN/SAC", x + 6f, y + 0.5f + rh - th.lh / 2, th)
            for (i in listOf(1, n - 1)) headLines[i].forEachIndexed { k, s -> mid(s, i, i + 1, y + 0.5f + rh - th.lh + k * th.lh, th) }
            groups.forEachIndexed { k, s ->
                mid(s, 2 + 2 * k, 4 + 2 * k, y + 4f, th)
                mid("Rate", 2 + 2 * k, 3 + 2 * k, y + 4f + rh, th)
                mid("Amount", 3 + 2 * k, 4 + 2 * k, y + 4f + rh, th)
            }
            data.forEachIndexed { r, v ->
                val top = y + 4f + (r + 2) * rh
                v.forEachIndexed { i, s ->
                    when {
                        i == 0 && r < data.size - 1 -> one(p, s, x + 6f, top, hc)
                        i % 2 == 0 && i in 2 until n - 1 -> mid(s, i, i + 1, top, hc)
                        else -> one(p, s, x + hx[i + 1] - 6f - (if (i == n - 1) 0f else 0.5f) - width(s, hc), top, hc)
                    }
                }
            }
        }
    }

    /** the two boxes at the foot: what is on the left, and a signature */
    val fw = half - 2 * SIDE
    fun signBox(top: String, under: String, right: Boolean): Pair<Blk, (Page, Float, Float, Float) -> Unit> {
        val w = if (right) fw - 1 else fw
        val a = para(top, Style(fs, bold = true), w, if (right) 'r' else 'l')
        val b = para(under, small, w, if (right) 'r' else 'l')
        return stack(a, b) to { p, x, y, h -> a.draw(p, x, y); b.draw(p, x, y + h - b.h) }
    }
    fun foot(leftBox: Pair<Blk, (Page, Float, Float, Float) -> Unit>, rightBox: Pair<Blk, (Page, Float, Float, Float) -> Unit>): Blk {
        val h = maxOf(86f, leftBox.first.h + 10f, rightBox.first.h + 10f)
        return Blk(h + 1f) { p, x, y ->
            across(p, x, x + wIn, y + 0.5f)
            down(p, x + half + 0.5f, y + 1, y + 1 + h)
            leftBox.second(p, x + SIDE, y + 6, h - 10f)
            rightBox.second(p, x + half + 1 + SIDE, y + 6, h - 10f)
        }
    }
    val tail = buildList {
        val signature = signBox("for $name", sign, true)
        if (dc) { add(foot(signBox("Received by", "Name & Signature", false), signature)); return@buildList }
        if (o.words && show("words")) {
            val eoe = Style(fs * 0.88f, italic = true)
            val ew = width("E. & O.E", eoe)
            val w = wIn - 2 * SIDE - SIDE - ew
            val b = stack(para("Amount Chargeable (in words)", label, w), para(d.words, Style(fs * 1.04f), w))
            add(Blk(b.h + 11f) { p, x, y -> across(p, x, x + wIn, y + 0.5f); b.draw(p, x + SIDE, y + 6); one(p, "E. & O.E", x + wIn - SIDE - ew, y + 6, eoe) })
        }
        if (g && o.taxTable) hsnRows(d).takeIf { it.isNotEmpty() }?.let { add(hsnTable(it)) }
        val tax = dec(d.cgst) + dec(d.sgst) + dec(d.igst)
        if (g && tax.signum() > 0) {
            // the label and the words run on one line; the words wrap under it when long
            val lbl = "Tax Amount (in words) : "
            val lx = width(lbl, label)
            val rest = BillMaths.amountInWords(tax).split(" ").toMutableList()
            var first = ""
            while (rest.isNotEmpty() && lx + width((first + " " + rest[0]).trim(), body) <= wIn - 2 * SIDE) first = (first + " " + rest.removeAt(0)).trim()
            val more = para(rest.joinToString(" "), body, wIn - 2 * SIDE)
            add(Blk(body.lh + more.h + 10f) { p, x, y ->
                one(p, lbl.trim(), x + SIDE, y + 5 + body.base - label.base, label)
                one(p, first, x + SIDE + lx, y + 5, body)
                more.draw(p, x + SIDE, y + 5 + body.lh)
            })
        }
        val notes = d.notes.ifEmpty { o.terms }
        val under = Style(fs * 0.88f)
        fun heading(s: String) = Blk(under.lh) { p, x, y -> one(p, s, x, y, under); lay.line(p, x, y + under.base + 1.5f, x + width(s, under), y + under.base + 1.5f, INK) }
        val parts = mutableListOf<Blk>()
        if (o.declaration.isNotEmpty() && !q) parts += listOf(heading("Declaration"), gap(2f), para(o.declaration.trim().replace(Regex("""\s+"""), " "), small, fw), gap(4f))
        if (notes.isNotEmpty() && show("terms")) parts += listOf(heading("Terms and Conditions"), gap(2f), para(notes, small, fw), gap(4f))
        if (upiOk(d.upi) && !q && show("bank")) {
            // margins of two paragraphs in a row are shared
            if (parts.isEmpty()) parts += gap(2f)
            val grey = Style(fs * 0.92f, argb = SOFT)
            parts += Blk(small.lh) { p, x, y -> one(p, "UPI :", x, y, grey); one(p, d.upi, x + width("UPI : ", grey), y, small) }
            parts += gap(4f)
        }
        val text = stack(*parts.toTypedArray())
        add(foot(text to { p, x, y, _ -> text.draw(p, x, y) }, signature))
    }

    // ---- pages
    val title = docTitle(d, o)
    val head = Style(15f, bold = true)
    val made = "This is a Computer Generated " + (if (dc) "Document" else if (q) "Quotation" else if (d.kind == "credit_note") "Credit Note" else "Invoice")
    val go = Style(fs * 0.92f, italic = true)
    val contH = go.lh + 9f
    val tailH = tail.sumOf { it.h.toDouble() }.toFloat()
    val stamp = if (d.cancelled) Style(fs).lh + 28f else 0f
    val room = ph - 2 * pad - stamp - (head.lh + topH + headH + label.lh + 2f) - 8f
    val end = after.sumOf { it.h.toDouble() }.toFloat() + totalRow.h + tailH
    if (!must && end > room) return null
    val split = splitPages(rows.map { it.h }, room, contH, end)
    val outW = pw - 2 * pad
    var at = 0
    return split.mapIndexed { n, count ->
        val p = Page(pw, ph)
        val last = n == split.size - 1
        var y = pad
        if (d.cancelled) {
            val st = Style(fs, bold = true, argb = STAMP)
            val sp = fs * 0.2f
            val h = st.lh + 16f
            p.ops += FrameOp(pad + 1, y + 1, outW - 2, h - 2, 8f, STAMP, 2f)
            p.ops += TextOp("CANCELLED", pad + (outW - width("CANCELLED", st) - 9 * sp) / 2, y + 8 + st.base, fs, 700, STAMP, sp)
            y += h + 12f
        }
        val name1 = if (n > 0) "$title (Page ${n + 1})" else title
        one(p, name1, pad + (outW - width(name1, head)) / 2, y, head)
        Style(fs * 0.92f, argb = SOFT, italic = true).let { one(p, copy, pad + outW - width(copy, it), y + head.lh - 1 - it.lh, it) }
        y += head.lh + 4f
        val boxTop = y
        val bottom = o.printHeight * k - pad - 6f - label.lh // the box's outer edge
        one(p, made, pad + (outW - width(made, label)) / 2, bottom + 6f, label)
        y += 1f
        header(p, y)
        y += topH

        // the item table, down to the last page's tail or the "continued" line
        val tableTop = y
        val tableEnd = bottom - 1 - (if (last) tailH else contH)
        heads.forEachIndexed { i, b -> b.draw(p, cellX(i), y + 4) }
        y += headH
        across(p, left, left + wIn, y)
        var firstRow = true
        fun row(r: Row) {
            if (!firstRow) across(p, left, left + wIn, y, LIGHT)
            firstRow = false
            r.cells.forEach { (i, b) -> b.draw(p, cellX(i), y + 0.5f + r.above) }
            y += r.h
        }
        for (i in at until at + count) row(rows[i])
        at += count
        if (last) after.forEachIndexed { i, r ->
            val top = y
            row(r)
            if (i == sumRow) across(p, cx[amtCol], left + wIn, top)
        }
        val fillEnd = tableEnd - (if (last) totalRow.h else 0f)
        if (!firstRow && y < fillEnd) across(p, left, left + wIn, y, LIGHT)
        if (last) {
            across(p, left, left + wIn, fillEnd)
            totalRow.cells.forEach { (i, b) -> b.draw(p, cellX(i), fillEnd + 5.5f) }
        }
        for (i in 1 until cols.size) down(p, cx[i], tableTop, tableEnd)
        y = tableEnd
        if (last) tail.forEach { it.draw(p, left, y); y += it.h } else {
            across(p, left, left + wIn, y + 0.5f)
            val s = "continued to page number ${n + 2}"
            one(p, s, left + wIn - SIDE - width(s, go), y + 5, go)
        }
        p.ops += FrameOp(pad + 0.5f, boxTop + 0.5f, outW - 1, bottom - boxTop - 1, 0f, c, 1f)
        p
    }
}
