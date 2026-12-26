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
