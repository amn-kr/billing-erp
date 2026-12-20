package billingo.app.ui.docs

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.PurchaseRow
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.ListRow
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.sale.MenuRow
import billingo.app.ui.sale.TL
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal
import kotlinx.coroutines.launch

@Composable
private fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
private fun say(ctx: android.content.Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
private fun why(ctx: android.content.Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
private fun m2(v: BigDecimal) = Format.inr(v, paise = false)
private fun inr(v: BigDecimal) = Format.inr(v)
private fun n(s: String?) = DocMaths.num(s)

@Composable
private fun OrderBadge(s: PurchaseMaths.Order) = when (s) {
    PurchaseMaths.Order.Open -> Badge(stringResource(R.string.po_open), BadgeKind.Credit)
    PurchaseMaths.Order.Received -> Badge(stringResource(R.string.po_received), BadgeKind.Paid, icon = Icons.Check)
    PurchaseMaths.Order.Cancelled -> Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey, struck = true)
}

/**
 * Purchase Orders (step 8.7c, design 7.4f polist): Open Orders and Open Value, search by number or
 * supplier, All / Open / Received / Cancelled, newest first.
 */
@Composable
fun PurchaseOrdersScreen(api: Api, version: Int, onBack: () -> Unit, onOpen: (PurchaseRow) -> Unit, onNew: () -> Unit) {
    val list = load(version = version) { api.purchaseOrders() }
    val hi = hindi()
    var query by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val names = listOf(stringResource(R.string.p_all), stringResource(R.string.po_open), stringResource(R.string.po_received), stringResource(R.string.b_cancelled))
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.m_orders), onBack = onBack, foot = {
            Btn(stringResource(R.string.po_new), onNew, Modifier.weight(1f), Kind.Blue, Icons.Plus)
        }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = list.data
                if (all == null) { item { Waiting(list) }; return@LazyColumn }
                item {
                    val (count, value) = PurchaseMaths.orderSummary(all)
                    DocSum(stringResource(R.string.po_sum_open) to count.toString(), stringResource(R.string.po_sum_value) to "₹" + m2(value))
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        Field(null, query, { query = it }, Modifier.weight(1f), placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search))
                        Box(Modifier.weight(1f)) { ChoiceField(null, names[f]) { pick = true } }
                    }
                }
                val shown = all.filter { PurchaseMaths.orderMatches(it, f, query) }
                if (shown.isEmpty()) item { EmptyState(Icons.Search, stringResource(R.string.dl_none), stringResource(R.string.dl_none_sub), null, null) }
                items(shown, key = { it.id }) { o ->
                    ListRow(o.partyName, o.number + " | " + Format.date(o.date, hi), { onOpen(o) }) {
                        T(m2(n(o.total)), weight = FontWeight.Bold, numbers = true, oneLine = true, struck = o.cancelled)
                        OrderBadge(PurchaseMaths.order(o.status, o.cancelled))
                    }
                }
            }
        }
        if (pick) ChoiceSheet(stringResource(R.string.dl_status), names, f, { pick = false }) { f = it; pick = false }
    }
}

/**
 * A purchase order's page (design 7.4f poview): the total with its badge, the bill the goods came in
 * (tap opens it), the supplier, the expected delivery, the items and the figures. An open order has
 * Share and Convert To Bill; ⋮ has Edit and Cancel.
 */
@Composable
fun PurchaseOrderScreen(
    api: Api, id: String, number: String, version: Int,
    onBack: () -> Unit, onParty: (id: String, name: String) -> Unit, onBill: (id: String, number: String) -> Unit,
    onEdit: () -> Unit, onConvert: () -> Unit, onChanged: () -> Unit, onLater: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hi = hindi()
    val doc = load(version = version) { api.purchase(id) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var pass by rememberSaveable { mutableStateOf(false) }
    var passErr by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    /** a received order: the bill its goods came in (none when that bill was cancelled) */
    var bill by remember(id) { mutableStateOf<PurchaseRow?>(null) }
    val d = doc.data
    val state = d?.let { PurchaseMaths.order(it.status, it.cancelled) }
    LaunchedEffect(d) {
        if (d != null && state == PurchaseMaths.Order.Received) try { bill = api.purchaseBills().firstOrNull { !it.cancelled && it.fromOrder == d.number } } catch (_: ApiError) {}
    }

    fun cancel(passcode: String?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val r = api.cancelPurchase(id, passcode)
                pass = false; ask = false
                say(ctx, ctx.getString(R.string.dv_cancelled, r.number))
                doc.reload(); onChanged()
            } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { ask = false; passErr = if (passcode == null) null else e.message; if (passcode != null) tries++; pass = true }
                else { say(ctx, why(ctx, e)); ask = false; pass = false }
            } finally { busy = false }
        }
    }

    val open = state == PurchaseMaths.Order.Open
    Box(Modifier.fillMaxSize()) {
        Frame(
            d?.number ?: number, d?.date?.takeIf { it.isNotBlank() }?.let { Format.date(it, hi) }, onBack,
            right = { if (open) IconBtn(Icons.Dots, stringResource(R.string.more_options), { menu = true }) },
            foot = if (!open) null else ({
                Btn(stringResource(R.string.dv_share), onLater, Modifier.weight(1f), Kind.Soft, Icons.Share)
                Btn(stringResource(R.string.qt_convert), onConvert, Modifier.weight(1f), Kind.Blue)
            }),
        ) {
            if (d == null || state == null) { Waiting(doc); return@Frame }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ViewHead(stringResource(if (d.taxMode == "gst") R.string.po_total else R.string.po_total2), "₹" + m2(n(d.total))) { OrderBadge(state) }
                val shape = RoundedCornerShape(Size.RadiusSmall)
                val b = bill
                if (state == PurchaseMaths.Order.Received && b != null) Box(
                    Modifier.fillMaxWidth().heightIn(min = Size.Tap).background(Colours.LightGreen, shape).clickable(role = Role.Button) { onBill(b.id, b.number) }.padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { T(stringResource(R.string.po_in_bill, b.number), size = 13.sp, colour = Colours.Green) }
                if (state == PurchaseMaths.Order.Cancelled) T(stringResource(R.string.po_is_cancelled), Modifier.fillMaxWidth().background(Colours.LightRed, shape).padding(horizontal = 12.dp, vertical = 10.dp), size = 13.sp, colour = Colours.Red)
                PartyCard(d.party.name) { onParty(d.party.id, d.party.name) }
                if (!d.dueDate.isNullOrBlank() || d.supplierRef.isNotBlank()) BoxCol {
                    if (!d.dueDate.isNullOrBlank()) TL(stringResource(R.string.po_expected), Format.date(d.dueDate, hi))
                    if (d.supplierRef.isNotBlank()) TL(stringResource(R.string.po_ref), d.supplierRef)
                }
                SectionTitle(stringResource(R.string.dv_items, d.lines.size))
                PurchaseLines(d.lines, hi)
                BoxCol { PurchaseFigures(d) }
                if (d.notes.isNotBlank()) T(d.notes, size = 13.sp, colour = Colours.Text2)
            }
        }
        if (menu && d != null) Dim({ menu = false }) {
            Sheet(stringResource(R.string.more_options)) {
                Grp {
                    MenuRow(Icons.Edit, stringResource(R.string.po_edit), null) { menu = false; onEdit() }
                    Line()
                    DangerRow(Icons.Close, stringResource(R.string.po_cancel)) { menu = false; ask = true }
                }
            }
        }
        if (ask && d != null) Dim({ ask = false }, centre = true, canClose = !busy) {
            ConfirmBox(
                stringResource(R.string.dv_cancel_q, d.number), stringResource(R.string.po_cancel_text) + "\n\n" + stringResource(R.string.dv_never_deleted),
                stringResource(R.string.go_back), stringResource(R.string.dv_yes_cancel), { ask = false }, { cancel(null) },
            )
        }
        if (pass && d != null) PasscodeSheet(stringResource(R.string.dv_cancel_q, d.number), stringResource(R.string.pc_cancel_text), passErr, tries, busy, { pass = false; passErr = null }) { cancel(it) }
    }
}
