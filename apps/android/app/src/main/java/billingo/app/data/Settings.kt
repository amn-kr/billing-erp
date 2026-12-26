package billingo.app.data

import kotlinx.serialization.Serializable

/** GET /settings/passcode: has one been chosen, and is it asked for. The passcode itself never comes back. */
@Serializable
data class PasscodeState(val set: Boolean = false, val enabled: Boolean = false)

/** A number prefix of one kind of document; [used]: how many documents carry it (then it is locked). */
@Serializable
data class NoPrefix(val id: String, val prefix: String = "", val active: Boolean = false, val used: Int = 0, val next: String = "")

@Serializable
data class PrefixType(val docType: String, val label: String = "", val prefixes: List<NoPrefix> = emptyList())

/** GET /settings/prefixes: every kind of document with its prefixes. */
@Serializable
data class Prefixes(val business: String = "", val types: List<PrefixType> = emptyList())

/** The tax list after a rate was added or taken away. */
@Serializable
data class TaxList(val taxes: List<TaxRate> = emptyList())

/** What the shop uses, after a switch of Item Settings was saved. */
@Serializable
data class FeatureList(val features: List<String> = emptyList())

/** One place backups go to (Google Drive here); the times are ISO in UTC. */
@Serializable
data class BackupPlace(
    val enabled: Boolean = false, val connected: Boolean = false, val reconnect: Boolean = false, val folder: String = "", val account: String = "",
    val lastOkAt: String? = null, val failingSince: String? = null, val error: String? = null, val waiting: Int = 0, val lastSnapshotAt: String? = null,
)

@Serializable
data class BackupSpace(val usedMb: Int = 0, val limitMb: Int = 0)

/** GET /backup/status. [dest]: "drive", "local" (a computer), "both" or null; [now]: the server's clock. */
@Serializable
data class BackupStatus(val keySet: Boolean = false, val driveSetUp: Boolean = false, val dest: String? = null, val drive: BackupPlace? = null, val space: BackupSpace = BackupSpace(), val failMinutes: Int = 15, val now: String = "")

@Serializable
data class DriveLink(val url: String)

/** Backup Now: what happened at each place ("sent", "up_to_date", "failed", "busy", "not_ready", "off"). */
@Serializable
data class BackupSent(val results: Map<String, String> = emptyMap(), val status: BackupStatus)

/** The latest backup, opened and compared with the books. */
@Serializable
data class BackupCheck(
    val fullCopyAt: String, val changes: Int = 0, val upTo: String, val matches: Boolean = false,
    val invoices: Int = 0, val parties: Int = 0, val items: Int = 0, val purchaseBills: Int = 0, val paymentsReceived: Int = 0, val salesTotalThisYear: String = "0",
)

@Serializable
data class NewBooks(val businessId: String, val code: String = "", val name: String = "")
