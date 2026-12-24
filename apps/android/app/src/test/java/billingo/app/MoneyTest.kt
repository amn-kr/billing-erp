package billingo.app

import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BookEntry
import billingo.app.data.Cheque
import billingo.app.data.ExpenseLine
import billingo.app.data.ExpenseRow
import billingo.app.data.MemoryStore
import billingo.app.data.MoneyAccount
import billingo.app.ui.money.MoneyMaths
import billingo.app.ui.money.OnceKey
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expenses, bank and cash books, cheques (step 8.8). */
class MoneyTest {
    private fun bd(s: String) = BigDecimal(s)
    private fun same(a: String, b: BigDecimal) = assertEquals("$a = $b", 0, bd(a).compareTo(b))

    @Test fun `every shared example expense gives the web's answers`() {
        val all = Json.parseToJsonElement(javaClass.classLoader!!.getResource("maths.json")!!.readText()).jsonObject["expenses"]!!.jsonArray.map { it.jsonObject }
        assertTrue(all.size >= 5)
        for (e in all) {
            val t = MoneyMaths.totals(e["lines"]!!.jsonArray.map { it.jsonObject }.map { bd(it["amt"]!!.jsonPrimitive.content) to bd(it["gst"]!!.jsonPrimitive.content) }, e["reverseCharge"]!!.jsonPrimitive.boolean)
            val x = e["expect"]!!.jsonObject
            assertEquals(e["name"].toString(), x["total"]!!.jsonPrimitive.content to x["gst"]!!.jsonPrimitive.content, t.total.toPlainString() to t.gst.toPlainString())
        }
    }

    @Test fun `typed amounts keep one point and two paise`() {
        assertEquals("1250.50", MoneyMaths.typed("₹1,250.509"))
        assertEquals("1.23", MoneyMaths.typed("1.2.3"))
        assertEquals("100", MoneyMaths.plain(bd("100.00")))
        assertEquals("33.33", MoneyMaths.plain(MoneyMaths.rate(bd("100"), bd("3"))))
    }

    private fun x(no: String, date: String, cat: String, total: String, gst: String = "0", payee: String = "") = ExpenseRow(id = no, number = no, date = date, category = cat, total = total, gst = gst, payee = payee, lines = listOf(ExpenseLine("Line of $no")))

    @Test fun `expenses, their boxes, categories and search`() {
        val rows = listOf(x("EXP-3", "2026-12-20", "Rent", "18000", payee = "Gupta Estates"), x("EXP-2", "2026-12-01", "Tea", "118", "18"), x("EXP-1", "2026-11-30", "Rent", "17000"))
        val (spent, gst) = MoneyMaths.expenseSummary(rows, "2026-12-24")
        same("18118", spent); same("18", gst)
        assertEquals(listOf("EXP-3", "EXP-1"), rows.filter { MoneyMaths.expenseMatches(it, "Rent", "") }.map { it.number })
        assertEquals(listOf("EXP-3"), rows.filter { MoneyMaths.expenseMatches(it, null, "gupta") }.map { it.number })
        assertEquals(listOf("EXP-2"), rows.filter { MoneyMaths.expenseMatches(it, null, "line of exp-2") }.map { it.number })
        val by = MoneyMaths.byCategory(rows)
        assertEquals(2, by["Rent"]!!.first); same("35000", by["Rent"]!!.second)
    }

    @Test fun `the book's periods, also over the new year, and money in and out`() {
        assertEquals("2025-12", MoneyMaths.lastMonth("2026-01-15"))
        assertEquals("2026-11", MoneyMaths.lastMonth("2026-12-24"))
        assertTrue(MoneyMaths.inPeriod("2025-12-31", MoneyMaths.Period.Last, "2026-01-15"))
        val (a, b) = MoneyMaths.inOut(listOf(BookEntry("1", "2026-12-01", "500.50"), BookEntry("2", "2026-12-02", "-200"), BookEntry("3", "2026-12-03", "-0.50")))
        same("500.50", a); same("200.50", b)
    }

    private val cash = MoneyAccount("c", "cash")
    private val hdfc = MoneyAccount("h", "bank", "HDFC", accountNo = "50200012345678")
    private val sbi = MoneyAccount("s", "bank", "SBI", isDefault = true)

    @Test fun `what a transfer is called, and the usual bank`() {
        assertEquals("deposit", MoneyMaths.moveKind(cash, hdfc))
        assertEquals("withdraw", MoneyMaths.moveKind(hdfc, cash))
        assertEquals("transfer", MoneyMaths.moveKind(hdfc, sbi))
        assertNull(MoneyMaths.moveKind(cash, cash)); assertNull(MoneyMaths.moveKind(null, sbi))
        assertEquals("s", MoneyMaths.usualBank(listOf(cash, hdfc, sbi))!!.id)
        assertNull(MoneyMaths.usualBank(listOf(cash)))
        assertEquals("••• 5678", MoneyMaths.mask(hdfc.accountNo)); assertEquals("", MoneyMaths.mask(""))
    }

    @Test fun `cheques to clear and issued, their choice and search`() {
        fun c(id: String, dir: String, amt: String, st: String = "pending", party: String = "") = Cheque(id = id, dir = dir, number = "PR-$id", date = "2026-12-01", ref = "00$id", party = party, amount = amt, status = st)
        val rows = listOf(c("1", "in", "100.25"), c("2", "in", "50", "cleared"), c("3", "out", "70", party = "Kanpur Cable"), c("4", "in", "10", "bounced"), c("5", "in", "1"))
        val s = MoneyMaths.chequeSummary(rows)
        assertEquals(2, s.toClear); same("101.25", s.inAmount); same("70", s.outAmount)
        assertEquals(listOf("4"), rows.filter { MoneyMaths.chequeMatches(it, 3, "") }.map { it.id })
        assertEquals(listOf("3"), rows.filter { MoneyMaths.chequeMatches(it, 0, "kanpur") }.map { it.id })
    }

    @Test fun `the same save keeps its one-time key, a changed one gets a new key`() {
        val k = OnceKey()
        val a = k.of("one")
        assertEquals(a, k.of("one"))
        assertNotEquals(a, k.of("two"))
    }

    @Test fun `saving sends the key, changing and cancelling send the passcode`() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            val api = Api(server.url("/").toString(), MemoryStore())
            fun ok(body: String = "{\"id\":\"e1\",\"number\":\"EXP-0001\"}") = server.enqueue(MockResponse().setResponseCode(200).setBody(body))
            val body = buildJsonObject { put("payee", "Test") }
            ok(); api.saveExpense(body, "K1")
            server.takeRequest().let { assertEquals("POST /api/expenses", it.method + " " + it.path); assertEquals("K1", it.getHeader("Idempotency-Key")) }
            ok(); api.saveExpense(body, "K1", "e1", "1234")
            server.takeRequest().let { assertEquals("PUT /api/expenses/e1", it.method + " " + it.path); assertEquals("1234", it.getHeader(Api.PASSCODE_HEADER)); assertNull(it.getHeader("Idempotency-Key")) }
            ok("{\"match\":false,\"diff\":\"-20.00\",\"number\":\"CB-0002\"}")
            assertEquals("-20.00", api.countCash("80", "2026-12-24", "K2").diff)
            assertEquals("K2", server.takeRequest().getHeader("Idempotency-Key"))
            server.enqueue(MockResponse().setResponseCode(403).setBody("{\"message\":\"Enter the passcode\",\"code\":\"passcode\"}"))
            try { api.undoCheque("q1"); org.junit.Assert.fail() } catch (e: ApiError) { assertEquals(Api.PASSCODE, e.code) }
            assertEquals("/api/banking/cheques/q1/undo", server.takeRequest().path)
        } finally { server.shutdown() }
    }
}
