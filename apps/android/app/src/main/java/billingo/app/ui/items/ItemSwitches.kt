package billingo.app.ui.items

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * What the shop's owner turned on or off in Item Settings: the rules of packages/shared/src/features.ts and
 * item-options.ts. Category, Brand, Series and Location start on, so the server keeps them when off (no_brand, …).
 */
object ItemSwitches {
    val FIELDS = listOf("category", "brand", "series", "location")
    /** the server's order */
    private val ALL = listOf("batch_no", "exp_date", "mfg_date", "mrp", "pack_loose", "medical", "no_category", "no_brand", "no_series", "no_location")
    private val NEEDS = mapOf("exp_date" to "batch_no", "mfg_date" to "batch_no", "no_brand" to "no_series")

    private fun tidy(keys: Collection<String>) = ALL.filter { it in keys }

    /** Is the box [key] ticked? */
    fun on(features: List<String>, key: String): Boolean = if (key in FIELDS) "no_$key" !in features else key in features

    /** The boxes that keep [key] on: Batch No. can't go while Exp Date or Mfg Date is on. */
    fun neededBy(features: List<String>, key: String): List<String> = if (key in FIELDS) emptyList() else tidy(features).filter { NEEDS[it] == key }

    /** What [toggle] changes besides [key] itself, as boxes: Exp Date brings Batch No., Series brings Brand, and Brand takes Series away. */
    fun also(features: List<String>, key: String, on: Boolean): String? = when {
        key == "brand" && !on && on(features, "series") -> "series"
        key == "series" && on && !on(features, "brand") -> "brand"
        on -> NEEDS[key]?.takeIf { it !in features }
        else -> null
    }

    /** The whole list after ticking or unticking [key]. */
    fun toggle(features: List<String>, key: String, on: Boolean): List<String> {
        if (neededBy(features, key).isNotEmpty() && !on) return tidy(features)
        val both = listOfNotNull(key, also(features, key, on))
        val stored = both.map { if (it in FIELDS) "no_$it" else it }
        val store = if (key in FIELDS) !on else on
        return tidy(if (store) features + stored else features - stored.toSet())
    }

    // ── the words, the date formats and the unit a new item starts with
    val LABELS = mapOf("batch" to "Batch no.", "exp" to "Expiry", "mfg" to "Mfg", "mrp" to "MRP", "location" to "Location")

    private fun text(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.contentOrNull
    fun unit(o: JsonObject?): String = text(o, "defaultUnit") ?: "PCS"
    fun format(o: JsonObject?, k: String): String = text(o, k) ?: "month"
    fun label(o: JsonObject?, k: String): String = text(o?.get("labels") as? JsonObject, k) ?: LABELS.getValue(k)

    /** The options with [k] changed. Only what differs from the usual is kept, as on the web. */
    fun withOption(o: JsonObject?, k: String, v: String): JsonObject = buildJsonObject {
        o?.forEach { (n, x) -> if (n != k) put(n, x) }
        if (o?.get("labels") == null) put("labels", JsonObject(emptyMap()))
        if (v != if (k == "defaultUnit") "PCS" else "month") put(k, v)
    }

    /** The options with the word [k] changed; empty: the usual word again. */
    fun withLabel(o: JsonObject?, k: String, word: String): JsonObject {
        val w = word.trim()
        val rest = (o?.get("labels") as? JsonObject).orEmpty() - k
        val labels = if (w.isEmpty() || w == LABELS[k]) rest else rest + (k to JsonPrimitive(w))
        return JsonObject(o.orEmpty() + ("labels" to JsonObject(labels)))
    }
}
