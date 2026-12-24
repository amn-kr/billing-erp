package billingo.app.ui.reports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import billingo.app.R
import billingo.app.data.Shop
import billingo.app.ui.print.FillOp
import billingo.app.ui.print.Ink
import billingo.app.ui.print.InvoicePdf
import billingo.app.ui.print.LineOp
import billingo.app.ui.print.Page
import billingo.app.ui.print.PFmt
import billingo.app.ui.print.TextOp
import billingo.app.ui.print.width
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/*
 * The files a report is sent as (step 8.9): the same PDF and Excel as the web makes
 * (apps/web/src/features/reports/Shell.tsx, lib/files.ts), in English with the same columns,
 * made on the phone. Laying out is plain Kotlin, so it can be tested.
 */

/** A column: [n] figures on the right, [int] figures that are not money, [w] its share of the width. */
class Col(val h: String, val n: Boolean = false, val int: Boolean = false, w: Int? = null) { val w = w ?: if (n) 14 else 20 }

/** A report as it is printed: [period] is "01/04/2026 to 31/03/2027" or "As on 24/12/2026". */
class Sheet(val title: String, val period: String, val cols: List<Col>, val rows: List<List<String>>, val foot: List<String>? = null, val sub: String = "")

/** An Excel sheet: text or BigDecimal in each cell; [styles] row → 1 header, 3 title; [money] columns shown with 2 decimals. */
class Grid(val name: String, val rows: List<List<Any>>, val widths: List<Int>, val freeze: Int, val styles: Map<Int, Int>, val money: Set<Int>)

object ReportFiles {
    private val NUMBER = Regex("""-?\d+(\.\d+)?""")
    /** "1,250.50" and "8.5%" are numbers in Excel; "—" and "5 PCS" stay words. */
    fun number(v: String): Any = v.replace(",", "").removeSuffix("%").let { if (NUMBER.matches(it)) BigDecimal(it) else v }

    fun shopName(s: Shop) = s.name.ifBlank { "My Business" }

    fun grid(o: Sheet, shop: Shop): Grid {
        fun cells(r: List<String>) = r.mapIndexed { i, v -> if (o.cols[i].n) number(v) else v }
        val rows = mutableListOf<List<Any>>(listOf(shopName(shop)), listOf(o.title + (if (o.sub.isEmpty()) "" else " · " + o.sub) + " · " + o.period), emptyList(), o.cols.map { it.h })
        o.rows.forEach { rows += cells(it) }
        val styles = mutableMapOf(0 to 3, 3 to 1)
        if (o.foot != null) { rows += emptyList<Any>(); rows += cells(o.foot); styles[rows.size - 1] = 1 }
        return Grid(o.title, rows, o.cols.map { it.w }, 4, styles, o.cols.indices.filter { o.cols[it].n && !o.cols[it].int }.toSet())
    }

    // Excel

    private fun esc(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            // characters XML does not allow
            c < ' ' && c != '\n' && c != '\t' -> {}
            else -> append(c)
        }
    }
    /** 0 → A, 27 → AB */
    fun column(i: Int): String = (if (i >= 26) column(i / 26 - 1) else "") + ('A' + i % 26)

    /** The .xlsx file: a zip of small XML files, with the web's four looks (plain, header, title, money). */
    fun xlsx(g: Grid): ByteArray {
        val head = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + "\n"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val sheet = buildString {
            append(head).append("""<worksheet xmlns="$main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="${g.freeze}" topLeftCell="A${g.freeze + 1}" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
            g.widths.forEachIndexed { i, w -> append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
            append("</cols><sheetData>")
            g.rows.forEachIndexed { ri, r ->
                append("""<row r="${ri + 1}">""")
                val st = g.styles[ri]
                r.forEachIndexed { ci, v ->
                    if (v == "") return@forEachIndexed
                    val at = column(ci) + (ri + 1)
                    val s = when { st == 1 -> 1; st == 3 -> 2; v is BigDecimal && ci in g.money -> 3; else -> 0 }
                    if (v is BigDecimal) append("""<c r="$at" s="$s"><v>${v.toPlainString()}</v></c>""")
                    else append("""<c r="$at" s="$s" t="inlineStr"><is><t xml:space="preserve">${esc(v.toString())}</t></is></c>""")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val font = """<name val="Calibri"/>"""
        val files = listOf(
            "[Content_Types].xml" to """<Types xmlns="$pkg/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""",
            "_rels/.rels" to """<Relationships xmlns="$pkg/relationships"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<workbook xmlns="$main" xmlns:r="$rel"><sheets><sheet name="${esc(g.name.replace(Regex("""[\\/?*\[\]:]"""), " ").take(30))}" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="$pkg/relationships"><Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$rel/styles" Target="styles.xml"/></Relationships>""",
            "xl/styles.xml" to """<styleSheet xmlns="$main"><fonts count="3"><font><sz val="11"/>$font</font><font><b/><sz val="11"/>$font</font><font><b/><sz val="14"/>$font</font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE3F3F0"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="4"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/><xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs></styleSheet>""",
        ).map { (n, x) -> n to head + x } + ("xl/worksheets/sheet1.xml" to sheet)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> files.forEach { (n, x) -> z.putNextEntry(ZipEntry(n)); z.write(x.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    // PDF

    private const val TEXT = 0xFF151B2E.toInt()
    private const val GREY = 0xFF5B6478.toInt()
    private const val HEAD = 0xFF0F766E.toInt()
    private const val LINE = 0xFFE3E6EE.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** A4 pages, sideways with more than 6 columns; every page repeats the shop, the report's name and the column heads. */
    fun pages(o: Sheet, shop: Shop, ink: Ink): List<Page> {
        // the web's sizes are in points; the paper is drawn in CSS pixels (4 px = 3 pt)
        fun px(pt: Float) = pt / 0.75f
        val land = o.cols.size > 6
        val pw = if (land) 841.89f else 595.28f
        val ph = if (land) 595.28f else 841.89f
        val l = 34f; val r = pw - 34f; val wide = r - l
        val pages = mutableListOf<Page>()
        fun text(x: Float, y: Float, s: String, size: Float, bold: Boolean = false, argb: Int = TEXT, right: Boolean = false, max: Float = 0f) {
            fun w(v: String) = ink.width(v, px(size), bold) * 0.75f
            var v = s
            if (max > 0 && w(v) > max) { while (v.length > 1 && w("$v…") > max) v = v.dropLast(1); v = "$v…" }
            pages.last().ops += TextOp(v, px(if (right) x - w(v) else x), px(y), px(size), if (bold) 700 else 400, argb)
        }
        val total = o.cols.sumOf { it.w }
        var x = l
        val xs = o.cols.map { c -> val w = wide * c.w / total; (x to w).also { x += w } }
        fun cell(i: Int, y: Float, s: String, size: Float, bold: Boolean, argb: Int = TEXT) {
            val (cx, cw) = xs[i]
            if (o.cols[i].n) text(cx + cw - 4, y, s, size, bold, argb, right = true, max = cw - 6) else text(cx + 4, y, s, size, bold, argb, max = cw - 6)
        }
        var y = 0f
        fun head() {
            pages += Page(px(pw), px(ph)); y = 46f
            text(l, y, shopName(shop), 13f, bold = true, max = wide * 0.55f); text(r, y, o.title, 12f, bold = true, right = true); y += 14
            val addr = listOf(shop.address.orEmpty(), listOf(shop.city.orEmpty(), shop.pin.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")).filter { it.isNotBlank() }.joinToString(", ")
            text(l, y, addr, 8.5f, argb = GREY, max = wide * 0.45f); text(r, y, (if (o.sub.isEmpty()) "" else o.sub + "  |  ") + o.period, 8.5f, argb = GREY, right = true, max = wide * 0.53f); y += 12
            pages.last().ops += FillOp(px(l), px(y), px(wide), px(20f), 0f, HEAD)
            o.cols.forEachIndexed { i, c -> cell(i, y + 13, c.h, 8f, true, WHITE) }
            y += 20
        }
        fun foot() = text(r, ph - 24, "Page ${pages.size}", 7.5f, argb = GREY, right = true)
        fun row(cells: List<String>, bold: Boolean = false) {
            if (y > ph - 50) { foot(); head() }
            y += 14
            cells.forEachIndexed { i, v -> cell(i, y, v, 8.5f, bold) }
            pages.last().ops += LineOp(px(l), px(y + 5), px(r), px(y + 5), LINE, px(0.4f))
        }
        head()
        o.rows.forEach { row(it) }
        if (o.foot != null) row(o.foot, true)
        foot()
        return pages
    }

    // making and sending them

    private fun name(title: String, sub: String) = listOf(title, sub).filter { it.isNotBlank() }.joinToString(" ").replace(Regex("""[\\/:*?"<>|\s]+"""), " ").trim().take(80)

    suspend fun pdf(ctx: Context, o: Sheet, shop: Shop): File = withContext(Dispatchers.Default) {
        val f = InvoicePdf.Fonts(ctx)
        InvoicePdf.write(ctx, pages(o, shop, f.ink), name(o.title, o.sub), f)
    }

    suspend fun excel(ctx: Context, g: Grid, sub: String): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
        // only the newest few are kept
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        File(dir, name(g.name, sub) + ".xlsx").apply { writeBytes(xlsx(g)) }
    }

    private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** Android's Share for the file, or WhatsApp itself with [text] typed in ([whatsApp]; Share when it is not on the phone). False when nothing opened. */
    fun send(ctx: Context, file: File, whatsApp: Boolean = false, text: String = ""): Boolean {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = if (file.extension == "xlsx") XLSX else "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri); putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            if (text.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (whatsApp) for (p in listOf("com.whatsapp", "com.whatsapp.w4b")) try { ctx.startActivity(Intent(i).setPackage(p)); return true } catch (_: ActivityNotFoundException) {}
        return try { ctx.startActivity(Intent.createChooser(i, if (whatsApp) ctx.getString(R.string.pdf_no_wa) else file.nameWithoutExtension)); true } catch (_: ActivityNotFoundException) { false }
    }
}
