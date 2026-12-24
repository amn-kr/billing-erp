package billingo.app.ui.start

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.ui.parts.Logo
import billingo.app.ui.parts.T
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import billingo.app.ui.theme.LocalFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * "Shop Opening" (owner, 24 Dec 2026), shown while the app waits for the server: the shutter goes
 * up once and stays up, the goods and the Open board appear, the owner comes to the counter, and
 * then customers come one after another for as long as the wait lasts. "Starting…" shows after 10
 * seconds. Everything is worked out from one clock in seconds, [clock].
 */
@Composable
fun ShopOpening(clock: MutableFloatState) {
    val ctx = LocalContext.current
    // "Remove animations" in the phone's settings: one still picture of the open shop
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    LaunchedEffect(still) {
        if (still) { clock.floatValue = STILL; return@LaunchedEffect }
        var last = withFrameNanos { it }
        // a long pause (app in the background) does not jump the story ahead
        while (true) withFrameNanos { clock.floatValue += ((it - last) / 1e9f).coerceIn(0f, 0.1f); last = it }
    }
    val starting = stringResource(R.string.starting)
    val open = stringResource(R.string.shop_open)
    val measurer = rememberTextMeasurer()
    val font = LocalFont.current
    val density = LocalDensity.current
    // drawn at 4x and scaled down with the picture, so the phone's text size never pushes it off the board
    val board = remember(open, font, density) {
        measurer.measure(open, TextStyle(color = Colours.OnColour, fontSize = with(density) { (11f * SHARP).toSp() }, fontWeight = FontWeight.Bold, fontFamily = font), maxLines = 1, softWrap = false)
    }
    Column(
        Modifier.fillMaxSize().background(Colours.Page).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Logo(size = 64.dp, corner = 20.dp, letter = 28f)
        Canvas(Modifier.fillMaxWidth().widthIn(max = 480.dp).aspectRatio(W / H).clipToBounds().clearAndSetSemantics { contentDescription = starting }) {
            val k = size.width / W
            withTransform({ scale(k, k, Offset.Zero); translate(0f, -TOP) }) { shop(clock.floatValue, board) }
        }
        // its place is kept from the start, so nothing moves when it appears
        Box(Modifier.heightIn(min = 36.dp).graphicsLayer {
            val t = clock.floatValue
            alpha = if (still) 1f else part(t, WORDS_AT, WORDS_AT + 1f) * (0.8f + 0.2f * cos(t * 3f))
        }.clearAndSetSemantics { }, contentAlignment = Alignment.TopCenter) { T(starting, size = 14.sp, colour = Colours.Text3) }
    }
}

/** the picture's own size: 228 wide, from just above the awning to just below the pavement */
private const val W = 228f
private const val TOP = 134f
private const val H = 218f
private const val SHARP = 4f
private const val STILL = 4.5f
private const val WORDS_AT = 10f
private const val GROUND = 346f
/** the first customer comes after this many seconds, the next ones this far apart */
private const val FIRST = 5f
private const val EACH = 6.6f

private fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float) = x * x * (3 - 2 * x)
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
/** grows from nothing, a little too big, then right */
private fun pop(t: Float, at: Float): Float {
    val k = part(t, at, at + 0.35f)
    return if (k <= 0f) 0f else 1 + 2.7f * (k - 1).pow(3) + 1.7f * (k - 1).pow(2)
}

/** How far the shutter is up, 0 to 1: a small tug first, then all the way; it never comes down again. */
internal fun shutterUp(t: Float): Float = ease(part(t, 0.5f, 0.85f)) * 0.14f + ease(part(t, 1f, 2f)) * 0.86f

private class Person(val top: Color, val legs: Color, val scale: Float, val item: Color, val longHair: Boolean = false, val cap: Color? = null)
private val PEOPLE = listOf(
    Person(Colours.Green, Colours.Navy, 1f, Colours.Blue),
    Person(Colours.BrightRed, Colours.Orange, 0.96f, Colours.Green, longHair = true),
    Person(Colours.BrightGreen, Colours.Text2, 0.74f, Colours.Orange, cap = Colours.Blue),
)

private class Goods(val x: Float, val shelf: Float, val w: Float, val h: Float, val colour: Color, val at: Float)
private val GOODS = listOf(
    Goods(50f, 226f, 18f, 17f, Colours.Blue, 2f), Goods(72f, 226f, 14f, 13f, Colours.Green, 2f),
    Goods(96f, 226f, 12f, 17f, Colours.Orange, 2.2f), Goods(114f, 226f, 22f, 14f, Colours.Navy, 2.2f),
    Goods(144f, 226f, 14f, 17f, Colours.BrightRed, 2.4f), Goods(163f, 226f, 16f, 13f, Colours.BrightGreen, 2.4f),
    Goods(50f, 258f, 14f, 14f, Colours.BrightRed, 2.6f), Goods(69f, 258f, 20f, 17f, Colours.Navy, 2.6f),
    Goods(95f, 258f, 16f, 15f, Colours.BrightGreen, 2.8f), Goods(116f, 258f, 13f, 17f, Colours.Blue, 2.8f),
)

private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Color) = drawRoundRect(c, Offset(x, y), Size(w, h), CornerRadius(r))
private fun DrawScope.edge(x: Float, y: Float, w: Float, h: Float, r: Float, c: Color, line: Float) = drawRoundRect(c, Offset(x, y), Size(w, h), CornerRadius(r), style = Stroke(line))
private fun DrawScope.line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, c: Color) = drawLine(c, Offset(x1, y1), Offset(x2, y2), w, StrokeCap.Round)
private fun DrawScope.skin(x: Float, y: Float, r: Float) { drawCircle(Colours.Card, r, Offset(x, y)); drawCircle(see(Colours.Orange, 0.6f), r, Offset(x, y)) }
private fun DrawScope.arm(x1: Float, y1: Float, x2: Float, y2: Float, c: Color) { line(x1, y1, x2, y2, 6f, c); skin(x2, y2, 3.6f) }
private fun DrawScope.at(x: Float, y: Float, s: Float, draw: DrawScope.() -> Unit) { if (s > 0f) withTransform({ translate(x, y); scale(s, s, Offset.Zero) }) { draw() } }

/** a head with its hair or cap; [look] −1 left, 0 ahead, 1 right */
private fun DrawScope.head(look: Float, happy: Boolean, hair: Color) {
    skin(0f, 0f, 13f)
    drawPath(Path().apply { arcTo(Rect(Offset(0f, -2f), 13.4f), 180f, 180f, true); quadraticTo(1f, -8.5f, -13.4f, -2f); close() }, hair)
    drawCircle(Colours.Text, 1.3f, Offset(look * 3 - 3.6f, 0f)); drawCircle(Colours.Text, 1.3f, Offset(look * 3 + 3.6f, 0f))
    val r = if (happy) 4f else 3f
    drawArc(Colours.Text, 14f, 152f, false, Offset(look * 3 - r, 3.2f - r), Size(r * 2, r * 2), style = Stroke(1.4f))
}

private fun DrawScope.shop(t: Float, board: TextLayoutResult) {
    // the building
    box(24f, 140f, 180f, 206f, 6f, Colours.Card); edge(24f, 140f, 180f, 206f, 6f, Colours.Border, 2f)
    box(36f, 160f, 156f, 186f, 0f, Colours.LightOrange)
    box(44f, 226f, 140f, 3f, 1f, Colours.Border); box(44f, 258f, 140f, 3f, 1f, Colours.Border)
    GOODS.forEach { g -> at(g.x + g.w / 2, g.shelf, pop(t, g.at)) { box(-g.w / 2, -g.h, g.w, g.h, 2.5f, g.colour) } }
    // which customer, and how many seconds into the visit (−1: nobody yet)
    val n = floor((t - FIRST) / EACH).toInt()
    val v = if (t < FIRST) -1f else (t - FIRST) - n * EACH
    val give = ease(part(v, 3.2f, 3.9f))
    owner(t, v)
    // the counter
    box(36f, 294f, 156f, 52f, 0f, Colours.Selected); box(36f, 288f, 156f, 8f, 0f, Colours.Navy)
    shutter(shutterUp(t))
    awning()
    openBoard(t, board)
    box(0f, GROUND, W, 3f, 0f, Colours.Border)
    if (v >= 0f) customer(PEOPLE[n % PEOPLE.size], v, give)
}

private fun DrawScope.owner(t: Float, v: Float) {
    val up = ease(part(t, 3.3f, 4f))
    if (up <= 0f) return
    val serving = v >= 0f && v < 4.4f
    val reach = ease(part(v, 2.9f, 3.4f)) * (1 - ease(part(v, 4f, 4.4f)))
    // a wave when the shop opens, and a goodbye to each customer
    val wave = maxOf(part(t, 4f, 4.2f) * (1 - part(t, 5.6f, 5.9f)), part(v, 4.5f, 4.7f) * (1 - part(v, 5.9f, 6.2f)))
    clipRect(36f, 160f, 192f, 292f) {
        translate(152f, mix(362f, 292f, up) + sin(t * 2.4f) * 0.7f) {
            box(-15f, -34f, 30f, 50f, 9f, Colours.Blue); box(-9f, -24f, 18f, 40f, 3f, Colours.Selected)
            arm(13f, -27f, mix(18f, 23f, wave) + wave * sin(t * 11) * 4, mix(-10f, -50f, wave), Colours.Blue)
            arm(-13f, -27f, mix(-17f, -34f, reach), mix(-10f, -18f, reach), Colours.Blue)
            translate(0f, -46f) { head(if (serving) -1.3f else 0f, true, Colours.Text) }
        }
    }
}

private fun DrawScope.shutter(up: Float) {
    if (up >= 1f) return
    clipRect(36f, 160f, 192f, GROUND) {
        translate(0f, -190f * up) {
            box(36f, 160f, 156f, 186f, 0f, Colours.Selected)
            var y = 174f
            while (y < 344f) { drawLine(see(Colours.Blue, 0.3f), Offset(36f, y), Offset(192f, y), 2f); y += 14f }
            box(98f, 334f, 32f, 6f, 3f, Colours.Navy)
        }
    }
}

private fun DrawScope.awning() = repeat(6) { i ->
    val x = 18f + i * 32f
    val p = Path().apply { moveTo(x, 138f); lineTo(x + 32, 138f); lineTo(x + 32, 162f); arcTo(Rect(Offset(x + 16, 162f), 16f), 0f, 180f, false); close() }
    drawPath(p, if (i % 2 == 1) Colours.LightBlue else Colours.Blue)
    if (i % 2 == 1) drawPath(p, Colours.Selected, style = Stroke(1f))
}

private fun DrawScope.openBoard(t: Float, words: TextLayoutResult) {
    val s = pop(t, 3f)
    if (s <= 0f) return
    val since = t - 3f
    val wide = maxOf(48f, words.size.width / SHARP + 18f)
    translate(114f, 176f) {
        rotate(sin(since * 6) * 11.5f * exp(-since * 1.1f), Offset.Zero) {
            scale(s, s, Offset.Zero) {
                line(-12f, 0f, -12f, 8f, 1.4f, Colours.Text2); line(12f, 0f, 12f, 8f, 1.4f, Colours.Text2)
                box(-wide / 2, 7f, wide, 18f, 5f, Colours.Green)
                translate(0f, 16f) { scale(1 / SHARP, 1 / SHARP, Offset.Zero) { drawText(words, topLeft = Offset(-words.size.width / 2f, -words.size.height / 2f)) } }
            }
        }
    }
}

/** One visit: walks in, asks for something, gets it in a bag, and walks off with it. */
private fun DrawScope.customer(p: Person, v: Float, give: Float) {
    val s = p.scale
    val came = part(v, 0f, 1.7f)
    val gone = part(v, 4.6f, 6.5f)
    val x = if (gone > 0f) mix(82f, 268f, gone) else mix(-40f, 82f, 1 - (1 - came).pow(1.6f))
    val walking = v < 1.6f || gone > 0f
    val step = v * 10
    val swing = if (walking) sin(step) * 8 else 0f
    val got = give >= 1f
    at(x, GROUND - if (walking) abs(cos(step)) * 2 else 0f, s) {
        if (p.longHair) box(-14f, -84f, 28f, 34f, 11f, Colours.Text)
        line(-4f, -28f, -4 - swing, -4f, 7f, p.legs); line(4f, -28f, 4 + swing, -4f, 7f, p.legs)
        arm(-11f, -54f, -15 - swing * 0.6f, -34f, p.top)
        if (p.longHair) {
            val dress = Path().apply { moveTo(-11f, -60f); lineTo(11f, -60f); lineTo(17f, -18f); lineTo(-17f, -18f); close() }
            drawPath(dress, p.top); drawPath(dress, p.top, style = Stroke(5f, join = StrokeJoin.Round))
        } else box(-14f, -62f, 28f, 38f, 9f, p.top)
        val ask = part(v, 3.1f, 3.5f) * (1 - part(v, 4.1f, 4.5f))
        arm(11f, -54f, mix(17f, 27f, ask), mix(-36f, -48f, ask), p.top)
        translate(0f, -75f) {
            head(1f, got, p.cap ?: Colours.Text)
            if (p.cap != null) line(8f, -4f, 18f, -4f, 3.5f, p.cap)
        }
    }
    // the bag: from the owner's hand to the customer's, then carried
    if (v > 3f) {
        val down = part(v, 4.1f, 4.5f)
        val bx = if (got) mix(x + 27 * s, x + 17 * s, down) else mix(120f, 82 + 27 * s, give)
        val by = if (got) mix(GROUND - 40 * s, GROUND - 24 * s, down) else mix(276f, GROUND - 40 * s, give) - sin(give * PI.toFloat()) * 8
        at(bx, by, pop(v, 3f) * 0.95f) {
            drawArc(Colours.Text2, 180f, 180f, false, Offset(-4f, -12f), Size(8f, 8f), style = Stroke(1.6f))
            box(-8f, -8f, 16f, 17f, 2.5f, Colours.Card); edge(-8f, -8f, 16f, 17f, 2.5f, Colours.Text3, 1f)
            box(-4f, -3f, 8f, 8f, 2f, p.item)
        }
    }
    // what they want, then a tick
    at(84f, GROUND - 90 * s - 6, pop(v, 1.8f) * (1 - part(v, 4.3f, 4.5f))) {
        box(-19f, -31f, 38f, 29f, 9f, Colours.Card); edge(-19f, -31f, 38f, 29f, 9f, Colours.Border, 1f)
        drawPath(Path().apply { moveTo(-5f, -3f); lineTo(0f, 5f); lineTo(6f, -3f); close() }, Colours.Card)
        if (!got) box(-7f, -24f, 14f, 14f, 3f, p.item)
        else {
            drawCircle(Colours.Green, 9f, Offset(0f, -17f))
            line(-4f, -17f, -1f, -14f, 2.2f, Colours.OnColour); line(-1f, -14f, 4.5f, -20f, 2.2f, Colours.OnColour)
        }
    }
}
