package billingo.app.ui.salesman

import billingo.app.data.AskedPayment
import billingo.app.data.BeatHistory
import billingo.app.data.BeatPlan
import billingo.app.data.BeatShift
import billingo.app.data.Due
import billingo.app.data.ItemFull
import billingo.app.data.MyBeat
import billingo.app.data.MyStop
import billingo.app.data.OrderRow
import billingo.app.data.PartyFull
import billingo.app.ui.docs.DocMaths
import billingo.app.ui.sale.BillMaths
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * The field salesman's sums and lists, kept apart from the screens so they can be tested. The server
 * is the boss: a rate, a total and a balance shown before saving are only a preview.
 */
object SmMaths {
    private val ZERO: BigDecimal = BigDecimal.ZERO
    fun num(s: String?): BigDecimal = DocMaths.num(s)

    /** The server's reasons for a visit without an order (packages/shared NO_ORDER_REASONS), in its order. */
    val REASONS = listOf("Shop closed", "Owner not there", "Has enough stock", "Money problem", "Buys from someone else", "Rate is high", "Come later")
    /** packages/shared NO_PAYMENT_REASONS */
    val NO_PAY = listOf("Owner not there", "Will pay next visit", "Will pay online", "Money problem", "Bill does not match", "Shop closed")
    /** packages/shared SHIFT_REASONS; the last one needs a note */
    val SHIFT = listOf("Shop is nearer to that beat", "Shop is closed on this day", "Customer asked for that day", "This beat has too many shops", "Shop has moved", "Other reason")
    val MODES = listOf("Cash", "UPI", "Bank transfer", "Cheque")

    /* ───────── the day ───────── */

    enum class Day { NotStarted, Working, Ended }
    fun day(b: MyBeat): Day = when { b.startedAt == null -> Day.NotStarted; b.endedAt == null -> Day.Working; else -> Day.Ended }

    /** Today's shops in the beat's order; a shop on two of today's beats is one stop. */
    fun stops(b: MyBeat, known: Set<String>): List<MyStop> = b.beats.flatMap { it.customers }.filter { it.id in known }.distinctBy { it.id }

    /** "2026-12-22T04:35:00.000Z" → 10:05 in India, as minutes of the day; null when it can't be read. */
    fun minutes(iso: String): Int? = try {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"), Locale.ROOT).apply { time = f.parse(iso.take(19))!! }
        c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    } catch (_: Exception) { null }

    /** "10:05 am"; Hindi "10:05 सुबह" */
    fun clock(iso: String?, hindi: Boolean): String {
        val m = iso?.let(::minutes) ?: return ""
        val h = m / 60
        val word = if (hindi) when { h < 4 -> "रात"; h < 12 -> "सुबह"; h < 16 -> "दोपहर"; h < 20 -> "शाम"; else -> "रात" } else if (h < 12) "am" else "pm"
        return "%d:%02d %s".format(Locale.ROOT, (h + 11) % 12 + 1, m % 60, word)
    }

    /** 0 = Sunday … 6 = Saturday */
    fun weekday(iso: String): Int {
        val (y, m, d) = iso.take(10).split("-").map { it.toInt() }
        return Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply { clear(); set(y, m - 1, d) }.get(Calendar.DAY_OF_WEEK) - 1
    }

    /* ───────── lists ───────── */

    fun live(o: OrderRow) = !o.cancelled && o.status != "cancelled"
    /** Counts as money taken: not refused and not deleted by the owner. */
    fun taken(p: AskedPayment) = p.status == "pending" || p.status == "approved"
    fun orders(l: List<OrderRow>, party: String, date: String? = null) = l.filter { it.party?.id == party && (date == null || it.date == date) }
    fun pays(l: List<AskedPayment>, party: String, date: String? = null) = l.filter { it.party.id == party && (date == null || it.date == date) }
    fun total(l: List<OrderRow>): BigDecimal = l.filter(::live).fold(ZERO) { a, o -> a + num(o.total) }
    fun received(l: List<AskedPayment>): BigDecimal = l.filter(::taken).fold(ZERO) { a, p -> a + num(p.amount) }
    /** Money of this customer still waiting for the owner; [except]: a payment being changed. */
    fun waiting(l: List<AskedPayment>, party: String, except: String? = null): BigDecimal =
        l.filter { it.party.id == party && it.status == "pending" && it.id != except }.fold(ZERO) { a, p -> a + num(p.amount) }

    fun owes(p: PartyFull?): BigDecimal = p?.balance?.max(ZERO) ?: ZERO

    /* ───────── one card for each visit (owner, 22 Dec 2026) ───────── */

    /** What happened with one customer on one day: orders, payments, why there was no order, and the bills made from it that are still unpaid. */
    data class Visit(val date: String, val orders: List<OrderRow>, val pays: List<AskedPayment>, val reason: String?, val noPay: String?, val bills: List<Due>, val beat: String) {
        /** only a bill the shop made: nobody went there that day */
        val billOnly get() = orders.isEmpty() && pays.isEmpty() && reason == null && noPay == null
    }

    fun visits(party: String, orders: List<OrderRow>, pays: List<AskedPayment>, h: BeatHistory, dues: List<Due>): List<Visit> {
        val o = orders(orders, party).groupBy { it.date }
        val p = pays(pays, party).groupBy { it.date }
        val r = h.visits.filter { it.partyId == party }.associate { it.date to it.reason }
        val np = h.noPayments.filter { it.partyId == party }.associate { it.date to it.reason }
        // an unpaid bill sits with the order it was made from, else on its own date
        val from = orders.filter { it.invoiceNo.isNotBlank() }.associate { it.invoiceNo to it.date }
        val b = dues.groupBy { from[it.number] ?: it.date.take(10) }
        return (o.keys + p.keys + r.keys + np.keys + b.keys).filter { it.isNotBlank() }.sortedDescending().map { d ->
            Visit(d, o[d].orEmpty(), p[d].orEmpty(), r[d], np[d], b[d].orEmpty(), h.days.firstOrNull { it.date == d && party in it.partyIds }?.beats.orEmpty().joinToString(", "))
        }
    }

    /** The unpaid bills by age in days from the bill's date: 0-30, 31-60, 61-90, 90+ ; one without a date is the oldest. */
    fun ages(dues: List<Due>, today: String): List<BigDecimal> {
        val out = MutableList(4) { ZERO }
        for (d in dues) { val n = if (d.date.length < 10) 91 else daysBetween(d.date.take(10), today); val i = if (n <= 30) 0 else if (n <= 60) 1 else if (n <= 90) 2 else 3; out[i] = out[i] + num(d.balance) }
        return out
    }
    fun daysBetween(from: String, to: String): Int {
        fun at(iso: String): Long { val (y, m, d) = iso.take(10).split("-").map { it.toInt() }; return Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply { clear(); set(y, m - 1, d) }.timeInMillis }
        return ((at(to) - at(from)) / 86_400_000L).toInt()
    }

    /* ───────── all beats ───────── */

    /** The week from Monday: each day with its beats, and a day without one; last (-1) the beats without a day. */
    fun week(beats: List<BeatPlan>): List<Pair<Int, BeatPlan?>> = listOf(1, 2, 3, 4, 5, 6, 0).flatMap { d -> beats.filter { d in it.days }.map { d to it }.ifEmpty { listOf(d to null) } } + beats.filter { it.days.isEmpty() }.map { -1 to it }
    /** By how many percent [now] is over (or under) [before]; null when there is nothing to compare with. */
    fun change(now: String, before: String): Int? = num(before).takeIf { it.signum() > 0 }?.let { b -> ((num(now) - b) * BigDecimal(100)).divide(b, 0, RoundingMode.HALF_UP).toInt() }

    /** Requests with an answer the salesman has not seen yet; [seen]: the newest answer seen before. */
    fun newAnswer(l: List<BeatShift>, seen: String): Boolean = l.any { (it.decidedAt ?: "") > seen }

    /* ───────── one card for each beat day ───────── */

    data class Shop(val partyId: String, val orders: List<OrderRow>, val pays: List<AskedPayment>, val reason: String?, val planned: Boolean) {
        val seen get() = orders.isNotEmpty() || pays.isNotEmpty() || reason != null
    }

    data class DayCard(val date: String, val beat: String, val shops: List<Shop>) {
        val planned get() = shops.count { it.planned }
        val done get() = shops.count { it.planned && it.seen }
        val orders get() = shops.flatMap { it.orders }
        val pays get() = shops.flatMap { it.pays }
        val noOrder get() = shops.count { it.seen && it.orders.isEmpty() }
    }

    /** The day's planned shops in the beat's order, then any other shop that ordered or paid that day. */
    fun dayCard(date: String, orders: List<OrderRow>, pays: List<AskedPayment>, h: BeatHistory): DayCard {
        val plan = h.days.firstOrNull { it.date == date }
        val o = orders.filter { it.date == date && live(it) && it.party != null }.groupBy { it.party!!.id }
        val p = pays.filter { it.date == date && taken(it) }.groupBy { it.party.id }
        val r = h.visits.filter { it.date == date }.associate { it.partyId to it.reason }
        val ids = plan?.partyIds.orEmpty()
        return DayCard(date, plan?.beats.orEmpty().joinToString(", "), (ids + o.keys + p.keys + r.keys).distinct().map { Shop(it, o[it].orEmpty(), p[it].orEmpty(), r[it], it in ids) })
    }

    /** The beat days to show, newest first; today only once the day has started or something was done. */
    fun beatDays(orders: List<OrderRow>, pays: List<AskedPayment>, h: BeatHistory, today: String, started: Boolean): List<DayCard> =
        h.days.map { it.date }.distinct().sortedDescending().map { dayCard(it, orders, pays, h) }.filter { it.date != today || started || it.shops.any(Shop::seen) }

    /* ───────── the order ───────── */

    data class Line(val itemId: String, val name: String, val unit: String, val qty: BigDecimal, val rate: BigDecimal)

    fun amount(l: Line): BigDecimal = BillMaths.round2(l.qty.multiply(l.rate))
    /** The order's total as the server rounds it: to the whole rupee (rates include GST). */
    fun orderTotal(l: List<Line>): BigDecimal = l.fold(ZERO) { a, x -> a + amount(x) }.setScale(0, RoundingMode.HALF_UP)

    /** Pieces in a pack for a line in packs, else 1: what the line takes from the stock. */
    fun pieces(i: ItemFull?, unit: String): BigDecimal = if (i?.packUnit == unit && !i.packUnit.isNullOrBlank()) i.packSize?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE else BigDecimal.ONE
    fun moreThanStock(i: ItemFull?, l: Line): Boolean = i != null && i.kind == "goods" && l.qty.multiply(pieces(i, l.unit)) > i.stock

    /** Items this customer ordered before, the latest order's first. */
    fun before(orders: List<OrderRow>, party: String, except: String? = null): List<String> = orders(orders, party).filter { it.id != except }.sortedByDescending { it.date + it.at }.flatMap { it.itemIds }.distinct()

    /* ───────── the payment ───────── */

    /** What each unpaid bill still has room for: money waiting for the owner is already promised to its bills. */
    fun open(dues: List<Due>, pays: List<AskedPayment>, party: String, except: String? = null): List<Due> {
        val held = HashMap<String, BigDecimal>()
        for (p in pays) if (p.party.id == party && p.status == "pending" && p.id != except) for (a in p.allocations) held[a.to] = (held[a.to] ?: ZERO) + num(a.amount)
        return dues.mapNotNull { d -> (num(d.balance) - (held[d.to] ?: ZERO)).takeIf { it.signum() > 0 }?.let { d.copy(balance = it.toPlainString()) } }
    }

    fun sum(dues: List<Due>): BigDecimal = dues.fold(ZERO) { a, d -> a + num(d.balance) }

    /** Up to three quick amounts below the dues (the oldest bill among them), then the full dues; without dues, round notes. */
    fun quick(open: List<Due>): List<BigDecimal> {
        fun b(v: Int) = BigDecimal(v)
        val all = sum(open)
        if (all.signum() <= 0) return listOf(b(500), b(1000), b(2000), b(5000))
        val out = mutableListOf<BigDecimal>()
        for (v in listOf(b(2000), b(5000), num(open.first().balance), b(500), b(1000))) if (out.size < 3 && v < all && out.none { it.compareTo(v) == 0 }) out += v
        return out.sorted() + all
    }

    /** One way of a payment paid in two or three ways. */
    data class Part(val mode: String, val amount: String = "", val ref: String = "")

    /** The first part holds the rest of the money; when it is typed itself ([at] 0), the last one does. */
    fun rest(parts: List<Part>, at: Int, total: BigDecimal): List<Part> {
        val j = if (at == 0) parts.lastIndex else 0
        val left = (total - parts.filterIndexed { i, _ -> i != j }.fold(ZERO) { a, p -> a + num(p.amount) }).max(ZERO)
        return parts.mapIndexed { i, p -> if (i == j) p.copy(amount = if (left.signum() == 0) "" else plain(left)) else p }
    }
    fun plain(v: BigDecimal): String = v.stripTrailingZeros().toPlainString()

    /** What each part pays of each bill: the first part fills the first bills, the next goes on from there. */
    fun share(bills: List<Pair<String, BigDecimal>>, parts: List<Part>): List<List<Pair<String, BigDecimal>>> {
        val left = bills.map { it.second }.toMutableList()
        return parts.map { p ->
            var m = num(p.amount)
            bills.mapIndexedNotNull { i, b -> val put = m.min(left[i]); if (put.signum() <= 0) null else { left[i] = left[i] - put; m -= put; b.first to put } }
        }
    }

    /** Typed money: digits and one dot, two paise at most. */
    fun typed(s: String): String {
        val t = s.filter { it.isDigit() || it == '.' }
        val whole = t.substringBefore('.').trimStart('0').take(8)
        return if ('.' in t) (whole.ifEmpty { "0" }) + "." + t.substringAfter('.').filter(Char::isDigit).take(2) else whole
    }
}
