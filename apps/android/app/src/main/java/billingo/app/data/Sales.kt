package billingo.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A price list (GET /price-lists): the default one is the item's sale price; others serve party groups. */
@Serializable
data class PriceList(
    val id: String, val name: String, val isDefault: Boolean = false, val active: Boolean = true, val groups: List<String> = emptyList(),
    /** how its prices are made: base = the sale price, disc = % off it, mark = the purchase price + % */
    val rule: String = "base", val value: String = "0", val roundTo: String = "0",
)

@Serializable
data class ListPrice(val price: String = "0", val fixed: Boolean = false)

@Serializable
data class PricedItem(val id: String, val lists: Map<String, ListPrice> = emptyMap())

/** Every item's price in every active list (GET /prices). */
@Serializable
data class Prices(val items: List<PricedItem> = emptyList())

/** [used]: how many items carry this GST rate (then it can't be deleted). */
@Serializable
data class TaxRate(val id: String, val kind: String = "GST", val rate: String = "0", val name: String = "", val note: String = "", val isOld: Boolean = false, val used: Int = 0)

/** The shop's settings (GET /settings): GST on or off, and the rest as the web keeps it. */
@Serializable
data class ShopSettings(val gstEnabled: Boolean = false, val data: JsonObject = JsonObject(emptyMap()), val taxes: List<TaxRate> = emptyList())

/** The shop itself (GET /businesses/current): its state decides CGST + SGST or IGST. */
@Serializable
data class Shop(
    val id: String = "",
    val name: String = "",
    val stateCode: String? = null,
    // 8.5d: printed at the top of the invoice
    val phone: String? = null,
    val address: String? = null,
    val city: String? = null,
    val pin: String? = null,
    val gstin: String? = null,
    val email: String? = null,
    // 8.10: Business Details
    val shortName: String? = null,
    val ownerName: String? = null,
)

@Serializable
data class NextNumber(val number: String = "")

/** What the server answers when a bill is saved (POST /sales). */
@Serializable
data class SaleSaved(
    val id: String,
    val number: String,
    val total: String = "0",
    val balance: String = "0",
    val advance: String = "0",
    val settledOld: String = "0",
)

// 8.5c: referral, batches, last prices, quotation import, profit

/** An electrician or contractor who sends customers (GET /referrers). */
@Serializable
data class Referrer(val id: String, val name: String, val phone: String? = null, val city: String? = null)

/** A saved commission rule for an item category (GET /commission-rules): kind none / percent / fixed. */
@Serializable
data class CommissionRule(val category: String, val kind: String = "none", val value: String = "0")

/** An agent with their referred bills, returns, earnings and payments (GET /commission); [comm] is what is left after returns. */
@Serializable
data class CommissionAgent(
    val id: String,
    val name: String,
    val phone: String = "",
    val city: String = "",
    val partyId: String? = null,
    val partyBalance: String? = null,
    val bills: Int = 0,
    val business: String = "0",
    val comm: String = "0",
    val ret: String = "0",
    val earned: String = "0",
    val paid: String = "0",
    val due: String = "0",
    val invoices: List<CommissionBill> = emptyList(),
    val payouts: List<Payout> = emptyList(),
)

/** One referred bill: its commission before returns, how much of the bill the customer has paid ([f], 0 to 1) and what that earned. */
@Serializable
data class CommissionBill(
    val id: String,
    val number: String,
    val date: String,
    val partyName: String = "",
    val comm: String = "0",
    val f: Double = 0.0,
    val earned: String = "0",
    val returns: List<CommissionReturn> = emptyList(),
)

@Serializable
data class CommissionReturn(val cn: String, val date: String, val item: String = "", val amt: String = "0")

@Serializable
data class Payout(val number: String, val date: String, val mode: String = "Cash", val note: String = "", val amount: String = "0")

/** One batch of an item and what is left in it (GET /batches → item id → its batches). */
@Serializable
data class StockBatch(val id: String? = null, val no: String = "", val expiry: String? = null, val qty: String = "0")

/** A price this customer got before (GET /sales/price-history). */
@Serializable
data class PastPrice(val date: String, val number: String, val qty: String = "0", val price: String = "0", val discPct: String = "0")

@Serializable
data class DocParty(val id: String, val name: String = "", val phone: String? = null, val gstin: String? = null, val city: String? = null, val gstType: String? = null,
    /** printed in full by the Tally layout: billing address line, PIN, shipping address, state code */
    val address: String? = null, val pin: String? = null, val shipping: String? = null, val state: String? = null)

/** A quotation in the list (GET /sales?kind=quotation). */
@Serializable
data class QuoteRow(
    val id: String,
    /** made by the person signed in */
    val mine: Boolean = true,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String = "",
    val total: String = "0",
    val items: Int = 0,
    val status: String = "",
    val cancelled: Boolean = false,
    val qtype: String = "items",
    val referrerId: String? = null,
    // 8.6c: the Quotations list
    val invoiceNo: String = "",
    val invoiceBrand: String = "",
    val dueDate: String? = null,
)

/** A batch a saved line took its stock from (printed under the item's name). */
@Serializable
data class DocBatch(val batchId: String? = null, val no: String = "", val expiry: String? = null, val qty: String = "0", val mrp: String? = null)

@Serializable
data class DocLine(
    val itemId: String? = null,
    val name: String = "",
    val qty: String = "0",
    val unit: String = "",
    val price: String = "0",
    val discPct: String = "0",
    val gstRate: String = "0",
    // 8.5d: what the printed invoice shows
    val hsn: String = "",
    val taxable: String = "0",
    val tax: String = "0",
    val amount: String = "0",
    val code: String = "",
    val brand: String = "",
    val series: String = "",
    val group: String = "",
    val category: String = "",
    val batches: List<DocBatch> = emptyList(),
    val batchUnit: String = "",
    val looseOf: String? = null,
    val mrp: String? = null,
    val listPrice: String? = null,
    val wholesalePrice: String? = null,
    // 8.6b: what Edit Bill keeps
    val basePrice: String? = null,
    val commOverride: kotlinx.serialization.json.JsonElement? = null,
)

/** One part of the money taken with the bill (8.6b: kept as it was when the bill is edited). */
@Serializable
data class DocSplit(val mode: String = "Cash", val amount: String = "0", val ref: String = "", val accountId: String? = null)

/** The money taken with the bill. */
@Serializable
data class DocPayment(val amount: String = "0", val mode: String = "", val splits: List<DocSplit> = emptyList())

/** One saved document with its lines (GET /sales/:id). */
@Serializable
data class SaleDoc(
    val id: String,
    val number: String,
    val date: String = "",
    val partyName: String = "",
    val party: DocParty? = null,
    val referrerId: String? = null,
    val lines: List<DocLine> = emptyList(),
    // 8.5d: the rest, for the invoice PDF
    val kind: String = "invoice",
    val dueDate: String? = null,
    val mode: String = "credit",
    val cashPhone: String = "",
    val billName: String = "",
    val taxMode: String = "none",
    val placeOfSupply: String = "",
    val billDiscount: String = "0",
    val taxable: String = "0",
    val cgst: String = "0",
    val sgst: String = "0",
    val igst: String = "0",
    val tcs: String = "0",
    val transport: String = "0",
    val labour: String = "0",
    /** transport and labour carry GST on this document */
    val chargeGst: Boolean = false,
    val bankCharge: String = "0",
    val roundAmount: String = "0",
    val total: String = "0",
    val words: String = "",
    val balance: String = "0",
    val notes: String = "",
    val extra: JsonObject? = null,
    val cancelled: Boolean = false,
    val legacy: Boolean = false,
    val savedAt: String? = null,
    val payment: DocPayment? = null,
    // 8.6a: the Bill View
    val itemsTotal: String = "0",
    val tax: String = "0",
    val received: String = "0",
    val settlements: List<Settlement> = emptyList(),
    // 8.6b: what Edit Bill keeps
    val cashName: String = "",
    val pricesInclTax: Boolean = true,
    val roundOff: Boolean = true,
    // 8.6c: a quotation's state (open / converted)
    val status: String = "",
)

/** Money that settled a bill: a payment (with the bill or later) or a credit note. */
@Serializable
data class Settlement(
    val amount: String = "0",
    val kind: String = "payment",
    val number: String = "",
    val date: String? = null,
    val mode: String = "",
    val atSale: Boolean = false,
    val cancelled: Boolean = false,
)

/** A sale bill in Sale Bills (GET /sales?kind=invoice). */
@Serializable
data class BillRow(
    val id: String,
    /** made by the person signed in */
    val mine: Boolean = true,
    val number: String,
    val date: String,
    val dueDate: String? = null,
    val mode: String = "credit",
    val party: DocParty? = null,
    val partyName: String? = null,
    val total: String = "0",
    val received: String = "0",
    val balance: String = "0",
    val cancelled: Boolean = false,
    val items: Int = 0,
)

/** What a cancel answers: the money already received that became the party's advance. */
@Serializable
data class Cancelled(val id: String = "", val number: String = "", val movedToAdvance: String = "0")

@Serializable
data class LineCost(val cost: String = "0")

/** What the goods on a bill cost (POST /sales/cost), one per line. */
@Serializable
data class SaleCost(val lines: List<LineCost?> = emptyList())

// 8.6c-2: brand-wise quotations

/** A row of the brand-wise quotation grid: an item group ("acc" = switches and accessories, "plate" = plates). */
@Serializable
data class QRow(val id: String, val n: String, val c: String = "acc", val grp: String? = null)

/** A brand range (a column): brand, range (series) and finish. */
@Serializable
data class QSer(val id: String, val b: String, val r: String, val f: String = "")

/** The shop's quotation grid (GET /quote-grid). */
@Serializable
data class QuoteGrid(val rows: List<QRow> = emptyList(), val ser: List<QSer> = emptyList())

@Serializable
data class SavedNo(val id: String, val number: String = "")

// 8.6d: delivery challans

/** A challan in the list (GET /sales?kind=challan): open, invoiced or cancelled; its quantity, no money. */
@Serializable
data class ChallanRow(
    val id: String,
    /** made by the person signed in */
    val mine: Boolean = true,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String? = null,
    val status: String = "open",
    val cancelled: Boolean = false,
    val items: Int = 0,
    val qty: String = "0",
    val lineNames: List<String> = emptyList(),
    val invoiceNo: String = "",
)

// 8.6e: payments received

/** A payment received in the list (GET /receipts): what it settled, and what is left as advance. */
@Serializable
data class ReceiptRow(
    val id: String,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String = "",
    val counter: Boolean = false,
    val mode: String = "Cash",
    val reference: String = "",
    val against: String = "",
    val amount: String = "0",
    val unused: String = "0",
    val atSale: Boolean = false,
)

@Serializable
data class ReceiptAlloc(val to: String, val amount: String = "0")

/** One payment received (GET /receipts/:id): its settlements, and why it can't be changed (blank when it can). */
@Serializable
data class ReceiptDoc(
    val id: String,
    val number: String,
    val date: String,
    val partyId: String? = null,
    val amount: String = "0",
    val mode: String = "Cash",
    val accountId: String? = null,
    val ref: String = "",
    val notes: String = "",
    val cancelled: Boolean = false,
    val allocations: List<ReceiptAlloc> = emptyList(),
    val locked: String = "",
)

/** A customer's unpaid bill or opening balance (GET /parties/:id/dues), oldest first. */
@Serializable
data class Due(val to: String, val kind: String = "invoice", val number: String = "", val date: String = "", val dueDate: String? = null, val total: String = "0", val balance: String = "0")

@Serializable
data class Received(val id: String, val number: String = "", val amount: String = "0", val partyName: String = "")

// 8.6e-2: credit notes (goods returned by customers)

/** A credit note in the list (GET /credit-notes): the bills it returns, and the credit not used yet. */
@Serializable
data class CreditRow(
    val id: String,
    /** made by the person signed in */
    val mine: Boolean = true,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String = "",
    val reason: String = "",
    val settle: String = "adjust",
    val refundMode: String = "",
    val against: List<String> = emptyList(),
    val qty: String = "0",
    val total: String = "0",
    val unused: String = "0",
    val cancelled: Boolean = false,
)

@Serializable
data class CreditLine(
    /** one batch, null = No batch, [SOLD] when the server leaves it out (the batches the bill sold) */
    val batchId: String? = SOLD,
    val invoiceId: String? = null,
    val itemId: String? = null,
    val name: String = "",
    val unit: String = "",
    val qty: String = "0",
    val price: String = "0",
    val gstRate: String = "0",
) {
    companion object { const val SOLD = "" }
}

/** One credit note, to change it (GET /credit-notes/:id). */
@Serializable
data class CreditDoc(
    val id: String,
    val number: String,
    val date: String,
    val partyId: String? = null,
    val reason: String = "",
    val settle: String = "adjust",
    val refundMode: String = "Cash",
    val cancelled: Boolean = false,
    val lines: List<CreditLine> = emptyList(),
)

/** A line of a bill and how much of it can still come back (GET /sales/:id/returnable), in the item's own unit. */
@Serializable
data class Returnable(val itemId: String? = null, val name: String = "", val unit: String = "", val sold: String = "0", val max: String = "0", val price: String = "0", val gstRate: String = "0")
