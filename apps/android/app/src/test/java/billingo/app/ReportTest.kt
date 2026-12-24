package billingo.app

import billingo.app.data.BatchSold
import billingo.app.data.BatchStock
import billingo.app.data.ExpenseLine
import billingo.app.data.ExpenseRow
import billingo.app.data.ExpiryStock
import billingo.app.data.MoneyAccount
import billingo.app.data.PartyActivity
import billingo.app.data.PartyBalance
import billingo.app.data.PartyItem
import billingo.app.data.PartyItems
import billingo.app.data.ReportParty
import billingo.app.data.Shop
import billingo.app.data.Statement
import billingo.app.data.StatementParty
import billingo.app.data.StatementRow
import billingo.app.ui.print.Ink
import billingo.app.ui.print.TextOp
import billingo.app.ui.reports.BatchLook
import billingo.app.ui.reports.Col
import billingo.app.ui.reports.Grid
import billingo.app.ui.reports.ReportFiles
import billingo.app.ui.reports.ReportMaths
import billingo.app.ui.reports.Sheet
import billingo.app.ui.reports.Tone
import billingo.app.ui.reports.Words
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reports (step 8.9): the web's figures, columns and files. */
class ReportTest {
    private val w = Words { _, a -> a.joinToString(",") }
    private fun b(s: String) = BigDecimal(s)
    private val per = "01/04/2026 to 31/03/2027"
    private val shop = Shop(name = "Test Shop", address = "12 Main Road", city = "Pune", pin = "411001")

    // periods (the web's periods.ts)

    @Test fun periods() {
        assertEquals("2026-12-01" to "2026-12-31", ReportMaths.period(0, "2026-12-24"))
        assertEquals("2025-12-01" to "2025-12-31", ReportMaths.period(1, "2026-01-05"))
        assertEquals("2028-02-01" to "2028-02-29", ReportMaths.period(1, "2028-03-31"))
        assertEquals("2026-10-01" to "2026-12-31", ReportMaths.period(2, "2026-12-24"))
        assertEquals("2026-04-01" to "2026-06-30", ReportMaths.period(2, "2026-04-01"))
        assertEquals("2026-04-01" to "2027-03-31", ReportMaths.period(3, "2027-03-31"))
        assertEquals("2027-04-01" to "2028-03-31", ReportMaths.period(3, "2027-04-01"))
        assertEquals("Start to Today", ReportMaths.period(4, "2026-12-24").let { ReportMaths.span(it.first, it.second) })
        assertEquals(per, ReportMaths.span("2026-04-01", "2027-03-31"))
    }

    // the list

    @Test fun `built reports come first, batch ones only with batches on`() {
        val name = { k: String -> listOf(k) }
        val no = ReportMaths.list(emptyList(), "", name)
        assertEquals(listOf(R.string.rs_party, R.string.rs_exp), no.take(2).map { it.first })
        assertFalse(no.any { "batch" in it.second || "expiry" in it.second })
        val yes = ReportMaths.list(listOf("batch_no", "exp_date"), "", name)
        assertEquals(listOf("batch", "expiry", "batchsale"), yes.first { it.first == R.string.rs_item }.second.take(3))
        assertFalse(ReportMaths.list(listOf("batch_no"), "", name).any { "expiry" in it.second })
        assertEquals(12, yes.flatMap { it.second }.count { it in ReportMaths.BUILT })
        assertEquals(listOf(R.string.rs_party to listOf("pstmt")), ReportMaths.list(emptyList(), "PSTMT", name))
        assertTrue(ReportMaths.list(emptyList(), "zzz", name).isEmpty())
    }

    @Test fun `a statement opens on the first customer with entries`() {
        val l = listOf(ReportParty("1", "Zed", entries = 2, sales = true), ReportParty("2", "Amit", entries = 1), ReportParty("3", "Aa Supply", sup = true, entries = 5))
        assertEquals("2", ReportMaths.firstParty(l, items = false)?.id)
        assertEquals("1", ReportMaths.firstParty(l, items = true)?.id)
        assertEquals("3", ReportMaths.firstParty(l.takeLast(1), items = false)?.id)
        assertEquals(null, ReportMaths.firstParty(emptyList(), items = false))
    }

    // Party Statement: the web's ledger.test.ts example

    private fun e(date: String, no: String, type: String, dr: String, cr: String, run: String, mode: String = "", kind: String = type) = StatementRow(date = date, no = no, type = type, kind = kind, mode = mode, dr = b(dr), cr = b(cr), run = b(run))
    private val st = Statement(
        party = StatementParty("Ravi Traders", id = "p"), from = "2026-12-01", to = "2026-12-31", open = b("5000"),
        rows = listOf(
            e("2026-12-02", "SAMPLE-001", "Sale", "1033", "0", "6033"), e("2026-12-05", "RCPT-001", "Payment-In", "0", "3000", "3033", "Cash", "Payment received"),
            e("2026-12-10", "SAMPLE-002", "Sale", "2360", "0", "5393"), e("2026-12-18", "CN-001", "Credit note", "0", "236", "5157"),
            e("2026-12-22", "RCPT-002", "Payment-In", "0", "2000", "3157", "UPI", "Payment received"),
        ),
        dr = b("3393"), cr = b("5236"), close = b("3157"),
    )

    @Test fun statement() {
        val v = ReportMaths.statement(st, w) { it }
        assertEquals(listOf("", "Opening balance", "", "", "", "5,000.00 Dr"), v.sheet.rows[0])
        assertEquals(listOf("02/12/2026", "Sale", "SAMPLE-001", "1,033.00", "", "6,033.00 Dr"), v.sheet.rows[1])
        assertEquals(listOf("", "Total", "", "3,393.00", "5,236.00", "3,157.00 Dr"), v.sheet.foot)
        assertEquals("Payment-In|RCPT-001", v.rows[1].key)
        assertEquals(Tone.Good, v.rows[1].tone)
        val g = ReportMaths.statementGrid(st, "Test Shop")
        assertEquals("Party statement · Ravi Traders · 01/12/2026 to 31/12/2026", g.rows[1][0])
        assertEquals(listOf("05/12/2026", "Payment received", "RCPT-001", "", "", b("3000"), b("3033"), "Dr"), g.rows[6])
        assertEquals(1, g.styles[g.rows.size - 1])
        assertEquals(
            "Dear Ravi Traders,\nYour account statement (01/12/2026 to 31/12/2026):\nOpening: 5,000.00 Dr\nBills: 3,393.00\nPayments received: 5,236.00\nBalance: 3,157.00 due from you\n— Test Shop",
            ReportMaths.statementMessage(st, "Test Shop"),
        )
    }

    @Test fun `statement as a ledger`() {
        val l = ReportMaths.ledger(st)
        assertEquals(listOf("Dr|Opening Balance|", "Cr|Sale A/c|Sales", "Dr|Cash|Receipt", "Cr|Sale A/c|Sales", "Dr|Sales Return|Credit Note", "Dr|Bank A/c|Receipt"), l.rows.map { "${it.side}|${it.part}|${it.vch}" })
        assertEquals(listOf(b("8393.00"), b("5236.00"), b("3157.00"), b("8393.00")), listOf(l.dr, l.cr, l.bal, l.total))
        val s = ReportMaths.ledgerSheet(st)
        assertEquals(listOf("", "Dr", "Closing Balance", "", "", "", "3,157.00"), s.rows.last())
        assertEquals(listOf("", "", "Total", "", "", "8,393.00", "8,393.00"), s.foot)
        // an advance closes on the debit side; cancelled bills are left out
        val adv = ReportMaths.ledger(st.copy(open = b("0"), rows = listOf(e("2026-12-01", "X", "Sale", "0", "0", "0"), e("2026-12-01", "R1", "Payment-In", "0", "500", "-500", "Cash"))))
        assertEquals(1, adv.rows.size); assertEquals(b("-500.00"), adv.bal); assertEquals(b("500.00"), adv.total)
    }

    // parties

    private val acts = listOf(
        PartyActivity("a", "Asha", group = "Retail", groupName = "Retail", sn = 2, sale = b("1180"), sr = b("118"), tv = b("900"), cost = b("600"), comm = b("50")),
        PartyActivity("b", "Balu", group = "General", sn = 1, sale = b("590"), tv = b("500"), cost = b("620")),
        PartyActivity("c", "Chand Supply", group = "Suppliers", groupName = "Suppliers", type = "Supplier", sup = true, pn = 1, pur = b("2360")),
        PartyActivity("d", "Quiet", group = "Retail", groupName = "Retail"),
    )

    @Test fun `profit is sale less cost less commission`() {
        val v = ReportMaths.profit(acts, null, per, w)
        assertEquals(listOf(listOf("Asha", "Retail", "2", "900.00", "600.00", "50.00", "250.00", "27.8%"), listOf("Balu", "", "1", "500.00", "620.00", "—", "-120.00", "-24.0%")), v.sheet.rows)
        assertEquals(listOf("Total", "", "3", "1,400.00", "1,220.00", "50.00", "130.00", "9.3%"), v.sheet.foot)
        assertEquals(listOf(Tone.Good, Tone.Bad), v.rows.map { it.tone })
        assertEquals(listOf("Balu"), ReportMaths.profit(acts, "General", per, w).rows.map { it.name })
    }

    @Test fun `sale and purchase by party and by group`() {
        val v = ReportMaths.byParty(acts, 0, per, w)
        assertEquals(listOf("Chand Supply", "Asha", "Balu"), v.rows.map { it.name })
        assertEquals(listOf("2,360", "1,180", "590"), v.rows.map { it.value })
        assertEquals(listOf("Asha", "Customer", "2", "1,180.00", "118.00", "—", "—", "—"), v.sheet.rows[1])
        assertEquals(1, ReportMaths.byParty(acts, 2, per, w).rows.size)
        val g = ReportMaths.byGroup(acts, per, w).sheet
        assertEquals(listOf("Retail", "2", "1", "2", "1,180.00", "66.7%", "118.00", "—", "—"), g.rows[1])
        assertEquals(listOf("Total", "4", "3", "3", "1,770.00", "100%", "118.00", "2,360.00", "—"), g.foot)
    }

    @Test fun `all parties`() {
        val l = listOf(
            PartyBalance("1", "zara", group = "Retail", phone = "9000000001", limit = b("5000"), balance = b("1500.5"), last = "2026-12-01"),
            PartyBalance("2", "Bharat", group = "Suppliers", sup = true, type = "Supplier", balance = b("-2000")), PartyBalance("3", "Chetan", balance = b("0")),
        )
        val v = ReportMaths.parties(l, 0, null, 0, "2026-12-24", w)
        assertEquals(listOf("Bharat", "Chetan", "zara"), v.rows.map { it.name })
        assertEquals("As on 24/12/2026", v.sheet.period)
        assertEquals(listOf("zara", "Customer", "Retail", "9000000001", "", "", "5,000.00", "01/12/2026", "1,500.50 Dr"), v.sheet.rows[2])
        assertEquals("499.50 Cr", v.sheet.foot!!.last())
        assertEquals(listOf(1, 1, 1), listOf(1, 2, 3).map { ReportMaths.parties(l, 0, null, it, "2026-12-24", w).rows.size })
    }

    @Test fun `party items, with and without the category column`() {
        val d = PartyItems(StatementParty("Asha"), listOf(PartyItem("Soap", "Home", "PCS", sq = b("12.5"), sa = b("1475")), PartyItem("Oil", "", "LTR", pq = b("3"), pa = b("300"))))
        assertEquals(listOf("Soap", "Home", "12.5 PCS", "1,475.00", "—", "—"), ReportMaths.items(d, true, per, w).sheet.rows[0])
        val v = ReportMaths.items(d, false, per, w)
        assertEquals(listOf("Total", "", "1,475.00", "", "300.00"), v.sheet.foot)
        assertEquals("300", v.rows[1].value)
    }

    // expenses

    private val accounts = listOf(MoneyAccount("k", kind = "cash", name = "Cash in hand"), MoneyAccount("h", name = "HDFC"))
    private val spent = listOf(
        ExpenseRow(id = "1", number = "EXP-2", date = "2026-12-20", category = "Rent", payee = "Landlord", accountId = "h", mode = "Bank", total = "18000", gst = "0", lines = listOf(ExpenseLine("Shop rent", "1", "18000", 0.0, "18000"))),
        ExpenseRow(id = "2", number = "EXP-1", date = "2026-12-02", category = "Tea", payee = "", accountId = "k", total = "210", gst = "10", lines = listOf(ExpenseLine("Tea ", "3", "50", 0.0, "150"), ExpenseLine("", "1", "60", 0.0, "60"))),
        ExpenseRow(id = "3", number = "EXP-0", date = "2026-11-30", category = "Tea", accountId = "k", total = "99"),
    )

    @Test fun expenses() {
        val l = ReportMaths.inPeriod(spent, "2026-12-01", "2026-12-31")
        assertEquals(2, l.size)
        val v = ReportMaths.expenses(l, accounts, null, null, per, w) { it }
        assertEquals(listOf("02/12/2026", "EXP-1", "Tea", "", "Cash in hand", "Cash", "10.00", "210.00"), v.sheet.rows[1])
        assertEquals(listOf("Landlord", "Tea"), v.rows.map { it.name })
        assertEquals("2|EXP-1", v.rows[1].key)
        assertEquals(1, ReportMaths.expenses(l, accounts, "Tea", null, per, w) { it }.rows.size)
        assertEquals(0, ReportMaths.expenses(l, accounts, "Tea", "h", per, w) { it }.rows.size)
        val c = ReportMaths.expenseCategories(l, accounts, per, w).sheet
        assertEquals(listOf("Tea", "1", "210.00", "—", "10.00", "210.00", "1.2%"), c.rows[1])
        assertEquals(listOf("Total", "2", "210.00", "18,000.00", "10.00", "18,210.00", "100%"), c.foot)
        val i = ReportMaths.expenseItems(l, "Tea", per, w).sheet
        assertEquals(listOf(listOf("Tea", "Tea", "1", "3", "50.00", "150.00"), listOf("(no description)", "Tea", "1", "1", "60.00", "60.00")), i.rows)
    }

    // batches

    private val day = "2026-12-24"
    private fun batch(no: String, exp: String?, qty: String, value: String, id: String? = no) = BatchStock(id, no, null, exp, b(qty), b("10"), b(value), null, "i", "Tablet", "TAB", "STRIP", "15", "s", "Supplier A")

    @Test fun `pack quantities and expiry words`() {
        assertEquals("5 STRIP 3 TAB", ReportMaths.packQty(b("78"), "TAB", "STRIP", "15"))
        assertEquals("2 STRIP", ReportMaths.packQty(b("30"), "TAB", "STRIP", "15"))
        assertEquals("−3 TAB", ReportMaths.packQty(b("-3"), "TAB", "STRIP", "15"))
        assertEquals("53 TAB", ReportMaths.packQty(b("53"), "TAB", "", null))
        assertEquals(listOf("Expired", "In 0 days", "In 1 day", "In 59 days", "In 2 months", "In 3 months", "", ""), listOf("2026-12-23", day, "2026-12-25", "2027-02-21", "2027-02-22", "2027-03-24", "2027-03-25", null).map { ReportMaths.label(it, day) })
    }

    @Test fun `batch report, its choices and the shop's own words`() {
        val l = listOf(batch("A", "2026-12-01", "15", "150"), batch("B", "2027-01-10", "20", "200"), batch("C", "2027-03-01", "30", "300"), batch("D", null, "3", "30"))
        val v = ReportMaths.batches(l, 0, BatchLook(listOf("batch_no", "exp_date"), mapOf("batch" to "Lot"), "mm/yy"), day, w)
        assertEquals(listOf("Item", "Lot", "Expiry", "", "In stock", "Rate", "Value"), v.sheet.cols.map { it.h })
        assertEquals(listOf("Tablet", "A", "12/26", "Expired", "1 STRIP", "10.00", "150.00"), v.sheet.rows[0])
        assertEquals(listOf("Total", "", "", "", "68", "", "680.00"), v.sheet.foot)
        assertEquals(listOf(4, 1, 1, 1, 2), (0..4).map { ReportMaths.batches(l, it, BatchLook(), day, w).rows.size })
        val x = ReportMaths.expiry(ExpiryStock(b("75"), l), 0, null, BatchLook(), day, w)
        assertEquals(3, x.rows.size)
        assertEquals("Jan 2027 In 17 days", x.sheet.rows[1][2])
        assertEquals(0, ReportMaths.expiry(ExpiryStock(rows = l), 0, "other", BatchLook(), day, w).rows.size)
    }

    @Test fun `batch sales`() {
        val l = listOf(BatchSold("i", "Tablet", "TAB", no = "A", expiry = "2027-01-01", qty = b("10"), sale = b("200"), cost = b("150"), profit = b("50")), BatchSold("j", "Syrup", "BTL", no = "B", qty = b("0"), profit = b("-5"), cost = b("5")))
        val v = ReportMaths.batchSales(l, null, BatchLook(listOf("exp_date")), per, w)
        assertEquals(listOf("Tablet", "A", "Jan 2027", "10 TAB", "200.00", "150.00", "50.00", "25.0%"), v.sheet.rows[0])
        assertEquals(listOf("Total", "", "", "", "200.00", "155.00", "45.00", "22.5%"), v.sheet.foot)
        assertEquals("—", v.sheet.rows[1].last())
        assertEquals(1, ReportMaths.batchSales(l, "j", BatchLook(), per, w).rows.size)
    }

    // files

    private fun unzip(b: ByteArray) = ZipInputStream(ByteArrayInputStream(b)).use { z -> generateSequence { z.nextEntry }.map { it.name to z.readBytes() }.toMap() }

    @Test fun `excel has numbers as numbers, words as words, and is good XML`() {
        val g = ReportFiles.grid(Sheet("All <parties>", per, listOf(Col("Party", w = 24), Col("Qty", true, true), Col("Amount", true)), listOf(listOf("A & B \"x\"", "5 PCS", "1,23,456.50"), listOf("007", "8.5%", "—")), listOf("Total", "", "-10.00"), "Sub"), shop)
        assertEquals(listOf("All <parties> · Sub · $per"), g.rows[1])
        assertEquals(listOf("A & B \"x\"", "5 PCS", b("123456.50")), g.rows[4])
        assertEquals(listOf("007", b("8.5"), "—"), g.rows[5])
        assertEquals(setOf(2), g.money)
        val files = unzip(ReportFiles.xlsx(g))
        assertEquals(6, files.size)
        val doc = DocumentBuilderFactory.newInstance()
        files.values.forEach { doc.newDocumentBuilder().parse(ByteArrayInputStream(it)) }
        val x = String(files.getValue("xl/worksheets/sheet1.xml"))
        assertTrue(x.contains("""<c r="C5" s="3"><v>123456.50</v></c>"""))
        assertTrue(x.contains("""<c r="A5" s="0" t="inlineStr"><is><t xml:space="preserve">A &amp; B &quot;x&quot;</t></is></c>"""))
        assertTrue(x.contains("""<c r="C8" s="1"><v>-10.00</v></c>"""))
        assertEquals(listOf("A", "Z", "AA", "AB"), listOf(0, 25, 26, 27).map { ReportFiles.column(it) })
        ReportFiles.xlsx(Grid("a/b:c", listOf(listOf("x")), listOf(5), 4, emptyMap(), emptySet()))
    }

    @Test fun `pdf turns sideways, goes on to new pages, and keeps every word on the paper`() {
        val ink = Ink { s, px, _ -> s.length * px * 0.55f }
        fun sheet(n: Int, rows: Int) = Sheet("Report", per, (1..n).map { Col("Head $it", it > 2) }, (1..rows).map { r -> (1..n).map { "a long long value $r" } }, (1..n).map { "9,99,99,999.00" }, "A very long party name that goes on")
        val one = ReportFiles.pages(sheet(6, 5), shop, ink)
        assertEquals(1, one.size); assertTrue(one[0].w < one[0].h)
        val many = ReportFiles.pages(sheet(9, 120), shop, ink)
        assertTrue(many.size > 3); assertTrue(many[0].w > many[0].h)
        many.forEachIndexed { i, p ->
            val words = p.ops.filterIsInstance<TextOp>()
            assertEquals(1, words.count { it.s == "Page ${i + 1}" }); assertEquals(1, words.count { it.s == "Head 1" })
            words.forEach { assertTrue(it.s, it.x >= 0 && it.x + ink.width(it.s, it.px, it.w) <= p.w && it.y <= p.h) }
        }
        // every row is on some page, once
        assertEquals(120, many.sumOf { p -> p.ops.filterIsInstance<TextOp>().count { it.x < 60 && it.s.startsWith("a long") } })
    }
}
