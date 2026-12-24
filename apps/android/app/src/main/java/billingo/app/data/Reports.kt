package billingo.app.data

import kotlinx.serialization.Serializable
import java.math.BigDecimal

// 8.9: what the server sends for the reports (apps/api reports.service.ts, batches.controller.ts)

/** A party to choose for a report (GET /reports/parties): the statement opens on the first customer with entries. */
@Serializable
data class ReportParty(val id: String, val name: String, val group: String = "", val phone: String = "", val sup: Boolean = false, val type: String = "Customer", val entries: Int = 0, val sales: Boolean = false)

/** One party in All Parties (GET /reports/all-parties). */
@Serializable
data class PartyBalance(
    val id: String, val name: String, val group: String = "", val phone: String = "", val city: String = "", val gstin: String = "",
    @Serializable(with = Exact::class) val limit: BigDecimal = BigDecimal.ZERO,
    val sup: Boolean = false, val type: String = "Customer",
    /** more than zero: they owe the shop */
    @Serializable(with = Exact::class) val balance: BigDecimal = BigDecimal.ZERO,
    val last: String = "",
)

/** One party's sales and purchases in a period (GET /reports/party-activity). */
@Serializable
data class PartyActivity(
    val id: String, val name: String,
    /** "General" when it has no group; [groupName] is then empty */
    val group: String = "", val groupName: String = "", val type: String = "Customer", val sup: Boolean = false,
    /** bills, sales and returns, with GST */
    val sn: Int = 0, @Serializable(with = Exact::class) val sale: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val sr: BigDecimal = BigDecimal.ZERO,
    /** purchase bills, purchases and returns, with GST */
    val pn: Int = 0, @Serializable(with = Exact::class) val pur: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val pr: BigDecimal = BigDecimal.ZERO,
    /** sale value before GST after returns, what those goods cost, and the agent commission */
    @Serializable(with = Exact::class) val tv: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val cost: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val comm: BigDecimal = BigDecimal.ZERO,
)

@Serializable
data class PartyItem(
    val name: String, val cat: String = "", val unit: String = "",
    @Serializable(with = Exact::class) val sq: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val sa: BigDecimal = BigDecimal.ZERO,
    @Serializable(with = Exact::class) val pq: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val pa: BigDecimal = BigDecimal.ZERO,
)

/** The items one party bought or supplied (GET /reports/party-items/:id). */
@Serializable
data class PartyItems(val party: StatementParty, val rows: List<PartyItem> = emptyList())

/** A batch with stock (GET /reports/batches and /reports/expiry); [id] null: stock without a batch. */
@Serializable
data class BatchStock(
    val id: String? = null, val no: String = "", val mfg: String? = null, val expiry: String? = null,
    @Serializable(with = Exact::class) val qty: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val rate: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val value: BigDecimal = BigDecimal.ZERO,
    val mrp: String? = null, val itemId: String, val item: String, val unit: String = "", val packUnit: String = "", val packSize: String? = null,
    /** who it was last bought from (Expiry Report) */
    val supplierId: String? = null, val supplier: String = "",
)

@Serializable
data class ExpiryStock(@Serializable(with = Exact::class) val writtenOff: BigDecimal = BigDecimal.ZERO, val rows: List<BatchStock> = emptyList())

/** What one batch sold in a period, after returns (GET /reports/batch-sales). */
@Serializable
data class BatchSold(
    val itemId: String, val item: String, val unit: String = "", val packUnit: String = "", val packSize: String? = null, val no: String = "", val expiry: String? = null,
    @Serializable(with = Exact::class) val qty: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val sale: BigDecimal = BigDecimal.ZERO,
    @Serializable(with = Exact::class) val cost: BigDecimal = BigDecimal.ZERO, @Serializable(with = Exact::class) val profit: BigDecimal = BigDecimal.ZERO,
)
