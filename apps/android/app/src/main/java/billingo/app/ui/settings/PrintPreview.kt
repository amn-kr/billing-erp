package billingo.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.BillRow
import billingo.app.data.Shop
import billingo.app.ui.money.say
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.Tabs
import billingo.app.ui.parts.load
import billingo.app.ui.print.InvoicePdf
import billingo.app.ui.print.Page
import billingo.app.ui.print.PrintOpts
import billingo.app.ui.print.SampleBill
import billingo.app.ui.print.copiesOf
import billingo.app.ui.print.paperPages
import billingo.app.ui.reports.ReportFiles
import billingo.app.ui.team.Hint
import billingo.app.ui.theme.Colours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** What the preview needs once: the shop for the top of the paper, and the last bill made. */
private class About(val shop: Shop, val last: BillRow?)

/** The invoice with the choices of this page, drawn by the same code that makes the PDF. */
@Composable
internal fun PrintPreview(api: Api, o: PrintOpts, features: List<String>, itemOptions: JsonObject?, gst: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // measured exactly as for the PDF, drawn for the screen
    val fonts = remember { InvoicePdf.Fonts(ctx) }
    val pen = remember { InvoicePdf.Pen(InvoicePdf.Fonts(ctx, screen = true)) }
    val about = load { About(api.shop(), api.bills().firstOrNull()) }
    /** 0: GST bill, 1: bill without tax, 2: the last invoice */
    var which by rememberSaveable { mutableStateOf(if (gst) 0 else 1) }
    var busy by remember { mutableStateOf(false) }
    val a = about.data
    val pages = load(which, a != null) {
        if (a == null) null else if (which == 2 && a.last != null) InvoicePdf.ready(api, a.last.id, features, itemOptions, o).let { paperPages(it.doc, o, it.biz, fonts.ink) }
        else paperPages(SampleBill.doc(which == 0, a.shop.stateCode.orEmpty().ifBlank { "09" }, InvoicePdf.hiddenCols(features)), o, InvoicePdf.biz(a.shop), fonts.ink)
    }
    fun share() {
        val p = pages.data ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                // its own fonts: the preview may be drawing with the others
                val f = withContext(Dispatchers.Default) { InvoicePdf.write(ctx, p, if (which == 2) "Invoice ${a?.last?.number.orEmpty()}".replace(Regex("""[\\/:*?"<>|]+"""), "-") else "Sample Invoice", InvoicePdf.Fonts(ctx)) }
                if (!ReportFiles.send(ctx, f)) say(ctx, ctx.getString(R.string.pdf_no_app))
            } finally { busy = false }
        }
    }
    val copies = copiesOf(o).size
    val sub = o.paper + " · " + stringResource(if (o.landscape) R.string.set_pr_landscape else R.string.set_pr_portrait) + if (copies > 1) " · " + stringResource(R.string.set_pv_copies, copies) else ""
    Frame(stringResource(R.string.set_pv), sub, onBack, foot = if (pages.data == null) null else ({ Btn(stringResource(if (which == 2) R.string.set_pv_share_last else R.string.set_pv_share), ::share, Modifier.weight(1f), Kind.Soft, Icons.Share, busy = busy) })) {
        if (a == null) { Waiting(about); return@Frame }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tabs(listOfNotNull(stringResource(R.string.set_pv_gst), stringResource(R.string.set_pv_plain), if (a.last != null) stringResource(R.string.set_pv_last) else null), which) { which = it }
            Hint(stringResource(R.string.set_pv_zoom))
            val p = pages.data
            if (p == null) Waiting(pages) else Sheets(p, pen, Modifier.weight(1f))
        }
    }
}

private const val MOST = 5f

/** The pages under each other, as wide as the screen; two fingers or a double tap make them bigger. */
@Composable
private fun Sheets(pages: List<Page>, pen: InvoicePdf.Pen, modifier: Modifier) {
    val words = stringResource(R.string.set_pv)
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val gap = 24f
        /** screen pixels for one pixel of the paper, before zooming */
        val unit = w / pages.maxOf { it.w }
        val tall = pages.sumOf { (it.h * unit + gap).toDouble() }.toFloat() - gap
        var zoom by remember(pages) { mutableFloatStateOf(1f) }
        var at by remember(pages) { mutableStateOf(Offset.Zero) }
        fun place(z: Float, to: Offset) {
            zoom = z
            at = Offset(to.x.coerceIn(w - w * z, 0f), to.y.coerceIn(minOf(0f, h - tall * z), 0f))
        }
        /** zooms so that what is under [c] stays there */
        fun around(c: Offset, z: Float, pan: Offset = Offset.Zero) { val n = z.coerceIn(1f, MOST); place(n, (at - c) * (n / zoom) + c + pan) }
        Canvas(
            Modifier.fillMaxSize().background(Colours.Page).semantics { contentDescription = words }
                .pointerInput(pages, w, h) { detectTransformGestures { c, pan, by, _ -> around(c, zoom * by, pan) } }
                .pointerInput(pages, w, h) { detectTapGestures(onDoubleTap = { c -> around(c, if (zoom > 1.2f) 1f else 2.5f) }) },
        ) {
            var y = 0f
            pages.forEach { p ->
                val s = unit * zoom
                val from = Offset(at.x, at.y + y * zoom)
                drawRect(Colours.Card, from, Size(p.w * s, p.h * s))
                drawRect(Colours.Border, from, Size(p.w * s, p.h * s), style = Stroke(2f))
                drawIntoCanvas { c ->
                    val n = c.nativeCanvas
                    n.save(); n.translate(from.x, from.y); n.scale(s, s)
                    pen.draw(n, p)
                    n.restore()
                }
                y += p.h * unit + gap
            }
        }
    }
}
