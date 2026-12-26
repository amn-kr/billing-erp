package billingo.app.ui.settings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.PriceList
import billingo.app.ui.home.unitWord
import billingo.app.ui.items.ItemSwitches
import billingo.app.ui.money.FormSheet
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.CodeKeys
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.team.Hint
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/* Item Settings (step 8.10, part 2; design 7.4i): the switches of the web's Settings › Items, for the shop's owner only. */

private val NAMES = mapOf(
    "category" to (R.string.set_f_category to R.string.set_f_category_t), "brand" to (R.string.set_f_brand to R.string.set_f_brand_t),
    "series" to (R.string.set_f_series to R.string.set_f_series_t), "location" to (R.string.set_f_location to R.string.set_f_location_t),
    "mrp" to (R.string.set_f_mrp to R.string.set_f_mrp_t), "pack_loose" to (R.string.set_f_pack_loose to R.string.set_f_pack_loose_t),
    "batch_no" to (R.string.set_f_batch_no to R.string.set_f_batch_no_t), "exp_date" to (R.string.set_f_exp_date to R.string.set_f_exp_date_t),
    "mfg_date" to (R.string.set_f_mfg_date to R.string.set_f_mfg_date_t),
)
private fun name(ctx: Context, key: String) = ctx.getString(NAMES.getValue(key).first)

/** the date formats, as the server names them */
private val FORMATS = listOf("month" to "Mar 2027", "mm/yy" to "03/27", "dd/mm/yy" to "31/03/27")
private val PREFIX_START = "JE"

private sealed interface Ask {
    data class Off(val key: String) : Ask
    data class Label(val key: String, val of: String) : Ask
    data class Dates(val key: String, val of: String) : Ask
    data object Unit : Ask
    data object Prefix : Ask
}

/** [onShop]: what the shop uses changed, so every page asks for it again. */
@Composable
fun ItemSettingsScreen(api: Api, features: List<String>, options: JsonObject?, keep: (suspend () -> Unit) -> Unit, onBack: () -> Unit, onShop: () -> Unit) {
    val ctx = LocalContext.current
    val s = load { api.settings() }
    val cat = load { api.catalogue() }
    val lists = load { api.priceLists() }
    val sw = rememberSwitches(api, keep)
    var on by remember(features) { mutableStateOf(features) }
    var opts by remember(options) { mutableStateOf(options) }
    val listOn = remember { mutableStateMapOf<String, Boolean>() }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }

    /** One change at a time, finished even when the page is closed; the page shows it once the server has it. */
    fun save(done: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        keep { try { work(); say(ctx, done) } catch (e: ApiError) { say(ctx, why(ctx, e)) } finally { busy = false } }
    }
    fun flip(key: String, v: Boolean) {
        val also = ItemSwitches.also(on, key, v)?.let { name(ctx, it) }
        val n = name(ctx, key)
        val done = if (!v) ctx.getString(R.string.set_it_off, n) else if (also != null) ctx.getString(R.string.set_it_on_with, n, also) else ctx.getString(R.string.set_it_on, n)
        save(done) { on = api.saveFeatures(ItemSwitches.toggle(on, key, v)).features; onShop() }
    }
    fun options(next: JsonObject) = save(ctx.getString(R.string.set_it_saved)) { api.saveItemOptions(next); opts = next; onShop() }

    @Composable
    fun box(key: String) {
        val (n, t) = NAMES.getValue(key)
        Opt(stringResource(n), stringResource(t), ItemSwitches.on(on, key)) { v ->
            val by = ItemSwitches.neededBy(on, key)
            if (v) flip(key, true) else if (by.isNotEmpty()) say(ctx, ctx.getString(R.string.set_it_needed, by.joinToString(", ") { name(ctx, it) })) else ask = Ask.Off(key)
        }
    }
    @Composable
    fun label(k: String, key: String) { val n = stringResource(NAMES.getValue(key).first); Box(Modifier.padding(bottom = 8.dp)) { ChoiceField(stringResource(R.string.set_it_label, n), ItemSwitches.label(opts, k)) { ask = Ask.Label(k, n) } } }
    @Composable
    fun dates(k: String, key: String) { val n = stringResource(NAMES.getValue(key).first); Box(Modifier.padding(bottom = 8.dp)) { ChoiceField(stringResource(R.string.set_it_format, n), FORMATS.firstOrNull { it.first == ItemSwitches.format(opts, k) }?.second.orEmpty()) { ask = Ask.Dates(k, n) } } }

    val units = cat.data?.units?.map { it.code }.orEmpty().ifEmpty { listOf(ItemSwitches.unit(opts)) }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_items), onBack = onBack) {
            val d = s.data ?: run { Waiting(s); return@Frame }
            Body {
                Hint(stringResource(R.string.set_it_note))
                SectionTitle(stringResource(R.string.set_it_fields))
                BoxCol(gap = 0) {
                    box("category"); box("brand"); box("series"); box("location")
                    if (ItemSwitches.on(on, "location")) label("location", "location")
                }
                ChoiceField(stringResource(R.string.set_it_code), prefix(sw, d).ifEmpty { stringResource(R.string.set_none) }) { ask = Ask.Prefix }
                SectionTitle(stringResource(R.string.set_it_price))
                BoxCol(gap = 0) {
                    box("mrp")
                    if (ItemSwitches.on(on, "mrp")) label("mrp", "mrp")
                    box("pack_loose")
                }
                ChoiceField(stringResource(R.string.set_it_unit), unitWord(ItemSwitches.unit(opts))) { ask = Ask.Unit }
                SectionTitle(stringResource(R.string.set_it_lists))
                val more = lists.data?.filter { !it.isDefault }
                if (more == null) Waiting(lists) else if (more.isEmpty()) Hint(stringResource(R.string.set_pl_none)) else BoxCol(gap = 0) {
                    more.forEach { p ->
                        Opt(p.name, listWords(p), listOn[p.id] ?: p.active) { v ->
                            save(ctx.getString(if (v) R.string.set_it_on else R.string.set_it_off, p.name)) { api.usePriceList(p.id, v); listOn[p.id] = v }
                        }
                    }
                }
                SectionTitle(stringResource(R.string.set_it_batch))
                BoxCol(gap = 0) {
                    val exp = ItemSwitches.on(on, "exp_date")
                    box("batch_no")
                    if (ItemSwitches.on(on, "batch_no")) { if (!exp) Hint(stringResource(R.string.set_it_oldest)); label("batch", "batch_no") }
                    box("exp_date")
                    if (exp) { label("exp", "exp_date"); dates("expFormat", "exp_date") }
                    box("mfg_date")
                    if (ItemSwitches.on(on, "mfg_date")) { label("mfg", "mfg_date"); dates("mfgFormat", "mfg_date") }
                    SoonLine(stringResource(R.string.set_it_serial))
                }
            }
        }
        val close = { ask = null }
        if (ask != null) BackHandler(onBack = close)
        when (val a = ask) {
            null -> {}
            is Ask.Off -> Dim(close, centre = true) {
                val also = if (ItemSwitches.also(on, a.key, false) == "series") " " + stringResource(R.string.set_it_off_series) else ""
                ConfirmBox(stringResource(R.string.set_it_off_q, name(ctx, a.key)), stringResource(R.string.set_it_off_t) + also, stringResource(R.string.set_it_keep), stringResource(R.string.set_it_go_off), close, { close(); flip(a.key, false) }, danger = false)
            }
            is Ask.Dates -> ChoiceSheet(stringResource(R.string.set_it_format, a.of), FORMATS.map { it.second }, FORMATS.indexOfFirst { it.first == ItemSwitches.format(opts, a.key) }, close) { close(); options(ItemSwitches.withOption(opts, a.key, FORMATS[it].first)) }
            Ask.Unit -> ChoiceSheet(stringResource(R.string.set_it_unit), units.map(::unitWord), units.indexOf(ItemSwitches.unit(opts)), close) { close(); options(ItemSwitches.withOption(opts, "defaultUnit", units[it])) }
            is Ask.Label -> WordSheet(stringResource(R.string.set_it_label, a.of), stringResource(R.string.set_it_label_t), ItemSwitches.label(opts, a.key), ItemSwitches.LABELS.getValue(a.key), false, close) { close(); options(ItemSwitches.withLabel(opts, a.key, it)) }
            Ask.Prefix -> s.data?.let { d -> WordSheet(stringResource(R.string.set_it_code), stringResource(R.string.set_it_code_t), prefix(sw, d), PREFIX_START, true, close) { close(); sw.put("itemPrefix" to JsonPrimitive(it)) } }
        }
    }
}

/** The prefix of new item codes; JE until the shop chose one, and it may be empty. */
private fun prefix(sw: Switches, d: billingo.app.data.ShopSettings) = if (sw.has(d, "itemPrefix")) sw.text(d, "itemPrefix") else PREFIX_START

@Composable
private fun listWords(p: PriceList): String {
    val v = p.value.toBigDecimalOrNull()?.let(SettingsMaths::pct) ?: p.value
    val rule = when (p.rule) { "disc" -> stringResource(R.string.set_pl_disc, v); "mark" -> stringResource(R.string.set_pl_mark, v); else -> stringResource(R.string.set_pl_base) }
    return if (p.groups.isEmpty()) rule else rule + " · " + stringResource(R.string.set_pl_groups, p.groups.joinToString(", "))
}

/** Something to type and save. [code]: capital letters only; [lines]: more than one for a longer text. */
@Composable
internal fun WordSheet(title: String, hint: String?, now: String, usual: String, code: Boolean, onClose: () -> Unit, max: Int = 20, lines: Int = 1, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(now) }
    // a longer text saved on the computer is never cut here
    val most = maxOf(max, now.length)
    FormSheet(title, stringResource(R.string.pf_save), onClose, { onSave(v.trim()) }, false) {
        Field(null, v, { v = if (code) SettingsMaths.codePrefix(it) else it.take(most) }, placeholder = usual, lines = lines, keyboard = if (code) CodeKeys else KeyboardOptions(capitalization = if (lines > 1) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, imeAction = if (lines > 1) ImeAction.Default else ImeAction.Done))
        if (hint != null) Hint(hint)
    }
}
