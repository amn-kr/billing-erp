package billingo.app.ui.docs

import billingo.app.data.Due
import billingo.app.data.PaymentMade
import billingo.app.data.PurchaseDoc
import billingo.app.data.PurchaseRow
import billingo.app.data.ReceiptDoc
import billingo.app.ui.docs.DocMaths.num
import java.math.BigDecimal

/** The sums and choices of the purchase screens (step 8.7, design 7.4f). Every figure comes from the server. */
object PurchaseMaths {
    fun state(b: PurchaseRow, today: String) = DocMaths.state(b.cancelled, num(b.total), num(b.balance), b.dueDate, today)

    /** Purchase Bills' choice (design KD.pb): All, To Pay, Paid, Cancelled; search by number, supplier or the supplier's bill number. */
    fun matches(b: PurchaseRow, f: Int, query: String): Boolean {
        val due = num(b.balance).signum() > 0
        val ok = when (f) { 1 -> !b.cancelled && due; 2 -> !b.cancelled && !due; 3 -> b.cancelled; else -> true }
        if (!ok) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || (b.number + " " + b.partyName + " " + b.supplierRef).lowercase().contains(q)
    }

    /** Bought This Month and ↑ Still To Pay (every bill's dues); cancelled bills count in neither. */
    fun summary(rows: List<PurchaseRow>, today: String): Pair<BigDecimal, BigDecimal> {
        val live = rows.filter { !it.cancelled }
        return live.filter { it.date.take(7) == today.take(7) }.fold(BigDecimal.ZERO) { a, b -> a + num(b.total) } to
            live.fold(BigDecimal.ZERO) { a, b -> a + num(b.balance) }
    }

    /** Transport and labour as one figure, as the design shows charges. */
    fun charges(d: PurchaseDoc): BigDecimal = num(d.transport) + num(d.labour)

    /** What is paid so far (payments and debit notes); a cancelled bill: nothing. */
    fun paid(d: PurchaseDoc): BigDecimal = if (d.cancelled) BigDecimal.ZERO else (num(d.total) - num(d.balance)).max(BigDecimal.ZERO)

    // 8.7c: purchase orders

    enum class Order { Open, Received, Cancelled }
    fun order(status: String, cancelled: Boolean): Order = when { cancelled || status == "cancelled" -> Order.Cancelled; status == "received" -> Order.Received; else -> Order.Open }

    /** Purchase Orders' choice (design KD.po): All, Open, Received, Cancelled; search by number, supplier or quotation ref. */
    fun orderMatches(o: PurchaseRow, f: Int, query: String): Boolean {
        if (f > 0 && order(o.status, o.cancelled).ordinal != f - 1) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || (o.number + " " + o.partyName + " " + o.supplierRef).lowercase().contains(q)
    }

    /** Open Orders and Open Value. */
    fun orderSummary(rows: List<PurchaseRow>): Pair<Int, BigDecimal> {
        val open = rows.filter { order(it.status, it.cancelled) == Order.Open }
        return open.size to open.fold(BigDecimal.ZERO) { a, o -> a + num(o.total) }
    }

    // 8.7d: payments made

    /** How a supplier is paid (the web's list: no card). */
    val MODES = listOf("Cash", "UPI", "Bank transfer", "Cheque")

    /** Payments Made's choice (design KD.pm): All Modes, the four modes, Cancelled; search by number, supplier, reference or bill. */
    fun payMatches(p: PaymentMade, f: Int, query: String): Boolean {
        val ok = when (f) { 0 -> true; MODES.size + 1 -> p.cancelled; else -> !p.cancelled && p.mode == MODES[f - 1] }
        if (!ok) return false
        val q = query.trim().lowercase()
        return q.isEmpty() || (p.number + " " + p.partyName + " " + p.ref + " " + p.bills.joinToString(" ") { it.number }).lowercase().contains(q)
    }

    /** ↑ Paid This Month, and Still To Pay (every bill's dues); cancelled ones count in neither. */
    fun paySummary(rows: List<PaymentMade>, bills: List<PurchaseRow>, today: String): Pair<BigDecimal, BigDecimal> =
        rows.filter { !it.cancelled && it.date.take(7) == today.take(7) }.fold(BigDecimal.ZERO) { a, p -> a + num(p.amount) } to summary(bills, today).second

    /**
     * What a payment settles: the ticked bills, oldest first. A saved payment whose amount and ticks
     * are untouched keeps its own split (on the web each bill's share can be typed by hand).
     */
    fun paySplit(dues: List<Due>, ticked: Set<String>, amount: BigDecimal, saved: ReceiptDoc?): DocMaths.Split {
        if (saved != null && num(saved.amount).compareTo(amount) == 0 && saved.allocations.map { it.to }.toSet() == ticked) {
            val to = saved.allocations.map { it.to to num(it.amount) }
            return DocMaths.Split(to, amount - to.fold(BigDecimal.ZERO) { a, x -> a + x.second })
        }
        return DocMaths.allocate(dues, ticked, amount)
    }

    /** The bank account a changed payment keeps: its own while the mode stays; a new mode uses the shop's usual account. */
    fun keepAccount(saved: ReceiptDoc?, mode: String): String? = saved?.accountId?.takeIf { saved.mode == mode }
}
