package billingo.app.ui.salesman

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.DashPathEffect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import billingo.app.R
import billingo.app.data.AskedPayment
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.theme.Colours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * The payment receipt a salesman shares as a JPG (design reference/design/salesman-receipt.html,
 * owner 24 Dec 2026): like a page of a receipt book. Made on the phone, always in English, as the
 * other messages to customers.
 */
internal data class Receipt(
    val shop: String, val phone: String, val numbers: String, val date: String, val from: String, val by: String,
    val amount: BigDecimal, val receivedBy: String, val confirmed: Boolean,
) {
    val note get() = if (confirmed) "Confirmed by the shop." else "The shop will confirm this payment."

    companion object {
        /** One receipt for [pays]: a payment, or the parts of one paid in two or three ways. */
        fun of(pays: List<AskedPayment>, shop: String, phone: String, customer: String): Receipt {
            val first = pays.first()
            fun way(p: AskedPayment) = (if (p.mode == "Bank transfer") "Bank Transfer" else p.mode) +
                (if (p.mode == "Cheque" && p.reference.isNotBlank()) " No. ${p.reference.trim()}" else "") + (if (pays.size > 1) " " + rs(p.amount) else "")
            return Receipt(
                shop.ifBlank { "My Business" }, phone.trim(), pays.joinToString(", ") { it.number }, Format.date(first.date), customer.ifBlank { first.party.name },
                pays.joinToString(", ", transform = ::way), pays.fold(BigDecimal.ZERO) { a, p -> a + SmMaths.num(p.amount) },
                // someone without a name comes as their email: that is not for customers
                first.by.trim().takeUnless { '@' in it }.orEmpty().ifEmpty { "Salesman" }, pays.all { it.status == "approved" },
            )
        }
    }
}

/** Draws the receipt, 1080 px wide and as high as its words need. The numbers are the design's. */
internal object ReceiptPicture {
    private const val W = 1080
    private const val L = 186f
    private const val R = 1016f

    fun draw(ctx: Context, r: Receipt): Bitmap {
        fun font(id: Int) = ResourcesCompat.getFont(ctx, id) ?: Typeface.DEFAULT
        val regular = font(billingo.app.R.font.inter_regular); val medium = font(billingo.app.R.font.inter_medium)
        val semibold = font(billingo.app.R.font.inter_semibold); val bold = font(billingo.app.R.font.inter_bold)
        fun words(size: Float, face: Typeface, colour: Color, space: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face; color = colour.toArgb(); letterSpacing = space }
        fun line(colour: Color, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; color = colour.toArgb() }

        // everything is placed first, then drawn: only then is the height known
        val ops = mutableListOf<(Canvas) -> Unit>()
        var y = 60f
        fun put(s: String, x: Float, top: Float, high: Float, p: TextPaint) {
            val m = p.fontMetrics
            val base = top + (high - (m.descent - m.ascent)) / 2 - m.ascent
            ops += { it.drawText(s, x, base, p) }
        }
        fun lines(s: String, p: TextPaint, width: Float): List<String> {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width.toInt()).build()
            return (0 until l.lineCount).map { s.substring(l.getLineStart(it), l.getLineEnd(it)).trim() }
        }
        /** a paragraph at [y], which moves below it */
        fun para(s: String, x: Float, width: Float, high: Float, p: TextPaint, centre: Boolean = false) = lines(s, p, width).forEach {
            put(it, if (centre) x + (width - p.measureText(it)) / 2 else x, y, high, p); y += high
        }
        fun rule(x1: Float, x2: Float, at: Float, p: Paint) { ops += { it.drawPath(Path().apply { moveTo(x1, at); lineTo(x2, at) }, p) } }

        // the shop
        para(r.shop, L, R - L, 49f, words(44f, bold, Colours.Navy, -0.03f))
        if (r.phone.isNotEmpty()) { y += 8; para(r.phone, L, R - L, 40f, words(30f, regular, Colours.Text2)) }
        y += 32; rule(L, R, y + 2.5f, line(Colours.Navy, 5f)); y += 5 + 28

        // number and date, under each other when they don't fit side by side
        val label = words(31f, medium, Colours.Text); val value = words(31f, semibold, Colours.Text)
        val no = label.measureText("No. "); val dated = label.measureText("Date "); val dateX = R - dated - value.measureText(r.date)
        val beside = L + no + value.measureText(r.numbers) + 32 <= dateX
        put("No. ", L, y, 42f, label)
        if (beside) { put("Date ", dateX, y, 42f, label); put(r.date, dateX + dated, y, 42f, value) }
        para(r.numbers, L + no, R - L - no, 42f, value)
        if (!beside) { put("Date ", L, y, 42f, label); put(r.date, L + dated, y, 42f, value); y += 42 }

        // the filled lines
        val asked = words(31f, regular, Colours.Text2); val filled = words(36f, semibold, Colours.Text, -0.01f)
        val dots = line(Colours.Text3, 3f).apply { strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(0.1f, 6f), 0f) }
        fun fill(name: String, s: String) {
            y += 38
            var x = L
            val start = L + asked.measureText(name) + 22
            if (start + filled.measureText(s) + 12 <= R) { put(name, L, y + 2, 48f, asked); x = start } else { put(name, L, y, 42f, asked); y += 46 }
            para(s, x + 6, R - x - 12, 49f, filled)
            y += 8; rule(x, R, y + 1.5f, dots); y += 3
        }
        fill("Received from", r.from)
        fill("By", r.by)

        // the money and who took it
        y += 64
        val money = "₹" + Format.inr(r.amount, paise = false)
        val big = words(if (r.amount >= BigDecimal(100000)) 60f else 78f, bold, Colours.Navy, -0.03f)
        while (big.measureText(money) + 78 > R - L) big.textSize -= 2
        val tall = big.textSize * 1.2f + 42; val broad = big.measureText(money) + 78
        val signed = words(34f, semibold, Colours.Text); val under = words(30f, regular, Colours.Text2)
        val names = maxOf(signed.measureText(r.receivedBy) + 24, under.measureText("Received By"))
        val box = RectF(L + 2.5f, y + 2.5f, L + broad - 2.5f, y + tall - 2.5f)
        ops += { it.drawRoundRect(box, 12f, 12f, line(Colours.Navy, 5f)) }
        put(money, L + 39, y, tall, big)
        val together = broad + 40 + names <= R - L
        val sx = if (together) L + broad + 40 else L
        val end = y + tall
        if (together) y = end - 104 else y = end + 40
        para(r.receivedBy, sx, R - sx, 41f, signed, centre = true)
        y += 10; rule(sx, R, y + 1.5f, line(Colours.Text, 3f)); y += 13
        para("Received By", sx, R - sx, 40f, under, centre = true)

        y += 44
        para(r.note, L, R - L, 40f, words(30f, if (r.confirmed) semibold else regular, if (r.confirmed) Colours.Green else Colours.Text2))
        y += 54

        val high = Math.ceil(y.toDouble()).toInt()
        val pic = Bitmap.createBitmap(W, high, Bitmap.Config.ARGB_8888)
        val c = Canvas(pic)
        val solid = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Colours.Card.toArgb())
        solid.color = Colours.Navy.toArgb(); c.drawRect(0f, 0f, 116f, y + 1, solid)
        solid.color = Colours.Card.toArgb()
        var hole = 29f
        while (hole < high + 12) { c.drawCircle(116f, hole, 11.5f, solid); hole += 46 }
        val side = words(38f, semibold, Colours.OnColour, 0.02f)
        c.save(); c.rotate(-90f, 58f, y / 2)
        c.drawText("Payment Receipt", 58f - side.measureText("Payment Receipt") / 2, y / 2 - (side.ascent() + side.descent()) / 2, side)
        c.restore()
        ops.forEach { it(c) }
        return pic
    }

    /** The JPG in the app's cache; only the newest few are kept. */
    fun save(ctx: Context, pic: Bitmap, numbers: String): File {
        val dir = File(ctx.cacheDir, "receipt").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        val out = File(dir, "Payment Receipt $numbers".replace(Regex("""[\\/:*?"<>|]+"""), "-") + ".jpg")
        FileOutputStream(out).use { check(pic.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
        return out
    }

    /** Android's Share: WhatsApp and every other app that takes a picture. */
    fun share(ctx: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // the picture in the share sheet
            clipData = android.content.ClipData.newRawUri(null, uri)
        }
        ctx.startActivity(Intent.createChooser(send, file.nameWithoutExtension)); true
    } catch (_: ActivityNotFoundException) { false }
}

/** The receipt as the customer gets it, right after a payment is saved or from the payment's own page. */
@Composable
internal fun ReceiptPage(s: SmSession, d: SmSession.Data, page: SmPage.Receipt) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var receipt by remember { mutableStateOf<Receipt?>(null) }
    // just saved: wait for the server's list, so a changed payment never shows its old amount
    val pays = page.ids.mapNotNull { id -> d.pays.firstOrNull { it.id == id } }
    val ready = pays.size == page.ids.size && (page.saved == null || (!s.loading && s.problem == null))
    LaunchedEffect(ready, pays) { if (ready) receipt = Receipt.of(pays, d.biz.name, d.biz.phone.orEmpty(), d.byId[pays[0].party.id]?.name.orEmpty()) }
    val r = receipt
    var pic by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(r) { if (r != null) pic = withContext(Dispatchers.Default) { ReceiptPicture.draw(ctx, r) } }
    var busy by remember { mutableStateOf(false) }
    val p = pic
    Frame(s, { BackTop(stringResource(R.string.sm_receipt), r?.numbers.orEmpty()) { s.back() } }, foot = {
        SmBtn(stringResource(R.string.sm_share), {
            if (p != null && r != null) scope.launch {
                busy = true
                try {
                    val file = withContext(Dispatchers.IO) { ReceiptPicture.save(ctx, p, r.numbers) }
                    if (!ReceiptPicture.share(ctx, file)) say(ctx, ctx.getString(R.string.sm_receipt_failed))
                } catch (_: java.io.IOException) { say(ctx, ctx.getString(R.string.sm_receipt_failed)) } catch (_: IllegalStateException) { say(ctx, ctx.getString(R.string.sm_receipt_failed)) } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), icon = Icons.Share, big = true, busy = busy, on = p != null)
        if (page.saved != null) Skip(stringResource(R.string.sm_ok)) { s.back() }
    }) {
        Scroll {
            when (page.saved) {
                SmPage.Receipt.Saved.New -> Note(Icons.Check, stringResource(R.string.sm_receipt_saved), Nt.Green)
                SmPage.Receipt.Saved.Again -> Note(Icons.Check, stringResource(R.string.sm_sent_again), Nt.Green)
                null -> { }
            }
            val shape = RoundedCornerShape(14.dp)
            if (p != null && r != null) Image(p.asImageBitmap(), r.numbers + ", " + rs(r.amount) + ". " + r.note, Modifier.fillMaxWidth().lift(shape).clip(shape).border(1.dp, look.line, shape), contentScale = ContentScale.FillWidth)
            else if (!s.loading && s.problem != null) { Note(Icons.NoWifi, why(ctx, s.problem!!)); SmBtn(stringResource(R.string.try_again), { s.refresh() }, Modifier.fillMaxWidth(), Bk.Line) }
            else billingo.app.ui.parts.Loading()
        }
    }
}
