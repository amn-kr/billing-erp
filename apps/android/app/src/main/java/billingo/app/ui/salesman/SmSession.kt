package billingo.app.ui.salesman

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.AskedPayment
import billingo.app.data.BeatHistory
import billingo.app.data.BeatPlan
import billingo.app.data.BeatShift
import billingo.app.data.MemoryStore
import billingo.app.data.MyBeat
import billingo.app.data.MyBeats
import billingo.app.data.OrderRow
import billingo.app.data.PartyFull
import billingo.app.data.SaleDoc
import billingo.app.data.Store
import billingo.app.ui.parts.Format
import billingo.app.ui.sale.SaleMaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.util.UUID

/** The salesman's pages. The first five are the tabs at the bottom. */
sealed interface SmPage {
    data object Beat : SmPage
    data object Beats : SmPage
    data object Reports : SmPage
    data object Items : SmPage
    data object Settings : SmPage
    data class Customer(val id: String) : SmPage
    data class BeatDay(val date: String) : SmPage
    data class Order(val id: String) : SmPage
    data class Payment(val id: String) : SmPage
    data class Statement(val id: String) : SmPage
    /** the JPG for the customer; [saved]: opened by saving a payment, a new one or one changed */
    data class Receipt(val ids: List<String>, val saved: Saved? = null) : SmPage { enum class Saved { New, Again } }
    /** one of the salesman's beats: this month, and its customers */
    data class Plan(val id: String) : SmPage
    data object Pad : SmPage
    data object Pay : SmPage
    /** asking to move customers to another beat */
    data object Shifts : SmPage
    data object ShiftNew : SmPage
    data object Scan : SmPage
}

/**
 * A salesman's day (design mobile-salesman.html, owner 22 Dec 2026): what the server knows, the open
 * pages, and the order and payment being made at a shop. Everything is saved on the server at once.
 */
class SmSession(private val api: Api, private val scope: CoroutineScope, private val features: List<String>, private val store: Store = MemoryStore()) {
    data class Data(val beat: MyBeat, val shop: SaleMaths.Ctx, val orders: List<OrderRow>, val pays: List<AskedPayment>, val history: BeatHistory, val all: MyBeats, val shifts: List<BeatShift>, val biz: billingo.app.data.Shop) {
        val customers: List<PartyFull> = shop.parties.filter { it.kind != "supplier" }
        val byId: Map<String, PartyFull> = customers.associateBy { it.id }
        val stops = SmMaths.stops(beat, byId.keys)
        val day = SmMaths.day(beat)
        /** a customer waiting for the owner to move them */
        val moving: Map<String, BeatShift> = shifts.filter { it.status == "pending" }.associateBy { it.party.id }
        fun people(b: BeatPlan): List<PartyFull> = b.partyIds.mapNotNull { byId[it] }
    }

    var data by mutableStateOf<Data?>(null)
        private set
    var problem by mutableStateOf<ApiError?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    private var again = false
    /** goes up with every answer: open pages ask again for what belongs to them */
    var version by mutableIntStateOf(0)
        private set
    private var asked = 0L

    /** the choices on the lists, kept while the app is open */
    var beatsTab by mutableIntStateOf(0)
    var onlyDues by mutableStateOf(false)
    var workTab by mutableIntStateOf(0)
    var itemTab by mutableIntStateOf(0)
    /** the item whose barcode was just scanned: its quantity opens on the order */
    var scanned by mutableStateOf<String?>(null)

    /** The app is on screen again: ask only when the answer is older than a minute. */
    fun wake() { if (data != null && System.currentTimeMillis() - asked > 60_000) refresh() }

    /** Ask the server for everything again; what is on screen stays until the new comes. */
    fun refresh() {
        if (loading) { again = true; return }
        loading = true
        asked = System.currentTimeMillis()
        scope.launch {
            try { data = fetch(); problem = null; version++; if (!again) finished = emptySet() } catch (e: ApiError) { problem = e } finally { loading = false }
            if (again) { again = false; refresh() }
        }
    }

    private suspend fun fetch(): Data = coroutineScope {
        val beat = async { api.myBeat() }
        val orders = async { api.saleOrders() }
        val pays = async { api.askedPayments() }
        val history = async { api.beatHistory() }
        val all = async { api.myBeats() }
        val shifts = async { api.myShifts() }
        val parties = async { api.partiesFull() }
        val items = async { api.itemsFull() }
        val lists = async { api.priceLists() }
        val prices = async { api.prices() }
        val settings = async { api.settings() }
        val biz = async { api.shop() }
        val c = SaleMaths.ctx(settings.await(), null, lists.await(), prices.await(), features, items.await(), parties.await())
        Data(beat.await(), c, orders.await(), pays.await(), history.await(), all.await(), shifts.await(), biz.await())
    }

    /* ───────── pages ───────── */

    val pages = mutableStateListOf<SmPage>(SmPage.Beat)
    fun open(p: SmPage) { pages.add(p) }
    fun back(): Boolean {
        if (pages.size < 2) return false
        val gone = pages.removeAt(pages.lastIndex)
        when (gone) { SmPage.Pad -> cart = null; SmPage.Pay -> pay = null; SmPage.ShiftNew -> shift = null; else -> { } }
        return true
    }
    /** A tab at the bottom. Any other tab goes back to Today first, then out of the app. */
    fun root(p: SmPage) {
        pages.clear(); pages.add(SmPage.Beat); if (p != SmPage.Beat) pages.add(p)
        cart = null; pay = null; shift = null
        if (p == SmPage.Beats) beatsTab = 0
        refresh()
    }

    /* ───────── at the shop ───────── */

    data class Cart(
        val partyId: String,
        val lines: List<SmMaths.Line> = emptyList(),
        val note: String = "",
        /** the saved order being changed */
        val editId: String? = null,
        val editNo: String = "",
        val date: String,
        /** as last saved: nothing to save without a change */
        val saved: Pair<List<SmMaths.Line>, String>? = null,
        val key: String = UUID.randomUUID().toString(),
    ) { val changed get() = saved != lines to note }

    data class Pay(
        val partyId: String,
        val amount: String = "",
        val mode: String = "Cash",
        val ref: String = "",
        val off: Set<String> = emptySet(),
        /** paid in two or three ways; [mode] and [ref] count when null */
        val parts: List<SmMaths.Part>? = null,
        val editId: String? = null,
        val editNo: String = "",
        val paymentId: String? = null,
        val date: String,
        val notes: String = "",
        val key: String = UUID.randomUUID().toString(),
    )

    /** A new request to move customers; [to] and [reason] are empty until chosen. */
    data class Shift(val from: String, val to: String = "", val parties: Set<String> = emptySet(), val reason: String = "", val note: String = "", val key: String = UUID.randomUUID().toString())

    var cart by mutableStateOf<Cart?>(null)
    var pay by mutableStateOf<Pay?>(null)
    var shift by mutableStateOf<Shift?>(null)
    /** a save on its way: the buttons wait */
    var busy by mutableStateOf(false)
        private set
    /** shops finished since the last answer from the server */
    private var finished by mutableStateOf<Set<String>>(emptySet())

    fun isDone(id: String): Boolean = id in finished || data?.stops?.firstOrNull { it.id == id }?.done != null
    fun todo(): List<String> = data?.stops.orEmpty().map { it.id }.filter { !isDone(it) }

    /** I Have Reached: the shop's own page, over Today. */
    fun reach(id: String) { pages.clear(); pages.add(SmPage.Beat); open(SmPage.Customer(id)) }
    fun takeOrder(id: String) { cart = Cart(id, date = Format.todayIso()); open(SmPage.Pad) }
    fun takePayment(id: String) { pay = Pay(id, date = Format.todayIso()); open(SmPage.Pay) }

    fun rate(id: String, unit: String): BigDecimal {
        val d = data ?: return BigDecimal.ZERO
        val i = SaleMaths.item(d.shop, id) ?: return BigDecimal.ZERO
        return SaleMaths.priceFor(d.shop, i, cart?.let { d.byId[it.partyId] }, unit)
    }

    /** Put this many on the order (the line at [at], else the item's line, else a new one); none takes it off. A line keeps its rate while its unit stays the same. */
    fun put(id: String, unit: String, qty: BigDecimal, at: Int? = null) {
        val c = cart ?: return
        val k = at ?: c.lines.indexOfFirst { it.itemId == id }
        val old = c.lines.getOrNull(k)
        val name = old?.name ?: data?.shop?.let { SaleMaths.item(it, id) }?.name ?: return
        val line = SmMaths.Line(id, name, unit, qty, if (old != null && old.unit == unit) old.rate else rate(id, unit))
        cart = c.copy(lines = when {
            old == null -> if (qty.signum() > 0) c.lines + line else c.lines
            qty.signum() <= 0 -> c.lines.filterIndexed { i, _ -> i != k }
            else -> c.lines.mapIndexed { i, l -> if (i == k) line else l }
        })
    }

    /** Change Order: a saved order, as it was. */
    fun edit(o: SaleDoc) {
        val lines = o.lines.mapNotNull { l -> l.itemId?.let { SmMaths.Line(it, l.name, l.unit, SmMaths.num(l.qty), SmMaths.num(l.price)) } }
        cart = Cart(o.party?.id ?: return, lines, o.notes, o.id, o.number, o.date, saved = lines to o.notes)
        open(SmPage.Pad)
    }

    fun edit(p: AskedPayment) {
        pay = Pay(p.party.id, SmMaths.num(p.amount).stripTrailingZeros().toPlainString(), p.mode, p.reference, editId = p.id, editNo = p.number, paymentId = p.paymentId.takeIf { p.status == "approved" }, date = p.date, notes = p.notes)
        open(SmPage.Pay)
    }

    private fun save(onError: (ApiError) -> Unit, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { work() } catch (e: ApiError) {
                // it was saved the first time, only the answer got lost: show what is saved instead of saving twice
                if (e.code == SAVED_BEFORE) { if (pages.lastOrNull() == SmPage.ShiftNew) { back(); refresh() } else { workTab = if (pages.lastOrNull() == SmPage.Pay) 2 else 1; root(SmPage.Reports) } }
                onError(e)
            } finally { busy = false }
        }
    }

    /** Saves the order and goes back to the customer. [onSaved] gets its number. */
    fun saveOrder(passcode: String?, onError: (ApiError) -> Unit, onSaved: (String) -> Unit) {
        val c = cart ?: return
        if (c.lines.isEmpty()) return
        if (c.editId != null && !c.changed) { back(); return }
        save(onError) {
            val body = buildJsonObject {
                put("partyId", c.partyId); put("date", c.date); put("note", c.note.trim())
                put("lines", JsonArray(c.lines.map { l -> buildJsonObject { put("itemId", l.itemId); put("qty", l.qty.toPlainString()); put("unit", l.unit) } }))
            }
            val r = api.saveOrder(body, c.key, c.editId, passcode)
            finished = finished + c.partyId
            refresh()
            onSaved(r.number)
            back()
        }
    }

    /** Why there was no order ([order]) or no payment. Only a visit without an order finishes the shop. */
    fun note(order: Boolean, id: String, reason: String, note: String, onError: (ApiError) -> Unit, onSaved: () -> Unit) = save(onError) {
        if (order) { api.noteVisit(id, reason, note.trim()); finished = finished + id } else api.noteNoPayment(id, reason, note.trim())
        refresh()
        onSaved()
    }

    /** [bills]: what the whole money settles. Then the receipt opens, over the page the payment came from. */
    fun savePayment(bills: List<Pair<String, BigDecimal>>, onError: (ApiError) -> Unit) {
        val p = pay ?: return
        val parts = p.parts ?: listOf(SmMaths.Part(p.mode, p.amount, p.ref))
        save(onError) {
            val rows = parts.zip(SmMaths.share(bills, parts)).map { (x, to) ->
                buildJsonObject {
                    put("partyId", p.partyId); put("date", p.date); put("amount", SmMaths.num(x.amount).toPlainString()); put("mode", x.mode); put("ref", if (x.mode == "Cash") "" else x.ref.trim()); put("notes", p.notes)
                    put("allocations", JsonArray(to.map { (bill, a) -> buildJsonObject { put("to", bill); put("amount", a.toPlainString()) } }))
                }
            }
            val ids = if (rows.size > 1) api.askSplit(buildJsonObject { put("payments", JsonArray(rows)) }, p.key).payments.map { it.id } else listOf(api.askPayment(rows[0], p.key, p.editId).id)
            if (p.editId == null) finished = finished + p.partyId
            refresh()
            back()
            open(SmPage.Receipt(ids, if (p.editId != null) SmPage.Receipt.Saved.Again else SmPage.Receipt.Saved.New))
        }
    }

    /* ───────── moving a customer to another beat ───────── */

    /** the owner answered a request, and My Requests was not opened since */
    val newAnswer: Boolean get() = SmMaths.newAnswer(data?.shifts.orEmpty(), answersSeen)
    private var answersSeen by mutableStateOf(store.answersSeen)
    fun sawAnswers() { val last = data?.shifts.orEmpty().maxOfOrNull { it.decidedAt.orEmpty() } ?: return; if (last > answersSeen) { answersSeen = last; store.answersSeen = last } }

    /** Move this customer: a new request, or [old] asked again. [say]: why it can't be asked. */
    fun askShift(id: String, old: BeatShift? = null, say: (Int) -> Unit) {
        val d = data ?: return
        val on = d.all.beats.filter { id in it.partyIds }
        val from = on.firstOrNull { it.id == old?.from?.id } ?: on.firstOrNull()
        when {
            id in d.moving -> say(R.string.sm_already_asked)
            from == null -> say(R.string.sm_not_on_beat)
            d.all.beats.size < 2 -> say(R.string.sm_one_beat)
            else -> newShift(from.id, d.all.beats.firstOrNull { it.id == old?.to?.id && it.id != from.id }?.id.orEmpty(), setOf(id), old?.reason.orEmpty())
        }
    }
    fun newShift(from: String, to: String = "", parties: Set<String> = emptySet(), reason: String = "") { shift = Shift(from, to, parties, reason); open(SmPage.ShiftNew) }
    fun sendShift(onError: (ApiError) -> Unit, onSaved: (Int) -> Unit) {
        val f = shift ?: return
        save(onError) {
            api.askShift(buildJsonObject { put("fromBeatId", f.from); put("toBeatId", f.to); put("partyIds", JsonArray(f.parties.map { kotlinx.serialization.json.JsonPrimitive(it) })); put("reason", f.reason); put("note", f.note.trim()) }, f.key)
            back()
            if (pages.last() != SmPage.Shifts) open(SmPage.Shifts)
            refresh()
            onSaved(f.parties.size)
        }
    }
    fun withdraw(id: String, onError: (ApiError) -> Unit, onSaved: () -> Unit) = save(onError) { api.withdrawShift(id); data = data?.let { d -> d.copy(shifts = d.shifts.filter { it.id != id }) }; refresh(); onSaved() }

    fun clock(start: Boolean, onError: (ApiError) -> Unit, onDone: () -> Unit) = save(onError) { api.clockDay(if (start) "start" else "end"); data = data?.copy(beat = api.myBeat()); onDone() }

    val server: Api get() = api

    companion object { const val SAVED_BEFORE = "request_key_reused" }
}
