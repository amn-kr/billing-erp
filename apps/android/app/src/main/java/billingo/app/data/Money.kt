package billingo.app.data

import kotlinx.serialization.Serializable

// 8.8: expenses, bank and cash books, cheques

/** One line of an expense; [amt] holds the GST inside it (on top of it under reverse charge). */
@Serializable
data class ExpenseLine(val name: String = "", val qty: String = "1", val rate: String = "0", val gst: Double = 0.0, val amt: String = "0")

/** An expense (GET /expenses): one typed as an expense ("ex"), or money taken out in a cash or bank book ("bt"). */
@Serializable
data class ExpenseRow(
    val key: String = "",
    val id: String,
    val src: String = "ex",
    val number: String,
    val date: String,
    val category: String = "",
    val categoryId: String? = null,
    val payee: String = "",
    val mode: String = "Cash",
    val accountId: String? = null,
    val reference: String = "",
    val notes: String = "",
    val supplierGstin: String = "",
    val reverseCharge: Boolean = false,
    val total: String = "0",
    val gst: String = "0",
    val lines: List<ExpenseLine> = emptyList(),
    /** why it can't be changed now, or nothing */
    val locked: String = "",
)

@Serializable
data class ExpenseCategory(val id: String, val name: String)

/** Cash in hand or a bank account (GET /banking/accounts), cash first. */
@Serializable
data class MoneyAccount(
    val id: String,
    /** cash or bank */
    val kind: String = "bank",
    val name: String = "",
    val sub: String = "",
    val accountNo: String = "",
    val ifsc: String = "",
    val branch: String = "",
    val openingBalance: String = "0",
    val openingDate: String? = null,
    /** UPI, card and bank transfers go to this bank */
    val isDefault: Boolean = false,
    val balance: String = "0",
) {
    val cash get() = kind == "cash"
}

/** One line of an account's book, oldest first, with the balance after it. */
@Serializable
data class BookEntry(
    val key: String,
    val date: String,
    /** more than zero: money in */
    val amt: String = "0",
    val kind: String = "",
    val party: String = "",
    val doc: String = "",
    val mode: String = "",
    val ref: String = "",
    val note: String = "",
    /** what made it: payment, expense, cheque, bank_entry, sales_document, purchase_document, commission_payout */
    val src: String = "",
    val sourceId: String = "",
    val run: String = "0",
)

@Serializable
data class Book(val id: String, val openingBalance: String = "0", val balance: String = "0", val entries: List<BookEntry> = emptyList())

/** An entry typed by hand (GET /banking/entries/:id): a transfer, or money added or taken out on the computer. */
@Serializable
data class BankEntry(
    val id: String,
    val number: String = "",
    val date: String = "",
    /** transfer, deposit, withdraw, in or out */
    val kind: String = "",
    val accountId: String = "",
    val toAccountId: String? = null,
    val amount: String = "0",
    val category: String = "",
    val note: String = "",
    val reference: String = "",
    val cancelled: Boolean = false,
    val locked: String = "",
)

/** What Count Cash found: the books' figure is right ([match]), or the difference was saved. */
@Serializable
data class CashCount(val match: Boolean = false, val diff: String = "0", val number: String? = null)

/** A cheque received ("in") or issued ("out"): pending, cleared or bounced. */
@Serializable
data class Cheque(
    val id: String,
    val dir: String = "in",
    /** the payment or expense it belongs to */
    val number: String = "",
    val date: String,
    /** the cheque's own number */
    val ref: String = "",
    val party: String = "",
    val partyId: String? = null,
    val amount: String = "0",
    val against: String = "",
    val status: String = "pending",
    val statusDate: String? = null,
    val accountId: String? = null,
    val charges: String = "0",
    val note: String = "",
) {
    val received get() = dir == "in"
}
