package billingo.app.ui.settings

import billingo.app.data.NoPrefix
import billingo.app.data.Shop
import billingo.app.ui.print.STATES
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal

/** The checks of the Settings pages (step 8.10, part 1), the same as the web's; the server checks again. */
object SettingsMaths {
    // ── Business Details (apps/web/src/features/settings/biz.tsx › bzCheck)
    data class Biz(
        val name: String = "", val short: String = "", val owner: String = "", val phone: String = "", val email: String = "",
        val gstin: String = "", val addr: String = "", val city: String = "", val pin: String = "", val state: String = "09",
    )

    fun biz(s: Shop) = Biz(
        s.name, s.shortName.orEmpty(), s.ownerName.orEmpty(), s.phone.orEmpty(), s.email.orEmpty(), s.gstin.orEmpty(),
        s.address.orEmpty(), s.city.orEmpty(), s.pin.orEmpty(), s.stateCode?.ifBlank { null } ?: "09",
    )

    fun tidy(b: Biz) = b.copy(
        name = b.name.trim(), short = b.short.trim(), owner = b.owner.trim(), phone = b.phone.trim(), email = b.email.trim(),
        gstin = b.gstin.trim().uppercase(java.util.Locale.ROOT), addr = b.addr.trim(), city = b.city.trim(), pin = b.pin.trim(),
    )

    enum class BizProblem { Name, Owner, Email, Gstin, State, Pin }

    /** packages/shared GSTIN_RE */
    private val GSTIN = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    /** What is wrong with a tidied form that was [before]; null: it can be saved. */
    fun problem(b: Biz, before: Biz): BizProblem? = when {
        b.name.isEmpty() -> BizProblem.Name
        // the server keeps the old owner name when it is emptied, so say so instead of seeming to save it
        b.owner.isEmpty() && before.owner.isNotEmpty() -> BizProblem.Owner
        b.email.isNotEmpty() && !EMAIL.matches(b.email) -> BizProblem.Email
        b.gstin.isNotEmpty() && !GSTIN.matches(b.gstin) -> BizProblem.Gstin
        b.gstin.isNotEmpty() && b.gstin.take(2) != b.state -> BizProblem.State
        b.pin.isNotEmpty() && !Regex("^[0-9]{6}$").matches(b.pin) -> BizProblem.Pin
        else -> null
    }

    /**
     * Only what was changed is sent. A GSTIN sent again would switch GST on again in a shop that
     * switched it off, and a name sent without its short name would make a new short name.
     */
    fun changes(b: Biz, before: Biz): JsonObject = buildJsonObject {
        if (b.name != before.name || b.short != before.short) { put("name", b.name); put("short", b.short) }
        if (b.owner != before.owner) put("owner", b.owner)
        if (b.phone != before.phone) put("phone", b.phone)
        if (b.email != before.email) put("email", b.email)
        if (b.addr != before.addr) put("addr", b.addr)
        if (b.city != before.city) put("city", b.city)
        if (b.pin != before.pin) put("pin", b.pin)
        if (b.gstin != before.gstin) put("gstin", b.gstin)
        // the server checks a new GSTIN against the state, so they go together
        if (b.state != before.state || b.gstin != before.gstin) put("state", b.state)
    }

    fun stateWords(code: String) = STATES.firstOrNull { it.first == code }?.let { "${it.first} · ${it.second}" } ?: code

    // ── Transaction prefixes (packages/shared/src/numbering.ts)
    private val PREFIX = Regex("^[A-Za-z0-9/_-]{0,10}$")
    fun firstNumber(prefix: String) = prefix + "0001"

    /** Could both make the same number? "A" and "A1" can: A1 + 0001 = A + 10001. */
    fun clash(a: String, b: String): Boolean {
        if (a.equals(b, ignoreCase = true)) return true
        val (s, l) = if (a.length < b.length) a to b else b to a
        return l.startsWith(s) && Regex("^[0-9]+$").matches(l.drop(s.length))
    }

    sealed interface PrefixProblem {
        data object Letters : PrefixProblem
        data class Same(val with: String) : PrefixProblem
        data class Clash(val with: String) : PrefixProblem
    }

    /** What is wrong with the prefix [p]; [exceptId]: the one being changed. */
    fun prefixProblem(p: String, have: List<NoPrefix>, exceptId: String? = null): PrefixProblem? {
        if (!PREFIX.matches(p)) return PrefixProblem.Letters
        val hit = have.firstOrNull { it.id != exceptId && clash(it.prefix, p) } ?: return null
        return if (hit.prefix.equals(p, ignoreCase = true)) PrefixProblem.Same(hit.prefix) else PrefixProblem.Clash(hit.prefix)
    }

    // ── Taxes And GST (apps/web/src/features/settings/TaxTab.tsx)
    /** "9" of 18, "0.125" of 0.25 */
    fun half(rate: String): String = pct((rate.toBigDecimalOrNull() ?: BigDecimal.ZERO).divide(BigDecimal(2)))
    fun pct(v: BigDecimal): String = if (v.signum() == 0) "0" else v.stripTrailingZeros().toPlainString()
    /** What was typed as a rate, or null: 0 to 100, at most two decimals. */
    fun taxRate(typed: String): String? = typed.trim().takeIf { Regex("^[0-9]{1,3}([.][0-9]{1,2})?$").matches(it) }?.toBigDecimal()?.takeIf { it <= BigDecimal(100) }?.let(::pct)

    // ── Item Settings (packages/shared/src/masters.ts › ITEM_PREFIX)
    fun codePrefix(typed: String) = typed.uppercase(java.util.Locale.ROOT).filter { it in 'A'..'Z' }.take(6)

    // ── Transaction Passcode (apps/web/src/features/settings/passcode.tsx)
    enum class CodeProblem { Digits, Again }
    fun digits(v: String) = v.filter { it in '0'..'9' }.take(6)
    fun codeProblem(code: String, again: String): CodeProblem? = when {
        code.length !in 4..6 -> CodeProblem.Digits
        code != again -> CodeProblem.Again
        else -> null
    }
}
