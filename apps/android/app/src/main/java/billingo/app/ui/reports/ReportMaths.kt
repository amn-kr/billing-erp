package billingo.app.ui.reports

import billingo.app.R
import billingo.app.data.BatchSold
import billingo.app.data.BatchStock
import billingo.app.data.ExpenseRow
import billingo.app.data.ExpiryStock
import billingo.app.data.MoneyAccount
import billingo.app.data.PartyActivity
import billingo.app.data.PartyBalance
import billingo.app.data.PartyItems
import billingo.app.data.ReportParty
import billingo.app.data.Statement
import billingo.app.data.StatementRow
import billingo.app.ui.docs.DocMaths.num
import billingo.app.ui.parts.Format
import billingo.app.ui.print.PFmt
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.Collator
import java.util.Locale

/** A word in the phone's language: [R.string] and what goes into it. */
fun interface Words { fun of(id: Int, vararg a: Any): String }

/** Black, green (good), red (money out, a loss, expired), orange (soon), grey. */
enum class Tone { Plain, Good, Bad, Warn, Soft }
class Fig(val label: String, val value: String, val tone: Tone = Tone.Plain)
/** One line of a report on the screen; [key]: what a tap opens. */
class Card(val name: String, val sub: String, val value: String, val word: String, val tone: Tone = Tone.Plain, val key: String? = null)
/** A report on the screen (boxes, lines, totals), and the [sheet] it is printed and exported as. */
class View(val sum: List<Fig>, val rows: List<Card>, val tot: List<Fig>, val sheet: Sheet, val note: String = "", val empty: String = "")

/** How this shop shows batches (Settings › Items): its own words and date formats, as the web's batchView. */
class BatchLook(val features: List<String> = emptyList(), private val labels: Map<String, String> = emptyMap(), private val expFormat: String = "month", private val mfgFormat: String = "month") {
    val exp get() = "exp_date" in features
    val mfg get() = "mfg_date" in features
    val mrp get() = "mrp" in features
    fun word(label: String, usual: String) = labels[label] ?: usual
    fun expText(d: String?) = shown(d, expFormat)
    fun mfgText(d: String?) = shown(d, mfgFormat)
    private fun shown(d: String?, f: String) = when {
        d == null -> "—"
        f == "month" -> ReportMaths.MONTHS[d.substring(5, 7).toInt() - 1] + " " + d.take(4)
        f == "mm/yy" -> d.substring(5, 7) + "/" + d.substring(2, 4)
        else -> d.substring(8, 10) + "/" + d.substring(5, 7) + "/" + d.substring(2, 4)
    }
}

/**
 * The 12 reports (step 8.9, design 7.4h). The figures come from the server's own report answers and are
 * chosen, added up and printed exactly as on the web (apps/web/src/features/reports); only the screen,
 * one card a line, is the phone's.
 */
object ReportMaths {
    internal val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val ZERO = BigDecimal.ZERO
    private val HUNDRED = BigDecimal(100)
    private fun r2(v: BigDecimal) = v.setScale(2, RoundingMode.HALF_UP)
    private fun <T> List<T>.sum(f: (T) -> BigDecimal) = r2(fold(ZERO) { a, x -> a + f(x) })
    /** 1,234.50 in the files; "—" for nothing */
    private fun inr(v: BigDecimal) = Format.inr(v)
    private fun dash(v: BigDecimal) = if (v.signum() == 0) "—" else inr(v)
    private fun dash(v: Int) = if (v == 0) "—" else v.toString()
    /** 1,234 or 1,234.50 on the cards, with ₹ in the boxes */
    private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
    private fun rs(v: BigDecimal) = "₹" + m2(v)
    private fun dmy(d: String) = PFmt.dmy(d)
    private fun share(part: BigDecimal, whole: BigDecimal): String = (if (whole.signum() == 0) ZERO else part.multiply(HUNDRED).divide(whole, MathContext.DECIMAL128)).setScale(1, RoundingMode.HALF_UP).toPlainString() + "%"
    private fun drCr(v: BigDecimal) = if (v.signum() == 0) "0.00" else inr(v.abs()) + if (v.signum() > 0) " Dr" else " Cr"
    private fun parts(vararg s: String?) = s.filter { !it.isNullOrBlank() }.joinToString(" · ")
    private val names: Collator = Collator.getInstance(Locale("en", "IN"))
    /** A to Z as the web lists names */
    fun <T> byName(l: List<T>, f: (T) -> String): List<T> = l.sortedWith { a, b -> names.compare(f(a), f(b)) }

    // the reports there are

    /** The sections and reports of the web's catalogue, in the design's order. */
    val SECTIONS = listOf(
        R.string.rs_txn to listOf("sale", "purchase", "daybook", "alltx", "pnl", "billpl", "aging", "cashflow", "trial", "bs"),
        R.string.rs_party to listOf("pstmt", "ppl", "allp", "pitem", "spp", "spg"),
        R.string.rs_item to listOf("stock", "batch", "expiry", "batchsale", "iparty", "ipl", "cpl", "low", "sdet", "idet", "spcat", "sscat", "idisc"),
        R.string.rs_biz to listOf("bstmt", "disc"),
        R.string.rs_tax to listOf("f27eq", "tcsr", "tdsp", "tdsr"),
        R.string.rs_exp to listOf("expl", "expc", "expi"),
        R.string.rs_ord to listOf("ords", "ordi"),
        R.string.rs_loan to listOf("loan"),
    )
    /** Built on the web and here; the others say Soon. */
    val BUILT = setOf("pstmt", "ppl", "allp", "pitem", "spp", "spg", "expl", "expc", "expi", "batch", "expiry", "batchsale")
    private val BATCH = setOf("batch", "expiry", "batchsale")
    /** These show today's position: no period to choose. */
    val AS_ON = setOf("allp", "batch", "expiry")

    /**
     * The list: sections with a built report first, and in each the built ones first (design rlist). The batch
     * reports are there only when the shop uses batches (Settings › Items), the Expiry Report with Exp Date on.
     */
    fun list(features: List<String>, query: String, title: (String) -> List<String>): List<Pair<Int, List<String>>> {
        val q = query.trim().lowercase()
        return SECTIONS.map { (s, l) -> s to l.filter { k -> k !in BATCH || ("batch_no" in features && (k != "expiry" || "exp_date" in features)) } }
            .sortedBy { (_, l) -> if (l.any { it in BUILT }) 0 else 1 }
            .map { (s, l) -> s to l.filter { k -> q.isEmpty() || title(k).any { it.lowercase().contains(q) } }.sortedBy { if (it in BUILT) 0 else 1 } }
            .filter { it.second.isNotEmpty() }
    }

    // periods

    const val START = "2000-01-01"
    const val END = "2099-12-31"
    private fun iso(y: Int, m: Int, d: Int) = "%04d-%02d-%02d".format(Locale.ROOT, y, m, d)
    private fun lastDay(y: Int, m: Int) = when (m) { 2 -> if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
    /** This Month, Last Month, This Quarter, This Year (April to March), All Time: whole periods, as on the web. */
    fun period(p: Int, today: String): Pair<String, String> {
        val (y, m) = today.split("-").map { it.toInt() }
        return when (p) {
            0 -> iso(y, m, 1) to iso(y, m, lastDay(y, m))
            1 -> (if (m == 1) y - 1 to 12 else y to m - 1).let { (a, b) -> iso(a, b, 1) to iso(a, b, lastDay(a, b)) }
            2 -> ((m - 1) / 3 * 3 + 1).let { q -> iso(y, q, 1) to iso(y, q + 2, lastDay(y, q + 2)) }
            3 -> (if (m >= 4) y else y - 1).let { "$it-04-01" to "${it + 1}-03-31" }
            else -> START to END
        }
    }
    /** "01/04/2026 to 31/03/2027" in the files, "Start" and "Today" for an open end. */
    fun span(from: String, to: String) = (if (from == START) "Start" else dmy(from)) + " to " + if (to == END) "Today" else dmy(to)
    fun asOn(today: String) = "As on " + dmy(today)

    /** The party a report opens on: the first customer with entries (with sales, for Party Report By Item), else the first party. */
    fun firstParty(all: List<ReportParty>, items: Boolean): ReportParty? = byName(all) { it.name }.let { l -> l.firstOrNull { !it.sup && if (items) it.sales else it.entries > 0 } ?: l.firstOrNull() }

    // Party Statement

    private fun typeWord(r: StatementRow, w: Words) = w.of(
        when (r.type) {
            "Payment-In" -> R.string.tx_pay_in; "Purchase" -> R.string.tx_purchase; "Payment-Out" -> R.string.tx_pay_out
            "Credit note" -> R.string.tx_credit_note; "Debit note" -> R.string.tx_debit_note; "Opening balance" -> R.string.tx_opening
            "Cheque bounce" -> R.string.tx_bounce; "Refund" -> R.string.tx_refund; else -> R.string.tx_sale
        },
    )
    private val OPENS = setOf("Sale", "Payment-In", "Credit note", "Purchase", "Payment-Out", "Debit note")
    private fun noOf(r: StatementRow) = if (r.no == "—") "" else r.no

    fun statement(s: Statement, w: Words, date: (String) -> String): View {
        val sup = s.party.sup
        val c = s.close.signum()
        fun bal(v: BigDecimal) = m2(v.abs()) + if (v.signum() == 0) "" else if (v.signum() > 0) " Dr" else " Cr"
        val tone = if (c > 0) Tone.Good else if (c < 0) Tone.Bad else Tone.Plain
        return View(
            listOf(Fig(w.of(R.string.st_opening), "₹" + bal(s.open)), Fig(w.of(R.string.rp_closing), "₹" + bal(s.close), tone), Fig(w.of(if (c > 0) R.string.rp_receive else if (c < 0) R.string.rp_pay else R.string.st_settled), rs(s.close.abs()), tone)),
            s.rows.map { r ->
                Card(
                    typeWord(r, w) + (if (r.kind.contains("cancelled")) " · " + w.of(R.string.b_cancelled) else ""),
                    listOf(noOf(r), date(r.date)).filter { it.isNotBlank() }.joinToString(" | "),
                    if (r.dr.signum() != 0) w.of(R.string.rp_dr, m2(r.dr)) else if (r.cr.signum() != 0) w.of(R.string.rp_cr, m2(r.cr)) else "0",
                    w.of(R.string.rp_bal, bal(r.run)), if (r.cr.signum() != 0) Tone.Good else if (r.dr.signum() == 0) Tone.Soft else Tone.Plain,
                    if (r.type in OPENS) r.type + "|" + r.no else null,
                )
            },
            listOfNotNull(
                Fig(w.of(R.string.st_opening_bal), "₹" + bal(s.open)), Fig(w.of(if (sup) R.string.rp_debit_sup else R.string.rp_debit), rs(s.dr)), Fig(w.of(if (sup) R.string.rp_credit_sup else R.string.rp_credit), rs(s.cr)),
                if (s.overdue.signum() > 0) Fig(w.of(R.string.pp_overdue), rs(s.overdue), Tone.Bad) else null,
                Fig(w.of(R.string.rp_closing_bal), "₹" + bal(s.close), tone),
            ),
            Sheet(
                "Party statement", span(s.from, s.to), listOf(Col("Date", w = 12), Col("Type", w = 22), Col("No.", w = 16), Col("Debit", true), Col("Credit", true), Col("Balance", true)),
                listOf(listOf("", "Opening balance", "", "", "", drCr(s.open))) + s.rows.map { r -> listOf(dmy(r.date), r.kind, noOf(r), if (r.dr.signum() != 0) inr(r.dr) else "", if (r.cr.signum() != 0) inr(r.cr) else "", drCr(r.run)) },
                listOf("", "Total", "", inr(s.dr), inr(s.cr), drCr(s.close)), s.party.name,
            ),
            note = w.of(if (sup) R.string.rp_note_stmt_sup else R.string.rp_note_stmt), empty = w.of(R.string.st_empty),
        )
    }

    private fun side(v: BigDecimal) = if (v.signum() > 0) "Dr" else if (v.signum() < 0) "Cr" else ""
    private fun cell(v: BigDecimal): Any = if (v.signum() == 0) "" else v

    /** The statement's Excel, as the web writes it. */
    fun statementGrid(s: Statement, shop: String): Grid {
        val rows = mutableListOf<List<Any>>(
            listOf(shop), listOf("Party statement · ${s.party.name} · " + span(s.from, s.to).replace("Start", "start").replace("Today", "today")), emptyList(),
            listOf("Date", "Type", "Txn no.", "Details", "Debit", "Credit", "Balance", "Dr/Cr"), listOf("", "Opening balance", "", "", "", "", s.open.abs(), side(s.open)),
        )
        s.rows.forEach { r -> rows += listOf(dmy(r.date), r.kind, noOf(r), r.info, cell(r.dr), cell(r.cr), r.run.abs(), side(r.run)) }
        rows += emptyList<Any>(); rows += listOf("", "Total", "", "", s.dr, s.cr, s.close.abs(), side(s.close))
        return Grid("Statement", rows, listOf(12, 18, 14, 34, 14, 14, 14, 6), 4, mapOf(0 to 3, 3 to 1, rows.size - 1 to 1), setOf(4, 5, 6))
    }

    /** The web's WhatsApp message for a statement. */
    fun statementMessage(s: Statement, shop: String): String {
        val sup = s.party.sup
        fun bal(v: BigDecimal) = inr(v.abs()) + " " + side(v)
        val end = if (s.close.signum() > 0) (if (sup) "Dr" else "due from you") else if (s.close.signum() < 0) (if (sup) "payable by us" else "advance with us") else ""
        return "Dear ${s.party.name},\nYour account statement (${span(s.from, s.to).replace("Start", "start").replace("Today", "today")}):\nOpening: ${bal(s.open)}\n${if (sup) "Payments" else "Bills"}: ${inr(s.dr)}\n${if (sup) "Bills" else "Payments received"}: ${inr(s.cr)}\nBalance: ${inr(s.close.abs())} $end\n— $shop"
    }

    // the statement as a ledger (Settings › Print › Statement style: Accounting), as the web's ledger.ts

    class LedgerRow(val date: String, val side: String, val part: String, val vch: String, val no: String, val dr: BigDecimal, val cr: BigDecimal)
    class Ledger(val rows: List<LedgerRow>, val dr: BigDecimal, val cr: BigDecimal) {
        val bal: BigDecimal = r2(dr - cr)
        val total: BigDecimal = dr.max(cr)
    }
    private fun account(mode: String) = if (Regex("""^\s*cash\b""", RegexOption.IGNORE_CASE).containsMatchIn(mode)) "Cash" else "Bank A/c"

    fun ledger(s: Statement): Ledger {
        val rows = mutableListOf<LedgerRow>()
        if (s.open.signum() != 0) rows += LedgerRow(s.from, side(s.open), "Opening Balance", "", "", s.open.max(ZERO), s.open.negate().max(ZERO))
        for (e in s.rows) {
            // a cancelled bill moves no money: it is left out
            if (e.dr.signum() == 0 && e.cr.signum() == 0) continue
            val (part, vch) = when (e.type) {
                "Sale" -> "Sale A/c" to "Sales"; "Purchase" -> "Purchase A/c" to "Purchase"
                "Payment-In" -> account(e.mode) to "Receipt"; "Payment-Out", "Refund" -> account(e.mode) to "Payment"
                "Credit note" -> "Sales Return" to "Credit Note"; "Debit note" -> "Purchase Return" to "Debit Note"
                "Cheque bounce" -> "Bank A/c" to "Journal"; "Opening balance" -> "Opening Balance" to ""; else -> e.kind to e.kind
            }
            val ob = e.type == "Opening balance"
            val dr = e.dr.signum() != 0
            rows += LedgerRow(e.date, if (dr == ob) "Dr" else "Cr", part, vch, if (ob) "" else noOf(e), e.dr, e.cr)
        }
        return Ledger(rows, rows.sum { it.dr }, rows.sum { it.cr })
    }
    private fun dMon(d: String) = d.split("-").let { "${it[2]} ${MONTHS[it[1].toInt() - 1]} ${it[0]}" }

    fun ledgerSheet(s: Statement): Sheet {
        val l = ledger(s)
        fun a(v: BigDecimal) = if (v.signum() == 0) "" else inr(v)
        val close = l.bal.signum()
        return Sheet(
            "Ledger Account", span(s.from, s.to), listOf(Col("Date", w = 12), Col("", w = 5), Col("Particulars", w = 20), Col("Vch Type", w = 13), Col("Vch No.", w = 15), Col("Debit", true), Col("Credit", true)),
            l.rows.map { listOf(dMon(it.date), it.side, it.part, it.vch, it.no, a(it.dr), a(it.cr)) } + listOf(listOf("", "", "", "", "", inr(l.dr), inr(l.cr))) +
                (if (close == 0) emptyList() else listOf(listOf("", side(l.bal), "Closing Balance", "", "", if (close < 0) inr(l.bal.abs()) else "", if (close > 0) inr(l.bal) else ""))),
            listOf("", "", "Total", "", "", inr(l.total), inr(l.total)), s.party.name,
        )
    }

    fun ledgerGrid(s: Statement, shop: String): Grid {
        val l = ledger(s)
        val rows = mutableListOf<List<Any>>(
            listOf(shop), listOf("${s.party.name} · Ledger Account · " + (if (s.from <= START) "Start" else dMon(s.from)) + " to " + if (s.to >= END) "Today" else dMon(s.to)), emptyList(),
            listOf("Date", "Dr/Cr", "Particulars", "Vch Type", "Vch No.", "Debit", "Credit"),
        )
        l.rows.forEach { rows += listOf(dMon(it.date), it.side, it.part, it.vch, it.no, cell(it.dr), cell(it.cr)) }
        rows += listOf("", "", "", "", "", l.dr, l.cr)
        if (l.bal.signum() != 0) rows += listOf("", side(l.bal), "Closing Balance", "", "", if (l.bal.signum() < 0) l.bal.abs() else "", if (l.bal.signum() > 0) l.bal else "")
        rows += listOf("", "", "", "", "", l.total, l.total)
        return Grid("Ledger", rows, listOf(13, 6, 22, 14, 16, 14, 14), 4, mapOf(0 to 3, 3 to 1, rows.size - 1 to 1), setOf(5, 6))
    }

    // party reports

    /** [group]: null for all. */
    fun profit(all: List<PartyActivity>, group: String?, period: String, w: Words): View {
        class P(val a: PartyActivity) { val v = r2(a.tv - a.cost - a.comm); val m = if (a.tv.signum() == 0) "0.0%" else share(v, a.tv) }
        val rows = all.filter { !it.sup && (group == null || it.group == group) && it.sn > 0 }.map { P(it) }.sortedByDescending { it.v }
        val sale = rows.sum { it.a.tv }; val cost = rows.sum { it.a.cost }; val comm = rows.sum { it.a.comm }; val prof = rows.sum { it.v }
        val tone = if (prof.signum() < 0) Tone.Bad else Tone.Good
        val word = w.of(if (prof.signum() < 0) R.string.rp_loss else R.string.rp_profit)
        return View(
            listOf(Fig(w.of(R.string.rp_sale_value), rs(sale)), Fig(w.of(R.string.rp_cost), rs(cost)), Fig(word, rs(prof), tone)),
            rows.map { Card(it.a.name, parts(w.of(R.string.rp_sale_x, m2(it.a.tv)), w.of(R.string.rp_cost_x, m2(it.a.cost)), if (it.a.comm.signum() != 0) w.of(R.string.rp_comm_x, m2(it.a.comm)) else null), m2(it.v), w.of(if (it.v.signum() < 0) R.string.rp_loss else R.string.rp_profit) + " " + it.m, if (it.v.signum() < 0) Tone.Bad else Tone.Good, it.a.id) },
            listOf(Fig(w.of(R.string.rp_sale_ex), rs(sale)), Fig(w.of(R.string.rp_cost_goods), rs(cost)), Fig(w.of(R.string.rp_comm), rs(comm)), Fig(word + if (sale.signum() != 0) " " + share(prof, sale) else "", rs(prof), tone)),
            Sheet(
                "Party wise Profit & Loss", period, listOf(Col("Party", w = 26), Col("Group", w = 16), Col("Bills", true, true, 7), Col("Sale value", true), Col("Cost", true), Col("Commission", true, w = 12), Col("Profit", true), Col("Margin %", true, true, 10)),
                rows.map { listOf(it.a.name, it.a.groupName, it.a.sn.toString(), inr(it.a.tv), inr(it.a.cost), dash(it.a.comm), inr(it.v), it.m) },
                listOf("Total", "", rows.sumOf { it.a.sn }.toString(), inr(sale), inr(cost), dash(comm), inr(prof), if (sale.signum() != 0) share(prof, sale) else ""), group.orEmpty(),
            ),
            note = w.of(R.string.rp_note_profit),
        )
    }

    /** [type] 0 all, 1 customers, 2 suppliers; [bal] 0 any, 1 to receive, 2 to pay, 3 settled. */
    fun parties(all: List<PartyBalance>, type: Int, group: String?, bal: Int, today: String, w: Words): View {
        val rows = byName(all.filter { (type == 0 || it.sup == (type == 2)) && (group == null || it.group == group) && when (bal) { 1 -> it.balance.signum() > 0; 2 -> it.balance.signum() < 0; 3 -> it.balance.signum() == 0; else -> true } }) { it.name }
        val rec = rows.sum { it.balance.max(ZERO) }; val pay = rows.sum { it.balance.negate().max(ZERO) }; val net = rec - pay
        fun word(v: BigDecimal) = w.of(if (v.signum() > 0) R.string.rp_receive else if (v.signum() < 0) R.string.rp_pay else R.string.st_settled)
        fun tone(v: BigDecimal) = if (v.signum() > 0) Tone.Good else if (v.signum() < 0) Tone.Bad else Tone.Soft
        return View(
            listOf(Fig(w.of(R.string.rp_receive), rs(rec), Tone.Good), Fig(w.of(R.string.rp_pay), rs(pay), Tone.Bad)),
            rows.map { Card(it.name, parts(if (it.phone.isBlank()) null else "+91 " + it.phone, it.group, if (it.limit.signum() > 0) w.of(R.string.rp_limit_x, m2(it.limit)) else null), m2(it.balance.abs()), word(it.balance), tone(it.balance), it.id) },
            listOf(Fig(w.of(R.string.rp_parties), rows.size.toString()), Fig(w.of(R.string.rp_net) + if (net.signum() != 0) " · " + word(net) else "", rs(net.abs()), tone(net).let { if (it == Tone.Soft) Tone.Plain else it })),
            Sheet(
                "All parties", asOn(today), listOf(Col("Party", w = 24), Col("Type", w = 11), Col("Group", w = 15), Col("Mobile", w = 13), Col("City", w = 12), Col("GSTIN", w = 17), Col("Credit limit", true, w = 12), Col("Last txn", w = 11), Col("Balance", true)),
                rows.map { listOf(it.name, it.type, it.group, it.phone, it.city, it.gstin, dash(it.limit), dmy(it.last), drCr(it.balance)) },
                listOf("Total", "${rows.size} parties", "", "", "", "", "", "", inr(net.abs()) + if (net.signum() >= 0) " Dr" else " Cr"),
            ),
        )
    }

    fun items(d: PartyItems, category: Boolean, period: String, w: Words): View {
        val sale = d.rows.sum { it.sa }; val pur = d.rows.sum { it.pa }
        fun q(v: BigDecimal, unit: String) = (PFmt.qty(v.toPlainString()) + " " + unit).trim()
        fun <T> cat(v: T) = if (category) listOf(v) else emptyList()
        return View(
            listOf(Fig(w.of(R.string.rp_sale_amt), rs(sale)), Fig(w.of(R.string.rp_pur_amt), rs(pur))),
            d.rows.map {
                val sold = it.sa.signum() != 0 || it.pa.signum() == 0
                Card(it.name, parts(if (it.sq.signum() != 0) w.of(R.string.rp_sold_x, q(it.sq, it.unit)) else null, if (it.pq.signum() != 0) w.of(R.string.rp_bought_x, q(it.pq, it.unit)) else null, if (sold && it.pa.signum() != 0) w.of(R.string.rp_pur_x, m2(it.pa)) else null), m2(if (sold) it.sa else it.pa), w.of(if (sold) R.string.rp_sale else R.string.rp_purchase))
            },
            listOf(Fig(w.of(R.string.rp_items), d.rows.size.toString()), Fig(w.of(R.string.rp_sale_amt), rs(sale)), Fig(w.of(R.string.rp_pur_amt), rs(pur))),
            Sheet(
                "Party Report By Item", period, listOf(Col("Item", w = 30)) + cat(Col("Category", w = 16)) + listOf(Col("Sale qty", true, true, 10), Col("Sale amount", true), Col("Purchase qty", true, true, 11), Col("Purchase amount", true)),
                d.rows.map { listOf(it.name) + cat(it.cat) + listOf(if (it.sq.signum() != 0) q(it.sq, it.unit) else "—", dash(it.sa), if (it.pq.signum() != 0) q(it.pq, it.unit) else "—", dash(it.pa)) },
                listOf("Total") + cat("") + listOf("", inr(sale), "", inr(pur)), d.party.name,
            ),
            note = w.of(R.string.rp_note_gst), empty = w.of(R.string.rp_none_items),
        )
    }

    /** What a party or a group bought and sold, on its card: the sale at the right, or the purchase when nothing was sold. */
    private fun trade(name: String, first: String?, bills: Int, sale: BigDecimal, sr: BigDecimal, pbills: Int, pur: BigDecimal, pr: BigDecimal, key: String, w: Words): Card {
        val sold = sale.signum() != 0 || pur.signum() == 0
        fun n(k: Int) = if (k == 0) null else if (k == 1) w.of(R.string.rp_bill) else w.of(R.string.rp_bills_n, k)
        return Card(
            name, parts(first, n(if (sold) bills else pbills), if (sold && pur.signum() != 0) w.of(R.string.rp_pur_x, m2(pur)) else null, if (sr.signum() != 0) w.of(R.string.rp_sr_x, m2(sr)) else null, if (pr.signum() != 0) w.of(R.string.rp_pr_x, m2(pr)) else null),
            m2(if (sold) sale else pur), w.of(if (sold) R.string.rp_sale else R.string.rp_purchase), Tone.Plain, key,
        )
    }
    private fun tradeTotals(s: BigDecimal, sr: BigDecimal, p: BigDecimal, pr: BigDecimal, w: Words) = listOfNotNull(
        Fig(w.of(R.string.rp_sales_gst), rs(s)), if (sr.signum() != 0) Fig(w.of(R.string.rp_sr), rs(sr)) else null,
        Fig(w.of(R.string.rp_purs_gst), rs(p)), if (pr.signum() != 0) Fig(w.of(R.string.rp_pr), rs(pr)) else null,
    )

    fun byParty(all: List<PartyActivity>, type: Int, period: String, w: Words): View {
        val rows = all.filter { (type == 0 || it.sup == (type == 2)) && (it.sn > 0 || it.pn > 0 || it.sr.signum() != 0 || it.pr.signum() != 0) }.sortedByDescending { it.sale + it.pur }
        val s = rows.sum { it.sale }; val sr = rows.sum { it.sr }; val p = rows.sum { it.pur }; val pr = rows.sum { it.pr }
        return View(
            listOf(Fig(w.of(R.string.rp_sales), rs(s)), Fig(w.of(R.string.rp_purchases), rs(p))),
            rows.map { trade(it.name, null, it.sn, it.sale, it.sr, it.pn, it.pur, it.pr, it.id, w) }, tradeTotals(s, sr, p, pr, w),
            Sheet(
                "Sale Purchase By Party", period, listOf(Col("Party", w = 26), Col("Type", w = 11), Col("Sale bills", true, true, 9), Col("Sale amount", true), Col("Sale returns", true, w = 12), Col("Purchase bills", true, true, 10), Col("Purchase amount", true), Col("Purchase returns", true, w = 13)),
                rows.map { listOf(it.name, it.type, dash(it.sn), dash(it.sale), dash(it.sr), dash(it.pn), dash(it.pur), dash(it.pr)) },
                listOf("Total", "", rows.sumOf { it.sn }.toString(), inr(s), dash(sr), rows.sumOf { it.pn }.toString(), inr(p), dash(pr)),
            ),
            note = w.of(R.string.rp_note_gst),
        )
    }

    fun byGroup(all: List<PartyActivity>, period: String, w: Words): View {
        class G(val name: String, val l: List<PartyActivity>) {
            val sale = l.sum { it.sale }; val sr = l.sum { it.sr }; val pur = l.sum { it.pur }; val pr = l.sum { it.pr }
            val sn = l.sumOf { it.sn }; val pn = l.sumOf { it.pn }; val active = l.count { it.sn > 0 || it.pn > 0 }
        }
        val rows = all.groupBy { it.group }.map { (k, v) -> G(k, v) }.sortedByDescending { it.sale + it.pur }
        val s = rows.sum { it.sale }; val sr = rows.sum { it.sr }; val p = rows.sum { it.pur }; val pr = rows.sum { it.pr }
        return View(
            listOf(Fig(w.of(R.string.rp_sales), rs(s)), Fig(w.of(R.string.rp_purchases), rs(p))),
            rows.map { trade(it.name, if (it.l.size == 1) w.of(R.string.rp_party) else w.of(R.string.rp_parties_n, it.l.size), it.sn, it.sale, it.sr, it.pn, it.pur, it.pr, it.name, w) }, tradeTotals(s, sr, p, pr, w),
            Sheet(
                "Sale Purchase By Party Group", period, listOf(Col("Party group", w = 22), Col("Parties", true, true, 9), Col("Active", true, true, 8), Col("Sale bills", true, true, 9), Col("Sale amount", true), Col("Share", true, true, 8), Col("Sale returns", true, w = 12), Col("Purchase amount", true), Col("Purchase returns", true, w = 12)),
                rows.map { listOf(it.name, it.l.size.toString(), it.active.toString(), dash(it.sn), dash(it.sale), if (s.signum() != 0 && it.sale.signum() != 0) share(it.sale, s) else "—", dash(it.sr), dash(it.pur), dash(it.pr)) },
                listOf("Total", rows.sumOf { it.l.size }.toString(), rows.sumOf { it.active }.toString(), rows.sumOf { it.sn }.toString(), inr(s), "100%", dash(sr), inr(p), dash(pr)),
            ),
            note = w.of(R.string.rp_note_gst),
        )
    }

    // expense reports

    fun inPeriod(all: List<ExpenseRow>, from: String, to: String) = all.filter { it.date in from..to }
    private fun entries(n: Int, w: Words) = if (n == 1) w.of(R.string.ex_entry) else w.of(R.string.ex_entries, n)

    fun expenses(all: List<ExpenseRow>, accounts: List<MoneyAccount>, category: String?, account: String?, period: String, w: Words, date: (String) -> String): View {
        val rows = all.filter { (category == null || it.category == category) && (account == null || it.accountId == account) }
        val cash = accounts.firstOrNull { it.cash }?.id
        val total = rows.sum { num(it.total) }; val gst = rows.sum { num(it.gst) }; val inCash = rows.filter { it.accountId == cash }.sum { num(it.total) }
        return View(
            listOf(Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad), Fig(w.of(R.string.rp_in_cash), rs(inCash)), Fig(w.of(R.string.rp_in_bank), rs(total - inCash))),
            rows.map { Card(it.payee.ifBlank { it.category }, parts(it.number + " | " + date(it.date), if (it.payee.isBlank()) null else it.category), "↑ " + m2(num(it.total)), w.of(if (it.accountId == cash) R.string.rp_cash else R.string.rp_bank), Tone.Bad, it.id + "|" + it.number) },
            listOf(Fig(w.of(R.string.rp_entries), rows.size.toString()), Fig(w.of(R.string.ex_gst_credit), rs(gst)), Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad)),
            Sheet(
                "Expense", period, listOf(Col("Date", w = 11), Col("Exp. no.", w = 11), Col("Category", w = 18), Col("Paid to", w = 24), Col("Paid from", w = 18), Col("Mode", w = 12), Col("GST", true), Col("Amount", true)),
                rows.map { x -> listOf(dmy(x.date), x.number, x.category, x.payee, accounts.firstOrNull { it.id == x.accountId }?.name ?: "—", x.mode, dash(num(x.gst)), inr(num(x.total))) },
                listOf("Total", "", "", "", "", "", dash(gst), inr(total)), category.orEmpty(),
            ),
            empty = w.of(R.string.rp_none_exp),
        )
    }

    fun expenseCategories(all: List<ExpenseRow>, accounts: List<MoneyAccount>, period: String, w: Words): View {
        val cash = accounts.firstOrNull { it.cash }?.id
        class C(val name: String, val l: List<ExpenseRow>) {
            val total = l.sum { num(it.total) }; val gst = l.sum { num(it.gst) }; val inCash = l.filter { it.accountId == cash }.sum { num(it.total) }; val bank = total - inCash
        }
        val rows = all.groupBy { it.category }.map { (k, v) -> C(k, v) }.sortedByDescending { it.total }
        val total = rows.sum { it.total }
        return View(
            listOf(Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad), Fig(w.of(R.string.rp_cats_used), rows.size.toString())),
            rows.map { Card(it.name, entries(it.l.size, w), "↑ " + m2(it.total), share(it.total, total), Tone.Bad, it.name) },
            listOf(Fig(w.of(R.string.rp_in_cash), rs(rows.sum { it.inCash })), Fig(w.of(R.string.rp_in_bank), rs(rows.sum { it.bank })), Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad)),
            Sheet(
                "Expense Category Report", period, listOf(Col("Category", w = 24), Col("Entries", true, true, 9), Col("Cash", true), Col("Bank & UPI", true), Col("GST", true), Col("Total", true), Col("Share", true, true, 9)),
                rows.map { listOf(it.name, it.l.size.toString(), dash(it.inCash), dash(it.bank), dash(it.gst), inr(it.total), share(it.total, total)) },
                listOf("Total", all.size.toString(), dash(rows.sum { it.inCash }), dash(rows.sum { it.bank }), dash(rows.sum { it.gst }), inr(total), "100%"),
            ),
            empty = w.of(R.string.rp_none_exp),
        )
    }

    fun expenseItems(all: List<ExpenseRow>, category: String?, period: String, w: Words): View {
        class I(val name: String, val cat: String, val l: List<billingo.app.data.ExpenseLine>) { val total = l.sum { num(it.amt) }; val qty = l.fold(ZERO) { a, x -> a + num(x.qty) } }
        val rows = all.filter { category == null || it.category == category }.flatMap { x -> x.lines.map { x.category to it } }
            .groupBy { (c, l) -> c to l.name.trim().ifEmpty { "(no description)" } }.map { (k, v) -> I(k.second, k.first, v.map { it.second }) }.sortedByDescending { it.total }
        val total = rows.sum { it.total }
        fun plain(v: BigDecimal) = r2(v).stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
        return View(
            listOf(Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad), Fig(w.of(R.string.rp_exp_items), rows.size.toString())),
            rows.map { Card(if (it.name == "(no description)") w.of(R.string.rp_no_desc) else it.name, it.cat, "↑ " + m2(it.total), if (it.l.size == 1) w.of(R.string.rp_time) else w.of(R.string.rp_times, it.l.size), Tone.Bad) },
            listOf(Fig(w.of(R.string.rp_exp_items), rows.size.toString()), Fig(w.of(R.string.rp_spent), rs(total), Tone.Bad)),
            Sheet(
                "Expense Item Report", period, listOf(Col("Expense item", w = 30), Col("Category", w = 20), Col("Times", true, true, 8), Col("Qty", true, true, 8), Col("Avg. rate", true), Col("Total", true)),
                rows.map { listOf(it.name, it.cat, it.l.size.toString(), plain(it.qty), inr(if (it.qty.signum() == 0) ZERO else it.total.divide(it.qty, MathContext.DECIMAL128)), inr(it.total)) },
                listOf("Total", "", rows.sumOf { it.l.size }.toString(), "", "", inr(total)), category.orEmpty(),
            ),
            note = w.of(R.string.rp_note_exp_items), empty = w.of(R.string.rp_none_exp),
        )
    }

    // batch reports

    /** A quantity in packs and loose units: "5 STRIP 3 TAB", or "53 TAB" without a pack. */
    fun packQty(qty: BigDecimal, unit: String, packUnit: String, packSize: String?): String {
        fun q(v: BigDecimal) = PFmt.bqty(v.toPlainString())
        val size = num(packSize)
        if (packUnit.isBlank() || size.signum() <= 0) return "${q(qty)} $unit".trim()
        val (whole, rest) = qty.abs().divideAndRemainder(size)
        val p = listOfNotNull(if (whole.signum() > 0) "${q(whole)} $packUnit" else null, if (rest.signum() > 0 || whole.signum() == 0) "${q(rest)} $unit" else null)
        return (if (qty.signum() < 0) "−" else "") + p.joinToString(" ")
    }

    /** 0 all, 1 expired, then expiring within 30, 60 and 90 days (still good today). */
    fun expiring(expiry: String?, today: String, f: Int): Boolean {
        if (f == 0) return true
        val left = Format.daysBetween(today, expiry ?: return false)
        return if (f == 1) left < 0 else left in 0..(f - 1) * 30
    }
    /** null: not close to its expiry; less than 0: expired */
    private fun left(expiry: String?, today: String) = expiry?.let { Format.daysBetween(today, it) }?.takeIf { it <= 90 }
    /** "Expired", "In 30 days", "In 3 months", in English for the files */
    fun label(expiry: String?, today: String): String = left(expiry, today).let { if (it == null) "" else if (it < 0) "Expired" else if (it < 60) "In $it day" + (if (it == 1) "" else "s") else "In ${it / 30} months" }
    private fun near(expiry: String?, today: String, w: Words): String? = left(expiry, today)?.let { if (it < 0) w.of(R.string.rp_expired) else if (it == 1) w.of(R.string.rp_in_day) else if (it < 60) w.of(R.string.rp_in_days, it) else w.of(R.string.rp_in_months, it / 30) }
    private fun tone(expiry: String?, today: String) = left(expiry, today).let { if (it == null) Tone.Plain else if (it < 0) Tone.Bad else Tone.Warn }
    private fun batchWord(id: Boolean, no: String, v: BatchLook, w: Words) = if (id) v.word("batch", w.of(R.string.rp_batch)) + " " + no else w.of(R.string.ip_no_batch)
    private val SUBS = listOf("", "Expired", "30 days", "60 days", "90 days")

    fun batches(all: List<BatchStock>, f: Int, v: BatchLook, today: String, w: Words): View {
        val rows = all.filter { expiring(it.expiry, today, f) }
        fun <T> on(b: Boolean, vararg x: T) = if (b) x.toList() else emptyList()
        val total = rows.sum { it.value }
        return View(
            listOf(Fig(w.of(R.string.rp_stock_value), rs(all.sum { it.value }))) + on(v.exp, Fig(w.of(R.string.rp_expired), rs(all.filter { expiring(it.expiry, today, 1) }.sum { it.value }), Tone.Bad), Fig(w.of(R.string.rp_90), rs(all.filter { expiring(it.expiry, today, 4) }.sum { it.value }))),
            rows.map { Card(it.item, parts(batchWord(it.id != null, it.no, v, w), if (v.exp && it.expiry != null) v.word("exp", w.of(R.string.rp_expiry)) + " " + v.expText(it.expiry) else null, if (v.exp) near(it.expiry, today, w) else null), packQty(it.qty, it.unit, it.packUnit, it.packSize), w.of(R.string.rp_value_x, m2(it.value)), if (v.exp) tone(it.expiry, today) else Tone.Plain, it.itemId + "|" + it.item) },
            listOf(Fig(w.of(R.string.rp_batches), rows.count { it.id != null }.toString()), Fig(w.of(R.string.rp_total_value), rs(total))),
            Sheet(
                "Item Batch Report", asOn(today), listOf(Col("Item", w = 30), Col(v.word("batch", "Batch"), w = 14)) + on(v.mfg, Col(v.word("mfg", "Mfg"), w = 10)) + on(v.exp, Col(v.word("exp", "Expiry"), w = 10), Col("", w = 12)) + on(v.mrp, Col(v.word("mrp", "MRP"), true)) + listOf(Col("In stock", true), Col("Rate", true), Col("Value", true)),
                rows.map { listOf(it.item, it.no) + on(v.mfg, v.mfgText(it.mfg)) + on(v.exp, v.expText(it.expiry), label(it.expiry, today)) + on(v.mrp, if (num(it.mrp).signum() != 0) inr(num(it.mrp)) else "—") + listOf(packQty(it.qty, it.unit, it.packUnit, it.packSize), inr(it.rate), inr(it.value)) },
                listOf("Total", "") + on(v.mfg, "") + on(v.exp, "", "") + on(v.mrp, "") + listOf(PFmt.bqty(rows.fold(ZERO) { a, x -> a + x.qty }.toPlainString()), "", inr(total)), SUBS[f],
            ),
            note = w.of(R.string.rp_note_batch), empty = w.of(if (f == 0) R.string.rp_none_batch else R.string.rp_none_match),
        )
    }

    fun expiry(d: ExpiryStock, f: Int, supplier: String?, v: BatchLook, today: String, w: Words): View {
        val base = d.rows.filter { (expiring(it.expiry, today, 1) || expiring(it.expiry, today, 4)) && (supplier == null || it.supplierId == supplier) }
        val rows = base.filter { expiring(it.expiry, today, f) }
        fun value(k: Int) = base.filter { expiring(it.expiry, today, k) }.sum { it.value }
        val total = rows.sum { it.value }
        return View(
            listOf(Fig(w.of(R.string.rp_expired), rs(value(1)), Tone.Bad), Fig(w.of(R.string.rp_30), rs(value(2))), Fig(w.of(R.string.rp_90), rs(value(4)))),
            rows.map { Card(it.item, parts(batchWord(true, it.no, v, w), v.word("exp", w.of(R.string.rp_expiry)) + " " + v.expText(it.expiry), near(it.expiry, today, w), it.supplier), packQty(it.qty, it.unit, it.packUnit, it.packSize), w.of(R.string.rp_value_x, m2(it.value)), tone(it.expiry, today), it.itemId + "|" + it.item) },
            listOf(Fig(w.of(R.string.rp_written_off), rs(d.writtenOff)), Fig(w.of(R.string.rp_total_value), rs(total))),
            Sheet(
                "Expiry Report", asOn(today), listOf(Col("Item", w = 30), Col(v.word("batch", "Batch"), w = 14), Col(v.word("exp", "Expiry"), w = 22), Col("Supplier", w = 24), Col("In stock", true), Col("Value", true)),
                rows.map { listOf(it.item, it.no, (v.expText(it.expiry) + " " + label(it.expiry, today)).trim(), it.supplier.ifBlank { "—" }, packQty(it.qty, it.unit, it.packUnit, it.packSize), inr(it.value)) },
                listOf("Total", "", "", "", "", inr(total)), SUBS[f],
            ),
            note = w.of(R.string.rp_note_batch), empty = w.of(R.string.rp_none_expiry),
        )
    }

    fun batchSales(all: List<BatchSold>, item: String?, v: BatchLook, period: String, w: Words): View {
        val rows = all.filter { item == null || it.itemId == item }
        val sale = rows.sum { it.sale }; val cost = rows.sum { it.cost }; val prof = rows.sum { it.profit }
        fun margin(p: BigDecimal, s: BigDecimal) = if (s.signum() > 0) share(p, s) else "—"
        fun <T> exp(x: T) = if (v.exp) listOf(x) else emptyList()
        fun word(p: BigDecimal) = w.of(if (p.signum() < 0) R.string.rp_loss else R.string.rp_profit)
        fun tone(p: BigDecimal) = if (p.signum() < 0) Tone.Bad else Tone.Good
        return View(
            listOf(Fig(w.of(R.string.rp_sale_value), rs(sale)), Fig(w.of(R.string.rp_cost), rs(cost)), Fig(word(prof), rs(prof), tone(prof))),
            rows.map { Card(it.item, parts(if (it.no == "No batch") w.of(R.string.ip_no_batch) else batchWord(true, it.no, v, w), w.of(R.string.rp_sold_x, packQty(it.qty, it.unit, it.packUnit, it.packSize)), w.of(R.string.rp_sale_x, m2(it.sale))), m2(it.profit), word(it.profit) + " " + margin(it.profit, it.sale), tone(it.profit), it.itemId + "|" + it.item) },
            listOf(Fig(w.of(R.string.rp_sale_ex), rs(sale)), Fig(w.of(R.string.rp_cost_goods), rs(cost)), Fig(word(prof) + if (sale.signum() > 0) " " + margin(prof, sale) else "", rs(prof), tone(prof))),
            Sheet(
                "Batch Wise Sales And Profit", period, listOf(Col("Item", w = 30), Col(v.word("batch", "Batch"), w = 14)) + exp(Col(v.word("exp", "Expiry"), w = 10)) + listOf(Col("Sold, after returns", true), Col("Sale value", true), Col("Cost", true), Col("Profit", true), Col("Margin", true)),
                rows.map { listOf(it.item, it.no) + exp(v.expText(it.expiry)) + listOf(packQty(it.qty, it.unit, it.packUnit, it.packSize), inr(it.sale), inr(it.cost), inr(it.profit), margin(it.profit, it.sale)) },
                listOf("Total", "") + exp("") + listOf("", inr(sale), inr(cost), inr(prof), margin(prof, sale)),
            ),
            note = w.of(R.string.rp_note_profit_batch), empty = w.of(R.string.rp_none_sold),
        )
    }
}
