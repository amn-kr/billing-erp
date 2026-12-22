package billingo.app.ui.salesman

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.ItemFull
import billingo.app.ui.docs.DocMaths
import billingo.app.ui.docs.PasscodeSheet
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.load
import billingo.app.ui.sale.SaleMaths
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import billingo.app.ui.theme.LocalFont
import java.math.BigDecimal

/*
 * At the shop: the order and the payment, each opened from the customer's page and back there once
 * it is saved on the server, and why there was none.
 */

/** The unit an item is counted in on an order; a pack is chosen in the quantity sheet. */
internal fun unitOf(d: SmSession.Data, i: ItemFull): String = i.unit.ifBlank { SaleMaths.units(d.shop, i).firstOrNull().orEmpty() }

/** What the quantity sheet is open for: an item, and the order's line when it has one. */
private data class Qty(val itemId: String, val at: Int?)

/* ───────── the order ───────── */

@Composable
internal fun OrderPad(s: SmSession, d: SmSession.Data) {
    val ctx = LocalContext.current
    // a page on its way out keeps what it showed
    var kept by remember { mutableStateOf(s.cart) }
    if (s.cart != null) kept = s.cart
    val c = kept ?: return
    val p = d.byId[c.partyId]
    var q by rememberSaveable { mutableStateOf("") }
    var qty by remember { mutableStateOf<Qty?>(null) }
    var list by rememberSaveable { mutableStateOf(false) }
    var leave by rememberSaveable { mutableStateOf(false) }
    var pass by remember { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    val changing = c.editId != null

    LaunchedEffect(s.scanned) { s.scanned?.let { id -> qty = Qty(id, c.lines.indexOfFirst { it.itemId == id }.takeIf { it >= 0 }); s.scanned = null } }

    fun back() { if (c.lines.isNotEmpty() && c.changed) leave = true else s.back() }
    fun save(code: String?) = s.saveOrder(code, { e: ApiError ->
        if (e.code == Api.PASSCODE) { passErr = if (code == null) null else e.message; if (code != null) tries++; pass = true } else { pass = false; say(ctx, if (e.code == SmSession.SAVED_BEFORE) ctx.getString(R.string.sm_saved_before) else why(ctx, e)) }
    }) { no -> pass = false; say(ctx, ctx.getString(if (changing) R.string.sm_order_changed else R.string.sm_order_saved, no)) }

    androidx.activity.compose.BackHandler(enabled = s.pages.last() == SmPage.Pad && c.lines.isNotEmpty() && c.changed && !imeOpen()) { leave = true }

    val before = remember(d, c.partyId, c.editId) { SmMaths.before(d.orders, c.partyId, c.editId).mapNotNull { SaleMaths.item(d.shop, it) } }
    val rest = remember(d, before) { val b = before.mapTo(HashSet()) { it.id }; d.shop.items.filter { it.id !in b } }
    val found = remember(d, q, before, rest) { if (q.isBlank()) emptyList() else (before + rest).filter { matches(it, q) } }

    Box(Modifier.fillMaxSize()) {
        Frame(s, {
            CustomerTop(p?.name.orEmpty(), if (c.editNo.isNotEmpty()) stringResource(R.string.sm_order_no, c.editNo) else stopLine(d, c.partyId), ::back, { dial(ctx, p?.phone.orEmpty()) })
        }, foot = {
            val n = c.lines.size
            val shape = RoundedCornerShape(20.dp)
            Row(
                Modifier.fillMaxWidth().lift(shape, 10.dp).clip(shape).then(if (look.navy) Modifier.background(see(Colours.OnColour, 0.14f)).border(1.dp, see(Colours.OnColour, 0.2f), shape) else Modifier.navyShine()).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, enabled = n > 0) { list = true }, verticalArrangement = Arrangement.Center) {
                    W(if (n == 0) stringResource(R.string.sm_no_items_yet) else itemsWord(n), size = 12.sp, colour = Colours.Selected, oneLine = true)
                    Fit(rs(SmMaths.orderTotal(c.lines)), size = 20f, weight = FontWeight.Bold, colour = Colours.OnColour)
                }
                Island { WhiteGo(stringResource(if (changing) R.string.sm_save_changes else R.string.sm_save_order), n > 0, s.busy) { save(null) } }
            }
            if (n > 0) Skip(stringResource(R.string.sm_see_items)) { list = true }
        }) {
            Listing(s, gap = 9.dp) {
                item(key = "q") { Search(q, stringResource(R.string.sm_search_item), { q = it }, onScan = { s.open(SmPage.Scan) }) }
                if (q.isBlank()) {
                    if (before.isNotEmpty()) { item(key = "b") { Sec(stringResource(R.string.sm_before)) }; items(before.size, key = { "b" + before[it].id }) { PadItem(s, d, c, before[it]) { x -> qty = x } } }
                    if (rest.isNotEmpty()) { item(key = "r") { Sec(stringResource(if (before.isEmpty()) R.string.sm_all_items else R.string.sm_more_items)) }; items(rest.size, key = { "r" + rest[it].id }) { PadItem(s, d, c, rest[it]) { x -> qty = x } } }
                    if (d.shop.items.isEmpty()) item { Nothing(stringResource(R.string.sm_no_items), stringResource(R.string.sm_no_items_text)) }
                } else {
                    items(found.size, key = { "f" + found[it].id }) { PadItem(s, d, c, found[it]) { x -> qty = x } }
                    if (found.isEmpty()) item { Nothing(stringResource(R.string.sm_not_found), stringResource(R.string.sm_not_found_text)) }
                }
            }
        }
        Pop(list) {
            SmSheet({ list = false }) {
                SheetTitle(stringResource(R.string.sm_order_items))
                Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
                    c.lines.forEachIndexed { i, l ->
                        val it = SaleMaths.item(d.shop, l.itemId)
                        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { qty = Qty(l.itemId, i) }.padding(vertical = 11.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { W(l.name, Modifier.weight(1f), weight = FontWeight.SemiBold, oneLine = true); Amt(rs(SmMaths.amount(l))) }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                W("${qtyText(l.qty)} ${l.unit} × ${rs(l.rate)}", Modifier.weight(1f), size = 12.sp, colour = look.s)
                                val pk = SmMaths.pieces(it, l.unit)
                                if (it != null && pk > BigDecimal.ONE) W("1 ${l.unit} = ${qtyText(pk)} ${it.unit}", size = 12.sp, colour = look.s, oneLine = true)
                            }
                        }
                        Line()
                    }
                    Pair2(stringResource(R.string.sm_total_gst), rs(SmMaths.orderTotal(c.lines)), bold = true, size = 18f)
                }
                Write(c.note, { v -> s.cart = s.cart?.copy(note = v.take(200)) }, stringResource(R.string.sm_note_hint))
                SmBtn(stringResource(R.string.sm_ok), { list = false }, Modifier.fillMaxWidth(), icon = Icons.Check, big = true)
            }
        }
        PopFor(qty) { x -> QtySheet(s, d, c, x) { qty = null; if (s.cart?.lines.isNullOrEmpty()) list = false } }
        Pop(leave) {
            SmSheet({ leave = false }) {
                SheetTitle(stringResource(if (c.editId == null) R.string.sm_leave_q else R.string.sm_leave_change_q), stringResource(if (c.editId == null) R.string.sm_leave_text else R.string.sm_leave_change_text))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    SmBtn(stringResource(R.string.sm_leave), { leave = false; s.back() }, Modifier.weight(1f), Bk.Red, big = true)
                    SmBtn(stringResource(R.string.sm_stay), { leave = false }, Modifier.weight(1f), big = true)
                }
            }
        }
        Pop(pass) { PasscodeSheet(stringResource(R.string.sm_order_no, c.editNo), stringResource(R.string.sm_passcode_text), passErr, tries, s.busy, { pass = false; passErr = null }) { save(it) } }
    }
}

/** The words of a search, in any order, in an item's name, code, brand or category. */
internal fun matches(i: ItemFull, q: String): Boolean {
    val text = "${i.name} ${i.code} ${i.brand} ${i.series} ${i.category}".lowercase()
    return q.trim().lowercase().split(' ').all { it in text }
}

@Composable internal fun itemsWord(n: Int) = if (n == 1) stringResource(R.string.sm_item_1) else stringResource(R.string.sm_items_n, n)

/** The white button at the end of the order's bar. */
@Composable
private fun WhiteGo(text: String, on: Boolean, busy: Boolean, onClick: () -> Unit) = Row(
    Modifier.heightIn(min = 48.dp).widthIn(max = if (wide() < 375) 160.dp else 220.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Colours.OnColour else see(Colours.OnColour, 0.5f))
        .clickable(role = Role.Button, enabled = on && !busy, onClick = onClick).padding(start = 14.dp, end = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (busy) billingo.app.ui.parts.Spinner(Colours.Blue)
    Fit(text, Modifier.weight(1f, fill = false), weight = FontWeight.Bold, colour = Colours.Blue)
    Ic(Icons.Check, 18.dp, Colours.Blue)
}

/** An item: Add, or less / how many / more once it is on the order. */
@Composable
private fun PadItem(s: SmSession, d: SmSession.Data, c: SmSession.Cart, i: ItemFull, onQty: (Qty) -> Unit) {
    val at = c.lines.indexOfFirst { it.itemId == i.id }
    val line = c.lines.getOrNull(at)
    val unit = unitOf(d, i)
    if (line == null) PadRow(s, d, i, null, SaleMaths.priceFor(d.shop, i, d.byId[c.partyId], unit), unit, Modifier.surface(), onQty)
    else Island {
        val shape = RoundedCornerShape(18.dp)
        PadRow(s, d, i, line, line.rate, line.unit, Modifier.shadow(6.dp, shape, ambientColor = see(Colours.Blue, 0.3f), spotColor = see(Colours.Blue, 0.35f)).clip(shape).background(Colours.Card).border(2.dp, Colours.Blue, shape), onQty)
    }
}

@Composable
private fun PadRow(s: SmSession, d: SmSession.Data, i: ItemFull, line: SmMaths.Line?, rate: BigDecimal, unit: String, modifier: Modifier, onQty: (Qty) -> Unit) {
    val w = wide()
    val at = s.cart?.lines?.indexOfFirst { it.itemId == i.id }?.takeIf { it >= 0 }
    Row(Modifier.fillMaxWidth().then(modifier).padding(start = if (line != null && w < 356) 12.dp else 8.dp, end = 9.dp, top = 7.dp, bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(if (w < 400) 8.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 50.dp).clickable(role = Role.Button) { onQty(Qty(i.id, at)) }, horizontalArrangement = Arrangement.spacedBy(if (w < 400) 8.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (line == null || w >= 356) ItemTile()
            Column(Modifier.weight(1f)) {
                W(i.name, weight = FontWeight.SemiBold, oneLine = true)
                if (line != null) W(rs(SmMaths.amount(line)), size = 12.5.sp, weight = FontWeight.SemiBold, colour = look.acc, oneLine = true)
                else W(rs(rate) + (if (unit.isBlank()) "" else " " + stringResource(R.string.sm_per, unit)), size = 12.5.sp, colour = look.s, oneLine = true)
                if (line == null) StockWord(i)
            }
        }
        if (line == null) Row(
            Modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(look.soft).clickable(role = Role.Button) { s.put(i.id, unit, BigDecimal.ONE) }.padding(start = 10.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) { Ic(Icons.Plus, 16.dp, look.acc); W(stringResource(R.string.sm_add), size = 14.sp, weight = FontWeight.SemiBold, colour = look.acc, oneLine = true) }
        else Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Colours.LightBlue), verticalAlignment = Alignment.CenterVertically) {
            Round("−", stringResource(R.string.sm_less), false) { s.put(i.id, line.unit, line.qty - BigDecimal.ONE, at) }
            Column(Modifier.widthIn(min = 44.dp, max = 66.dp).heightIn(min = 46.dp).clickable(role = Role.Button) { onQty(Qty(i.id, at)) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Fit(qtyText(line.qty), weight = FontWeight.Bold, colour = Colours.Text); Fit(line.unit, size = 11f, weight = FontWeight.Medium, colour = Colours.Text2)
            }
            Round("+", stringResource(R.string.sm_more_qty), true) { s.put(i.id, line.unit, line.qty + BigDecimal.ONE, at) }
        }
    }
}

/** "18 Left" or "Out Of Stock"; nothing while there is enough. */
@Composable
private fun StockWord(i: ItemFull) {
    if (i.kind != "goods") return
    val text = if (i.stock.signum() <= 0) stringResource(R.string.sm_out_of_stock) else if (i.level != "ok") stringResource(R.string.sm_left, qtyText(i.stock)) else return
    W(text, size = 12.sp, weight = FontWeight.Medium, colour = look.warn, oneLine = true)
}

@Composable
private fun Round(sign: String, label: String, solid: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(44.dp, 46.dp).clip(RoundedCornerShape(14.dp)).background(if (solid) Colours.Blue else Colours.LightBlue).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { W(sign, size = 21.sp, weight = FontWeight.Medium, colour = if (solid) Colours.OnColour else Colours.Blue) }

/** How many, in pieces or packs. */
@Composable
private fun QtySheet(s: SmSession, d: SmSession.Data, c: SmSession.Cart, x: Qty, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val i = SaleMaths.item(d.shop, x.itemId)
    val line = remember(x) { x.at?.let { c.lines.getOrNull(it) } }
    val base = i?.let { unitOf(d, it) }.orEmpty()
    // the item's own unit first, then its pack; a saved line's unit stays possible
    val units = remember(x) { (listOf(base) + (i?.let { SaleMaths.units(d.shop, it) }.orEmpty()) + listOfNotNull(line?.unit)).filter { it.isNotBlank() }.distinct() }
    var unit by remember(x) { mutableStateOf(line?.unit ?: base) }
    var text by remember(x) { mutableStateOf(TextFieldValue(line?.qty?.stripTrailingZeros()?.toPlainString() ?: "1").let { it.copy(selection = TextRange(it.text.length)) }) }
    val n = SmMaths.num(text.text)
    val rate = if (line != null && line.unit == unit) line.rate else s.rate(x.itemId, unit)
    fun set(v: BigDecimal) { val t = v.max(BigDecimal.ONE).stripTrailingZeros().toPlainString(); text = TextFieldValue(t, TextRange(t.length)) }
    SmSheet(onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val name = i?.name ?: line?.name.orEmpty()
            ItemTile()
            NameSub(name, rs(rate) + (if (unit.isBlank()) "" else " " + stringResource(R.string.sm_per, unit)) + (if (i != null && i.kind == "goods") " · " + stringResource(R.string.sm_stock_n, qtyText(i.stock)) else ""), 17.sp, FontWeight.Bold)
        }
        if (units.size > 1) Seg(units.map { u -> val pk = SmMaths.pieces(i, u); if (pk > BigDecimal.ONE) "$u (${qtyText(pk)} $base)" else u }, units.indexOf(unit)) { unit = units[it] }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Step("−", stringResource(R.string.sm_less)) { set(n - BigDecimal.ONE) }
            val word = stringResource(R.string.sm_quantity)
            BasicTextField(
                text,
                { v ->
                    val t = v.text.filter { it.isDigit() || it == '.' }
                    val clean = t.substringBefore('.').trimStart('0').take(6).let { w -> if ('.' in t) w.ifEmpty { "0" } + "." + t.substringAfter('.').filter(Char::isDigit).take(3) else w }
                    text = if (clean == v.text) v else TextFieldValue(clean, TextRange(clean.length))
                },
                Modifier.weight(1f).height(58.dp).border(1.dp, Colours.Border, RoundedCornerShape(17.dp)).semantics { contentDescription = word },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(Colours.Blue),
                textStyle = TextStyle(fontFamily = LocalFont.current, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Colours.Text, textAlign = TextAlign.Center),
                decorationBox = { field -> Box(contentAlignment = Alignment.Center) { field() } },
            )
            Step("+", stringResource(R.string.sm_more_qty)) { set(n + BigDecimal.ONE) }
        }
        val now = SmMaths.Line(x.itemId, "", unit, n, rate)
        Pair2(stringResource(R.string.sm_amount), rs(SmMaths.amount(now)), size = 20f)
        if (SmMaths.moreThanStock(i, now)) Note(Icons.Box, stringResource(R.string.sm_over_stock))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (line != null) SmBtn(stringResource(R.string.sm_remove), { s.put(x.itemId, line.unit, BigDecimal.ZERO, x.at); onClose() }, Modifier.weight(1f), Bk.Red, Icons.Trash, big = true)
            SmBtn(stringResource(R.string.sm_ok), { if (n.signum() <= 0) say(ctx, ctx.getString(R.string.sm_enter_qty)) else { s.put(x.itemId, unit, n, x.at); onClose() } }, Modifier.weight(1f), icon = Icons.Check, big = true)
        }
    }
}

@Composable
private fun Step(sign: String, label: String, onClick: () -> Unit) = Box(
    Modifier.size(64.dp, 58.dp).clip(RoundedCornerShape(17.dp)).background(Colours.LightBlue).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { W(sign, size = 26.sp, colour = Colours.Blue) }

/** Reasons two in a row; one is chosen. */
@Composable
internal fun Reasons(reasons: List<String>, pick: String, onPick: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    reasons.chunked(2).forEach { two ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            two.forEach { r ->
                val on = r == pick
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 50.dp).clip(shape).background(if (on) Colours.LightBlue else look.card).border(if (on) 2.dp else 1.dp, if (on) Colours.Blue else look.line, shape)
                        .clickable(role = Role.RadioButton) { onPick(r) }.semantics { selected = on }.padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { W(reasonWord(r), size = 14.sp, weight = FontWeight.SemiBold, colour = if (on) Colours.Blue else look.t) }
            }
            if (two.size == 1) Box(Modifier.weight(1f))
        }
    }
}

/** Why No Order? or Why No Payment? One reason, and a note if needed. */
@Composable
internal fun WhySheet(s: SmSession, order: Boolean, id: String, name: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var pick by remember(id) { mutableStateOf("") }
    var note by remember(id) { mutableStateOf("") }
    SmSheet(onClose, s.busy) {
        SheetTitle(stringResource(if (order) R.string.sm_why_no else R.string.sm_why_no_pay), name)
        Reasons(if (order) SmMaths.REASONS else SmMaths.NO_PAY, pick) { pick = it }
        Write(note, { note = it.take(200) }, stringResource(R.string.sm_note_optional))
        SmBtn(stringResource(R.string.sm_ok), { if (pick.isEmpty()) say(ctx, ctx.getString(R.string.sm_choose_reason)) else s.note(order, id, pick, note, { say(ctx, why(ctx, it)) }) { say(ctx, ctx.getString(if (order) R.string.sm_no_order_saved else R.string.sm_no_pay_saved)); onClose() } }, Modifier.fillMaxWidth(), icon = Icons.Check, big = true, busy = s.busy)
    }
}

/* ───────── the payment ───────── */

@Composable
internal fun modeWord(mode: String) = stringResource(when (mode) { "UPI" -> R.string.pm_upi; "Bank transfer" -> R.string.sm_bank; "Cheque" -> R.string.pm_cheque; "Card" -> R.string.pm_card; else -> R.string.pm_cash })

/** "12345.5" → "12,345.5" while typing */
private fun grouped(v: String): String = if (v.isEmpty()) "" else Format.group(v.substringBefore('.')) + (if ('.' in v) "." + v.substringAfter('.') else "")

@Composable
internal fun PayPage(s: SmSession, d: SmSession.Data) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    var kept by remember { mutableStateOf(s.pay) }
    if (s.pay != null) kept = s.pay
    val f = kept ?: return
    val p = d.byId[f.partyId]
    val dues = load(f.partyId, f.paymentId, version = s.version) { s.server.dues(f.partyId, f.paymentId) }
    val open = remember(dues.data, d.pays, f.editId) { SmMaths.open(dues.data.orEmpty(), d.pays, f.partyId, f.editId) }
    val total = SmMaths.sum(open)
    val amount = SmMaths.num(f.amount)
    val split = remember(open, f.off, f.amount) { DocMaths.allocate(open, open.map { it.to }.toSet() - f.off, amount) }
    val wait = SmMaths.waiting(d.pays, f.partyId, f.editId)
    fun set(v: SmSession.Pay) { if (s.pay != null) s.pay = v }
    fun money(v: String) = set(f.copy(amount = v, parts = f.parts?.let { SmMaths.rest(it, 1, SmMaths.num(v)) }))
    val inParts = f.parts?.fold(BigDecimal.ZERO) { a, x -> a + SmMaths.num(x.amount) } ?: amount
    fun save() {
        focus.clearFocus()
        when {
            amount.signum() <= 0 -> say(ctx, ctx.getString(R.string.sm_enter_amount))
            inParts.compareTo(amount) > 0 -> say(ctx, ctx.getString(R.string.sm_split_much))
            f.parts.orEmpty().any { SmMaths.num(it.amount).signum() <= 0 } || inParts.compareTo(amount) != 0 -> say(ctx, ctx.getString(R.string.sm_split_each))
            f.parts?.any { it.mode == "Cheque" && it.ref.isBlank() } ?: (f.mode == "Cheque" && f.ref.isBlank()) -> say(ctx, ctx.getString(R.string.sm_enter_cheque))
            dues.data == null -> { dues.reload(); say(ctx, ctx.getString(R.string.sm_bills_loading)) }
            else -> s.savePayment(split.to, { say(ctx, if (it.code == SmSession.SAVED_BEFORE) ctx.getString(R.string.sm_saved_before) else why(ctx, it)) }) { no, n -> say(ctx, if (f.editId != null) ctx.getString(R.string.sm_sent_again) else if (n > 1) ctx.getString(R.string.sm_pays_saved, n, rs(amount)) else ctx.getString(R.string.sm_pay_saved, no.orEmpty())) }
        }
    }
    Frame(s, {
        CustomerTop(p?.name.orEmpty(), if (f.editNo.isNotEmpty()) stringResource(R.string.sm_payment_no, f.editNo) else stopLine(d, f.partyId), { s.back() }, { dial(ctx, p?.phone.orEmpty()) })
    }, foot = {
        SmBtn(stringResource(R.string.sm_save_payment), ::save, Modifier.fillMaxWidth(), Bk.Green, Icons.Check, big = true, busy = s.busy)
    }) {
        Scroll {
            MoneyCard {
                W(stringResource(R.string.sm_received), size = 13.sp, colour = Colours.Selected)
                AmountEntry(f.amount, ::money)
                Box(Modifier.height(5.dp))
                val over = amount - total
                W(if (dues.data == null) " " else if (over.signum() > 0) stringResource(R.string.sm_kept_advance, rs(over)) else stringResource(R.string.sm_after_approval, rs(total - amount)), size = 13.sp, weight = FontWeight.Medium, colour = Colours.Selected, align = TextAlign.Center)
            }
            val quick = remember(open) { SmMaths.quick(open) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                quick.forEachIndexed { i, v ->
                    val on = amount.compareTo(v) == 0
                    Choice(Modifier.weight(1f).height(46.dp), on, { focus.clearFocus(); money(SmMaths.plain(v)) }) {
                        Fit(if (total.signum() > 0 && i == quick.lastIndex) stringResource(R.string.sm_full) else rs(v), size = 14f, colour = if (on) Colours.Blue else look.t, align = TextAlign.Center)
                    }
                }
            }
            if (wait.signum() > 0) Note(Icons.Clock, stringResource(R.string.sm_already_waiting, rs(wait)))
            Sec(stringResource(R.string.sm_received_in))
            if (f.editId == null) SplitSwitch(f.parts != null) {
                val z = f.parts
                set(if (z != null) f.copy(parts = null, mode = z[0].mode, ref = z[0].ref) else f.copy(parts = listOf(SmMaths.Part(f.mode, f.amount, f.ref), SmMaths.Part(if (f.mode == "UPI") "Cash" else "UPI"))))
            }
            fun pick(m: String) {
                val z = f.parts ?: return set(f.copy(mode = m, ref = ""))
                val on = z.any { it.mode == m }
                if (on && z.size < 3) return say(ctx, ctx.getString(R.string.sm_split_two))
                if (!on && z.size > 2) return say(ctx, ctx.getString(R.string.sm_split_three))
                set(f.copy(parts = SmMaths.rest(if (on) z.filter { it.mode != m } else z + SmMaths.Part(m), 1, amount)))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SmMaths.MODES.forEach { m ->
                    val on = f.parts?.any { it.mode == m } ?: (f.mode == m)
                    Choice(Modifier.weight(1f).height(68.dp), on, { pick(m) }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) { Ic(modeIcon(m), 22.dp, if (on) Colours.Blue else look.t); Fit(modeWord(m), size = 13f, colour = if (on) Colours.Blue else look.t) }
                    }
                }
            }
            val parts = f.parts
            if (parts != null) SplitBox(parts, inParts, amount) { i, x -> val z = parts.mapIndexed { k, y -> if (k == i) x else y }; set(f.copy(parts = if (x.amount == parts[i].amount) z else SmMaths.rest(z, i, amount))) }
            else if (f.mode != "Cash") Write(f.ref, { v -> set(f.copy(ref = v.take(60))) }, stringResource(if (f.mode == "Cheque") R.string.sm_cheque_needed else R.string.sm_ref_optional), KeyboardOptions(keyboardType = KeyboardType.Ascii), oneLine = true)
            Sec(stringResource(R.string.sm_goes_to))
            when {
                dues.data == null && dues.problem != null -> { Note(Icons.NoWifi, why(ctx, dues.problem!!)); SmBtn(stringResource(R.string.try_again), dues::reload, Modifier.fillMaxWidth(), Bk.Line) }
                dues.data == null -> billingo.app.ui.parts.Loading()
                open.isEmpty() -> Note(Icons.Wallet, stringResource(R.string.sm_no_bills), Nt.Blue)
                else -> Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
                    open.forEachIndexed { i, x ->
                        if (i > 0) Line()
                        val on = x.to !in f.off
                        val put = split.to.firstOrNull { it.first == x.to }?.second ?: BigDecimal.ZERO
                        val bal = SmMaths.num(x.balance)
                        Column(
                            Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { set(f.copy(off = if (on) f.off + x.to else f.off - x.to)) }.semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }.padding(vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Tick(on)
                                W(if (x.to == "opening") stringResource(R.string.sm_old_balance) else x.number, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold, oneLine = true)
                                Amt(if (put.signum() > 0) "↓ " + rs(put) else rs(BigDecimal.ZERO), if (put.signum() > 0) look.gn else look.s, 14.sp)
                            }
                            Bar(if (bal.signum() > 0) put.toFloat() / bal.toFloat() else 0f)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                W(if (x.date.isBlank()) "" else Format.date(x.date, hindi()), Modifier.weight(1f), size = 12.sp, colour = look.s, oneLine = true)
                                W(stringResource(R.string.sm_amt_left, rs(bal - put)), size = 12.sp, colour = look.s, oneLine = true)
                            }
                        }
                    }
                }
            }
            Note(Icons.Clock, stringResource(if (f.parts != null) R.string.sm_owner_approves_each else R.string.sm_owner_approves))
        }
    }
}

private fun modeIcon(m: String) = when (m) { "Cash" -> Icons.Wallet; "UPI" -> Icons.Scan; "Bank transfer" -> Icons.Rupee; else -> Icons.Bill }

@Composable
private fun SplitSwitch(on: Boolean, onChange: () -> Unit) = Row(
    Modifier.fillMaxWidth().surface().clickable(role = Role.Switch, onClick = onChange).semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off }.heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) { NameSub(stringResource(R.string.sm_split), stringResource(R.string.sm_split_sub)); Knob(on) }

/** Each way of a split payment with its own amount, and its number when it is not cash. */
@Composable
private fun SplitBox(parts: List<SmMaths.Part>, total: BigDecimal, amount: BigDecimal, onChange: (Int, SmMaths.Part) -> Unit) = Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
    parts.forEachIndexed { i, x ->
        if (i > 0) Line()
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.heightIn(min = 46.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                if (wide() >= 375) Box(Modifier.size(36.dp).background(look.soft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Ic(modeIcon(x.mode), 18.dp, look.acc) }
                W(modeWord(x.mode), Modifier.weight(1f), weight = FontWeight.SemiBold, oneLine = true)
                PartAmount(x.amount, modeWord(x.mode)) { onChange(i, x.copy(amount = it)) }
            }
            if (x.mode != "Cash") Write(x.ref, { onChange(i, x.copy(ref = it.take(60))) }, stringResource(if (x.mode == "Cheque") R.string.sm_cheque_needed else R.string.sm_ref_optional), KeyboardOptions(keyboardType = KeyboardType.Ascii), oneLine = true)
        }
    }
    Line()
    val over = total - amount
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        W(stringResource(R.string.sm_split_total), Modifier.weight(1f), size = 14.sp)
        Amt(if (over.signum() > 0) stringResource(R.string.sm_too_much, rs(over)) else rs(total), if (over.signum() <= 0) look.gn else if (look.navy) Colours.BrightRed else Colours.Red)
    }
}

@Composable
private fun PartAmount(value: String, word: String, onChange: (String) -> Unit) {
    val shown = grouped(value)
    val style = TextStyle(fontFamily = LocalFont.current, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = look.t, textAlign = TextAlign.End, fontFeatureSettings = "tnum")
    Row(Modifier.width(136.dp).height(46.dp).border(1.dp, look.line, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        W("₹", size = 17.sp, weight = FontWeight.Bold)
        BasicTextField(
            TextFieldValue(shown, TextRange(shown.length)), { v -> val t = SmMaths.typed(v.text); if (t != value) onChange(t) }, Modifier.weight(1f).semantics { contentDescription = word },
            singleLine = true, textStyle = style, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(look.acc),
            decorationBox = { field -> Box(contentAlignment = Alignment.CenterEnd) { if (shown.isEmpty()) W("0", size = 17.sp, weight = FontWeight.Bold, colour = look.s); field() } },
        )
    }
}

@Composable
private fun Choice(modifier: Modifier, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.clip(shape).background(if (on) Colours.LightBlue else look.card).border(if (on) 2.dp else 1.dp, if (on) Colours.Blue else look.line, shape).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The big amount, typed with Indian commas. */
@Composable
private fun AmountEntry(value: String, onChange: (String) -> Unit) {
    val shown = grouped(value)
    val ask = remember { FocusRequester() }
    val size = when { shown.length > 11 -> 28.sp; shown.length > 8 -> 38.sp; else -> 50.sp }
    val style = TextStyle(fontFamily = LocalFont.current, fontSize = size, fontWeight = FontWeight.Bold, color = Colours.OnColour, fontFeatureSettings = "tnum")
    val word = stringResource(R.string.sm_received)
    Row(Modifier.heightIn(min = 60.dp).clickable(interactionSource = null, indication = null) { ask.requestFocus() }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        W("₹", size = 28.sp, weight = FontWeight.SemiBold, colour = Colours.BrightGreen)
        BasicTextField(
            TextFieldValue(shown, TextRange(shown.length)), { v -> onChange(SmMaths.typed(v.text)) },
            Modifier.width(IntrinsicSize.Min).widthIn(min = 34.dp).focusRequester(ask).semantics { contentDescription = word }.drawBehind { drawRect(Colours.BrightGreen, androidx.compose.ui.geometry.Offset(0f, this.size.height - 2.dp.toPx()), androidx.compose.ui.geometry.Size(this.size.width, 2.dp.toPx())) },
            singleLine = true, textStyle = style, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(Colours.BrightGreen),
            decorationBox = { field -> Box { if (shown.isEmpty()) androidx.compose.material3.Text("0", style = style.copy(color = see(Colours.Selected, 0.6f))); field() } },
        )
    }
}

/** The messages to a customer, as the web writes them. */
internal fun orderText(no: String, total: String, date: String) = "we have noted your order $no of ₹${Format.inr(total)} on ${Format.date(date)}."
internal fun paidText(no: String, amount: String, mode: String, ref: String, date: String, waits: Boolean) =
    "we have received ₹${Format.inr(amount)} by $mode${if (ref.isBlank()) "" else " (ref $ref)"} on ${Format.date(date)}. Receipt $no${if (waits) " (Pending confirmation)" else ""}."
