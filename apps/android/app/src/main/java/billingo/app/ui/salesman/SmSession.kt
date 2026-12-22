package billingo.app.ui.salesman

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.AskedPayment
import billingo.app.data.BeatHistory
import billingo.app.data.MyBeat
import billingo.app.data.OrderRow
import billingo.app.data.PartyFull
import billingo.app.data.SaleDoc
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
    data object Customers : SmPage
    data object Work : SmPage
    data object Items : SmPage
    data object Settings : SmPage
    data class Customer(val id: String) : SmPage
    data class BeatDay(val date: String) : SmPage
    data class Order(val id: String) : SmPage
    data class Payment(val id: String) : SmPage
    data class Statement(val id: String) : SmPage
    /** 1. Order, 2. Payment, 3. Done */
    data object Pad : SmPage
    data object Pay : SmPage
    data object Done : SmPage
    data object Scan : SmPage
}

/**
 * A salesman's day (design mobile-salesman.html, owner 22 Dec 2026): what the server knows, the open
 * pages, and the order and payment being made at a shop. Everything is saved on the server at once.
 */
class SmSession(private val api: Api, private val scope: CoroutineScope, private val features: List<String>) {
    data class Data(val beat: MyBeat, val shop: SaleMaths.Ctx, val orders: List<OrderRow>, val pays: List<AskedPayment>, val history: BeatHistory) {
        val customers: List<PartyFull> = shop.parties.filter { it.kind != "supplier" }
        val byId: Map<String, PartyFull> = customers.associateBy { it.id }
        val stops = SmMaths.stops(beat, byId.keys)
        val day = SmMaths.day(beat)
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
    var customerTab by mutableStateOf<Int?>(null)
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
        val parties = async { api.partiesFull() }
        val items = async { api.itemsFull() }
        val lists = async { api.priceLists() }
        val prices = async { api.prices() }
        val settings = async { api.settings() }
        val c = SaleMaths.ctx(settings.await(), null, lists.await(), prices.await(), features, items.await(), parties.await())
        Data(beat.await(), c, orders.await(), pays.await(), history.await())
    }

    /* ───────── pages ───────── */

    val pages = mutableStateListOf<SmPage>(SmPage.Beat)
    fun open(p: SmPage) { pages.add(p) }
    fun back(): Boolean {
        if (pages.size < 2) return false
        val gone = pages.removeAt(pages.lastIndex)
        if (gone == SmPage.Done) { root(SmPage.Beat); return true }
        if (pages.none { it == SmPage.Pad || it == SmPage.Pay }) { if (gone == SmPage.Pad || gone == SmPage.Pay) { cart = null; pay = null } }
        return true
    }
    /** A tab at the bottom. Any other tab goes back to My Beat first, then out of the app. */
    fun root(p: SmPage) {
        pages.clear(); pages.add(SmPage.Beat); if (p != SmPage.Beat) pages.add(p)
        cart = null; pay = null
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
        /** Order → Payment → Done; false when only an order is changed */
        val flow: Boolean = true,
        /** as last saved: Next saves again only after a change */
        val saved: Pair<List<SmMaths.Line>, String>? = null,
        val key: String = UUID.randomUUID().toString(),
    ) { val changed get() = saved != lines to note }

    data class Pay(
        val partyId: String,
        val amount: String = "",
        val mode: String = "Cash",
        val ref: String = "",
        val off: Set<String> = emptySet(),
        val flow: Boolean = false,
        val editId: String? = null,
        val editNo: String = "",
        val paymentId: String? = null,
        val date: String,
        val notes: String = "",
        val key: String = UUID.randomUUID().toString(),
    )

    /** What was just saved, for the Done page. */
    data class Last(val partyId: String, val orderNo: String = "", val orderTotal: String = "", val payNo: String = "", val payAmount: String = "", val payMode: String = "", val payRef: String = "", val reason: String = "")

    var cart by mutableStateOf<Cart?>(null)
    var pay by mutableStateOf<Pay?>(null)
    var last by mutableStateOf<Last?>(null)
        private set
    /** a save on its way: the buttons wait */
    var busy by mutableStateOf(false)
        private set
    /** shops finished since the last answer from the server */
    private var finished by mutableStateOf<Set<String>>(emptySet())

    fun isDone(id: String): Boolean = id in finished || data?.stops?.firstOrNull { it.id == id }?.done != null
    fun todo(): List<String> = data?.stops.orEmpty().map { it.id }.filter { !isDone(it) }

    fun reach(id: String) { last = null; pay = null; cart = Cart(id, date = Format.todayIso()); open(SmPage.Pad) }
    fun payOnly(id: String) { last = null; cart = null; pay = Pay(id, date = Format.todayIso()); open(SmPage.Pay) }
    fun next() { val id = todo().firstOrNull() ?: return root(SmPage.Beat); pages.clear(); pages.add(SmPage.Beat); reach(id) }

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
        cart = Cart(o.party?.id ?: return, lines, o.notes, o.id, o.number, o.date, flow = false, saved = lines to o.notes)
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
                if (e.code == SAVED_BEFORE) { workTab = if (pages.lastOrNull() == SmPage.Pay) 2 else 1; root(SmPage.Work) }
                onError(e)
            } finally { busy = false }
        }
    }

    /** Next: Payment (or Save Changes). [onSaved] gets the order's number. */
    fun saveOrder(passcode: String?, onError: (ApiError) -> Unit, onSaved: (String) -> Unit) {
        val c = cart ?: return
        if (c.lines.isEmpty()) return
        if (c.editId != null && !c.changed) { if (c.flow) toPayment(c) else back(); return }
        save(onError) {
            val body = buildJsonObject {
                put("partyId", c.partyId); put("date", c.date); put("note", c.note.trim())
                put("lines", JsonArray(c.lines.map { l -> buildJsonObject { put("itemId", l.itemId); put("qty", l.qty.toPlainString()); put("unit", l.unit) } }))
            }
            val r = api.saveOrder(body, c.key, c.editId, passcode)
            val now = c.copy(editId = r.id, editNo = r.number, saved = c.lines to c.note)
            finished = finished + c.partyId
            refresh()
            onSaved(r.number)
            if (c.flow) { last = Last(c.partyId, r.number, r.total); cart = now; toPayment(now) } else back()
        }
    }

    private fun toPayment(c: Cart) {
        if (pay?.partyId != c.partyId) pay = Pay(c.partyId, flow = true, date = Format.todayIso())
        if (pages.lastOrNull() == SmPage.Pad) open(SmPage.Pay)
    }

    /** No order from this shop, and why. In the flow, with dues and somebody there, the payment is asked next. */
    fun noOrder(id: String, reason: String, note: String, onError: (ApiError) -> Unit) = save(onError) {
        api.noteVisit(id, reason, note.trim())
        val flow = cart?.let { it.partyId == id && it.flow } == true
        finished = finished + id
        last = Last(id, reason = reason)
        refresh()
        if (flow && reason !in SmMaths.NOBODY && SmMaths.owes(data?.byId?.get(id)).signum() > 0) {
            cart = null
            pay = Pay(id, flow = true, date = Format.todayIso())
            if (pages.lastOrNull() == SmPage.Pad) pages.removeAt(pages.lastIndex)
            open(SmPage.Pay)
        } else done()
    }

    fun savePayment(split: List<Pair<String, BigDecimal>>, onError: (ApiError) -> Unit, onChanged: () -> Unit) {
        val p = pay ?: return
        save(onError) {
            val body = buildJsonObject {
                put("partyId", p.partyId); put("date", p.date); put("amount", SmMaths.num(p.amount).toPlainString()); put("mode", p.mode); put("ref", if (p.mode == "Cash") "" else p.ref.trim()); put("notes", p.notes)
                put("allocations", JsonArray(split.filter { it.second.signum() > 0 }.map { (to, a) -> buildJsonObject { put("to", to); put("amount", a.toPlainString()) } }))
            }
            val r = api.askPayment(body, p.key, p.editId)
            refresh()
            if (p.editId != null) { back(); onChanged() } else {
                finished = finished + p.partyId
                last = (last?.takeIf { it.partyId == p.partyId } ?: Last(p.partyId)).copy(payNo = r.number, payAmount = r.amount, payMode = p.mode, payRef = if (p.mode == "Cash") "" else p.ref.trim())
                done()
            }
        }
    }

    /** This shop is finished: the Done page, over My Beat. */
    fun done() {
        val id = cart?.partyId ?: pay?.partyId
        if (last == null && id != null) last = Last(id)
        pages.clear(); pages.add(SmPage.Beat); pages.add(SmPage.Done)
        cart = null; pay = null
    }

    fun clock(start: Boolean, onError: (ApiError) -> Unit, onDone: () -> Unit) = save(onError) { api.clockDay(if (start) "start" else "end"); data = data?.copy(beat = api.myBeat()); onDone() }

    val server: Api get() = api

    companion object { const val SAVED_BEFORE = "request_key_reused" }
}
