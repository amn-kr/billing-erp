package billingo.app.ui.money

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import billingo.app.data.MoneyAccount
import billingo.app.ui.docs.DocMaths
import billingo.app.ui.docs.PasscodeSheet
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ButtonRow
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LocalClose
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.raised
import billingo.app.ui.sale.Line
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the money screens (step 8.8) share: short words, account names, a small window, the passcode, one-time keys. */

internal fun say(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
internal fun why(ctx: Context, e: ApiError) = if (e.status == 0) ctx.getString(R.string.no_internet) else e.message
internal fun m2(v: BigDecimal) = Format.inr(v, paise = false)
internal fun n(s: String?) = DocMaths.num(s)
@Composable
internal fun hindi() = LocalConfiguration.current.locales[0].language == "hi"
internal val AmountKeys = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** Cash In Hand in the phone's language; a bank by its own name. */
@Composable
internal fun accountName(a: MoneyAccount?) = when { a == null -> "—"; a.cash -> stringResource(R.string.m_cash); else -> a.name }

/** The kinds of bank account the server knows, and their words here. */
internal val BANK_TYPES = listOf("Current account" to R.string.ac_current, "Savings account" to R.string.ac_savings, "Overdraft (OD)" to R.string.ac_od, "Cash credit (CC)" to R.string.ac_cc)
@Composable
internal fun accountSub(a: MoneyAccount): String {
    val kind = if (a.cash) stringResource(R.string.ac_counter) else BANK_TYPES.firstOrNull { it.first == a.sub }?.let { stringResource(it.second) } ?: a.sub
    return listOf(kind, MoneyMaths.mask(a.accountNo)).filter { it.isNotBlank() }.joinToString(" · ")
}

/** A save's one-time key: the same while the same save is tried again, a new one when it was changed. */
internal class OnceKey {
    private var sent = "" to ""
    fun of(body: String): String { if (sent.first != body) sent = body to UUID.randomUUID().toString(); return sent.second }
}

/** A change that may need the transaction passcode: tried without it first; the server says when it is needed. */
@Stable
internal class Guard(private val scope: CoroutineScope, private val ctx: Context) {
    var open by mutableStateOf(false)
    var err by mutableStateOf<String?>(null)
    var tries by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
        private set
    private var work: suspend (String?) -> Unit = {}

    fun run(work: suspend (String?) -> Unit) { this.work = work; go(null) }
    fun go(passcode: String?) {
        if (busy) return
        busy = true
        scope.launch {
            try { work(passcode); open = false; err = null } catch (e: ApiError) {
                if (e.code == Api.PASSCODE) { err = if (passcode == null) null else e.message; if (passcode != null) tries++; open = true }
                else { open = false; say(ctx, why(ctx, e)) }
            } finally { busy = false }
        }
    }
}

@Composable
internal fun rememberGuard(): Guard {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    return remember { Guard(scope, ctx) }
}

/** The passcode's number pad, when [g] asks for it. */
@Composable
internal fun GuardSheet(g: Guard, title: String, text: String) {
    if (!g.open) return
    BackHandler { g.open = false }
    PasscodeSheet(title, text, g.err, g.tries, g.busy, { g.open = false; g.err = null }) { g.go(it) }
}

/** A small window with fields in it (.dlg): a question, the fields, and two buttons. */
@Composable
internal fun FormBox(title: String, text: String, keep: String, act: String, onClose: () -> Unit, onAct: () -> Unit, busy: Boolean, danger: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    BackHandler { if (!busy) onClose() }
    Dim({ onClose() }, centre = true, canClose = !busy) {
        val close = LocalClose.current
        val shape = RoundedCornerShape(Size.RadiusLarge)
        Column(
            Modifier.statusBarsPadding().imePadding().padding(16.dp).fillMaxWidth().raised(shape, more = true).background(Colours.Card, shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            T(title, size = 17.sp, weight = FontWeight.Bold)
            if (text.isNotEmpty()) T(text, size = 13.sp, colour = Colours.Text2)
            content()
            ButtonRow {
                Btn(keep, { if (!busy) close(onClose) }, Modifier.weight(1f), Kind.Line)
                Btn(act, onAct, Modifier.weight(1f), if (danger) Kind.Delete else Kind.Blue, busy = busy)
            }
        }
    }
}

/** A sheet with fields and one button: it scrolls when the keyboard leaves little room. */
@Composable
internal fun FormSheet(title: String, act: String, onClose: () -> Unit, onAct: () -> Unit, busy: Boolean, content: @Composable ColumnScope.() -> Unit) {
    BackHandler { if (!busy) onClose() }
    Dim({ onClose() }, canClose = !busy) {
        Box(Modifier.statusBarsPadding().imePadding()) {
            Sheet(title, close = { IconBtn(Icons.Close, stringResource(R.string.close), { if (!busy) onClose() }) }) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
                Btn(act, onAct, Modifier.fillMaxWidth(), Kind.Blue, Icons.Check, busy = busy)
            }
        }
    }
}

/** A note on a soft fill (.okb green, .warnb orange). */
@Composable
internal fun Note(text: String, good: Boolean = false) =
    T(text, Modifier.fillMaxWidth().background(if (good) Colours.LightGreen else Colours.LightOrange, RoundedCornerShape(Size.RadiusSmall)).padding(horizontal = 12.dp, vertical = 10.dp), size = 13.sp, colour = if (good) Colours.Green else Colours.Orange)

/** Two fields side by side. */
@Composable
internal fun Two(a: @Composable () -> Unit, b: @Composable () -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) { Box(Modifier.weight(1f)) { a() }; Box(Modifier.weight(1f)) { b() } }

/** The search box and the choice beside it, as on every list. */
@Composable
internal fun SearchAndChoice(query: String, onQuery: (String) -> Unit, choice: String, onChoice: () -> Unit) = Two(
    { Field(null, query, onQuery, placeholder = stringResource(R.string.search), leading = Icons.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search)) },
    { ChoiceField(null, choice, onChoice) },
)

/** A label and an account: the label keeps its place, a long bank name goes onto a second line. [onTap] opens it (blue). */
@Composable
internal fun AccountTL(k: String, name: String, onTap: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().then(if (onTap != null) Modifier.heightIn(min = Size.Tap).clickable(role = Role.Button, onClick = onTap) else Modifier), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        T(k, size = 14.sp)
        T(name, Modifier.weight(1f), size = 14.sp, weight = FontWeight.Bold, colour = if (onTap != null) Colours.Blue else Colours.Text, align = TextAlign.End)
    }
