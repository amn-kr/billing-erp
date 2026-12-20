package billingo.app.data

import kotlinx.serialization.Serializable

// 8.7: purchases

/** A purchase bill or order in its list (GET /purchases?kind=bill or order). */
@Serializable
data class PurchaseRow(
    val id: String,
    val number: String,
    /** the supplier's own bill number */
    val supplierRef: String = "",
    val date: String,
    val dueDate: String? = null,
    val partyName: String = "",
    val party: DocParty? = null,
    val total: String = "0",
    /** a bill: still to pay; a debit note: credit not set against a bill */
    val balance: String = "0",
    val cancelled: Boolean = false,
    /** an order: open, received (turned into a bill) or cancelled */
    val status: String = "",
    /** a bill: the number of the order it came from */
    val fromOrder: String = "",
    /** a debit note: the number of the bill it returns */
    val against: String = "",
)

@Serializable
data class PurchaseLine(
    val itemId: String? = null,
    val name: String = "",
    val qty: String = "0",
    val unit: String = "",
    val rate: String = "0",
    val discPct: String = "0",
    val amount: String = "0",
    val hsn: String = "",
    val gstRate: String = "0",
    /** what one pack holds, for a line bought by the pack */
    val packSize: String? = null,
    val batchId: String? = null,
    val batchNo: String = "",
    val mfg: String? = null,
    val batchMrp: String? = null,
    val expiry: String? = null,
)

/** Money (or a debit note) that settled a purchase bill. */
@Serializable
data class PurchaseSettlement(
    val kind: String = "payment", val number: String = "", val date: String? = null, val mode: String = "", val amount: String = "0",
    val ref: String = "", val accountId: String? = null,
    /** paid with the bill itself: changed on the bill, not on its own */
    val atBill: Boolean = false,
)

/** One purchase bill with its lines (GET /purchases/:id). */
@Serializable
data class PurchaseDoc(
    val id: String,
    /** bill, order or debit_note */
    val kind: String = "bill",
    val number: String,
    val supplierRef: String = "",
    val supplierDate: String? = null,
    val date: String = "",
    val dueDate: String? = null,
    val party: DocParty,
    val taxMode: String = "none",
    /** the shop pays this bill's GST to the government itself; the total is without it */
    val reverseCharge: Boolean = false,
    /** the supplier charged GST on transport and labour */
    val chargeGst: Boolean = false,
    val pricesInclTax: Boolean = false,
    val roundOff: Boolean = true,
    val billDiscPct: String? = null,
    val billDiscAmt: String? = null,
    /** what separate payments and debit notes settle on it: the total can't go below this */
    val settledElsewhere: String = "0",
    /** why it can't be changed, or nothing */
    val locked: String = "",
    val transport: String = "0",
    val labour: String = "0",
    val itemsTotal: String = "0",
    val billDiscount: String = "0",
    val taxable: String = "0",
    val tax: String = "0",
    val cgst: String = "0",
    val sgst: String = "0",
    val igst: String = "0",
    val roundAmount: String = "0",
    val total: String = "0",
    val balance: String = "0",
    val notes: String = "",
    val cancelled: Boolean = false,
    /** an order: open, received (turned into a bill) or cancelled */
    val status: String = "",
    /** a debit note: why the goods went back */
    val reason: String = "",
    /** the order a bill came from, or the bill a debit note returns, and its id */
    val source: String = "",
    val sourceId: String? = null,
    val lines: List<PurchaseLine> = emptyList(),
    val settlements: List<PurchaseSettlement> = emptyList(),
)

// 8.7d: payments made to suppliers

/** What a payment settled on one purchase bill, in the list. */
@Serializable
data class PaidBill(val number: String = "", val amount: String = "0")

/** A payment made in its list (GET /payments-made). */
@Serializable
data class PaymentMade(
    val id: String,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String = "",
    val mode: String = "Cash",
    val ref: String = "",
    val amount: String = "0",
    val cancelled: Boolean = false,
    val bills: List<PaidBill> = emptyList(),
    /** not used for any bill yet: an advance with the supplier */
    val unused: String = "0",
    /** paid with the bill itself: changed on the bill, not on its own */
    val atBill: Boolean = false,
)

/** A supplier's unpaid purchase bill (GET /parties/:id/unpaid-bills), oldest first. */
@Serializable
data class UnpaidBill(val id: String, val number: String = "", val date: String = "", val dueDate: String? = null, val total: String = "0", val balance: String = "0") {
    fun due() = Due(to = id, kind = "bill", number = number, date = date, dueDate = dueDate, total = total, balance = balance)
}
