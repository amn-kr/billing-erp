package billingo.app.ui.team

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.ui.parts.navy
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.T
import billingo.app.ui.parts.raised
import billingo.app.ui.sale.TL
import billingo.app.ui.salesman.shortDay
import billingo.app.ui.start.role
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import billingo.app.ui.theme.Size
import java.math.BigDecimal

/* The staff pages' own parts (design mobile-staff.html): only what the app's other parts do not have. */

internal fun rs(v: BigDecimal): String = (if (v.signum() < 0) "−" else "") + "₹" + Format.inr(v.abs(), paise = false)
internal fun rs(v: String?): String = rs(TeamMaths.num(v))

/** "Billing staff" as the server words a login's job → in the phone's language; a helper's own job as it was typed. */
@Composable
internal fun jobWord(job: String): String {
    val key = job.trim().lowercase().replace(' ', '_')
    return when (key) {
        "owner", "manager", "billing_staff", "accountant", "field_salesman" -> role(key)
        "helper" -> stringResource(R.string.tm_helper)
        "driver" -> stringResource(R.string.tm_driver)
        else -> job
    }
}

/** Round, with the person's initials (.av). */
@Composable
internal fun Av(name: String) {
    val w = name.trim().split(' ').filter { it.isNotBlank() }
    val t = (w.firstOrNull()?.take(1).orEmpty() + (if (w.size > 1) w.last().take(1) else "")).uppercase().ifEmpty { "?" }
    Box(Modifier.size(36.dp).background(Colours.LightBlue, CircleShape), contentAlignment = Alignment.Center) { T(t, size = 13.sp, weight = FontWeight.Bold, colour = Colours.Blue, oneLine = true) }
}

/** A thin bar, how far along something is (.pb); [low]: orange; [navy]: on the navy card. */
@Composable
internal fun Bar(pct: Int, low: Boolean = false, navy: Boolean = false) {
    val back = if (navy) see(Colours.OnColour, 0.2f) else Colours.LightSlate
    val front = if (navy) Colours.BrightGreen else if (low) Colours.Orange else Colours.Blue
    Box(
        Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(back)
            .drawBehind { val w = size.width * pct.coerceIn(0, 100) / 100f; if (w > 0) drawRoundRect(front, size = size.copy(width = w), cornerRadius = CornerRadius(3.dp.toPx())) },
    )
}

/** "Planned Visits Done  83% 30 Of 36" with its bar; nothing to count: None Yet. */
@Composable
internal fun ShareRow(label: String, part: Int, whole: Int, low: Int) {
    val p = TeamMaths.share(BigDecimal(part), BigDecimal(whole))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            T(label, Modifier.weight(1f), size = 14.sp)
            if (p == null) T(stringResource(R.string.tm_none_yet), size = 14.sp, colour = Colours.Text3)
            else {
                T("$p%", size = 14.sp, weight = FontWeight.Bold, numbers = true)
                T(stringResource(R.string.tm_of, part.toString(), whole.toString()), size = 12.sp, colour = Colours.Text3, numbers = true)
            }
        }
        if (p != null) Bar(p, p < low)
    }
}

/** A navy card with one big amount (.nv). */
@Composable
internal fun NavyCard(label: String, amount: String, content: @Composable ColumnScope.() -> Unit = {}) {
    val shape = RoundedCornerShape(Size.RadiusLarge)
    Column(Modifier.fillMaxWidth().navy(shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(label, size = 13.sp, colour = Colours.Selected)
        T(amount, size = 26.sp, weight = FontWeight.Bold, colour = Colours.OnColour, numbers = true, oneLine = true)
        content()
    }
}

/** An orange note with a small button beside it (.ban.wake). */
@Composable
internal fun Notice(icon: ImageVector, title: String, text: String, button: String, onTap: () -> Unit) {
    val shape = RoundedCornerShape(Size.Radius)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Colours.LightOrange).drawBehind { drawRect(Colours.Orange, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Colours.Orange, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            T(title, size = 14.sp, weight = FontWeight.Bold, colour = Colours.Orange)
            T(text, size = 14.sp, colour = Colours.Orange)
        }
        Btn(button, onTap, kind = Kind.Line, small = true)
    }
}

/** A white card that opens something (.box.b). */
@Composable
internal fun CardBtn(onTap: (() -> Unit)?, gap: Int = 10, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Size.Radius)
    Column(
        Modifier.fillMaxWidth().raised(shape).background(Colours.Card, shape).border(1.dp, Colours.Border, shape).then(if (onTap != null) Modifier.clip(shape).clickable(onClick = onTap) else Modifier).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(gap.dp), content = content,
    )
}

/** A person at the top of a card: initials, name, a small line, and something at the right. */
@Composable
internal fun Who(name: String, sub: String, end: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Av(name)
        Column(Modifier.weight(1f)) {
            T(name, weight = FontWeight.SemiBold, oneLine = true)
            if (sub.isNotBlank()) T(sub, size = 12.sp, colour = Colours.Text3)
        }
        end()
    }

/** A list row with initials in front (.li.b); [sub]: the small lines under the name. */
@Composable
internal fun PersonRow(name: String, sub: List<String>, onTap: (() -> Unit)?, orange: String? = null, end: @Composable () -> Unit) {
    val shape = RoundedCornerShape(Size.Radius)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).raised(shape).background(Colours.Card, shape).border(1.dp, Colours.Border, shape)
            .then(if (onTap != null) Modifier.clip(shape).clickable(onClick = onTap) else Modifier).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Av(name)
        Column(Modifier.weight(1f)) {
            T(name, weight = FontWeight.SemiBold, oneLine = true)
            sub.filter { it.isNotBlank() }.forEach { T(it, size = 12.sp, colour = Colours.Text3) }
            if (orange != null) T(orange, size = 12.sp, colour = Colours.Orange)
        }
        Column(Modifier.widthIn(max = 160.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) { end() }
    }
}

/** Present, Half Day, Absent, Paid Leave: word, short letter, fill and ink. */
internal data class MarkLook(val word: Int, val letter: Int, val fill: Color, val ink: Color, val badge: BadgeKind)
internal fun markLook(k: String) = when (k) {
    "present" -> MarkLook(R.string.mk_present, R.string.mk_p, Colours.LightGreen, Colours.Green, BadgeKind.Paid)
    "half" -> MarkLook(R.string.mk_half, R.string.mk_h, Colours.LightOrange, Colours.Orange, BadgeKind.Credit)
    "absent" -> MarkLook(R.string.mk_absent, R.string.mk_a, Colours.LightRed, Colours.Red, BadgeKind.Due)
    else -> MarkLook(R.string.mk_leave, R.string.mk_l, Colours.LightBlue, Colours.Blue, BadgeKind.Info)
}
@Composable
internal fun MarkBadge(mark: String?) = if (mark == null) Badge(stringResource(R.string.mk_none), BadgeKind.Grey) else markLook(mark).let { Badge(stringResource(it.word), it.badge) }

/** The four buttons of a day's attendance (.mk4). */
@Composable
internal fun MarkButtons(mark: String?, locked: Boolean, onMark: (String) -> Unit) =
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        TeamMaths.MARKS.forEach { k ->
            val l = markLook(k); val on = mark == k
            val shape = RoundedCornerShape(Size.RadiusSmall)
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = Size.Tap).background(if (on) l.fill else Colours.Card, shape).border(1.dp, if (on) l.ink else Colours.Border, shape)
                    .clickable(enabled = !locked, role = Role.RadioButton) { onMark(k) }.semantics { selected = on; if (locked) disabled() }.padding(2.dp),
                contentAlignment = Alignment.Center,
            ) { T(stringResource(l.word), size = 12.sp, weight = FontWeight.SemiBold, colour = if (on) l.ink else if (locked) Colours.Text3 else Colours.Text2, align = TextAlign.Center) }
        }
    }

/** The seven days (.dy7), Monday first: only shown, or to choose from. */
@Composable
internal fun DayChips(on: Collection<Int>, onTap: ((Int) -> Unit)? = null) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TeamMaths.WEEK.forEach { d ->
            val yes = d in on
            val shape = RoundedCornerShape(Size.RadiusSmall)
            Box(
                Modifier.weight(1f).heightIn(min = if (onTap != null) Size.Tap else 28.dp)
                    .background(if (yes) Colours.Selected else if (onTap != null) Colours.Card else Colours.LightSlate, shape)
                    .then(if (onTap != null) Modifier.border(1.dp, if (yes) Colours.Blue else Colours.Border, shape).clickable(role = Role.Checkbox) { onTap(d) }.semantics { selected = yes } else Modifier),
                contentAlignment = Alignment.Center,
            ) { T(shortDay(d), size = 12.sp, weight = FontWeight.SemiBold, colour = if (yes) Colours.Blue else if (onTap != null) Colours.Text2 else Colours.Text3, oneLine = true) }
        }
    }

/** ‹ Dec 2026 › (.stepr); null: no further that way. */
@Composable
internal fun StepBar(text: String, onEarlier: (() -> Unit)?, onLater: (() -> Unit)?) {
    val shape = RoundedCornerShape(Size.Radius)
    val before = stringResource(R.string.tm_earlier); val after = stringResource(R.string.tm_later)
    @Composable
    fun arrow(icon: ImageVector, label: String, tap: (() -> Unit)?) = Box(
        Modifier.width(Size.Tap).heightIn(min = Size.Tap).then(if (tap != null) Modifier.clickable(role = Role.Button, onClick = tap) else Modifier).semantics { contentDescription = label; if (tap == null) disabled() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (tap != null) Colours.Blue else Colours.Border, modifier = Modifier.size(20.dp)) }
    Row(Modifier.fillMaxWidth().background(Colours.Card, shape).border(1.dp, Colours.Border, shape), verticalAlignment = Alignment.CenterVertically) {
        arrow(Icons.Back, before, onEarlier)
        T(text, Modifier.weight(1f), weight = FontWeight.Bold, align = TextAlign.Center, numbers = true)
        arrow(Icons.Next, after, onLater)
    }
}

/** A ring with the share of the target in it (.arcw). */
@Composable
internal fun Ring(pct: Int, low: Boolean) = Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(64.dp)) {
        val w = 7.dp.toPx(); val s = Stroke(w, cap = StrokeCap.Round)
        val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2); val sz = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
        drawArc(Colours.LightSlate, 0f, 360f, false, at, sz, style = Stroke(w))
        if (pct > 0) drawArc(if (low) Colours.Orange else Colours.Green, -90f, 3.6f * pct.coerceAtMost(100), false, at, sz, style = s)
    }
    T("$pct%", size = if (pct > 999) 12.sp else 15.sp, weight = FontWeight.Bold, numbers = true, oneLine = true)
}

/** The label over a part that is not a text box. */
@Composable
internal fun Lab(text: String) = T(text, size = 13.sp, weight = FontWeight.SemiBold, colour = Colours.Text2)
@Composable
internal fun Hint(text: String) = T(text, size = 12.sp, colour = Colours.Text3)
@Composable
internal fun Err(text: String?) { if (text != null) T(text, size = 13.sp, weight = FontWeight.SemiBold, colour = Colours.Red) }

/** A date to choose with the phone's calendar; [none]: what an empty one says. [last]: no day after it. */
@Composable
internal fun DateField(label: String, date: String?, hi: Boolean, last: String? = null, none: String = "", modifier: Modifier = Modifier, onDate: (String) -> Unit) {
    val ctx = LocalContext.current
    Box(modifier) {
        Field(label, date?.let { Format.date(it, hi) } ?: none, {}, leading = Icons.Calendar, readOnly = true)
        Box(Modifier.matchParentSize().clickable(role = Role.Button, onClickLabel = label) {
            val (y, m, d) = (date ?: Format.todayIso()).split("-").map { it.toInt() }
            DatePickerDialog(ctx, { _, yy, mm, dd -> onDate("%04d-%02d-%02d".format(java.util.Locale.ROOT, yy, mm + 1, dd)) }, y, m - 1, d).apply {
                if (last != null) { val (ly, lm, ld) = last.split("-").map { it.toInt() }; datePicker.maxDate = java.util.Calendar.getInstance().apply { set(ly, lm - 1, ld, 23, 59) }.timeInMillis }
            }.show()
        })
    }
}

/** "Dec 2026" from "2026-12" */
internal fun monthName(m: String, hi: Boolean): String = Format.date("$m-01", hi).substringAfter(' ')

/** A label and a long value that may wrap (.two). */
@Composable
internal fun Tl2(k: String, v: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    T(k, size = 14.sp)
    T(v, Modifier.weight(1f), size = 14.sp, weight = FontWeight.Bold, align = TextAlign.End)
}
@Composable
internal fun Tl(k: String, v: String, colour: Color = Colours.Text) = TL(k, v, colour)

/** A page with no buttons at its foot: its end stays clear of the phone's own bar. */
@Composable
internal fun Modifier.clearOfBar(on: Boolean = true) = if (on) navigationBarsPadding() else this
