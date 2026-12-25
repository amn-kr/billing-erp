package billingo.app.ui.docs

import billingo.app.data.ItemFull
import billingo.app.data.OrderRow
import billingo.app.data.PartyFull
import billingo.app.data.SaleDoc
import billingo.app.ui.sale.BillMaths
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.salesman.SmMaths
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Sale orders (step 8.10b), as on the web's SaleOrdersPage: the lists, and an order being written. */
object SaleOrderMaths {
    enum class State { Open, Billed, Cancelled }
    fun state(o: OrderRow): State = if (o.cancelled || o.status == "cancelled") State.Cancelled else if (o.status == "invoiced") State.Billed else State.Open

    /** How many are open, and what they are worth. */
    fun summary(all: List<OrderRow>): Pair<Int, BigDecimal> = all.filter { state(it) == State.Open }.let { l -> l.size to l.fold(BigDecimal.ZERO) { a, o -> a + DocMaths.num(o.total) } }
    /** [f]: 0 = all, then open, billed, cancelled; searched by number, customer, who took it and items */
    fun matches(o: OrderRow, f: Int, query: String): Boolean {
        val q = query.trim().lowercase()
        return (f == 0 || state(o).ordinal == f - 1) && (q.isEmpty() || (listOf(o.number, o.partyName, o.by) + o.lineNames).any { it.lowercase().contains(q) })
    }

    data class L(val itemId: String, val name: String, val unit: String, val qty: String)

    /** This customer's rate, as the server saves it; a line already on the saved order keeps its rate. */
    fun rate(c: SaleMaths.Ctx, was: SaleDoc?, p: PartyFull?, l: L): BigDecimal {
        was?.lines?.firstOrNull { it.itemId == l.itemId && it.unit == l.unit }?.let { return DocMaths.num(it.price) }
        val i = SaleMaths.item(c, l.itemId) ?: return BigDecimal.ZERO
        return SaleMaths.priceFor(c, i, p, l.unit)
    }
    fun amount(qty: String, rate: BigDecimal): BigDecimal = BillMaths.round2(rate.multiply(SaleMaths.num(qty)))
    /** to the whole rupee, as the server rounds an order */
    fun total(lines: List<L>, rate: (L) -> BigDecimal): BigDecimal = lines.fold(BigDecimal.ZERO) { a, l -> a + rate(l).multiply(SaleMaths.num(l.qty)) }.setScale(0, RoundingMode.HALF_UP)

    /** An item chosen again adds one; a new one starts in its pack unit when it is sold by the pack. */
    fun add(c: SaleMaths.Ctx, lines: List<L>, i: ItemFull): List<L> =
        if (lines.any { it.itemId == i.id }) lines.map { if (it.itemId == i.id) it.copy(qty = SaleMaths.plain(SaleMaths.num(it.qty) + BigDecimal.ONE)) else it }
        else lines + L(i.id, i.name, SaleMaths.units(c, i).firstOrNull() ?: i.unit, "1")

    /** More than the shop has (a service has no stock). */
    fun short(i: ItemFull?, l: L): Boolean = i != null && i.kind != "service" && SaleMaths.num(l.qty).multiply(SmMaths.pieces(i, l.unit)) > i.stock

    enum class Problem { Customer, Items, Qty }
    fun problem(partyId: String?, lines: List<L>): Problem? = when {
        partyId == null -> Problem.Customer
        lines.isEmpty() -> Problem.Items
        lines.any { SaleMaths.num(it.qty).signum() <= 0 } -> Problem.Qty
        else -> null
    }

    /** The body of POST and PUT /sale-orders: no rates, the server gives them. */
    fun body(partyId: String, date: String, note: String, lines: List<L>): JsonObject = buildJsonObject {
        put("partyId", partyId); put("date", date); put("note", note.trim())
        put("lines", JsonArray(lines.map { l -> buildJsonObject { put("itemId", l.itemId); put("qty", SaleMaths.plain(SaleMaths.num(l.qty))); put("unit", l.unit) } }))
    }
}
