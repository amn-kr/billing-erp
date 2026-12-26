package billingo.app

import billingo.app.ui.print.Biz
import billingo.app.ui.print.Ink
import billingo.app.ui.print.PrintEdits
import billingo.app.ui.print.PrintOpts
import billingo.app.ui.print.SampleBill
import billingo.app.ui.print.TextOp
import billingo.app.ui.print.columns
import billingo.app.ui.print.paperPages
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Print And Invoice (step 8.10, part 3): what a change saves, and the example bill of the preview. */
class PrintSettingsTest {
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun JsonObject.with(vararg to: Pair<String, JsonElement>) = JsonObject(this + to)
    private val ink = Ink { s, px, _ -> s.length * px * 0.5f }
    private val biz = Biz(name = "Gupta Traders", phone = "9839000000", stateCode = "09", gstin = "09ABCDE1234F1Z5")
    private fun texts(o: PrintOpts, gst: Boolean = true) = paperPages(SampleBill.doc(gst, "09"), o, biz, ink).map { p -> p.ops.filterIsInstance<TextOp>().joinToString(" ") { it.s } }

    @Test fun `parts hide, come back and move, and nothing is listed twice`() {
        var o = PrintOpts.from(json("""{"hide":["bank","words"]}"""))
        assertEquals("""["bank","words","sign"]""", PrintEdits.show(o, "sign", false).second.toString())
        assertEquals("""["words"]""", PrintEdits.show(o, "bank", true).second.toString())
        assertEquals("""["words","bank"]""", PrintEdits.show(o, "bank", false).second.toString())
        assertEquals("bot" to """["terms","bank","sign"]""", PrintEdits.move(o, "bot", 0, 1).let { it.first to it.second.toString() })
        assertEquals("""["title","bill","biz"]""", PrintEdits.move(o, "top", 2, -1).second.toString())
        // past the end: as it was
        assertEquals("""["title","biz","bill"]""", PrintEdits.move(o, "top", 2, 1).second.toString())
        o = PrintOpts.from(json("{}").with(*PrintEdits.reset()))
        assertEquals(PrintOpts(), o)
    }

    @Test fun `amount in words - off in either place shows off, and on turns both on`() {
        assertFalse(PrintEdits.inWords(PrintOpts(words = false)))
        val o = PrintOpts(words = true, hide = listOf("words"))
        assertFalse(PrintEdits.inWords(o))
        val on = PrintOpts.from(json("""{"words":false,"hide":["words"]}""").with(*PrintEdits.setInWords(o, true)))
        assertTrue(PrintEdits.inWords(on))
        assertFalse(PrintEdits.inWords(PrintOpts.from(json("{}").with(*PrintEdits.setInWords(on, false)))))
    }

    @Test fun `a change keeps what the phone does not know, and the other copies and columns`() {
        val was = json("""{"stmt":"accounting","later":1,"copies":{"orig":true,"trip":true}}""")
        val o = PrintOpts.from(was)
        val now = was.with(PrintEdits.copy(o, "dup", true))
        assertEquals("""{"stmt":"accounting","later":1,"copies":{"orig":true,"dup":true,"trip":true}}""", now.toString())
        val cols = o.cols + ("hsn" to o.cols.getValue("hsn").copy(on = true, label = "HSN"))
        val back = PrintOpts.from(now.with(PrintEdits.cols(cols)))
        assertEquals(cols, back.cols)
        assertEquals(listOf("sl", "name", "hsn", "qty", "unit", "rate", "amount"), columns(SampleBill.doc(true, "09"), back).map { it.key })
    }

    @Test fun `the example bill - the web's numbers`() {
        // 200 + 200 + 250 + 225 = 875; 18 % = 157.50; 1032.50 rounds to 1033
        val g = SampleBill.doc(true, "09")
        assertEquals(listOf("875.00", "78.75", "78.75", "0.50", "1033.00", "533.00", "1533.00"), listOf(g.taxable, g.cgst, g.sgst, g.roundAmount, g.total, g.balance, g.partyBalance))
        assertEquals("Rupees One Thousand Thirty Three Only", g.words)
        val p = SampleBill.doc(false, "09")
        assertEquals(listOf("875.00", "0.00", "875.00", "375.00", "none", ""), listOf(p.total, p.cgst, p.taxable, p.balance, p.taxMode, p.partyGstin))
    }

    @Test fun `the preview follows the choices in every layout`() {
        for (theme in listOf("classic", "simple", "tally")) for (paper in listOf("A4", "A5")) for (wide in listOf(false, true)) {
            val o = PrintOpts(theme = theme, paper = paper, landscape = wide, copies = mapOf("orig" to true, "dup" to true, "trip" to false))
            val pages = paperPages(SampleBill.doc(true, "09"), o, biz, ink)
            assertEquals(theme, o.size, pages[0].w to pages[0].h)
            val t = texts(o)
            assertTrue(theme, t.size >= 2 && t.any { "riginal" in it || "ORIGINAL" in it } && t.any { "uplicate" in it || "DUPLICATE" in it })
            assertTrue(theme, t[0].contains("Gupta Traders") && t[0].contains("SAMPLE-001"))
            assertFalse(theme, texts(o.copy(showName = false, showPhone = false)).joinToString(" ").contains("9839000000"))
        }
        assertTrue(texts(PrintOpts(names = mapOf("sale" to "Cash Memo")))[0].contains("Cash Memo", ignoreCase = true))
    }
}
