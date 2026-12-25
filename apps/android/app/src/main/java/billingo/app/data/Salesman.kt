package billingo.app.data

import kotlinx.serialization.Serializable

/*
 * What the field salesman's app reads (step 8.10b-3; design reference/design/mobile-salesman.html).
 * The server gives a salesman only their own orders, payments, beats and visits.
 */

@Serializable
data class MyStaff(
    val id: String,
    val name: String = "",
    val target: String = "0",
    val achieved: String = "0",
    val achievedPct: Int? = null,
    val ordersToday: String = "0",
    val collectedToday: String = "0",
)

/** One customer of today's beat; [done]: order, payment, no_order, or null while still to visit. */
@Serializable
data class MyStop(val id: String, val done: String? = null, val reason: String = "", val amount: String = "0")

@Serializable
data class MyBeatRow(val id: String, val name: String = "", val customers: List<MyStop> = emptyList())

/** Today (GET /my-beat). */
@Serializable
data class MyBeat(val staff: MyStaff? = null, val startedAt: String? = null, val endedAt: String? = null, val beats: List<MyBeatRow> = emptyList())

@Serializable
data class BeatDay(val date: String, val beats: List<String> = emptyList(), val partyIds: List<String> = emptyList())

/** A visit noted without an order. */
@Serializable
data class BeatVisit(val partyId: String, val date: String, val reason: String = "", val note: String = "", val at: String = "")

/** The last half year's beat days and noted visits, newest first (GET /my-beat/history). */
@Serializable
data class BeatHistory(val from: String = "", val days: List<BeatDay> = emptyList(), val visits: List<BeatVisit> = emptyList(), val noPayments: List<BeatVisit> = emptyList())

/** A sale order in the list (GET /sale-orders); [status]: open, invoiced or cancelled. */
@Serializable
data class OrderRow(
    val id: String,
    val number: String,
    val date: String,
    val party: DocParty? = null,
    val partyName: String = "",
    val total: String = "0",
    val items: Int = 0,
    val itemIds: List<String> = emptyList(),
    val status: String = "open",
    val cancelled: Boolean = false,
    val invoiceNo: String = "",
    val note: String = "",
    val at: String = "",
    /** who took it, and whether that is the person signed in */
    val by: String = "",
    val mine: Boolean = true,
    /** the first items on it */
    val lineNames: List<String> = emptyList(),
)

@Serializable
data class AskedPart(val to: String, val amount: String = "0", val number: String = "")

/** A payment the salesman took (GET /receipt-requests); [status]: pending, approved, rejected or deleted. */
@Serializable
data class AskedPayment(
    val id: String,
    val number: String,
    val date: String,
    val party: DocParty,
    val amount: String = "0",
    val mode: String = "Cash",
    val reference: String = "",
    val notes: String = "",
    val allocations: List<AskedPart> = emptyList(),
    val status: String = "pending",
    /** the owner allowed one change */
    val editAllowed: Boolean = false,
    /** why the owner rejected it */
    val note: String = "",
    val paymentId: String? = null,
    /** who took it */
    val by: String = "",
    val createdAt: String = "",
)

/** The parts of a split payment, as saved (POST /receipt-requests/split). */
@Serializable
data class SplitSaved(val payments: List<Received> = emptyList())

/** This month up to today at one beat's customers; [shops]: everyone on it this month, one moved away too; [before]: the orders of the month before, up to the same day. */
@Serializable
data class BeatMonth(
    val planned: Int = 0, val done: Int = 0, val orders: Int = 0, val ordersValue: String = "0", val payments: Int = 0, val collected: String = "0",
    val shops: Int = 0, val ordered: Int = 0, val noOrder: Int = 0, val before: String = "0",
)

/** One of the salesman's beats; [days]: 0 = Sunday … 6; [partyIds]: its customers in visiting order. */
@Serializable
data class BeatPlan(val id: String, val name: String = "", val days: List<Int> = emptyList(), val partyIds: List<String> = emptyList(), val month: BeatMonth = BeatMonth())

/** Every beat of the salesman (GET /my-beat/all); [before]: the day a month ago the sale is compared with. */
@Serializable
data class MyBeats(val today: String = "", val before: String = "", val beats: List<BeatPlan> = emptyList())

@Serializable
data class ShiftBeat(val id: String, val name: String = "", val days: List<Int> = emptyList(), /** on it now (GET /team/shifts) */ val customers: Int = 0)

/** Asked: move a customer to another beat (GET /my-beat/shifts); [status]: pending, approved or rejected. */
@Serializable
data class BeatShift(
    val id: String, val date: String = "", val party: DocParty, val from: ShiftBeat, val to: ShiftBeat, val reason: String = "", val note: String = "",
    val status: String = "pending", val startsOn: String? = null, val decideNote: String = "", val decidedAt: String? = null,
    /** GET /team/shifts: who asked, and what the customer owes */
    val by: String = "", val balance: String = "0",
)
