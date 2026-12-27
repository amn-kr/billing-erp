package billingo.app.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A refusal from the server, with its message in plain words; status 0 means no internet. */
class ApiError(val status: Int, override val message: String, val code: String? = null, val field: String? = null) : Exception(message)

@Serializable
data class Tokens(val accessToken: String, val expiresIn: Int = 900, val refreshToken: String? = null, val refreshExpires: String? = null, val owner: Boolean = false)

@Serializable
data class MeUser(val id: String, val name: String = "", val email: String, val mustChangePassword: Boolean = false)

@Serializable
data class MeBusiness(val id: String, val name: String, val short: String? = null, val city: String? = null, val gstin: String? = null, val gstEnabled: Boolean = false, val plan: String = "trial", val features: List<String> = emptyList(), val itemOptions: kotlinx.serialization.json.JsonObject? = null, /** the books live on a PC since then: view only here */ val movedToPcOn: String? = null)

@Serializable
data class Membership(val businessId: String, val businessName: String, val businessShort: String? = null, val businessCode: String? = null, val city: String? = null, val gstin: String? = null, val role: String)

/** An invite waiting for this person's email; [name] as the owner typed it, may be empty. */
@Serializable
data class MyInvite(val id: String, val businessName: String, val role: String, val name: String = "")

@Serializable
data class Party(val id: String, val name: String, val kind: String = "customer", val balance: String = "0", val phone: String = "")

@Serializable
data class SaleParty(val id: String, val name: String)

@Serializable
data class SaleRow(
    val id: String,
    val number: String,
    val date: String,
    val dueDate: String? = null,
    val mode: String = "credit",
    val partyName: String = "",
    val total: String = "0",
    val balance: String = "0",
    val cancelled: Boolean = false,
)

@Serializable
data class Item(
    val id: String,
    val name: String,
    val kind: String = "goods",
    val unit: String = "",
    val sale: String = "0",
    val purchase: String = "0",
    val stock: String? = null,
    val level: String = "ok",
)

@Serializable
data class AppVersion(val latest: String? = null, val date: String? = null, val download: String? = null, val notes: String = "", val minimum: String? = null)

@Serializable
data class Me(val user: MeUser, val business: MeBusiness? = null, val role: String? = null, val memberships: List<Membership> = emptyList(), /** what this person may do, see [Rights] */ val permissions: List<String> = emptyList(), val invites: List<MyInvite> = emptyList())

/**
 * The phone's calls to the server (step 8.2c). It says it is the phone (`x-app-client: phone`), so
 * sign-in answers carry the "stay signed in" token, kept in the [store]. The short-lived access
 * token stays in memory and is renewed by itself when the server says it ran out.
 *
 * The free server sleeps when unused; the first call can take up to a minute ("Server Is Waking
 * Up…"), so the waiting time is long. Sometimes the hosting refuses to wake it (a 429 that never
 * reached our server): the same call is then sent again by itself, see [WAKE_WAITS].
 */
class Api(private val base: String, private val store: Store, private val client: OkHttpClient = defaultClient()) {
    @Volatile var access: String? = null
        private set
    private val renewing = Mutex()

    /**
     * Calls taking longer than [SLOW_MS] right now: the free server is probably waking up, and the
     * app shows "Server Is Waking Up…" (design 7.4j) until they are answered.
     */
    val slow = MutableStateFlow(0)

    suspend fun login(email: String, password: String): Tokens =
        keep(send("POST", "/auth/login", buildJsonObject { put("email", email); put("password", password) }, Tokens.serializer(), auth = false))

    suspend fun register(name: String, email: String, password: String): Tokens =
        keep(send("POST", "/auth/register", buildJsonObject { put("name", name); put("email", email); put("password", password) }, Tokens.serializer(), auth = false))

    /** Open the demo shop as one of its people: owner, billing_staff or field_salesman. No password. */
    suspend fun demo(role: String): Tokens =
        keep(send("POST", "/auth/demo", buildJsonObject { put("as", role) }, Tokens.serializer(), auth = false))

    suspend fun me(): Me = send("GET", "/me", null, Me.serializer())

    suspend fun parties(): List<Party> = send("GET", "/parties", null, ListSerializer(Party.serializer()))
    suspend fun sales(): List<SaleRow> = send("GET", "/sales?kind=invoice", null, ListSerializer(SaleRow.serializer()))
    suspend fun items(): List<Item> = send("GET", "/items", null, ListSerializer(Item.serializer()))

    suspend fun partiesFull(archived: Boolean = false): List<PartyFull> =
        send("GET", if (archived) "/parties?archived=true" else "/parties", null, ListSerializer(PartyFull.serializer()))
    suspend fun party(id: String): PartyFull = send("GET", "/parties/$id", null, PartyFull.serializer())
    suspend fun partyTx(id: String): List<PartyTx> = send("GET", "/reports/party-tx/$id", null, ListSerializer(PartyTx.serializer()))
    suspend fun statement(id: String, from: String, to: String): Statement = send("GET", "/reports/statement/$id?from=$from&to=$to", null, Statement.serializer())

    suspend fun createParty(body: JsonObject): Saved = send("POST", "/parties", body, Saved.serializer())
    suspend fun updateParty(id: String, body: JsonObject): Saved = send("PATCH", "/parties/$id", body, Saved.serializer())
    suspend fun partyUsage(id: String): Usage = send("GET", "/parties/$id/usage", null, Usage.serializer())
    suspend fun deleteParty(id: String) { send<Unit>("POST", "/parties/$id/delete", null, null) }
    suspend fun archiveParty(id: String, archived: Boolean) { send<Unit>("POST", "/parties/$id/" + (if (archived) "archive" else "restore"), null, null) }
    suspend fun partyGroups(): List<PartyGroup> = send("GET", "/party-groups", null, ListSerializer(PartyGroup.serializer()))
    suspend fun addPartyGroup(name: String): PartyGroup = send("POST", "/party-groups", buildJsonObject { put("name", name) }, PartyGroup.serializer())

    suspend fun itemsFull(): List<ItemFull> = send("GET", "/items", null, ListSerializer(ItemFull.serializer()))
    suspend fun item(id: String): ItemDetail = send("GET", "/items/$id", null, ItemDetail.serializer())
    suspend fun adjustStock(body: JsonObject) { send<Unit>("POST", "/stock-adjustments", body, null) }
    suspend fun catalogue(): Catalogue = send("GET", "/catalogue", null, Catalogue.serializer())
    suspend fun nextItemCode(): NextCode = send("GET", "/items/next-code", null, NextCode.serializer())
    suspend fun addBrand(name: String): Named = send("POST", "/catalogue/brands", buildJsonObject { put("name", name) }, Named.serializer())
    suspend fun addCategory(name: String): Named = send("POST", "/catalogue/categories", buildJsonObject { put("name", name) }, Named.serializer())
    suspend fun createItem(body: JsonObject): Saved = send("POST", "/items", body, Saved.serializer())
    suspend fun updateItem(id: String, body: JsonObject): Saved = send("PATCH", "/items/$id", body, Saved.serializer())
    suspend fun itemUsage(id: String): Usage = send("GET", "/items/$id/usage", null, Usage.serializer())
    suspend fun deleteItem(id: String) { send<Unit>("POST", "/items/$id/delete", null, null) }
    suspend fun archiveItem(id: String) { send<Unit>("POST", "/items/$id/archive", null, null) }
    /** Inactive items too (Bulk Active / Inactive). */
    suspend fun itemsAll(): List<ItemFull> = send("GET", "/items?archived=all", null, ListSerializer(ItemFull.serializer()))
    suspend fun bulkActive(ids: List<String>, active: Boolean): BulkDone =
        send("POST", "/items/bulk-active", buildJsonObject { put("ids", JsonArray(ids.map(::JsonPrimitive))); put("active", active) }, BulkDone.serializer())

    // 8.4c: godowns and transfers, brands and series, stock adjustments, Price Manager with PIN
    suspend fun godowns(): List<Godown> = send("GET", "/godowns", null, ListSerializer(Godown.serializer()))
    suspend fun addGodown(body: JsonObject) { send<Unit>("POST", "/godowns", body, null) }
    suspend fun transfers(): List<Transfer> = send("GET", "/stock-transfers", null, ListSerializer(Transfer.serializer()))
    suspend fun transfer(body: JsonObject) { send<Unit>("POST", "/stock-transfers", body, null) }
    suspend fun brands(): List<Brand> = send("GET", "/brands", null, ListSerializer(Brand.serializer()))
    suspend fun series(): List<Series> = send("GET", "/brand-series", null, ListSerializer(Series.serializer()))
    suspend fun newBrand(name: String) { send<Unit>("POST", "/brands", buildJsonObject { put("name", name) }, null) }
    suspend fun newSeries(brandId: String, name: String) { send<Unit>("POST", "/brand-series", buildJsonObject { put("brandId", brandId); put("name", name) }, null) }
    suspend fun adjustments(): List<AdjustmentRow> = send("GET", "/stock-adjustments", null, ListSerializer(AdjustmentRow.serializer()))
    suspend fun priceHistory(itemId: String): List<PriceChange> = send("GET", "/prices/history?itemId=$itemId", null, ListSerializer(PriceChange.serializer()))
    suspend fun pinState(): PinState = send("GET", "/prices/pin", null, PinState.serializer())
    suspend fun setPin(pin: String) { send<Unit>("POST", "/prices/pin", buildJsonObject { put("pin", pin) }, null) }
    /** Price Setup: the server checks the PIN (5 wrong tries wait 60 seconds) and checks it again on every save. */
    suspend fun unlockPrices(pin: String) { send<Unit>("POST", "/prices/unlock", buildJsonObject { put("pin", pin) }, null) }
    suspend fun changePrices(body: JsonObject) { send<Unit>("POST", "/prices/changes", body, null) }

    // 8.5b: New Sale
    suspend fun priceLists(): List<PriceList> = send("GET", "/price-lists", null, ListSerializer(PriceList.serializer()))
    suspend fun prices(): Prices = send("GET", "/prices", null, Prices.serializer())
    suspend fun settings(): ShopSettings = send("GET", "/settings", null, ShopSettings.serializer())
    suspend fun shop(): Shop = send("GET", "/businesses/current", null, Shop.serializer())

    // 8.10: Google Drive Backup
    suspend fun backup(): BackupStatus = send("GET", "/backup/status", null, BackupStatus.serializer())
    /** where backups go: "drive", "local", "both" or null for nowhere */
    suspend fun backupTo(dest: String?): BackupStatus = send("PUT", "/backup/destination", kotlinx.serialization.json.JsonObject(mapOf("dest" to kotlinx.serialization.json.JsonPrimitive(dest))), BackupStatus.serializer())
    /** Google's sign-in page, to open in the phone's browser */
    suspend fun connectDrive(): String = send("POST", "/backup/drive/connect", null, DriveLink.serializer()).url
    suspend fun backupNow(): BackupSent = send("POST", "/backup/now", null, BackupSent.serializer())
    /** opens the latest backup and compares it with the books; changes nothing */
    suspend fun checkBackup(): BackupCheck = send("POST", "/backup/test-restore", buildJsonObject { put("from", "drive") }, BackupCheck.serializer())
    /** the latest backup becomes new books; the current ones stay as they are */
    suspend fun restoreBackup(): NewBooks = send("POST", "/backup/restore", buildJsonObject { put("from", "drive"); put("confirm", true) }, NewBooks.serializer())

    // 8.10: Settings
    /** some of the shop's switches changed; the others stay */
    suspend fun saveSettings(data: JsonObject) { send<Unit>("PATCH", "/settings", buildJsonObject { put("data", data) }, null) }
    suspend fun saveGst(on: Boolean) { send<Unit>("PATCH", "/settings", buildJsonObject { put("gstEnabled", on) }, null) }
    suspend fun addTax(kind: String, name: String, rate: String): TaxList =
        send("POST", "/settings/taxes", buildJsonObject { put("kind", kind); put("name", name); put("rate", rate) }, TaxList.serializer())
    suspend fun removeTax(id: String): TaxList = send("POST", "/settings/taxes/$id/remove", buildJsonObject {}, TaxList.serializer())
    /** Item Settings: the whole list of what is on; the owner only */
    suspend fun saveFeatures(on: List<String>): FeatureList =
        send("PUT", "/settings/features", buildJsonObject { put("enabled", JsonArray(on.map(::JsonPrimitive))) }, FeatureList.serializer())
    /** the labels, date formats and default unit, whole */
    suspend fun saveItemOptions(o: JsonObject) { send<Unit>("PUT", "/settings/item-options", o, null) }
    suspend fun usePriceList(id: String, on: Boolean) { send<Unit>("PATCH", "/price-lists/$id", buildJsonObject { put("active", on) }, null) }
    suspend fun saveShop(changes: JsonObject) { send<Unit>("PATCH", "/businesses/current", changes, null) }
    suspend fun prefixes(): Prefixes = send("GET", "/settings/prefixes", null, Prefixes.serializer())
    suspend fun addPrefix(docType: String, prefix: String): Prefixes =
        send("POST", "/settings/prefixes", buildJsonObject { put("docType", docType); put("prefix", prefix); put("active", true) }, Prefixes.serializer())
    suspend fun changePrefix(id: String, prefix: String): Prefixes = send("PATCH", "/settings/prefixes/$id", buildJsonObject { put("prefix", prefix) }, Prefixes.serializer())
    suspend fun usePrefix(id: String): Prefixes = send("PATCH", "/settings/prefixes/$id", buildJsonObject { put("active", true) }, Prefixes.serializer())
    suspend fun deletePrefix(id: String): Prefixes = send("DELETE", "/settings/prefixes/$id", null, Prefixes.serializer())
    suspend fun passcodeState(): PasscodeState = send("GET", "/settings/passcode", null, PasscodeState.serializer())
    /** [code]: only the first time, when none was chosen yet */
    suspend fun passcodeOn(code: String? = null): PasscodeState = send("POST", "/settings/passcode/on", buildJsonObject { if (code != null) put("passcode", code) }, PasscodeState.serializer())
    suspend fun passcodeOff(code: String): PasscodeState = send("POST", "/settings/passcode/off", buildJsonObject { put("passcode", code) }, PasscodeState.serializer())
    suspend fun changePasscode(current: String, code: String): PasscodeState =
        send("POST", "/settings/passcode/change", buildJsonObject { put("current", current); put("passcode", code) }, PasscodeState.serializer())
    /** Forgot Passcode: the owner's account password in place of the old one */
    suspend fun resetPasscode(password: String, code: String): PasscodeState =
        send("POST", "/settings/passcode/reset", buildJsonObject { put("password", password); put("passcode", code) }, PasscodeState.serializer())
    suspend fun nextSaleNumber(date: String, kind: String = "invoice"): NextNumber = send("GET", "/sales/next-number?kind=$kind&date=$date", null, NextNumber.serializer())
    /** Save a bill. [key] stays the same for the same bill, so sending it twice (weak internet) makes one bill. */
    suspend fun saveSale(body: JsonObject, key: String): SaleSaved = send("POST", "/sales", body, SaleSaved.serializer(), key = key)
    /** Edit Bill (8.6b): the saved bill changed; it keeps its number. The passcode goes along when the shop asks for it. */
    suspend fun updateSale(id: String, body: JsonObject, passcode: String? = null): SaleSaved = send("PUT", "/sales/$id", body, SaleSaved.serializer(), passcode = passcode)

    // 8.5c
    suspend fun referrers(): List<Referrer> = send("GET", "/referrers", null, ListSerializer(Referrer.serializer()))
    suspend fun addReferrer(body: JsonObject): Referrer = send("POST", "/referrers", body, Referrer.serializer())
    suspend fun commissionRules(): List<CommissionRule> = send("GET", "/commission-rules", null, ListSerializer(CommissionRule.serializer()))
    suspend fun batches(): Map<String, List<StockBatch>> = send("GET", "/batches", null, kotlinx.serialization.builtins.MapSerializer(String.serializer(), ListSerializer(StockBatch.serializer())))
    suspend fun pastPrices(itemId: String, partyId: String): List<PastPrice> = send("GET", "/sales/price-history?item=$itemId&party=$partyId", null, ListSerializer(PastPrice.serializer()))
    // 8.6c-2: brand-wise quotations
    suspend fun quoteGrid(): QuoteGrid = send("GET", "/quote-grid", null, QuoteGrid.serializer())
    /** a new brand-wise quotation, or a saved one changed (with the passcode when the shop asks for it) */
    suspend fun saveBrandQuote(body: JsonObject, id: String? = null, passcode: String? = null): SavedNo =
        if (id == null) send("POST", "/quotations/brand", body, SavedNo.serializer()) else send("PUT", "/quotations/brand/$id", body, SavedNo.serializer(), passcode = passcode)
    // 8.6d: delivery challans
    suspend fun challans(): List<ChallanRow> = send("GET", "/sales?kind=challan", null, ListSerializer(ChallanRow.serializer()))
    /** a new challan, or a saved one changed (keeps its number; the passcode when the shop asks for it) */
    suspend fun saveChallan(body: JsonObject, id: String? = null, passcode: String? = null): SaleSaved =
        if (id == null) send("POST", "/challans", body, SaleSaved.serializer()) else send("PUT", "/challans/$id", body, SaleSaved.serializer(), passcode = passcode)
    // 8.6e: payments received
    suspend fun receipts(): List<ReceiptRow> = send("GET", "/receipts", null, ListSerializer(ReceiptRow.serializer()))
    suspend fun receipt(id: String): ReceiptDoc = send("GET", "/receipts/$id", null, ReceiptDoc.serializer())
    /** a customer's unpaid bills, oldest first; [payment]: a payment being changed (what it settled counts as unpaid) */
    suspend fun dues(partyId: String, payment: String? = null): List<Due> =
        send("GET", "/parties/$partyId/dues" + (payment?.let { "?payment=$it" } ?: ""), null, ListSerializer(Due.serializer()))
    suspend fun saveReceipt(body: JsonObject, id: String? = null, passcode: String? = null): Received =
        if (id == null) send("POST", "/receipts", body, Received.serializer()) else send("PUT", "/receipts/$id", body, Received.serializer(), passcode = passcode)
    /** Delete a payment received, as on the computer (owner, 23 Nov 2026): undone in the books, hidden from the lists, kept in the records */
    suspend fun deleteReceipt(id: String, passcode: String? = null) { send<Unit>("POST", "/receipts/$id/delete", buildJsonObject {}, null, passcode = passcode) }
    // 8.6e-2: credit notes
    suspend fun creditNotes(): List<CreditRow> = send("GET", "/credit-notes", null, ListSerializer(CreditRow.serializer()))
    suspend fun creditNote(id: String): CreditDoc = send("GET", "/credit-notes/$id", null, CreditDoc.serializer())
    /** what can still come back on a bill; [except]: a credit note being changed (what it returned can be returned again) */
    suspend fun returnable(billId: String, except: String? = null): List<Returnable> =
        send("GET", "/sales/$billId/returnable" + (except?.let { "?except=$it" } ?: ""), null, ListSerializer(Returnable.serializer()))
    /** a new credit note ([key]: its one-time key), or a saved one changed (same number; the passcode when the shop asks for it) */
    suspend fun saveCreditNote(body: JsonObject, key: String, id: String? = null, passcode: String? = null): SavedNo =
        if (id == null) send("POST", "/credit-notes", body, SavedNo.serializer(), key = key) else send("PUT", "/credit-notes/$id", body, SavedNo.serializer(), passcode = passcode)
    // 8.6f: agent commission
    suspend fun commission(): List<CommissionAgent> = send("GET", "/commission", null, ListSerializer(CommissionAgent.serializer()))
    /** pays an agent ([key]: its one-time key, so a weak signal never pays twice) */
    suspend fun payCommission(body: JsonObject, key: String) { send<Unit>("POST", "/commission/payouts", body, null, key = key) }
    suspend fun updateReferrer(id: String, body: JsonObject) { send<Unit>("PATCH", "/referrers/$id", body, null) }
    suspend fun setCommissionRule(r: CommissionRule) { send<Unit>("PUT", "/commission-rules", buildJsonObject { put("category", r.category); put("kind", r.kind); put("value", r.value) }, null) }
    suspend fun quotations(): List<QuoteRow> = send("GET", "/sales?kind=quotation", null, ListSerializer(QuoteRow.serializer()))
    suspend fun saleDoc(id: String): SaleDoc = send("GET", "/sales/$id", null, SaleDoc.serializer())
    // 8.6a: Sale Bills
    suspend fun bills(): List<BillRow> = send("GET", "/sales?kind=invoice", null, ListSerializer(BillRow.serializer()))
    /** Cancel a sale document; with the transaction passcode switched on, [passcode] is sent along (asked every time). */
    suspend fun cancelSale(id: String, passcode: String? = null): Cancelled =
        send("POST", "/sales/$id/cancel", buildJsonObject {}, Cancelled.serializer(), passcode = passcode)
    // 8.7: purchases
    suspend fun purchaseBills(): List<PurchaseRow> = send("GET", "/purchases?kind=bill", null, ListSerializer(PurchaseRow.serializer()))
    /** 8.7c */
    suspend fun purchaseOrders(): List<PurchaseRow> = send("GET", "/purchases?kind=order", null, ListSerializer(PurchaseRow.serializer()))
    suspend fun purchase(id: String): PurchaseDoc = send("GET", "/purchases/$id", null, PurchaseDoc.serializer())
    /** 8.7b: the next purchase number for a date */
    suspend fun nextPurchaseNumber(date: String, kind: String = "bill"): NextNumber = send("GET", "/purchases/next-number?kind=$kind&date=$date", null, NextNumber.serializer())
    /** a new purchase ([key]: its one-time key), or a saved one changed (the passcode when the shop asks for it) */
    suspend fun savePurchase(body: JsonObject, key: String, id: String? = null, passcode: String? = null): SaleSaved =
        if (id == null) send("POST", "/purchases", body, SaleSaved.serializer(), key = key) else send("PUT", "/purchases/$id", body, SaleSaved.serializer(), passcode = passcode)
    /** what this supplier charged for an item before; [exclude]: the bill being changed */
    suspend fun pastPurchases(itemId: String, partyId: String, exclude: String? = null): List<PastPrice> =
        send("GET", "/purchases/price-history?item=$itemId&party=$partyId" + (if (exclude != null) "&exclude=$exclude" else ""), null, ListSerializer(PastPrice.serializer()))
    suspend fun cancelPurchase(id: String, passcode: String? = null): Cancelled =
        send("POST", "/purchases/$id/cancel", buildJsonObject {}, Cancelled.serializer(), passcode = passcode)
    /** 8.7e: goods returned to suppliers (one is read with [purchase], saved with [savePurchase], cancelled with [cancelPurchase]) */
    suspend fun debitNotes(): List<PurchaseRow> = send("GET", "/purchases?kind=debit_note", null, ListSerializer(PurchaseRow.serializer()))
    // 8.7d: payments made to suppliers
    suspend fun paymentsMade(): List<PaymentMade> = send("GET", "/payments-made", null, ListSerializer(PaymentMade.serializer()))
    /** one payment made: the same shape as a payment received */
    suspend fun paymentMade(id: String): ReceiptDoc = send("GET", "/payments-made/$id", null, ReceiptDoc.serializer())
    /** a supplier's unpaid bills, oldest first; [payment]: a payment being changed (what it settled counts as unpaid) */
    suspend fun unpaidBills(partyId: String, payment: String? = null): List<Due> =
        send("GET", "/parties/$partyId/unpaid-bills" + (payment?.let { "?payment=$it" } ?: ""), null, ListSerializer(UnpaidBill.serializer())).map { it.due() }
    /** a new payment ([key]: its one-time key, so a weak signal never pays twice), or a saved one changed */
    suspend fun savePaymentMade(body: JsonObject, key: String, id: String? = null, passcode: String? = null): Received =
        if (id == null) send("POST", "/payments-made", body, Received.serializer(), key = key) else send("PUT", "/payments-made/$id", body, Received.serializer(), passcode = passcode)
    /** undone in the books, hidden from the lists, kept in the records */
    suspend fun deletePaymentMade(id: String, passcode: String? = null) { send<Unit>("POST", "/payments-made/$id/delete", buildJsonObject {}, null, passcode = passcode) }
    // 8.8: expenses, bank and cash, cheques
    suspend fun expenses(): List<ExpenseRow> = send("GET", "/expenses", null, ListSerializer(ExpenseRow.serializer()))
    suspend fun nextExpenseNumber(): NextNumber = send("GET", "/expenses/next-number", null, NextNumber.serializer())
    /** a new expense ([key]: its one-time key), or a saved one changed (the passcode when the shop asks for it) */
    suspend fun saveExpense(body: JsonObject, key: String, id: String? = null, passcode: String? = null): SavedNo =
        if (id == null) send("POST", "/expenses", body, SavedNo.serializer(), key = key) else send("PUT", "/expenses/$id", body, SavedNo.serializer(), passcode = passcode)
    suspend fun cancelExpense(id: String, passcode: String? = null) { send<Unit>("POST", "/expenses/$id/cancel", buildJsonObject {}, null, passcode = passcode) }
    suspend fun expenseCategories(): List<ExpenseCategory> = send("GET", "/expense-categories", null, ListSerializer(ExpenseCategory.serializer()))
    suspend fun addExpenseCategory(name: String): ExpenseCategory = send("POST", "/expense-categories", buildJsonObject { put("name", name) }, ExpenseCategory.serializer())
    suspend fun accounts(): List<MoneyAccount> = send("GET", "/banking/accounts", null, ListSerializer(MoneyAccount.serializer()))
    suspend fun book(id: String): Book = send("GET", "/banking/accounts/$id/book", null, Book.serializer())
    suspend fun saveAccount(body: JsonObject, id: String? = null): Named = send(if (id == null) "POST" else "PUT", "/banking/accounts" + (id?.let { "/$it" } ?: ""), body, Named.serializer())
    suspend fun removeAccount(id: String) { send<Unit>("POST", "/banking/accounts/$id/remove", buildJsonObject {}, null) }
    suspend fun bankEntry(id: String): BankEntry = send("GET", "/banking/entries/$id", null, BankEntry.serializer())
    /** money moved between two accounts, new ([key]: its one-time key) or changed */
    suspend fun saveBankEntry(body: JsonObject, key: String, id: String? = null, passcode: String? = null): SavedNo =
        if (id == null) send("POST", "/banking/entries", body, SavedNo.serializer(), key = key) else send("PUT", "/banking/entries/$id", body, SavedNo.serializer(), passcode = passcode)
    suspend fun cancelBankEntry(id: String, passcode: String? = null) { send<Unit>("POST", "/banking/entries/$id/cancel", buildJsonObject {}, null, passcode = passcode) }
    suspend fun countCash(counted: String, date: String, key: String): CashCount =
        send("POST", "/banking/count-cash", buildJsonObject { put("counted", counted); put("date", date) }, CashCount.serializer(), key = key)
    suspend fun cheques(): List<Cheque> = send("GET", "/banking/cheques", null, ListSerializer(Cheque.serializer()))
    suspend fun clearCheque(id: String, body: JsonObject) { send<Unit>("POST", "/banking/cheques/$id/clear", body, null) }
    suspend fun bounceCheque(id: String, body: JsonObject) { send<Unit>("POST", "/banking/cheques/$id/bounce", body, null) }
    /** back to pending */
    suspend fun undoCheque(id: String, passcode: String? = null) { send<Unit>("POST", "/banking/cheques/$id/undo", buildJsonObject {}, null, passcode = passcode) }
    // 8.9: reports
    suspend fun reportParties(): List<ReportParty> = send("GET", "/reports/parties", null, ListSerializer(ReportParty.serializer()))
    suspend fun allParties(): List<PartyBalance> = send("GET", "/reports/all-parties", null, ListSerializer(PartyBalance.serializer()))
    suspend fun partyActivity(from: String, to: String): List<PartyActivity> = send("GET", "/reports/party-activity?from=$from&to=$to", null, ListSerializer(PartyActivity.serializer()))
    suspend fun partyItems(id: String, from: String, to: String): PartyItems = send("GET", "/reports/party-items/$id?from=$from&to=$to", null, PartyItems.serializer())
    suspend fun batchStock(): List<BatchStock> = send("GET", "/reports/batches", null, ListSerializer(BatchStock.serializer()))
    suspend fun expiryStock(today: String): ExpiryStock = send("GET", "/reports/expiry?today=$today", null, ExpiryStock.serializer())
    suspend fun batchSales(from: String, to: String): List<BatchSold> = send("GET", "/reports/batch-sales?from=$from&to=$to", null, ListSerializer(BatchSold.serializer()))
    suspend fun saleCost(body: JsonObject): SaleCost = send("POST", "/sales/cost", body, SaleCost.serializer())

    // 8.10b-3: the field salesman's app
    suspend fun myBeat(): MyBeat = send("GET", "/my-beat", null, MyBeat.serializer())
    suspend fun beatHistory(): BeatHistory = send("GET", "/my-beat/history", null, BeatHistory.serializer())
    /** [what]: "start" or "end" */
    suspend fun clockDay(what: String) { send<Unit>("POST", "/my-beat/$what", buildJsonObject {}, null) }
    /** a visit that brought no order, with its reason (one a day for each customer) */
    suspend fun noteVisit(partyId: String, reason: String, note: String) { send<Unit>("POST", "/my-beat/visits", buildJsonObject { put("partyId", partyId); put("reason", reason); put("note", note) }, null) }
    /** why there was no payment (one a day for each customer) */
    suspend fun noteNoPayment(partyId: String, reason: String, note: String) { send<Unit>("POST", "/my-beat/no-payments", buildJsonObject { put("partyId", partyId); put("reason", reason); put("note", note) }, null) }
    suspend fun myBeats(): MyBeats = send("GET", "/my-beat/all", null, MyBeats.serializer())
    suspend fun myShifts(): List<BeatShift> = send("GET", "/my-beat/shifts", null, ListSerializer(BeatShift.serializer()))
    suspend fun askShift(body: JsonObject, key: String) { send<Unit>("POST", "/my-beat/shifts", body, null, key = key) }
    suspend fun withdrawShift(id: String) { send<Unit>("POST", "/my-beat/shifts/$id/withdraw", buildJsonObject {}, null) }
    /** one payment for each way it was paid: all saved, or none */
    suspend fun askSplit(body: JsonObject, key: String): SplitSaved = send("POST", "/receipt-requests/split", body, SplitSaved.serializer(), key = key)
    suspend fun saleOrders(): List<OrderRow> = send("GET", "/sale-orders", null, ListSerializer(OrderRow.serializer()))
    suspend fun saleOrder(id: String): SaleDoc = send("GET", "/sale-orders/$id", null, SaleDoc.serializer())
    /** a new sale order ([key]: its one-time key), or an open one changed (the passcode when the shop asks for it) */
    suspend fun saveOrder(body: JsonObject, key: String, id: String? = null, passcode: String? = null): SaleSaved =
        if (id == null) send("POST", "/sale-orders", body, SaleSaved.serializer(), key = key) else send("PUT", "/sale-orders/$id", body, SaleSaved.serializer(), passcode = passcode)
    suspend fun askedPayments(): List<AskedPayment> = send("GET", "/receipt-requests", null, ListSerializer(AskedPayment.serializer()))
    /** a payment that waits for the owner ([key]: its one-time key), or one changed after "Allow edit" */
    suspend fun askPayment(body: JsonObject, key: String, id: String? = null): Received =
        if (id == null) send("POST", "/receipt-requests", body, Received.serializer(), key = key) else send("PUT", "/receipt-requests/$id", body, Received.serializer())

    // 8.10b: staff work
    /** Delete a sale document: hidden from the lists, kept in the records; its number is not used again. */
    suspend fun deleteSale(id: String, passcode: String? = null) { send<Unit>("POST", "/sales/$id/delete", buildJsonObject {}, null, passcode = passcode) }
    /** [what]: "approve", "reject" (with the reason in [body]) or "allow-edit" */
    suspend fun decidePayment(id: String, what: String, body: JsonObject = buildJsonObject {}) { send<Unit>("POST", "/receipt-requests/$id/$what", body, null) }
    suspend fun teamOverview(from: String, to: String): TeamOverview = send("GET", "/team/overview?from=$from&to=$to", null, TeamOverview.serializer())
    suspend fun members(): Members = send("GET", "/members", null, Members.serializer())
    suspend fun invite(name: String, email: String, role: String) { send<Unit>("POST", "/members/invites", buildJsonObject { put("name", name); put("email", email); put("role", role) }, null) }
    suspend fun cancelInvite(id: String) { send<Unit>("POST", "/members/invites/$id/revoke", buildJsonObject {}, null) }
    suspend fun changeRole(id: String, role: String) { send<Unit>("PATCH", "/members/$id/role", buildJsonObject { put("role", role) }, null) }
    suspend fun removeMember(id: String) { send<Unit>("POST", "/members/$id/remove", buildJsonObject {}, null) }
    suspend fun resetPassword(id: String): TempPassword = send("POST", "/members/$id/reset-password", buildJsonObject {}, TempPassword.serializer())
    suspend fun payroll(month: String): List<PayrollRow> = send("GET", "/team/payroll?month=$month", null, ListSerializer(PayrollRow.serializer()))
    suspend fun saveStaff(body: JsonObject, id: String? = null) { send<Unit>(if (id == null) "POST" else "PUT", "/team/staff" + (id?.let { "/$it" } ?: ""), body, null) }
    suspend fun attendance(day: String): List<AttendanceRow> = send("GET", "/team/attendance?from=$day&to=$day", null, ListSerializer(AttendanceRow.serializer()))
    suspend fun attendanceMonth(month: String): List<AttendanceMonthRow> = send("GET", "/team/attendance/month?month=$month", null, ListSerializer(AttendanceMonthRow.serializer()))
    /** [mark] null clears the day */
    suspend fun mark(staffId: String, day: String, mark: String?) { send<Unit>("PUT", "/team/attendance", buildJsonObject { put("staffId", staffId); put("date", day); put("mark", mark?.let(::JsonPrimitive) ?: JsonNull) }, null) }
    /** money given: [key] is its one-time key, so a weak signal never gives it twice */
    suspend fun giveAdvance(body: JsonObject, key: String) { send<Unit>("POST", "/team/advances", body, null, key = key) }
    suspend fun paySalary(body: JsonObject, key: String) { send<Unit>("POST", "/team/salaries", body, null, key = key) }
    suspend fun cancelTeamPayment(id: String, passcode: String? = null) { send<Unit>("POST", "/team/payments/$id/cancel", buildJsonObject {}, null, passcode = passcode) }
    suspend fun saveBeat(body: JsonObject, id: String? = null) { send<Unit>(if (id == null) "POST" else "PUT", "/team/beats" + (id?.let { "/$it" } ?: ""), body, null) }
    suspend fun removeBeat(id: String) { send<Unit>("POST", "/team/beats/$id/remove", buildJsonObject {}, null) }
    suspend fun shifts(): List<BeatShift> = send("GET", "/team/shifts", null, ListSerializer(BeatShift.serializer()))
    suspend fun approveShift(id: String) { send<Unit>("POST", "/team/shifts/$id/approve", buildJsonObject {}, null) }
    suspend fun rejectShift(id: String, note: String) { send<Unit>("POST", "/team/shifts/$id/reject", buildJsonObject { put("note", note) }, null) }

    /** Check For Update: the newest phone version on the releases page (no sign-in needed). */
    suspend fun appVersion(): AppVersion = send("GET", "/app-version?app=android", null, AppVersion.serializer(), auth = false)

    /** Work in another company: new tokens for it. */
    suspend fun switchCompany(businessId: String): Tokens =
        keep(send("POST", "/businesses/switch", buildJsonObject { put("businessId", businessId) }, Tokens.serializer()))

    /** Choose A New Password, after the temporary one from the shop owner. The other devices are signed out. */
    suspend fun changePassword(current: String, password: String) {
        send<Unit>("POST", "/auth/change-password", buildJsonObject { put("current", current); put("password", password) }, null)
    }

    /** Join Shop: takes the invite; the new tokens are for that shop. */
    suspend fun acceptInvite(id: String, name: String): Tokens =
        keep(send("POST", "/invites/$id/accept", buildJsonObject { put("name", name) }, Tokens.serializer()))

    /** a refusal that is about the person or the shop, not about one page (step 8.10-5); [write]: it was a save */
    var onRefused: (e: ApiError, write: Boolean) -> Unit = { _, _ -> }
    /** the saved sign-in no longer works */
    var onSignedOut: () -> Unit = {}
    /**
     * A new document's save got no answer. True: send it again, with the same one-time key, so it is one
     * document and never two.
     */
    var onNotSaved: (suspend () -> Boolean)? = null

    /** Forget the sign-in without telling the server (it has ended there already). */
    fun forget() { access = null; store.clearSignIn() }

    /** Sign out on the server too, then forget everything on the phone. */
    suspend fun logout() {
        val rt = store.refreshToken
        try {
            if (rt != null) send<Unit>("POST", "/auth/logout", null, null, auth = false, refresh = rt, wake = false)
        } catch (_: ApiError) {
            // signing out on the phone must work without internet
        }
        access = null
        store.clearSignIn()
    }

    /**
     * A new access token from the saved "stay signed in" token. False when there is none or the
     * server refused it (then the person signs in again); no internet is an ApiError with status 0.
     */
    suspend fun renew(): Boolean = renewing.withLock {
        val rt = store.refreshToken ?: return false
        try {
            keep(send("POST", "/auth/refresh", null, Tokens.serializer(), auth = false, refresh = rt))
            true
        } catch (e: ApiError) {
            if (e.status == 401) { access = null; store.clearSignIn(); false } else throw e
        }
    }

    private fun keep(t: Tokens): Tokens {
        access = t.accessToken
        if (t.refreshToken != null) {
            store.refreshToken = t.refreshToken
            store.refreshExpires = t.refreshExpires
        }
        return t
    }

    private suspend fun <T> send(
        method: String,
        path: String,
        body: JsonElement?,
        answer: KSerializer<T>?,
        auth: Boolean = true,
        refresh: String? = null,
        again: Boolean = true,
        /** one-time key against double saves (step 8.1b): the same key when the same save is sent again */
        key: String? = null,
        /** the transaction passcode (Settings › Transactions) for an edit or cancel; never kept */
        passcode: String? = null,
        /** wait for a sleeping server; false for signing out, which must be quick */
        wake: Boolean = true,
    ): T {
        while (true) {
            try {
                return once(method, path, body, answer, auth, refresh, again, key, passcode, wake)
            } catch (e: ApiError) {
                val lost = e.status == 0 || (e.status >= 500 && e.code != BAD_ANSWER) || e.code == ASLEEP
                if (key != null && lost && onNotSaved?.invoke() == true) continue
                if (auth) onRefused(e, method != "GET")
                throw e
            }
        }
    }

    private suspend fun <T> once(
        method: String, path: String, body: JsonElement?, answer: KSerializer<T>?, auth: Boolean,
        refresh: String?, again: Boolean, key: String?, passcode: String?, wake: Boolean,
    ): T {
        val r = withSlowWatch { untilAwake(wake) { withContext(Dispatchers.IO) {
            val b = Request.Builder().url(base.trimEnd('/') + "/api" + path)
                .header("x-app-client", "phone")
                .header("Accept", "application/json")
            if (auth) access?.let { b.header("Authorization", "Bearer $it") }
            if (refresh != null) b.header("x-refresh-token", refresh)
            if (key != null) b.header("Idempotency-Key", key)
            if (passcode != null) b.header(PASSCODE_HEADER, passcode)
            val rb = (body?.toString() ?: if (method == "GET") null else "{}")?.toRequestBody(JSON_TYPE)
            b.method(method, rb)
            try {
                client.newCall(b.build()).execute().use { res -> res.code to (res.body?.string() ?: "") }
            } catch (e: IOException) {
                throw ApiError(0, NO_INTERNET)
            }
        } } }
        val (code, text) = r
        if (code == 401 && auth && again && store.refreshToken != null) {
            if (renew()) return once(method, path, body, answer, auth, refresh, again = false, key = key, passcode = passcode, wake = wake)
            onSignedOut()
        }
        if (code !in 200..299) throw problem(code, text)
        @Suppress("UNCHECKED_CAST")
        return try {
            if (answer == null || text.isBlank()) Unit as T else JSON.decodeFromString(answer, text)
        } catch (_: kotlinx.serialization.SerializationException) {
            // an answer this app can't read must not close the app
            throw ApiError(500, "Something went wrong.", BAD_ANSWER)
        }
    }

    /**
     * The hosting's own 429 means the sleeping server was not woken and never saw the call, so
     * sending the same call again is safe, a save too. Anything else is the answer.
     */
    private suspend fun untilAwake(wake: Boolean, call: suspend () -> Pair<Int, String>): Pair<Int, String> {
        var r = call()
        if (wake) for (wait in WAKE_WAITS) {
            if (!asleep(r.first, r.second)) break
            delay(wait)
            r = call()
        }
        return r
    }

    /** Our server's refusals are JSON objects ("ThrottlerException"); the hosting's are plain text or a web page. */
    private fun asleep(code: Int, text: String): Boolean =
        code == 429 && try { JSON.parseToJsonElement(text) !is JsonObject } catch (_: Exception) { true }

    private suspend fun <T> withSlowWatch(work: suspend () -> T): T = coroutineScope {
        var counted = false
        val timer = launch { delay(SLOW_MS); counted = true; slow.update { it + 1 } }
        try { work() } finally { timer.cancel(); if (counted) slow.update { it - 1 } }
    }

    private fun problem(code: Int, text: String): ApiError {
        if (asleep(code, text)) return ApiError(code, "The server is still starting. Try again in a minute.", ASLEEP)
        val o = try { JSON.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null }
        val m = when (val v = o?.get("message")) {
            is JsonArray -> v.firstOrNull()?.jsonPrimitive?.contentOrNull
            is JsonPrimitive -> v.contentOrNull
            else -> null
        }
        val msg = when {
            code == 429 -> "Too many tries. Wait a minute and try again."
            m != null -> m
            else -> "Something went wrong."
        }
        return ApiError(code, msg, (o?.get("code") as? JsonPrimitive)?.contentOrNull, (o?.get("field") as? JsonPrimitive)?.contentOrNull)
    }

    companion object {
        const val NO_INTERNET = "No internet connection."
        /** packages/shared PASSCODE_HEADER; a refusal for it has code "passcode" */
        const val PASSCODE_HEADER = "x-txn-passcode"
        const val PASSCODE = "passcode"
        const val SLOW_MS = 4_000L
        /** the hosting did not wake the sleeping server, even after [WAKE_WAITS] */
        const val ASLEEP = "asleep"
        /** the server answered, but not in words this app knows */
        const val BAD_ANSWER = "bad_answer"
        /** pauses between tries while the hosting refuses to wake the server: about two minutes in all, not in a hurry */
        val WAKE_WAITS = listOf(5_000L, 10_000L, 15_000L, 20_000L, 20_000L, 25_000L, 25_000L)
        val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false }
        private val JSON_TYPE = "application/json".toMediaType()
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(70, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}
