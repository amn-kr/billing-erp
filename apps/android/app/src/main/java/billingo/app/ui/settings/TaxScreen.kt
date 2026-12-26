package billingo.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.TaxRate
import billingo.app.ui.money.FormSheet
import billingo.app.ui.money.Note
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Seg2
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.IconTap
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.T
import billingo.app.ui.parts.Tabs
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.team.Hint
import billingo.app.ui.theme.Colours
import kotlinx.serialization.json.JsonPrimitive

/* Taxes And GST (step 8.10, part 2; design 7.4i): the web's Settings › Taxes & GST. */

private fun words(s: String) = JsonPrimitive(s)

/** [onBusiness]: the state is changed there, together with the GSTIN; [onShop]: GST went on or off. */
@Composable
fun TaxScreen(api: Api, keep: (suspend () -> Unit) -> Unit, onBack: () -> Unit, onBusiness: () -> Unit, onShop: () -> Unit) {
    val ctx = LocalContext.current
    val s = load { api.settings() }
    val shop = load { api.shop() }
    val sw = rememberSwitches(api, keep)
    val g = rememberGuard()
    var gstNow by remember(s.data) { mutableStateOf<Boolean?>(null) }
    var taxesNow by remember(s.data) { mutableStateOf<List<TaxRate>?>(null) }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    /** off, turn, ret, tcs, add */
    var sheet by rememberSaveable { mutableStateOf("") }
    var gone by remember { mutableStateOf<TaxRate?>(null) }
    val d = s.data
    val taxes = taxesNow ?: d?.taxes.orEmpty()
    val tcsList = taxes.filter { it.kind == "TCS" }
    fun gst(on: Boolean) = g.run { api.saveGst(on); gstNow = on; onShop(); say(ctx, ctx.getString(if (on) R.string.set_gst_is_on else R.string.set_gst_is_off)) }

    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_tax), onBack = onBack) {
            if (d == null) { Waiting(s); return@Frame }
            val gst = gstNow ?: d.gstEnabled
            val regular = sw.text(d, "reg") != "composition"
            Body {
                BoxCol(gap = 0) { Opt(stringResource(R.string.set_gst_on), stringResource(R.string.set_gst_on_t), gst) { if (it) gst(true) else sheet = "off" } }
                if (gst) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(stringResource(R.string.set_reg), size = 13.sp, weight = FontWeight.SemiBold, colour = Colours.Text2)
                        Seg2(stringResource(R.string.set_reg_r) to null, stringResource(R.string.set_reg_c) to null, if (regular) 0 else 1) { sw.put("reg" to words(if (it == 0) "regular" else "composition")) }
                    }
                    if (!regular) Note(stringResource(R.string.set_reg_c_t))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ChoiceField(stringResource(R.string.pf_state), shop.data?.let { SettingsMaths.stateWords(it.stateCode?.ifBlank { null } ?: "09") }.orEmpty(), onBusiness)
                        Hint(stringResource(R.string.set_state_t))
                    }
                    if (regular) {
                        val above = sw.text(d, "gstTurnover") == "above5"
                        val quarter = sw.text(d, "gstPeriod") == "quarter"
                        ChoiceField(stringResource(R.string.set_turn), stringResource(if (above) R.string.set_turn_above else R.string.set_turn_up)) { sheet = "turn" }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            // above 5 crore there is nothing to choose
                            if (!above) ChoiceField(stringResource(R.string.set_ret), stringResource(if (quarter) R.string.set_ret_q else R.string.set_ret_m)) { sheet = "ret" }
                            Hint(stringResource(if (above) R.string.set_ret_t5 else if (quarter) R.string.set_ret_tq else R.string.set_ret_tm))
                        }
                    }
                    BoxCol(gap = 0) {
                        Opt(stringResource(R.string.set_rcm), stringResource(R.string.set_rcm_t), sw.on(d, "rcm", false)) { sw.set("rcm", it) }
                        Opt(stringResource(R.string.set_chgst), stringResource(R.string.set_chgst_t), sw.on(d, "chGst", false)) { sw.set("chGst", it) }
                        // the web only remembers these; no bill or report uses them yet
                        SoonLine(stringResource(R.string.set_hsn)); SoonLine(stringResource(R.string.set_pos)); SoonLine(stringResource(R.string.set_cess))
                    }
                }
                SectionTitle(stringResource(R.string.set_g_tcs))
                BoxCol(gap = 0) {
                    val on = sw.on(d, "tcs", false)
                    val rate = tcsList.firstOrNull { it.id == sw.text(d, "tcsRate") } ?: tcsList.firstOrNull()
                    Opt(stringResource(R.string.set_tcs), stringResource(R.string.set_tcs_t), on) { v ->
                        // a bill adds TCS only when a rate is saved, so the one shown goes along
                        if (v && rate != null) sw.put("tcs" to JsonPrimitive(true), "tcsRate" to words(rate.id)) else sw.set("tcs", v)
                    }
                    if (on) if (rate == null) Hint(stringResource(R.string.set_tcs_none)) else Box(Modifier.padding(bottom = 6.dp)) { ChoiceField(stringResource(R.string.set_tcs_rate), rate.name) { sheet = "tcs" } }
                    SoonLine(stringResource(R.string.set_tds))
                }
                SectionTitle(stringResource(R.string.set_g_tax))
                Tabs(listOf("GST", "TCS"), kind) { kind = it }
                val list = if (kind == 0) taxes.filter { it.kind == "GST" } else tcsList
                if (list.isEmpty()) Hint(stringResource(R.string.set_tx_none)) else Grp {
                    list.forEachIndexed { k, t -> if (k > 0) Line(); RateRow(t) { gone = t } }
                }
                LinkButton(stringResource(R.string.set_tx_add), { sheet = "add" })
            }
        }
        if (d != null) {
            if (sheet.isNotEmpty() && sheet != "add") BackHandler { sheet = "" }
            when (sheet) {
                "off" -> Dim({ sheet = "" }, centre = true) {
                    ConfirmBox(stringResource(R.string.set_gst_off_q), stringResource(R.string.set_gst_off_t), stringResource(R.string.set_gst_keep), stringResource(R.string.set_gst_go_off), { sheet = "" }, { sheet = ""; gst(false) })
                }
                "turn" -> ChoiceSheet(stringResource(R.string.set_turn), listOf(stringResource(R.string.set_turn_up), stringResource(R.string.set_turn_above)), if (sw.text(d, "gstTurnover") == "above5") 1 else 0, { sheet = "" }) {
                    // above 5 crore returns are always monthly
                    if (it == 1) sw.put("gstTurnover" to words("above5"), "gstPeriod" to words("month")) else sw.put("gstTurnover" to words("upto5"))
                    sheet = ""
                }
                "ret" -> ChoiceSheet(stringResource(R.string.set_ret), listOf(stringResource(R.string.set_ret_m), stringResource(R.string.set_ret_q)), if (sw.text(d, "gstPeriod") == "quarter") 1 else 0, { sheet = "" }) {
                    sw.put("gstPeriod" to words(if (it == 1) "quarter" else "month")); sheet = ""
                }
                "tcs" -> ChoiceSheet(stringResource(R.string.set_tcs_rate), tcsList.map { it.name }, tcsList.indexOfFirst { it.id == sw.text(d, "tcsRate") }.coerceAtLeast(0), { sheet = "" }) {
                    sw.put("tcsRate" to words(tcsList[it].id)); sheet = ""
                }
                "add" -> AddRate(api, if (kind == 0) "GST" else "TCS", taxes, { sheet = "" }) { taxesNow = it; sheet = "" }
            }
            gone?.let { t ->
                BackHandler { gone = null }
                Dim({ gone = null }, centre = true) {
                    ConfirmBox(stringResource(R.string.set_tx_del_q, t.name), stringResource(R.string.set_tx_del_t), stringResource(R.string.keep), stringResource(R.string.set_tx_del_do), { gone = null }, {
                        gone = null
                        g.run {
                            val left = api.removeTax(t.id).taxes
                            taxesNow = left
                            // the default rate went: the one now shown is saved, or bills would add no TCS
                            if (t.id == sw.text(d, "tcsRate")) left.firstOrNull { it.kind == "TCS" }?.let { sw.put("tcsRate" to words(it.id)) }
                            say(ctx, ctx.getString(R.string.set_tx_deleted, t.name))
                        }
                    })
                }
            }
        }
    }
}

/** A rate, how it is split, and how many items carry it; one that is used can't be deleted. */
@Composable
private fun RateRow(t: TaxRate, onDelete: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 12.dp, end = if (t.used > 0) 12.dp else 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            T(t.name, weight = FontWeight.SemiBold)
            val r = t.rate.toBigDecimalOrNull()?.let(SettingsMaths::pct) ?: t.rate
            T(if (t.kind == "GST") stringResource(R.string.set_tx_split, SettingsMaths.half(t.rate), r) else stringResource(R.string.set_tx_tcs), size = 12.sp, colour = Colours.Text3, numbers = true)
            if (t.used > 0) T(stringResource(R.string.set_tx_used, t.used), size = 12.sp, colour = Colours.Text3, numbers = true)
        }
        if (t.isOld) Badge(stringResource(R.string.set_tx_old), BadgeKind.Grey)
        if (t.used == 0) IconTap(Icons.Trash, stringResource(R.string.set_tx_del, t.name), onDelete, tint = Colours.Red)
    }

@Composable
private fun AddRate(api: Api, kind: String, have: List<TaxRate>, onClose: () -> Unit, onAdded: (List<TaxRate>) -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var name by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var badRate by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val r = SettingsMaths.taxRate(rate)
    /** left empty: "GST 3%" */
    val usual = "$kind ${r ?: "3"}%"
    fun save() {
        badRate = r == null
        if (r == null) return
        val n = name.trim().ifEmpty { usual }
        if (have.any { it.kind == kind && it.name.equals(n, ignoreCase = true) }) { err = ctx.getString(R.string.set_e_tax_same, n); return }
        g.run { try { onAdded(api.addTax(kind, n, r).taxes); say(ctx, ctx.getString(R.string.set_tx_added, n)) } catch (e: ApiError) { err = why(ctx, e) } }
    }
    FormSheet(stringResource(R.string.set_tx_title, kind), stringResource(R.string.set_tx_do), onClose, ::save, g.busy) {
        Field(stringResource(R.string.set_tx_rate) + " (%)", rate, { rate = it.take(6); badRate = false; err = null }, placeholder = "3", keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), error = if (badRate) stringResource(R.string.set_e_rate) else null)
        Field(stringResource(R.string.set_tx_name), name, { name = it.take(60); err = null }, placeholder = usual, keyboard = KeyboardOptions(imeAction = ImeAction.Done), error = err)
    }
}
