package billingo.app.ui.settings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Seg2
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.IconTap
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.SwitchRow
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.print.InvoicePdf
import billingo.app.ui.print.Opts
import billingo.app.ui.print.PrintEdits
import billingo.app.ui.print.PrintOpts
import billingo.app.ui.print.argbOf
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.team.Hint
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/* Print And Invoice (step 8.10, part 3; design 7.4i): the choices of the web's Settings › Print & invoice. The preview is PrintPreview.kt. */

/** The print choices on this page: a change shows at once and is saved in the order tapped; a refused one goes back. */
internal class PrintChoices(start: JsonObject, private val api: Api, private val ctx: Context, private val keep: (suspend () -> Unit) -> Unit) {
    private var saved = start
    private val order = Mutex()
    var now by mutableStateOf(start)
        private set
    val o: PrintOpts get() = PrintOpts.from(now)

    fun set(vararg to: Pair<String, JsonElement>) {
        now = JsonObject(now + to)
        keep {
            order.withLock {
                // several quick taps go as one: the first save carries them all
                val want = now
                if (want != saved) try { api.saveSettings(buildJsonObject { put("print", want) }); saved = want } catch (e: ApiError) { now = saved; say(ctx, why(ctx, e)) }
            }
        }
    }
    fun set(key: String, v: Boolean) = set(key to JsonPrimitive(v))
    fun set(key: String, v: String) = set(key to JsonPrimitive(v))
}

private enum class PrintPage { Main, Parts, Columns, Names, Preview }

/** A sheet of this page: a list to choose from, or a text to type. */
private sealed interface Pick {
    data class Of(val title: Int, val key: String, val list: List<Pair<String, String>>, val now: String) : Pick
    data class Write(val title: Int, val hint: Int?, val key: String, val now: String, val usual: String, val max: Int, val lines: Int = 1) : Pick
}

@Composable
fun PrintScreen(api: Api, features: List<String>, itemOptions: JsonObject?, keep: (suspend () -> Unit) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = load { api.settings() }
    val c = remember(s.data) { s.data?.let { PrintChoices(it.data["print"] as? JsonObject ?: JsonObject(emptyMap()), api, ctx.applicationContext, keep) } }
    var page by rememberSaveable { mutableStateOf(PrintPage.Main) }
    // the main page keeps its place while another one is open
    val places = rememberSaveableStateHolder()
    if (c == null) { Frame(stringResource(R.string.set_print), onBack = onBack) { Waiting(s) }; return }
    val back = { page = PrintPage.Main }
    if (page != PrintPage.Main) BackHandler(onBack = back)
    places.SaveableStateProvider(page.name) {
        when (page) {
            PrintPage.Main -> Main(c, features, onBack) { page = it }
            PrintPage.Parts -> Parts(c, back)
            PrintPage.Columns -> Columns(c, features, back)
            PrintPage.Names -> Names(c, back)
            PrintPage.Preview -> PrintPreview(api, c.o, features, itemOptions, s.data?.gstEnabled == true, back)
        }
    }
}

private fun sizes(ctx: Context, vararg keys: String) = keys.map {
    it to ctx.getString(when (it) { "s" -> R.string.set_pr_small; "m" -> R.string.set_pr_medium; "l" -> R.string.set_pr_large; else -> R.string.set_pr_xl })
}

@Composable
private fun Main(c: PrintChoices, features: List<String>, onBack: () -> Unit, go: (PrintPage) -> Unit) {
    val ctx = LocalContext.current
    val o = c.o
    var pick by remember { mutableStateOf<Pick?>(null) }

    @Composable
    fun choose(title: Int, key: String, now: String, list: List<Pair<String, String>>) =
        ChoiceField(stringResource(title), list.firstOrNull { it.first == now }?.second.orEmpty()) { pick = Pick.Of(title, key, list, now) }
    @Composable
    fun write(title: Int, key: String, now: String, usual: String = "", hint: Int? = null, max: Int = 80, lines: Int = 1) =
        ChoiceField(stringResource(title), now.lineSequence().firstOrNull().orEmpty().ifBlank { stringResource(R.string.set_none) }) { pick = Pick.Write(title, hint, key, now, usual, max, lines) }

    Box {
        Frame(stringResource(R.string.set_print), onBack = onBack, foot = { Btn(stringResource(R.string.set_pr_see), { go(PrintPage.Preview) }, Modifier.weight(1f), Kind.Blue, Icons.Eye) }) {
            Body(foot = true) {
                SectionTitle(stringResource(R.string.set_pr_layout))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("classic" to R.string.set_pr_classic, "simple" to R.string.set_pr_simple, "tally" to R.string.set_pr_tally).forEach { (k, n) ->
                        LayoutCard(k, stringResource(n), o.theme == k, Modifier.weight(1f)) { c.set("theme", k) }
                    }
                }
                Hint(stringResource(when (o.theme) { "simple" -> R.string.set_pr_simple_t; "tally" -> R.string.set_pr_tally_t; else -> R.string.set_pr_classic_t }))
                SectionTitle(stringResource(R.string.set_pr_colour))
                PrintEdits.COLOURS.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { (n, hex) -> InkCard(hex, stringResource(inkWord(n)), o.color.equals(hex, true), Modifier.weight(1f)) { c.set("color", hex) } } }
                }
                SectionTitle(stringResource(R.string.set_pr_paper))
                Seg2("A4" to null, "A5" to null, if (o.paper == "A5") 1 else 0) { c.set("paper", if (it == 1) "A5" else "A4") }
                Seg2(stringResource(R.string.set_pr_portrait) to null, stringResource(R.string.set_pr_landscape) to null, if (o.landscape) 1 else 0) { c.set("landscape", it == 1) }
                Hint(stringResource(R.string.set_pr_paper_t))

                SectionTitle(stringResource(R.string.set_pr_header))
                BoxCol(gap = 0) {
                    SwitchRow(stringResource(R.string.set_pr_name), o.showName) { c.set("showName", it) }
                    SwitchRow(stringResource(R.string.set_pr_addr), o.showAddr) { c.set("showAddr", it) }
                    SwitchRow(stringResource(R.string.pf_phone), o.showPhone) { c.set("showPhone", it) }
                    SwitchRow(stringResource(R.string.email), o.showEmail) { c.set("showEmail", it) }
                }
                Hint(stringResource(R.string.set_pr_gstin_t))
                choose(R.string.set_pr_name_size, "nameSize", o.nameSize, sizes(ctx, "s", "m", "l", "xl"))
                choose(R.string.set_pr_text_size, "textSize", o.textSize, sizes(ctx, "s", "m", "l"))
                write(R.string.set_pr_firm, "firm", o.firm, "ABC Enterprises", R.string.set_pr_firm_t, 120)

                SectionTitle(stringResource(R.string.set_pr_page))
                Grp {
                    Go(Icons.Bill, stringResource(R.string.set_pr_parts)) { go(PrintPage.Parts) }
                    Line()
                    Go(Icons.Menu, stringResource(R.string.set_pr_cols), shownCols(o, features).count { o.cols[it.key]?.on == true }.toString()) { go(PrintPage.Columns) }
                    Line()
                    Go(Icons.Edit, stringResource(R.string.set_pr_names)) { go(PrintPage.Names) }
                }

                SectionTitle(stringResource(R.string.set_pr_totals))
                BoxCol(gap = 0) {
                    Opt(stringResource(R.string.set_pr_amts), stringResource(R.string.set_pr_amts_t), "amts" !in o.hide) { c.set(PrintEdits.show(o, "amts", it)) }
                    Opt(stringResource(R.string.set_pr_words), null, PrintEdits.inWords(o)) { c.set(*PrintEdits.setInWords(o, it)) }
                    Opt(stringResource(R.string.set_pr_received), null, o.received) { c.set("received", it) }
                    Opt(stringResource(R.string.set_pr_balance), null, o.balance) { c.set("balance", it) }
                    Opt(stringResource(R.string.set_pr_pbal), stringResource(R.string.set_pr_pbal_t), o.partyBal) { c.set("partyBal", it) }
                    Opt(stringResource(R.string.set_pr_mode), null, o.payMode) { c.set("payMode", it) }
                    Opt(stringResource(R.string.set_pr_tax), stringResource(R.string.set_pr_tax_t), o.taxTable) { c.set("taxTable", it) }
                    Opt(stringResource(R.string.set_pr_qty), null, o.totalQty) { c.set("totalQty", it) }
                    Opt(stringResource(R.string.set_pr_saved), stringResource(R.string.set_pr_saved_t), o.saved) { c.set("saved", it) }
                    Opt(stringResource(R.string.set_pr_commas), stringResource(R.string.set_pr_commas_t), o.grouping) { c.set("grouping", it) }
                }

                SectionTitle(stringResource(R.string.set_pr_footer))
                write(R.string.set_pr_terms, "terms", o.terms, stringResource(R.string.set_pr_terms_ph), null, 1000, lines = 4)
                if (o.theme == "tally") write(R.string.set_pr_decl, "declaration", o.declaration, "", R.string.set_pr_decl_t, 1000, lines = 4)
                write(R.string.set_pr_sign, "sign", o.sign, "Authorized Signatory")
                BoxCol(gap = 0) { Opt(stringResource(R.string.set_pr_desc), stringResource(R.string.set_pr_desc_t), o.description) { c.set("description", it) } }

                SectionTitle(stringResource(R.string.set_pr_copies))
                BoxCol(gap = 0) {
                    listOf(R.string.set_pr_orig, R.string.set_pr_dup, R.string.set_pr_trip).forEachIndexed { i, n ->
                        val k = PrintEdits.COPIES[i]
                        SwitchRow(stringResource(n), o.copies[k] == true) { c.set(PrintEdits.copy(o, k, it)) }
                    }
                }
                Hint(stringResource(if (o.copies.values.none { it }) R.string.set_pr_copies_none else R.string.set_pr_copies_t))

                val stmt = (c.now["stmt"] as? JsonPrimitive)?.contentOrNull
                SectionTitle(stringResource(R.string.set_pr_stmt))
                Seg2("BillinGo" to null, stringResource(R.string.set_pr_acct) to null, if (stmt == "accounting") 1 else 0) { c.set("stmt", if (it == 1) "accounting" else "app") }
                Hint(stringResource(R.string.set_pr_stmt_t))
            }
        }
        val close = { pick = null }
        if (pick != null) BackHandler(onBack = close)
        when (val p = pick) {
            null -> {}
            is Pick.Of -> ChoiceSheet(stringResource(p.title), p.list.map { it.second }, p.list.indexOfFirst { it.first == p.now }, close) { close(); c.set(p.key, p.list[it].first) }
            is Pick.Write -> WordSheet(stringResource(p.title), p.hint?.let { stringResource(it) }, p.now, p.usual, false, close, p.max, p.lines) { close(); c.set(p.key, it) }
        }
    }
}

/** A small drawing of a layout with its name (.lay). */
@Composable
private fun LayoutCard(key: String, name: String, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(Size.Radius)
    Column(
        modifier.background(if (on) Colours.LightBlue else Colours.Card, shape).border(1.dp, if (on) Colours.Blue else Colours.Border, shape)
            .clickable(role = Role.RadioButton, onClick = onTap).semantics { selected = on }.padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val small = RoundedCornerShape(4.dp)
        val edge = if (key == "simple") Colours.Border else Colours.Text3
        Column(Modifier.width(44.dp).height(56.dp).background(Colours.Card, small).border(1.dp, edge, small).padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val head = if (key == "simple") Colours.Navy else Colours.Blue
            @Composable
            fun bar(m: Modifier, h: Int, strong: Boolean = false) = Box(m.height(h.dp).background(if (strong) head else Colours.Selected, RoundedCornerShape(2.dp)))
            if (key == "tally") {
                // Tally: boxes side by side, then the table
                repeat(2) { r -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { bar(Modifier.weight(1f), 9, r == 0); bar(Modifier.weight(1f), 9) } }
                bar(Modifier.fillMaxWidth(), 14)
            } else {
                bar(Modifier.fillMaxWidth(), 9, true)
                repeat(3) { bar(Modifier.fillMaxWidth(), 6) }
            }
        }
        T(name, size = 12.sp, weight = FontWeight.SemiBold, colour = if (on) Colours.Blue else Colours.Text2, align = TextAlign.Center)
    }
}

private fun inkWord(name: String) = when (name) {
    "Grey" -> R.string.set_pr_grey; "Ink" -> R.string.set_pr_ink; "Blue" -> R.string.set_pr_blue; "Green" -> R.string.set_pr_green; "Maroon" -> R.string.set_pr_maroon; else -> R.string.set_pr_purple
}

/** A colour of the printed lines (.colb): the dot is the ink on the paper, so it is drawn like the paper is. */
@Composable
private fun InkCard(hex: String, name: String, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(Size.RadiusSmall)
    Column(
        modifier.heightIn(min = Size.Tap).background(if (on) Colours.LightBlue else Colours.Card, shape).border(1.dp, if (on) Colours.Blue else Colours.Border, shape)
            .clickable(role = Role.RadioButton, onClick = onTap).semantics { selected = on }.padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val ink = remember(hex) { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = argbOf(hex) } }
        Canvas(Modifier.size(22.dp)) { drawIntoCanvas { it.nativeCanvas.drawCircle(size.width / 2, size.height / 2, size.width / 2, ink) } }
        T(name, size = 12.sp, weight = FontWeight.SemiBold, colour = if (on) Colours.Blue else Colours.Text2, align = TextAlign.Center)
    }
}

/* ───────── Page Parts ───────── */

private val PART = mapOf(
    "title" to (R.string.set_pp_title to R.string.set_pp_title_t), "biz" to (R.string.set_pp_biz to R.string.set_pp_biz_t), "bill" to (R.string.set_pp_bill to R.string.set_pp_bill_t),
    "bank" to (R.string.set_pp_bank to R.string.set_pp_bank_t), "terms" to (R.string.set_pr_terms to R.string.set_pp_terms_t), "sign" to (R.string.set_pp_sign to R.string.set_pp_sign_t),
)

@Composable
private fun Parts(c: PrintChoices, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val o = c.o
    var pick by remember { mutableStateOf<Pick?>(null) }
    val areas = listOf("auto" to stringResource(R.string.set_pp_auto), "fill" to stringResource(R.string.set_pp_fill), "min" to stringResource(R.string.set_pp_min))
    val margins = listOf("narrow" to stringResource(R.string.set_pp_narrow), "normal" to stringResource(R.string.set_pp_normal), "wide" to stringResource(R.string.set_pp_wide))
    @Composable
    fun blocks(list: String, of: List<String>) = Grp {
        of.forEachIndexed { i, k ->
            if (i > 0) Line()
            val (n, t) = PART.getValue(k)
            val name = stringResource(n)
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp)) {
                Opt(name, stringResource(t), k !in o.hide) { c.set(PrintEdits.show(o, k, it)) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (i > 0) IconTap(Icons.Up, stringResource(R.string.set_pp_up, name), { c.set(PrintEdits.move(o, list, i, -1)) })
                    if (i < of.size - 1) IconTap(Icons.Down, stringResource(R.string.set_pp_down, name), { c.set(PrintEdits.move(o, list, i, 1)) })
                }
            }
        }
    }
    Box {
        Frame(stringResource(R.string.set_pr_parts), onBack = onBack) {
            Body {
                Hint(stringResource(R.string.set_pp_t))
                SectionTitle(stringResource(R.string.set_pp_top))
                blocks("top", o.top)
                SectionTitle(stringResource(R.string.set_pp_bottom))
                blocks("bot", o.bot)
                SectionTitle(stringResource(R.string.set_pp_room))
                ChoiceField(stringResource(R.string.set_pp_area), areas.first { it.first == o.area }.second) { pick = Pick.Of(R.string.set_pp_area, "area", areas, o.area) }
                Hint(stringResource(when (o.area) { "auto" -> R.string.set_pp_auto_t; "min" -> R.string.set_pp_min_t; else -> R.string.set_pp_fill_t }))
                if (o.area == "min") ChoiceField(stringResource(R.string.set_pp_min), o.minRows) {
                    val rows = ((5..40 step 5).toList() + listOfNotNull(o.minRows.toIntOrNull()?.takeIf { it in 1..40 })).distinct().sorted().map { it.toString() to it.toString() }
                    pick = Pick.Of(R.string.set_pp_min, "minRows", rows, o.minRows)
                }
                ChoiceField(stringResource(R.string.set_pp_margin), margins.first { it.first == o.margin }.second) { pick = Pick.Of(R.string.set_pp_margin, "margin", margins, o.margin) }
                LinkButton(stringResource(R.string.set_pp_reset), { c.set(*PrintEdits.reset()); say(ctx, ctx.getString(R.string.set_pp_reset_done)) })
                Hint(stringResource(R.string.set_pp_reset_t))
            }
        }
        val close = { pick = null }
        (pick as? Pick.Of)?.let { p ->
            BackHandler(onBack = close)
            ChoiceSheet(stringResource(p.title), p.list.map { it.second }, p.list.indexOfFirst { it.first == p.now }, close) { close(); c.set(p.key, p.list[it].first) }
        }
    }
}

/* ───────── Item Columns ───────── */

/** The columns the shop can print: not those of boxes turned off in Item Settings. */
private fun shownCols(o: PrintOpts, features: List<String>) = InvoicePdf.hiddenCols(features).let { off -> Opts.COLDEF.filter { it.key !in off && it.key in o.cols } }

private fun colWord(key: String) = when (key) {
    "sl" -> R.string.set_pc_sl; "name" -> R.string.set_pc_name; "code" -> R.string.set_pc_code; "hsn" -> R.string.set_pc_hsn; "brand" -> R.string.set_f_brand; "series" -> R.string.set_f_series
    "cat" -> R.string.set_f_category; "grp" -> R.string.set_pc_grp; "mrp" -> R.string.set_pc_mrp; "list" -> R.string.set_pc_list; "whole" -> R.string.set_pc_whole; "qty" -> R.string.set_pc_qty
    "unit" -> R.string.set_pc_unit; "price" -> R.string.set_pc_price; "discAmt" -> R.string.set_pc_disc; "discPct" -> R.string.set_pc_disc_pct; "txPrice" -> R.string.set_pc_tx_price
    "taxAmt" -> R.string.set_pc_tax_amt; "taxPct" -> R.string.set_pc_tax_pct; "taxable" -> R.string.set_pc_taxable; "rate" -> R.string.set_pc_rate; else -> R.string.set_pc_amount
}

@Composable
private fun Columns(c: PrintChoices, features: List<String>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val o = c.o
    var edit by remember { mutableStateOf<Opts.ColDef?>(null) }
    val all = shownCols(o, features)
    fun save(key: String, v: billingo.app.ui.print.Col) = c.set(PrintEdits.cols(o.cols + (key to v)))
    @Composable
    fun group(title: Int, keys: List<Opts.ColDef>) {
        SectionTitle(stringResource(title))
        Grp {
            keys.forEachIndexed { i, x ->
                if (i > 0) Line()
                val v = o.cols.getValue(x.key)
                val name = stringResource(colWord(x.key))
                val pencil: @Composable () -> Unit = { IconTap(Icons.Edit, stringResource(R.string.set_pc_edit, name), { edit = x }) }
                Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.Center) {
                    // a column that always prints has no switch; its pencil keeps the place of the others
                    if (x.lock) Row(verticalAlignment = Alignment.CenterVertically) { T(name, Modifier.weight(1f)); pencil(); Box(Modifier.width(46.dp)) }
                    else SwitchRow(name, v.on, if (v.on) pencil else null) { save(x.key, v.copy(on = it)) }
                    val note = listOfNotNull(if (x.lock) stringResource(R.string.set_pc_always) else null, if (v.on && v.label != x.label) stringResource(R.string.set_pc_as, v.label) else null)
                    if (note.isNotEmpty()) Box(Modifier.padding(bottom = 4.dp)) { Hint(note.joinToString(" · ")) }
                }
            }
        }
    }
    Box {
        Frame(stringResource(R.string.set_pr_cols), onBack = onBack) {
            Body {
                Hint(stringResource(R.string.set_pc_t))
                val first = listOf("sl", "name", "code", "hsn")
                val more = listOf("brand", "series", "cat", "grp", "mrp", "list", "whole")
                group(R.string.set_pc_g_item, all.filter { it.key in first })
                group(R.string.set_pc_g_more, all.filter { it.key in more })
                group(R.string.set_pc_g_amt, all.filter { it.key !in first && it.key !in more })
                LinkButton(stringResource(R.string.set_pc_reset), { c.set(PrintEdits.cols(PrintOpts().cols)); say(ctx, ctx.getString(R.string.set_pc_reset_done)) })
            }
        }
        edit?.let { x ->
            BackHandler { edit = null }
            // an empty heading goes back to the usual one
            WordSheet(stringResource(R.string.set_pc_edit, stringResource(colWord(x.key))), stringResource(R.string.set_pc_edit_t), o.cols.getValue(x.key).label, x.label, false, { edit = null }, 40) {
                edit = null; save(x.key, o.cols.getValue(x.key).copy(label = it.ifEmpty { x.label }))
            }
        }
    }
}

/* ───────── Document Names ───────── */

/** key, the document in the app's words, and what prints when nothing is typed (as the web lists them) */
private val DOCS = listOf(
    Triple("sale", R.string.t_sale_bill, "Tax Invoice"), Triple("purchase", R.string.t_purchase_bill, "Purchase Bill"), Triple("payIn", R.string.t_payment_in, "Payment Receipt"), Triple("payOut", R.string.t_payment_out, "Payment Out"),
    Triple("expense", R.string.t_expense, "Expense"), Triple("po", R.string.t_purchase_order, "Purchase Order"), Triple("estimate", R.string.t_quotation, "Quotation"), Triple("challan", R.string.t_challan, "Delivery Challan"),
    Triple("credit", R.string.t_credit_note, "Credit Note"), Triple("debit", R.string.t_debit_note, "Debit Note"),
)

@Composable
private fun Names(c: PrintChoices, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val typed = remember { mutableStateMapOf<String, String>().apply { putAll(c.o.names) } }
    var bos by remember { mutableStateOf(c.o.bos) }
    fun save() {
        c.set("names" to JsonObject(typed.mapValues { JsonPrimitive(it.value.trim()) }), "bos" to JsonPrimitive(bos))
        say(ctx, ctx.getString(R.string.set_it_saved)); onBack()
    }
    Frame(stringResource(R.string.set_pr_names), onBack = onBack, foot = { Btn(stringResource(R.string.pf_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check) }) {
        Body(foot = true) {
            Hint(stringResource(R.string.set_pn_t))
            DOCS.forEachIndexed { i, (k, n, usual) ->
                Field(stringResource(n), typed[k].orEmpty(), { typed[k] = it.take(60) }, placeholder = usual, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = if (i == DOCS.size - 1) ImeAction.Done else ImeAction.Next))
                if (i == 0) BoxCol(gap = 0) { Opt(stringResource(R.string.set_pn_bos), stringResource(R.string.set_pn_bos_t), bos) { bos = it } }
            }
        }
    }
}
