package billingo.app.ui.docs

import billingo.app.data.CommissionAgent
import billingo.app.data.CommissionRule
import java.math.BigDecimal

/**
 * Agent commission (step 8.6f, design 7.4e), kept apart from the screens so it can be tested. The
 * server works out every figure: a bill's commission, less what came back, is earned as the customer
 * pays; what was earned and not yet paid is payable now.
 */
object CommissionMaths {
    private fun num(s: String?) = DocMaths.num(s)

    /* ───────── the list ───────── */

    /** ↑ Payable Now (every agent together, as on the web) and Paid This Month. */
    fun summary(rows: List<CommissionAgent>, today: String): Pair<BigDecimal, BigDecimal> {
        val due = rows.fold(BigDecimal.ZERO) { a, e -> a + num(e.due) }
        val paid = rows.flatMap { it.payouts }.filter { it.date.take(7) == today.take(7) }.fold(BigDecimal.ZERO) { a, p -> a + num(p.amount) }
        return due to paid
    }

    /** All / Payable / No Dues; search by name or mobile. More paid than earned (goods came back later) shows under All. */
    fun matches(e: CommissionAgent, f: Int, query: String): Boolean {
        val sign = num(e.due).signum()
        val ok = when (f) { 1 -> sign > 0; 2 -> sign == 0; else -> true }
        if (!ok) return false
        val t = query.trim().lowercase()
        return t.isEmpty() || e.name.lowercase().contains(t) || e.phone.contains(t.filterNot { it.isWhitespace() })
    }

    /* ───────── an agent's page ───────── */

    /** What becomes payable when the customers pay the rest of their bills. */
    fun waiting(e: CommissionAgent): BigDecimal = (num(e.comm) - num(e.earned)).max(BigDecimal.ZERO)

    enum class Kind { Earned, Part, Pending, Return, Paid }

    /**
     * One line of the Ledger. [other]: the customer, the item that came back, or how it was paid;
     * [earned]: what is earned so far on a part-paid bill; [billId] opens the bill.
     */
    data class Entry(val kind: Kind, val number: String, val date: String, val amount: BigDecimal, val other: String, val billId: String? = null, val earned: BigDecimal = BigDecimal.ZERO)

    /** Bills, returns and payments together, newest first (on one day: the payment, the return, then the bill). */
    fun ledger(e: CommissionAgent): List<Entry> {
        val bills = e.invoices.map { b ->
            val kind = when { b.f >= 1.0 -> Kind.Earned; b.f > 0.0 -> Kind.Part; else -> Kind.Pending }
            Entry(kind, b.number, b.date, num(b.comm), b.partyName, b.id, num(b.earned))
        }
        val returns = e.invoices.flatMap { it.returns }.map { Entry(Kind.Return, it.cn, it.date, num(it.amt), it.item) }
        val paid = e.payouts.map { Entry(Kind.Paid, it.number, it.date, num(it.amount), it.mode) }
        val rank = { k: Kind -> when (k) { Kind.Paid -> 0; Kind.Return -> 1; else -> 2 } }
        return (bills + returns + paid).sortedWith(compareByDescending<Entry> { it.date }.thenBy { rank(it.kind) }.thenByDescending { it.number })
    }

    /* ───────── Commission Rules ───────── */

    /** One category's rule while it is changed: [kind] none / percent / fixed, [value] as typed. */
    data class RuleRow(val category: String, val kind: String, val value: String)

    /** Every item category and every saved rule, by name (the web's list). */
    fun ruleRows(categories: List<String>, saved: List<CommissionRule>): List<RuleRow> {
        val by = saved.associateBy { it.category }
        return (categories.filter { it.isNotBlank() } + by.keys).distinct().sortedBy { it.lowercase() }.map { c ->
            val r = by[c]?.let(::clean)
            RuleRow(c, r?.kind ?: "none", if (r == null || r.kind == "none") "" else plain(num(r.value)))
        }
    }

    /** Only the rules that changed; no value means no commission (as on the web). */
    fun changed(rows: List<RuleRow>, saved: List<CommissionRule>): List<CommissionRule> {
        val by = saved.associateBy { it.category }
        return rows.map { clean(CommissionRule(it.category, it.kind, it.value.ifBlank { "0" })) }.filter { r ->
            val was = clean(by[r.category] ?: CommissionRule(r.category))
            was.kind != r.kind || num(was.value).compareTo(num(r.value)) != 0
        }
    }

    private fun clean(r: CommissionRule) = if (r.kind == "none" || num(r.value).signum() <= 0) CommissionRule(r.category, "none", "0") else r
    fun plain(v: BigDecimal): String = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
}
