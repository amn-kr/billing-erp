package billingo.app.ui.sale

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.SaleSaved
import billingo.app.ui.parts.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The bill being made (step 8.5b). It lives above the screens, so Choose Customer and the item page
 * change the same bill, and it is kept while the phone turns or another screen is on top.
 */
class SaleSession(private val api: Api) {
    /** the server, for the sheets that ask it something (quotations, last prices, profit) */
    val server: Api get() = api
    /** the shop's features when this bill started (batches, pack and loose) */
    private var features: List<String> = emptyList()
    var ctx by mutableStateOf<SaleMaths.Ctx?>(null)
        private set
    var problem by mutableStateOf<ApiError?>(null)
        private set
    var draft by mutableStateOf<SaleMaths.Draft?>(null)
    /** the number the next bill gets (shown, never typed: owner, 18 Nov 2026) */
    var number by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    /** the server asks "Save anyway?" (over the credit limit, expired batch, above MRP) */
    var ask by mutableStateOf<ApiError?>(null)
    /** the last save, for Bill Saved */
    var saved by mutableStateOf<Pair<SaleSaved, SaleMaths.Draft>?>(null)
        private set

    /** what Bill Saved does by itself once it opens: "share" or "print" (the bottom ⋮), or nothing */
    var after by mutableStateOf("")

    /**
     * Edit Bill (8.6b): the saved bill is loaded into Sale as it was (the web's fillFrom 'edit').
     * Items no longer in the shop's list stop it with a message, so nothing on the bill is lost.
     */
    fun edit(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.Edit(id))
        load(scope, features, number = false) { c ->
            val v = api.saleDoc(id)
            val (d, missing) = SaleMaths.fromSaved(c, v)
            if (d == null) throw ApiError(400, missingWords(missing))
            ctx = SaleMaths.withSavedStock(c, d)
            number = v.number
            draft = d
        }
    }

    /** Copy As New Quotation (8.6c): a saved quotation's contents in a new one with the next number. */
    fun copyQuote(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.Copy(id))
        load(scope, features) { c ->
            val (d, missing) = SaleMaths.copyOf(c, api.saleDoc(id), Format.todayIso())
            if (d == null) throw ApiError(400, missingWords(missing))
            draft = d
        }
    }

    /** Convert To Bill (8.6c): a new bill from an item-wise quotation; how many items came is kept in [imported]. */
    fun fromQuote(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.Convert(id))
        load(scope, features) { c ->
            val (d, n) = SaleMaths.billFromQuote(c, api.saleDoc(id), Format.todayIso())
            imported = n
            draft = d
        }
    }

    /** Convert To Bill for one brand of a brand-wise quotation (8.6c-2): a new bill with that brand's items. */
    fun fromBrand(scope: CoroutineScope, features: List<String>, quoteId: String, serId: String) {
        fresh(features, Opened.Brand(quoteId, serId))
        load(scope, features) { c ->
            val g = api.quoteGrid()
            val q = billingo.app.ui.docs.BrandMaths.fromSaved(g, api.saleDoc(quoteId))
            val ser = g.ser.firstOrNull { it.id == serId } ?: throw ApiError(400, "That brand range is no longer in the quotation list.")
            val (d, n) = billingo.app.ui.docs.BrandMaths.bill(c, g, q, ser, Format.todayIso())
            imported = n
            draft = d
        }
    }

    /** New Delivery Challan (8.6d), maybe for a customer. */
    fun startChallan(scope: CoroutineScope, features: List<String>) {
        fresh(features, Opened.NewChallan)
        number = ""
        draft = SaleMaths.Draft(date = Format.todayIso(), challan = true, chgOk = true)
        load(scope, features) { _ -> draft = SaleMaths.Draft(date = Format.todayIso(), challan = true, chgOk = true) }
    }

    /** Edit Challan: the saved challan as it was; it keeps its number. */
    fun editChallan(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.EditChallan(id))
        load(scope, features, number = false) { c ->
            val v = api.saleDoc(id)
            val (d, missing) = SaleMaths.challanFromSaved(c, v)
            if (d == null) throw ApiError(400, missingWords(missing))
            number = v.number
            draft = d
        }
    }

    /** Convert To Bill for a challan: a new bill with its items at today's prices. */
    fun fromChallan(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.ConvertChallan(id))
        load(scope, features) { c ->
            val (d, n) = SaleMaths.billFromChallan(c, api.saleDoc(id), Format.todayIso())
            imported = n
            draft = d
        }
    }

    /** Convert To Bill for a sale order (8.10b): a new bill with its items at the order's rates. */
    fun fromSaleOrder(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.ConvertSaleOrder(id))
        load(scope, features) { c ->
            val (d, n) = SaleMaths.billFromOrder(c, api.saleOrder(id), Format.todayIso())
            imported = n
            draft = d
        }
    }

    /** New Purchase Bill (8.7b), maybe from a supplier, or New Purchase Order (8.7c). */
    fun startPurchase(scope: CoroutineScope, features: List<String>, partyId: String? = null, order: Boolean = false) {
        fresh(features, Opened.NewPurchase(partyId, order))
        number = ""
        val empty = SaleMaths.Draft(date = Format.todayIso(), chgOk = true, pur = PurMaths.Pur(order = order, notes = if (order) orderNote else ""))
        draft = empty
        load(scope, features) { c -> draft = empty.copy(partyId = c.parties.firstOrNull { it.id == partyId }?.id) }
    }

    /** Convert To Bill for a purchase order (8.7c): a new bill with its items; saving it marks the order received. */
    fun fromOrder(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.ConvertOrder(id))
        load(scope, features) { c ->
            val v = api.purchase(id)
            // turned into a bill on another phone or computer meanwhile
            if (v.locked.isNotBlank()) throw ApiError(400, v.locked)
            val (d, gone) = PurMaths.billFromOrder(c, v, Format.todayIso())
            if (d.lines.isEmpty() && gone.isNotEmpty()) throw ApiError(400, missingWords(gone))
            dropped = gone
            imported = d.lines.size
            draft = d
        }
    }

    /** the note a new order starts with (set by the app, in its language) */
    var orderNote = "Please deliver within the expected date."
    /** items of the order that are no longer in the shop's list, so not on the bill (said once) */
    var dropped: List<String> = emptyList()

    /** Edit Purchase Bill or Order: the saved one as it was; it keeps its number. */
    fun editPurchase(scope: CoroutineScope, features: List<String>, id: String) {
        fresh(features, Opened.EditPurchase(id))
        load(scope, features, number = false) { c0 ->
            val v = api.purchase(id)
            if (v.locked.isNotBlank()) throw ApiError(400, v.locked)
            val c = PurMaths.withSupplier(c0, v)
            val (d, missing) = PurMaths.fromSaved(c, v)
            if (d == null) throw ApiError(400, missingWords(missing))
            ctx = c
            number = v.number
            draft = d
        }
    }

    /** items brought in by Convert To Bill (shown once in a short message) */
    var imported by mutableStateOf(0)

    /** What Sale was opened for, so Try Again opens the same again. */
    sealed interface Opened {
        data class New(val quote: Boolean) : Opened
        data class Edit(val id: String) : Opened
        data class Copy(val id: String) : Opened
        data class Convert(val id: String) : Opened
        data class Brand(val id: String, val ser: String) : Opened
        data object NewChallan : Opened
        data class EditChallan(val id: String) : Opened
        data class ConvertChallan(val id: String) : Opened
        data class ConvertSaleOrder(val id: String) : Opened
        data class NewPurchase(val partyId: String?, val order: Boolean) : Opened
        data class ConvertOrder(val id: String) : Opened
        data class EditPurchase(val id: String) : Opened
    }
    var opened: Opened = Opened.New(false)
        private set

    private fun fresh(features: List<String>, o: Opened) {
        this.features = features
        opened = o
        after = ""
        draft = null
        ask = null
        pass = null
        imported = 0
        dropped = emptyList()
    }

    /** Try Again after a refusal: the same again. */
    fun again(scope: CoroutineScope, features: List<String>) = when (val o = opened) {
        is Opened.Edit -> edit(scope, features, o.id)
        is Opened.Copy -> copyQuote(scope, features, o.id)
        is Opened.Convert -> fromQuote(scope, features, o.id)
        is Opened.Brand -> fromBrand(scope, features, o.id, o.ser)
        Opened.NewChallan -> startChallan(scope, features)
        is Opened.EditChallan -> editChallan(scope, features, o.id)
        is Opened.ConvertChallan -> fromChallan(scope, features, o.id)
        is Opened.ConvertSaleOrder -> fromSaleOrder(scope, features, o.id)
        is Opened.NewPurchase -> startPurchase(scope, features, o.partyId, o.order)
        is Opened.ConvertOrder -> fromOrder(scope, features, o.id)
        is Opened.EditPurchase -> editPurchase(scope, features, o.id)
        is Opened.New -> start(scope, features, quote = o.quote)
    }

    /** how the "no longer in your items" refusal is worded (set by the screen, in the app's language) */
    var missingWords: (List<String>) -> String = { "These items are no longer in your items: ${it.joinToString(", ")}. Change this bill on the computer." }

    /** the shop asks for the transaction passcode before a saved bill is changed: null = not asked; the text = why it was refused */
    var pass by mutableStateOf<String?>(null)
    /** goes up with each refused passcode, so the dots empty */
    var passTries by mutableStateOf(0)
        private set

    /** A new, empty bill; the shop's lists are loaded again so prices and stock are fresh. */
    fun start(scope: CoroutineScope, features: List<String>, partyId: String? = null, itemId: String? = null, quote: Boolean = false) {
        fresh(features, Opened.New(quote))
        number = ""
        draft = SaleMaths.Draft(date = Format.todayIso(), quote = quote)
        load(scope, features) { c ->
            // a quotation is for a customer; it never asks for Discount And Charges before saving (design 7.4e)
            var d = SaleMaths.Draft(date = Format.todayIso(), cash = !quote && c.cashDefault && partyId == null, quote = quote, chgOk = quote)
            c.parties.firstOrNull { it.id == partyId }?.let { d = SaleMaths.withParty(c, d.copy(cash = false), it) }
            c.items.firstOrNull { it.id == itemId }?.let { d = d.copy(lines = listOf(SaleMaths.newLine(c, d, it))) }
            draft = d
        }
    }

    fun reload(scope: CoroutineScope, features: List<String>) { if (opened is Opened.New) load(scope, features) {} else again(scope, features) }

    /** A party added from Choose Customer: the lists are loaded again so it is there, then it goes on the bill. */
    fun addParty(scope: CoroutineScope, features: List<String>, id: String) = load(scope, features) { c ->
        val p = c.parties.firstOrNull { it.id == id }
        if (p != null) change { SaleMaths.withParty(c, it, p) }
    }

    private fun load(scope: CoroutineScope, features: List<String>, number: Boolean = true, then: suspend (SaleMaths.Ctx) -> Unit) {
        problem = null
        scope.launch {
            try {
                val c = shopLists(api, features)
                ctx = c
                then(c)
                if (number) refreshNumber(scope)
            } catch (e: ApiError) { problem = e }
        }
    }

    /** The next number for the bill's date (it changes with the financial year). */
    fun refreshNumber(scope: CoroutineScope) {
        val d = draft ?: return
        // a saved bill keeps its number for good
        if (d.edit != null) return
        if (d.pur != null) { scope.launch { try { number = api.nextPurchaseNumber(d.date, if (d.pur.order) "order" else "bill").number } catch (_: ApiError) {} }; return }
        scope.launch { try { number = api.nextSaleNumber(d.date, when { d.challan -> "challan"; d.quote -> "quotation"; else -> "invoice" }).number } catch (_: ApiError) {} }
    }

    fun change(f: (SaleMaths.Draft) -> SaleMaths.Draft) { draft?.let { draft = f(it) } }

    /**
     * Send the bill. Its one-time key stays the same for every try, so weak internet can't make two
     * bills. A "Save anyway?" question is kept in [ask]; other refusals are returned.
     */
    suspend fun save(passcode: String? = null): ApiError? {
        val c = ctx ?: return null
        val d = draft ?: return null
        busy = true
        try {
            val e = d.edit
            val r = when {
                d.pur != null -> api.savePurchase(PurMaths.body(c, d), d.key, e?.id, passcode)
                // a challan (8.6d) has its own endpoint; its edit keeps the number
                d.challan -> api.saveChallan(SaleMaths.challanBody(c, d), e?.id, passcode)
                e != null -> api.updateSale(e.id, SaleMaths.body(c, d), passcode)
                else -> api.saveSale(SaleMaths.body(c, d), d.key)
            }
            pass = null
            saved = r to d
            return null
        } catch (e: ApiError) {
            // Edit Bill with the passcode on: ask for it, then the same save again
            if (e.code == billingo.app.data.Api.PASSCODE && d.edit != null) { if (passcode != null) passTries++; pass = if (passcode == null) "" else e.message; return null }
            if (e.code in SaleMaths.ASK_AGAIN && e.code !in d.confirmed) { ask = e; return null }
            return e
        } finally { busy = false }
    }

    /** A new electrician, added from Referral: the lists are loaded again so it is there, then it is chosen. */
    fun addReferrer(scope: CoroutineScope, id: String) = load(scope, features) { c -> change { SaleMaths.withReferrer(c, it, id) } }

    /** "Save anyway": the same bill again with that answer; a fresh key, because the bill sent is different. */
    fun confirm(code: String) { change { it.copy(confirmed = it.confirmed + code, key = java.util.UUID.randomUUID().toString()) }; ask = null }
}

/**
 * The shop's lists a bill or quotation needs (settings, prices, items, parties, rules, referrers,
 * batches), all asked at once; one refusal stops the rest. Referral and batches are extras: without
 * them (no access, an older server) the bill still works.
 */
suspend fun shopLists(api: Api, features: List<String>): SaleMaths.Ctx = coroutineScope {
    val s = async { api.settings() }; val b = async { api.shop() }; val l = async { api.priceLists() }
    val p = async { api.prices() }; val i = async { api.itemsFull() }; val pa = async { api.partiesFull() }
    suspend fun <T> extra(get: suspend () -> T, none: T): T = try { get() } catch (e: ApiError) { if (e.status == 0) throw e; none }
    val r = async { extra({ api.commissionRules() }, emptyList()) }; val rf = async { extra({ api.referrers() }, emptyList()) }
    val bt = async { if ("batch_no" in features) extra({ api.batches() }, emptyMap()) else emptyMap() }
    SaleMaths.ctx(s.await(), b.await().stateCode, l.await(), p.await(), features, i.await(), pa.await(), r.await(), rf.await(), bt.await())
}
