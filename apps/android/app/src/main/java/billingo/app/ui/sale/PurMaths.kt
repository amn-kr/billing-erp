package billingo.app.ui.sale

import billingo.app.data.ItemFull
import billingo.app.data.PartyFull
import billingo.app.data.PurchaseDoc
import billingo.app.ui.sale.SaleMaths.num
import billingo.app.ui.sale.SaleMaths.plain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal

/**
 * New and Edit Purchase Bill (step 8.7b, design 7.4f), as the web's purchase editor has them
 * (apps/web/src/features/purchases/PurchaseEditor.tsx). It uses the Sale screen; here is what is
 * different: the supplier's own bill number and date, the last purchase price as the rate, rates
 * without GST, batches as printed on the goods, reverse charge, and what is sent to the server.
 */
object PurMaths {
    data class Pur(
        /** the supplier's own bill number and its date */
        val ref: String = "",
        val refDate: String = "",
        /** the due date chosen by hand; null = the bill's date and the supplier's credit days */
        val due: String? = null,
        val incl: Boolean = false,
        /** the supplier charged GST on transport and labour */
        val chGst: Boolean = false,
        /** reverse charge: the shop pays the GST to the government, so it is not in the total */
        val rcm: Boolean = false,
        val notes: String = "",
        /** a saved bill: what separate payments and debit notes already settle on it */
        val settled: BigDecimal = BigDecimal.ZERO,
        /** a saved bill: the stock each item got from it, so it isn't counted twice */
        val was: Map<String, BigDecimal> = emptyMap(),
        /** 8.7c: a purchase order: no payments, batches or reverse charge; [due] is the expected delivery, [ref] the supplier's quotation */
        val order: Boolean = false,
        /** Convert To Bill: the order this bill is made from (its id and number) */
        val from: Pair<String, String>? = null,
    )

    /** An order's expected delivery until another date is chosen: five days on, as on the web. */
    const val ORDER_DAYS = 5

    fun gst(c: SaleMaths.Ctx) = c.mode == BillMaths.Mode.Gst

    fun bill(c: SaleMaths.Ctx, d: SaleMaths.Draft, p: Pur, lines: List<SaleMaths.Line> = d.lines): BillMaths.Bill = BillMaths.Bill(
        mode = c.mode, incl = p.incl, inter = BillMaths.isInterState(c.state, SaleMaths.partyState(c, SaleMaths.party(c, d)), SaleMaths.party(c, d)?.gstType), roundOff = d.roundOff,
        lines = lines.map { BillMaths.Line(num(it.qty), it.price, it.disc, if (gst(c)) it.gst else BigDecimal.ZERO) },
        bdiscP = d.bdiscP.takeIf { it.isNotBlank() && num(it).signum() != 0 }?.let(::num),
        bdisc = d.bdisc.takeIf { it.isNotBlank() }?.let(::num),
        chTr = num(d.chTr), chLab = num(d.chLab), chGst = p.chGst, rcm = p.rcm,
    )

    /** One line's figures by themselves (Add Item's amount box), before the bill's discount. */
    fun row(c: SaleMaths.Ctx, d: SaleMaths.Draft, p: Pur, l: SaleMaths.Line): BillMaths.Row =
        BillMaths.purchase(bill(c, d.copy(bdisc = "", bdiscP = "", chTr = "", chLab = ""), p, listOf(l))).rows.first()

    fun due(c: SaleMaths.Ctx, d: SaleMaths.Draft): String {
        if (d.pur?.order == true) return d.pur.due ?: SaleMaths.addDays(d.date, ORDER_DAYS)
        val x = if (d.cash) d.date else d.pur?.due ?: SaleMaths.addDays(d.date, SaleMaths.party(c, d)?.creditDays ?: 0)
        return maxOf(x, d.date)
    }

    /** This bill asks for the item's batch; an order doesn't (its goods have not come). */
    fun asksBatch(c: SaleMaths.Ctx, p: Pur?, i: ItemFull?): Boolean = p != null && !p.order && tracked(c, i)

    /** Settings › Items › Batch No. is on and the item keeps batches: the bill must say which batch came. */
    fun tracked(c: SaleMaths.Ctx, i: ItemFull?): Boolean = i != null && i.trackBatch && i.kind != "service" && "batch_no" in c.features

    /** What stops the save, in the web's order, with the item it is about. */
    fun problem(c: SaleMaths.Ctx, d: SaleMaths.Draft): Pair<SaleMaths.Problem, String>? {
        if (d.partyId == null) return SaleMaths.Problem.NoParty to ""
        if (d.lines.isEmpty()) return SaleMaths.Problem.NoItems to ""
        d.lines.firstOrNull { num(it.qty).signum() <= 0 }?.let { return SaleMaths.Problem.NoQty to it.name }
        // an order may leave the rate to the supplier
        if (d.pur?.order == true) return null
        d.lines.firstOrNull { it.price.signum() <= 0 }?.let { return SaleMaths.Problem.NoRate to it.name }
        d.lines.firstOrNull { tracked(c, SaleMaths.item(c, it.itemId)) && it.batchNo.isBlank() }?.let { return SaleMaths.Problem.NoBatch to it.name }
        return null
    }

    /**
     * A saved bill made smaller after its goods were sold: the items whose stock would go below zero
     * (and lower than now), with the stock they would have. The screen asks before saving.
     */
    fun short(c: SaleMaths.Ctx, d: SaleMaths.Draft): List<Pair<ItemFull, BigDecimal>> {
        val p = d.pur ?: return emptyList()
        if (d.edit == null || p.order) return emptyList()
        return (d.lines.map { it.itemId } + p.was.keys).distinct().mapNotNull { id ->
            val i = SaleMaths.item(c, id)?.takeIf { it.kind != "service" } ?: return@mapNotNull null
            val after = i.stock - (p.was[id] ?: BigDecimal.ZERO) + d.lines.filter { it.itemId == id }.fold(BigDecimal.ZERO) { a, l -> a + SaleMaths.stockQty(c, l) }
            if (after.signum() < 0 && after < i.stock) i to after else null
        }
    }

    /** The payments that are saved: they fill the room left on the bill in order, the rest is dropped (shared payPartsUpTo). */
    fun payParts(d: SaleMaths.Draft, total: BigDecimal): List<SaleMaths.Pay> {
        if (d.pur?.order == true) return emptyList()
        var left = total - (d.pur?.settled ?: BigDecimal.ZERO)
        return SaleMaths.payments(d, total).mapNotNull { x ->
            val a = num(x.amount).min(left)
            if (a.signum() <= 0) return@mapNotNull null
            left -= a
            x.copy(amount = plain(a))
        }
    }

    /** What is paid with the bill once it is saved: never more than the bill. */
    fun paid(d: SaleMaths.Draft, total: BigDecimal): BigDecimal = payParts(d, total).fold(BigDecimal.ZERO) { a, x -> a + num(x.amount) }

    /** The body of POST /purchases, as the web sends it. */
    fun body(c: SaleMaths.Ctx, d: SaleMaths.Draft): JsonObject {
        val p = d.pur ?: Pur()
        val total = SaleMaths.totals(c, d).total
        return buildJsonObject {
            put("kind", if (p.order) "order" else "bill"); put("number", ""); put("date", d.date); put("dueDate", due(c, d)); put("partyId", d.partyId?.let(::JsonPrimitive) ?: JsonNull)
            put("supplierRef", p.ref.trim()); if (!p.order) put("supplierDate", p.refDate.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull)
            if (gst(c)) { put("chargeGst", p.chGst); if (!p.order) put("reverseCharge", p.rcm) }
            put("pricesInclTax", p.incl); put("roundOff", d.roundOff)
            val bp = d.bdiscP.takeIf { it.isNotBlank() && num(it).signum() != 0 }
            put("billDiscPct", bp?.let { JsonPrimitive(plain(num(it))) } ?: JsonNull)
            put("billDiscAmt", if (bp == null && num(d.bdisc).signum() != 0) JsonPrimitive(plain(num(d.bdisc))) else JsonNull)
            put("transport", plain(num(d.chTr))); put("labour", plain(num(d.chLab)))
            put("lines", JsonArray(d.lines.map { l ->
                buildJsonObject {
                    put("itemId", l.itemId); put("name", l.name); put("hsn", l.hsn); put("unit", l.unit); put("qty", plain(num(l.qty)))
                    put("rate", plain(l.price)); put("discPct", plain(l.disc)); put("gstRate", plain(if (gst(c)) l.gst else BigDecimal.ZERO))
                    if (asksBatch(c, p, SaleMaths.item(c, l.itemId))) {
                        put("batchNo", l.batchNo.trim()); put("mfg", l.mfg); put("expiry", l.expiry)
                        if ("mrp" in c.features) put("batchMrp", l.mrp)
                    }
                }
            }))
            put("payments", JsonArray(payParts(d, total).map { x ->
                buildJsonObject { put("mode", x.mode); put("amount", x.amount); put("ref", x.ref); put("accountId", x.acct?.let(::JsonPrimitive) ?: JsonNull) }
            }))
            if (d.edit == null && p.from != null) put("fromOrderId", p.from.first)
            put("notes", p.notes.trim())
        }
    }

    /** The supplier of a saved bill when they were closed since: still shown on it (as on the web). */
    fun withSupplier(c: SaleMaths.Ctx, v: PurchaseDoc): SaleMaths.Ctx =
        if (c.parties.any { it.id == v.party.id }) c
        else c.copy(parties = c.parties + PartyFull(id = v.party.id, name = v.party.name, kind = "supplier", phone = v.party.phone.orEmpty(), gstin = v.party.gstin.orEmpty(), gstType = v.party.gstType.orEmpty()))

    /** A saved bill as a draft, or the names of its items that are no longer in the shop's list. */
    fun fromSaved(c: SaleMaths.Ctx, v: PurchaseDoc): Pair<SaleMaths.Draft?, List<String>> {
        val missing = v.lines.filter { l -> l.itemId == null || SaleMaths.item(c, l.itemId) == null }.map { it.name }
        if (missing.isNotEmpty()) return null to missing
        fun amt(x: String?) = num(x.orEmpty()).takeIf { it.signum() != 0 }?.let(::plain).orEmpty()
        val was = mutableMapOf<String, BigDecimal>()
        val lines = v.lines.map { l ->
            val i = SaleMaths.item(c, l.itemId!!)!!
            was.merge(i.id, num(l.qty).multiply(l.packSize?.let(::num)?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE), BigDecimal::add)
            SaleMaths.Line(
                i.id, l.name.ifBlank { i.name }, l.hsn, l.unit.ifBlank { i.unit }, plain(num(l.qty)), num(l.rate), num(l.discPct), if (gst(c)) num(l.gstRate) else BigDecimal.ZERO, i.category,
                batchNo = l.batchNo, mfg = l.mfg.orEmpty(), expiry = l.expiry.orEmpty(), mrp = amt(l.batchMrp),
            )
        }
        val pays = v.settlements.filter { it.atBill }.map { SaleMaths.Pay(it.mode, plain(num(it.amount)), it.ref, it.accountId) }
        return SaleMaths.Draft(
            number = v.number, date = v.date, partyId = v.party.id, lines = lines, bdiscP = amt(v.billDiscPct), bdisc = amt(v.billDiscAmt), chTr = amt(v.transport), chLab = amt(v.labour),
            roundOff = v.roundOff, chgOk = true, pays = pays.ifEmpty { listOf(SaleMaths.Pay()) }, payTouched = true,
            pur = Pur(v.supplierRef, v.supplierDate.orEmpty(), v.dueDate, v.pricesInclTax, v.chargeGst, v.reverseCharge, v.notes, num(v.settledElsewhere), was, order = v.kind == "order"),
            edit = SaleMaths.Edit(v.id, v.number, v.party.id, v.dueDate, "", "", "", "", v.pricesInclTax, v.notes, JsonObject(emptyMap()), num(v.balance)),
        ) to emptyList()
    }

    /**
     * Convert To Bill (8.7c): a new bill with the order's supplier, items, quantities and rates, as on
     * the web; the supplier's bill, the batches and what really came are filled in by hand. Also the
     * names of items no longer in the shop's list, which can't come along.
     */
    fun billFromOrder(c: SaleMaths.Ctx, v: PurchaseDoc, today: String): Pair<SaleMaths.Draft, List<String>> {
        val (known, gone) = v.lines.partition { l -> l.itemId != null && SaleMaths.item(c, l.itemId) != null }
        val lines = known.map { l ->
            val i = SaleMaths.item(c, l.itemId!!)!!
            SaleMaths.Line(i.id, l.name.ifBlank { i.name }, l.hsn, l.unit.ifBlank { i.unit }, plain(num(l.qty)), num(l.rate), num(l.discPct), if (gst(c)) num(l.gstRate) else BigDecimal.ZERO, i.category)
        }
        return SaleMaths.Draft(
            date = today, partyId = v.party.id.takeIf { id -> c.parties.any { it.id == id } }, lines = lines, chgOk = true,
            pur = Pur(incl = v.pricesInclTax, notes = "Against order ${v.number}.", from = v.id to v.number),
        ) to gone.map { it.name }
    }
}
