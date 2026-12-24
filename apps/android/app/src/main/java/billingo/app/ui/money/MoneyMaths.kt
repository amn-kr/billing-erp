package billingo.app.ui.money

import billingo.app.data.BookEntry
import billingo.app.data.Cheque
import billingo.app.data.ExpenseRow
import billingo.app.data.MoneyAccount
import billingo.app.ui.docs.DocMaths.num
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * The sums and choices of step 8.8 (design 7.4g). An expense's GST is worked out as on the web and
 * the server (packages/shared expenses.ts), checked by the shared examples in maths.json.
 */
object MoneyMaths {
    private val HUNDRED = BigDecimal(100)
    private fun round2(v: BigDecimal) = v.setScale(2, RoundingMode.HALF_UP)
    fun plain(v: BigDecimal): String = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
    /** only what can stand in an amount: digits and one point, at most two paise */
    fun typed(v: String): String {
        val c = v.filter { it.isDigit() || it == '.' }
        val dot = c.indexOf('.')
        return (if (dot < 0) c else c.substring(0, dot + 1) + c.substring(dot + 1).replace(".", "").take(2)).take(12)
    }

    // expenses

    /** The web's lists: how an expense is paid, and its GST rates. */
    val MODES = listOf("Cash", "UPI", "Bank transfer", "Card", "Cheque")
    val GST = listOf(0, 5, 12, 18, 28)

    /** GST of one line, not rounded: inside the amount, or on top of it under reverse charge. */
    fun gst(amt: BigDecimal, rate: BigDecimal, reverse: Boolean): BigDecimal = when {
        rate.signum() == 0 -> BigDecimal.ZERO
        reverse -> amt.multiply(rate).divide(HUNDRED)
        else -> amt - amt.divide(BigDecimal.ONE + rate.divide(HUNDRED), MathContext.DECIMAL128)
    }

    data class Totals(val total: BigDecimal, val gst: BigDecimal)
    /** An expense's total and GST, each rounded once. */
    fun totals(lines: List<Pair<BigDecimal, BigDecimal>>, reverse: Boolean) = Totals(
        round2(lines.fold(BigDecimal.ZERO) { a, l -> a + l.first }),
        round2(lines.fold(BigDecimal.ZERO) { a, l -> a + gst(l.first, l.second, reverse) }),
    )

    /** What one unit cost, for a line of [qty] and an amount (the web keeps rate = amount ÷ quantity). */
    fun rate(amt: BigDecimal, qty: BigDecimal): BigDecimal = if (qty.signum() <= 0) round2(amt) else amt.divide(qty, 2, RoundingMode.HALF_UP)

    fun expenseMatches(x: ExpenseRow, category: String?, query: String): Boolean {
        if (category != null && x.category != category) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || (listOf(x.number, x.payee, x.category, x.reference, x.notes) + x.lines.map { it.name }).joinToString(" ").lowercase().contains(q)
    }

    /** ↑ Spent This Month and the GST input credit in it. */
    fun expenseSummary(rows: List<ExpenseRow>, today: String): Pair<BigDecimal, BigDecimal> {
        val m = rows.filter { it.date.take(7) == today.take(7) }
        return m.fold(BigDecimal.ZERO) { a, x -> a + num(x.total) } to m.fold(BigDecimal.ZERO) { a, x -> a + num(x.gst) }
    }

    /** Each category's entries and total. */
    fun byCategory(rows: List<ExpenseRow>): Map<String, Pair<Int, BigDecimal>> =
        rows.groupBy { it.category }.mapValues { (_, l) -> l.size to l.fold(BigDecimal.ZERO) { a, x -> a + num(x.total) } }

    // accounts

    /** The bank that UPI, card and bank transfers use. */
    fun usualBank(accounts: List<MoneyAccount>): MoneyAccount? = accounts.filter { !it.cash }.let { b -> b.firstOrNull { it.isDefault } ?: b.firstOrNull() }
    fun mask(no: String) = if (no.isBlank()) "" else "••• " + no.takeLast(4)

    enum class Period { This, Last, All }
    fun inPeriod(date: String, p: Period, today: String): Boolean = when (p) {
        Period.All -> true
        Period.This -> date.take(7) == today.take(7)
        Period.Last -> date.take(7) == lastMonth(today)
    }
    /** "2026-01-15" → "2025-12" */
    fun lastMonth(today: String): String {
        val (y, m) = today.split("-").map { it.toInt() }
        return if (m == 1) "%04d-12".format(java.util.Locale.ROOT, y - 1) else "%04d-%02d".format(java.util.Locale.ROOT, y, m - 1)
    }
    /** ↓ Money In and ↑ Money Out. */
    fun inOut(rows: List<BookEntry>): Pair<BigDecimal, BigDecimal> {
        var a = BigDecimal.ZERO; var b = BigDecimal.ZERO
        rows.forEach { val v = num(it.amt); if (v.signum() > 0) a += v else b -= v }
        return a to b
    }

    /** What moving money from one account to another is called by the server; null when it can't be done. */
    fun moveKind(from: MoneyAccount?, to: MoneyAccount?): String? = when {
        from == null || to == null || from.id == to.id || (from.cash && to.cash) -> null
        from.cash -> "deposit"
        to.cash -> "withdraw"
        else -> "transfer"
    }

    // cheques

    val CHEQUE_STATES = listOf("pending", "cleared", "bounced")
    /** The list's choice: all, pending, cleared, bounced; search by cheque number, party, payment or bill. */
    fun chequeMatches(c: Cheque, f: Int, query: String): Boolean {
        if (f > 0 && c.status != CHEQUE_STATES[f - 1]) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || listOf(c.ref, c.party, c.number, c.against).joinToString(" ").lowercase().contains(q)
    }
    data class ChequeSums(val toClear: Int, val inAmount: BigDecimal, val outAmount: BigDecimal)
    fun chequeSummary(rows: List<Cheque>): ChequeSums {
        val p = rows.filter { it.status == "pending" }
        val i = p.filter { it.received }
        return ChequeSums(i.size, i.fold(BigDecimal.ZERO) { a, c -> a + num(c.amount) }, p.filter { !it.received }.fold(BigDecimal.ZERO) { a, c -> a + num(c.amount) })
    }
}
