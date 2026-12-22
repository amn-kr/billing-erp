package billingo.app.ui.salesman

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import billingo.app.R
import billingo.app.data.ApiError
import billingo.app.ui.parties.PartyMaths
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.Spinner
import billingo.app.ui.parts.T
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import billingo.app.ui.theme.LocalFont
import java.math.BigDecimal

/*
 * The look of the salesman's app (reference/design/mobile-salesman.html, "Route Line", final 22 Dec
 * 2026): two themes, Light and Navy, chosen in Settings. Only the app's 20 colours, some made see-through.
 */

/** A theme's colours by use. [navy]: the dark blue one; sheets and white cards are always [Light]. */
internal data class Look(
    val navy: Boolean, val ground: Color, val t: Color, val s: Color, val card: Color, val line: Color,
    val acc: Color, val gn: Color, val soft: Color, val top: Color, val nav: Color, val warn: Color, val dot: Color,
)

internal val Light = Look(
    false, Colours.Page, Colours.Text, Colours.Text3, Colours.Card, Colours.Border,
    Colours.Blue, Colours.Green, Colours.LightBlue, Colours.Card, Colours.Card, Colours.Orange, Colours.Page,
)
internal val Navy = Look(
    true, Colours.Navy, Colours.OnColour, Colours.Selected, see(Colours.OnColour, 0.09f), see(Colours.OnColour, 0.16f),
    Colours.OnColour, Colours.BrightGreen, see(Colours.OnColour, 0.13f), see(Colours.Navy, 0f), see(Colours.Text, 0.35f), Colours.OnColour, Colours.Navy,
)
internal val LocalLook = staticCompositionLocalOf { Light }
internal val look: Look @Composable get() = LocalLook.current

@Composable internal fun Island(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLook provides Light, content = content)

@Composable internal fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun imeOpen() = WindowInsets.isImeVisible
@Composable internal fun wide() = LocalConfiguration.current.screenWidthDp
@Composable internal fun side(): Dp = if (wide() < 375) 13.dp else 18.dp

internal fun say(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
internal fun why(ctx: Context, e: ApiError): String = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
internal fun rs(v: BigDecimal): String = "₹" + Format.inr(v, paise = false)
internal fun rs(v: String): String = rs(SmMaths.num(v))
internal fun qtyText(v: BigDecimal): String = Format.qty(v.toPlainString())

internal fun dial(ctx: Context, phone: String) {
    if (phone.isBlank()) return say(ctx, ctx.getString(R.string.sm_no_phone))
    try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+" + PartyMaths.phoneForLink(phone)))) } catch (_: Exception) { }
}
internal fun map(ctx: Context, address: String) {
    if (address.isBlank()) return say(ctx, ctx.getString(R.string.sm_no_address))
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address)))) } catch (_: Exception) { say(ctx, ctx.getString(R.string.sm_no_map)) }
}
internal fun whatsApp(ctx: Context, phone: String, text: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${PartyMaths.phoneForLink(phone)}?text=" + Uri.encode(text)))) } catch (_: Exception) { say(ctx, ctx.getString(R.string.rm_no_whatsapp)) }
}

/* ───────── words ───────── */

/** Text in the theme's colour; figures line up. */
@Composable
internal fun W(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 15.sp, weight: FontWeight = FontWeight.Normal,
    colour: Color = look.t, oneLine: Boolean = false, align: TextAlign? = null,
) = T(text, modifier, size, weight, colour, oneLine, align, numbers = true)

/** One line that gets a little smaller instead of being cut (amounts, chips, tabs). */
@Composable
internal fun Fit(text: String, modifier: Modifier = Modifier, size: Float = 15f, weight: FontWeight = FontWeight.SemiBold, colour: Color = look.t, align: TextAlign? = null) {
    var now by remember(text, size) { mutableStateOf(size) }
    Text(
        text, modifier, color = colour, fontSize = now.sp, fontWeight = weight, fontFamily = LocalFont.current, maxLines = 1, softWrap = false,
        overflow = TextOverflow.Clip, textAlign = align, style = TextStyle(fontFeatureSettings = "tnum"),
        onTextLayout = { if (it.hasVisualOverflow && now > size * 0.6f) now -= 1f },
    )
}

/** A name and what stands under it. */
@Composable
internal fun RowScope.NameSub(name: String, sub: String, size: TextUnit = 15.sp, weight: FontWeight = FontWeight.SemiBold, subColour: Color = look.s) {
    Column(Modifier.weight(1f)) {
        W(name, size = size, weight = weight, oneLine = true)
        if (sub.isNotBlank()) W(sub, size = 12.5.sp, colour = subColour, oneLine = true)
    }
}

@Composable internal fun Ic(icon: ImageVector, size: Dp = 20.dp, colour: Color = look.t, label: String? = null) = Icon(icon, contentDescription = label, tint = colour, modifier = Modifier.size(size))

@Composable internal fun Sec(text: String) = W(text, Modifier.padding(start = 2.dp, top = 4.dp), size = 13.sp, weight = FontWeight.SemiBold, colour = look.s)

/* ───────── surfaces ───────── */

/** The soft lift of cards on the light theme; none on navy. */
@Composable
internal fun Modifier.lift(shape: Shape, high: Dp = 5.dp): Modifier = if (look.navy) this else shadow(high, shape, ambientColor = see(Colours.Navy, 0.18f), spotColor = see(Colours.Navy, 0.22f))

@Composable
internal fun Modifier.surface(corner: Dp = 18.dp): Modifier {
    val shape = RoundedCornerShape(corner)
    return lift(shape).clip(shape).background(look.card).border(1.dp, look.line, shape)
}

/** Navy with blue light from the top right: the hero, the money card and the order total. */
internal fun Modifier.navyShine(): Modifier = drawBehind {
    drawRect(Colours.Navy)
    drawRect(Brush.radialGradient(0f to Colours.Blue, 1f to see(Colours.Blue, 0f), center = Offset(size.width, 0f), radius = maxOf(size.width, size.height) * 0.95f))
}

/** The page behind everything. */
@Composable
internal fun Modifier.ground(): Modifier {
    val l = look
    return if (!l.navy) background(l.ground) else drawBehind {
        drawRect(Colours.Navy)
        drawRect(Brush.radialGradient(0f to Colours.Blue, 0.75f to see(Colours.Blue, 0f), center = Offset(size.width * 0.9f, 0f), radius = size.width * 1.2f))
        drawRect(Brush.verticalGradient(0.3f to see(Colours.Text, 0f), 1f to see(Colours.Text, 0.5f)))
    }
}

private val streets by lazy { PathParser().parsePathString("M-10 90L150 50 260 120 400 70M60-10L110 150 60 310M250-10L230 120 320 310M-10 230L170 190 400 240").toPath() }
private val trail by lazy { PathParser().parsePathString("M40 268C90 210 150 240 180 170S290 150 330 40").toPath() }

/** Faint streets with a dotted route. */
@Composable
internal fun BoxScope.StreetMap() = Canvas(Modifier.matchParentSize()) {
    val k = maxOf(size.width / 390f, size.height / 300f)
    withTransform({ translate((size.width - 390f * k) / 2, (size.height - 300f * k) / 2); scale(k, k, Offset.Zero) }) {
        drawPath(streets, see(Colours.OnColour, 0.07f), style = Stroke(12f))
        drawPath(trail, see(Colours.OnColour, 0.16f), style = Stroke(3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 9f))))
    }
}

/* ───────── small pieces ───────── */

/** An item without a photo: a box on light blue (there are no item photos yet). */
@Composable
internal fun ItemTile() = Box(Modifier.size(width = if (wide() < 375) 40.dp else 48.dp, height = 48.dp).background(Colours.LightBlue, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Ic(Icons.Box, 22.dp, Colours.Blue) }

/** A square button with an icon only. */
@Composable
internal fun IcBtn(icon: ImageVector, label: String, onClick: () -> Unit, size: Dp = 48.dp) = Box(
    Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(look.soft).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Ic(icon, 20.dp, look.acc, label) }

internal enum class Bk { Main, Green, Soft, Line, Red }

/** A button. The main one is blue, or white on the navy page. */
@Composable
internal fun SmBtn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Bk = Bk.Main, icon: ImageVector? = null, after: ImageVector? = null,
    big: Boolean = false, busy: Boolean = false, on: Boolean = true, oneLine: Boolean = false,
) {
    val l = look
    val shape = RoundedCornerShape(if (big) 18.dp else 15.dp)
    val press = remember { MutableInteractionSource() }
    val down by press.collectIsPressedAsState()
    val white = kind == Bk.Main && l.navy
    val fill = when (kind) { Bk.Main -> if (white) Colours.OnColour else Colours.Blue; Bk.Green -> Colours.Green; Bk.Soft -> l.soft; Bk.Line -> l.card; Bk.Red -> Colours.LightRed }
    val ink = when (kind) { Bk.Main -> if (white) Colours.Blue else Colours.OnColour; Bk.Green -> Colours.OnColour; Bk.Soft -> l.acc; Bk.Line -> l.t; Bk.Red -> Colours.Red }
    val solid = (kind == Bk.Main && !white) || kind == Bk.Green
    Row(
        modifier.scale(if (down) 0.98f else 1f).alpha(if (on) 1f else 0.45f).heightIn(min = if (big) 56.dp else 50.dp)
            .then(if (solid && on) Modifier.shadow(if (down) 2.dp else 8.dp, shape, ambientColor = see(fill, 0.5f), spotColor = see(fill, 0.55f)) else Modifier)
            .clip(shape).background(fill)
            .then(if (solid) Modifier.background(Brush.verticalGradient(listOf(see(Colours.OnColour, 0.16f), see(Colours.OnColour, 0f)))) else Modifier)
            .then(if (kind == Bk.Line) Modifier.border(1.dp, l.line, shape) else Modifier)
            .clickable(interactionSource = press, indication = null, role = Role.Button, enabled = on && !busy, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) Spinner(ink) else if (icon != null) Ic(icon, 19.dp, ink)
        W(text, if (oneLine) Modifier.weight(1f, fill = false) else Modifier, size = if (big) 16.sp else 15.sp, weight = FontWeight.SemiBold, colour = ink, align = TextAlign.Center, oneLine = oneLine)
        if (after != null) Ic(after, 19.dp, ink)
    }
}

/** The quiet text button under a main one. */
@Composable
internal fun Skip(text: String, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
    W(text, size = 14.sp, weight = FontWeight.SemiBold, colour = look.s, align = TextAlign.Center)
}

internal enum class Bg { Grey, Paid, Wait, Due, Info, White }

@Composable
internal fun Tag(text: String, kind: Bg = Bg.Grey) {
    val (fill, ink) = when (kind) {
        Bg.Paid -> Colours.LightGreen to Colours.Green; Bg.Wait -> Colours.LightOrange to Colours.Orange; Bg.Due -> Colours.LightRed to Colours.Red
        Bg.Info -> Colours.LightBlue to Colours.Blue; Bg.White -> Colours.OnColour to Colours.Blue; Bg.Grey -> Colours.LightSlate to Colours.Text2
    }
    Box(Modifier.background(fill, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) { W(text, size = 11.5.sp, weight = FontWeight.SemiBold, colour = ink, oneLine = true) }
}

internal enum class Nt { Orange, Blue, Red, Green }

/** A coloured line that explains something. */
@Composable
internal fun Note(icon: ImageVector, text: String, kind: Nt = Nt.Orange) {
    val (fill, ink) = when (kind) { Nt.Orange -> Colours.LightOrange to Colours.Orange; Nt.Blue -> Colours.LightBlue to Colours.Blue; Nt.Red -> Colours.LightRed to Colours.Red; Nt.Green -> Colours.LightGreen to Colours.Green }
    Row(Modifier.fillMaxWidth().background(fill, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Ic(icon, 18.dp, ink)
        W(text, Modifier.weight(1f), size = 13.sp, colour = ink)
    }
}

@Composable
internal fun Nothing(title: String, text: String) = Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    W(title, size = 17.sp, weight = FontWeight.Bold, align = TextAlign.Center)
    W(text, colour = look.s, align = TextAlign.Center)
}

/** Two or three choices side by side. */
@Composable
internal fun Seg(items: List<String>, now: Int, onPick: (Int) -> Unit) = Row(Modifier.fillMaxWidth().background(look.soft, RoundedCornerShape(15.dp)).padding(3.dp)) {
    items.forEachIndexed { i, x ->
        val on = i == now
        val shape = RoundedCornerShape(12.dp)
        Box(
            Modifier.weight(1f).heightIn(min = 44.dp).then(if (on) Modifier.shadow(3.dp, shape, ambientColor = see(Colours.Text, 0.12f), spotColor = see(Colours.Text, 0.12f)).background(Colours.OnColour, shape) else Modifier)
                .clip(shape).clickable(role = Role.Tab) { onPick(i) }.semantics { selected = on }.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { Fit(x, size = 14f, colour = if (on) Colours.Blue else look.s, align = TextAlign.Center) }
    }
}

@Composable
internal fun Search(value: String, hint: String, onChange: (String) -> Unit, onScan: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null) {
    val l = look
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(l.card, RoundedCornerShape(15.dp)).border(1.dp, l.line, RoundedCornerShape(15.dp)).padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (end == null) 10.dp else 6.dp),
    ) {
        Ic(Icons.Search, 22.dp, l.s)
        Entry(value, onChange, hint, Modifier.weight(1f))
        if (value.isNotEmpty()) Box(Modifier.size(44.dp).clickable(role = Role.Button) { onChange("") }, contentAlignment = Alignment.Center) { Ic(Icons.Close, 18.dp, l.s, stringResource(R.string.close)) }
        else if (onScan != null) Box(Modifier.size(44.dp).clickable(role = Role.Button, onClick = onScan), contentAlignment = Alignment.Center) { Ic(Icons.Scan, 22.dp, l.s, stringResource(R.string.sm_scan)) }
        end?.invoke()
    }
}

@Composable
private fun Entry(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier, keys: KeyboardOptions = KeyboardOptions.Default, oneLine: Boolean = true) = Box(modifier, contentAlignment = Alignment.CenterStart) {
    if (value.isEmpty()) W(hint, size = 16.sp, colour = look.s, oneLine = oneLine)
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = oneLine, keyboardOptions = keys,
        textStyle = TextStyle(fontFamily = LocalFont.current, fontSize = 16.sp, color = look.t), cursorBrush = SolidColor(look.acc),
    )
}

/** A box to write in: notes and reference numbers. */
@Composable
internal fun Write(value: String, onChange: (String) -> Unit, hint: String, keys: KeyboardOptions = KeyboardOptions.Default, oneLine: Boolean = false) = Box(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).background(look.card, RoundedCornerShape(14.dp)).border(1.dp, look.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
    contentAlignment = Alignment.CenterStart,
) { Entry(value, onChange, hint, Modifier.fillMaxWidth(), keys, oneLine) }

@Composable
internal fun Bar(part: Float, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.soft)) {
    if (part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).background(look.gn, RoundedCornerShape(3.dp)))
}

/** A box of rows with thin lines between them. */
@Composable
internal fun Rows(vararg rows: (@Composable () -> Unit)?) = Column(Modifier.fillMaxWidth().surface().padding(horizontal = 14.dp, vertical = 3.dp)) {
    rows.filterNotNull().forEachIndexed { i, r -> if (i > 0) Line(); r() }
}
@Composable internal fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(look.line))

/** A label and its value on one row. */
@Composable
internal fun Pair2(label: String, value: String, colour: Color = look.t, bold: Boolean = false, size: Float = 14f) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    W(label, Modifier.weight(1f), size = 14.sp, weight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
    W(value, Modifier.widthIn(max = 210.dp), size = size.sp, weight = FontWeight.SemiBold, colour = colour, align = TextAlign.End)
}

/** The square of a choice with a tick. */
@Composable
internal fun Tick(on: Boolean) {
    val box = RoundedCornerShape(7.dp)
    val fill = if (look.navy) Colours.OnColour else Colours.Blue
    Box(Modifier.size(20.dp).background(if (on) fill else see(look.card, 0f), box).border(2.dp, if (on) fill else look.s, box), contentAlignment = Alignment.Center) { if (on) Ic(Icons.Check, 13.dp, if (look.navy) Colours.Blue else Colours.OnColour) }
}

/** The switch at the end of a row; the row itself is tapped. */
@Composable
internal fun Knob(on: Boolean) = Box(Modifier.size(46.dp, 28.dp).background(if (on) Colours.Green else Colours.Text3, CircleShape).padding(3.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).background(Colours.OnColour, CircleShape)) }

/* a card with a blue edge and a coloured head: a visit, a beat day, a request */

@Composable
internal fun BlueCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).lift(shape).clip(shape).background(look.card).border(1.5.dp, if (look.navy) see(Colours.OnColour, 0.5f) else see(Colours.Blue, 0.42f), shape), content = content)
}

@Composable
internal fun BlueHead(icon: ImageVector?, name: String, sub: String, tag: @Composable () -> Unit) = Column(Modifier.background(if (look.navy) see(Colours.OnColour, 0.2f) else Colours.Selected)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Ic(icon, 20.dp, look.acc)
        NameSub(name, sub, 17.sp, FontWeight.Bold, if (look.navy) Colours.Selected else Colours.Text2)
        tag()
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(if (look.navy) see(Colours.OnColour, 0.26f) else see(Colours.Blue, 0.22f)))
}

/** The last row of a card, tapped to go on. */
@Composable
internal fun CardLink(text: String, next: Boolean, onClick: () -> Unit) = Column {
    Line()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        W(text, size = 14.sp, weight = FontWeight.SemiBold, colour = look.acc); if (next) Ic(Icons.Next, 17.dp, look.acc)
    }
}

/** A tappable card: a name, what is under it, and what stands at the end. */
@Composable
internal fun ListCard(name: String, sub: String, onClick: () -> Unit, start: (@Composable () -> Unit)? = null, end: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().surface().clickable(role = Role.Button, onClick = onClick).heightIn(min = 62.dp).padding(horizontal = 13.dp, vertical = 9.dp),
    horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically,
) {
    start?.invoke()
    NameSub(name, sub)
    end()
}

@Composable
internal fun End(content: @Composable ColumnScope.() -> Unit) = Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp), content = content)
@Composable internal fun Amt(text: String, colour: Color = look.t, size: TextUnit = 15.sp, weight: FontWeight = FontWeight.SemiBold) = W(text, size = size, weight = weight, colour = colour, oneLine = true, align = TextAlign.End)

/* ───────── the page ───────── */

/** The white (or clear) top of a page. */
@Composable
internal fun Top(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
    Column(Modifier.fillMaxWidth().lift(shape, 8.dp).background(look.top, shape).statusBarsPadding().padding(top = 7.dp, bottom = 12.dp), content = content)
}

@Composable
internal fun TabTop(title: String) = Top { Box(Modifier.heightIn(min = 44.dp).padding(horizontal = side()), contentAlignment = Alignment.CenterStart) { W(title, size = 24.sp, weight = FontWeight.Bold, oneLine = true) } }

@Composable
internal fun BackTop(title: String, sub: String, onBack: () -> Unit) = Top {
    Row(Modifier.fillMaxWidth().padding(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        IcBtn(Icons.Back, stringResource(R.string.back), onBack, 44.dp)
        NameSub(title, sub, 16.5.sp, FontWeight.Bold)
    }
}

/** A customer on top of their page, with Call; [onMore]: three dots for the rest. */
@Composable
internal fun CustomerTop(name: String, sub: String, onBack: () -> Unit, onCall: () -> Unit, onMore: (() -> Unit)? = null) = Top {
    val small = wide() < 356
    Row(Modifier.fillMaxWidth().padding(horizontal = side()), horizontalArrangement = Arrangement.spacedBy(if (small && onMore != null) 7.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IcBtn(Icons.Back, stringResource(R.string.back), onBack, 44.dp)
        NameSub(name, sub, if (small && onMore != null) 15.5.sp else 16.5.sp, FontWeight.Bold)
        IcBtn(Icons.Phone, stringResource(R.string.sm_call), onCall, 44.dp)
        if (onMore != null) IcBtn(Icons.Dots, stringResource(R.string.sm_more), onMore, 44.dp)
    }
}

/** The five tabs at the bottom. */
@Composable
internal fun TabBar(now: SmPage, onTab: (SmPage) -> Unit) = Column(Modifier.fillMaxWidth().background(look.nav)) {
    Line()
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
        listOf(
            Triple(SmPage.Beat, Icons.Calendar, R.string.sm_today), Triple(SmPage.Beats, Icons.Route, R.string.sm_beats), Triple(SmPage.Reports, Icons.Bill, R.string.sm_reports),
            Triple(SmPage.Items, Icons.Box, R.string.sm_items), Triple(SmPage.Settings, Icons.Gear, R.string.sm_settings),
        ).forEach { (p, icon, name) ->
            val on = p == now
            Column(
                Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Tab) { onTab(p) }.semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.size(46.dp, 26.dp).background(if (on) look.soft else see(look.soft, 0f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Ic(icon, 21.dp, if (on) look.acc else look.s) }
                Fit(stringResource(name), size = 11f, colour = if (on) look.acc else look.s, align = TextAlign.Center)
            }
        }
    }
}

/** Top, a body that fills the rest, then the buttons ([foot]) or the tabs ([tab]); the keyboard pushes the buttons up. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun Frame(s: SmSession, top: @Composable () -> Unit, foot: (@Composable ColumnScope.() -> Unit)? = null, tab: SmPage? = null, body: @Composable () -> Unit) {
    val typing = WindowInsets.isImeVisible
    Column(Modifier.fillMaxSize().ground()) {
        top()
        Box(Modifier.weight(1f).fillMaxWidth().then(if (foot == null && (tab == null || typing)) Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)) else Modifier)) { body() }
        if (foot != null) Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)).padding(start = side(), end = side(), top = 10.dp, bottom = 12.dp),
            content = foot,
        )
        if (tab != null && !typing) TabBar(tab, s::root)
    }
}

/** A long list; pulling it down asks the server again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Listing(s: SmSession, pad: PaddingValues? = null, gap: Dp = 9.dp, state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val pull = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    if (!s.loading) pulled = false
    PullToRefreshBox(
        pulled && s.loading, { pulled = true; s.refresh() }, Modifier.fillMaxSize(), pull,
        indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = pulled && s.loading, modifier = Modifier.align(Alignment.TopCenter), containerColor = Colours.Card, color = Colours.Blue) },
    ) { LazyColumn(Modifier.fillMaxSize(), state, contentPadding = pad ?: PaddingValues(start = side(), end = side(), top = 13.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(gap), content = content) }
}

@Composable
internal fun Scroll(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = side(), end = side(), top = 13.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)

/* ───────── sheets ───────── */

/** Opens a sheet while [v] is there, and keeps it while the sheet closes. */
@Composable
internal fun <V : Any> PopFor(v: V?, content: @Composable (V) -> Unit) {
    var last by remember { mutableStateOf(v) }
    if (v != null && v != last) last = v
    Pop(v != null) { last?.let { content(it) } }
}

/** A white sheet from the bottom, the same on both themes. */
@Composable
internal fun SmSheet(onClose: () -> Unit, busy: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Dim(onClose, canClose = !busy) {
    Island {
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(top = 24.dp).clip(shape).background(Colours.Card)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState()).padding(start = side(), end = side(), top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).background(Colours.Border, RoundedCornerShape(2.dp)))
            content()
        }
    }
}

@Composable
internal fun SheetTitle(title: String, sub: String? = null, oneLine: Boolean = false) = Column {
    W(title, size = 20.sp, weight = FontWeight.Bold, oneLine = oneLine)
    if (!sub.isNullOrBlank()) W(sub, Modifier.padding(top = 3.dp), size = 14.sp, colour = look.s)
}

/** The navy card with one big amount. */
@Composable
internal fun Money(over: String, amount: String, under: @Composable () -> Unit = {}) = MoneyCard { 
    W(over, size = 13.sp, colour = Colours.Selected)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        W("₹", size = 28.sp, weight = FontWeight.SemiBold, colour = Colours.BrightGreen)
        Fit(amount, Modifier.weight(1f, fill = false), size = 50f, weight = FontWeight.Bold, colour = Colours.OnColour)
    }
    // room for the comma's tail under a big amount
    Box(Modifier.height(4.dp))
    under()
}

@Composable
internal fun MoneyCard(content: @Composable ColumnScope.() -> Unit) = Shine { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content) }

/** The navy card itself, with the street map. */
@Composable
internal fun Shine(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().lift(shape, 10.dp).clip(shape).then(if (look.navy) Modifier.background(see(Colours.OnColour, 0.1f)).border(1.dp, look.line, shape) else Modifier.navyShine())) {
        StreetMap()
        content()
    }
}

internal fun DrawScope.ring(part: Float) {
    val w = 7.dp.toPx() * size.width / 78.dp.toPx()
    val pad = w
    val box = androidx.compose.ui.geometry.Size(size.width - pad * 2, size.height - pad * 2)
    drawArc(see(Colours.OnColour, 0.17f), 0f, 360f, false, Offset(pad, pad), box, style = Stroke(w))
    if (part > 0f) drawArc(Colours.BrightGreen, -90f, 360f * part.coerceAtMost(1f), false, Offset(pad, pad), box, style = Stroke(w, cap = StrokeCap.Round))
}
