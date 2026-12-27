package billingo.app.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.BuildConfig
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.ui.parts.Format
import billingo.app.data.Notice
import billingo.app.ui.docs.shareText
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ButtonRow
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.LocalAround
import billingo.app.ui.parts.LocalClose
import billingo.app.ui.parts.T
import billingo.app.ui.parts.raised
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size

/* The special states of design 7.4j (step 8.10-5): full screens, and the messages over an open page. */

/** An icon in a round, a heading, a line under it, then the screen's own content. */
@Composable
private fun Stated(icon: ImageVector, ink: Color, fill: Color, title: String, text: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(72.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(32.dp))
        }
        T(title, size = 20.sp, weight = FontWeight.Bold, align = TextAlign.Center)
        T(text, size = 14.sp, colour = Colours.Text2, align = TextAlign.Center)
        content()
    }
}

@Composable
private fun Full(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Colours.Page).systemBarsPadding(), contentAlignment = Alignment.Center) {
        Box(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) { content() }
    }
}

/** You Were Signed Out: the owner reset the password, or the sign-in ended. */
@Composable
fun SignedOutScreen(reset: Boolean, onSignIn: () -> Unit) = Full {
    Stated(Icons.User, Colours.Blue, Colours.LightBlue, stringResource(R.string.st_out), stringResource(if (reset) R.string.st_out_reset else R.string.st_out_text)) {
        Btn(stringResource(R.string.sign_in), onSignIn, Modifier.fillMaxWidth())
    }
}

/** Update Needed: this version is older than the oldest the server allows. */
@Composable
fun UpdateNeededScreen(onDownload: () -> Unit) = Full {
    Stated(Icons.Box, Colours.Blue, Colours.LightBlue, stringResource(R.string.st_update), stringResource(R.string.st_update_text)) {
        Btn(stringResource(R.string.st_update_get), onDownload, Modifier.fillMaxWidth())
    }
}

/** Your Free Trial Has Ended: what still works. */
@Composable
fun TrialEndedScreen(onView: () -> Unit) = Full {
    Stated(Icons.Lock, Colours.Blue, Colours.LightBlue, stringResource(R.string.st_trial), stringResource(R.string.st_trial_text)) {
        val shape = RoundedCornerShape(Size.Radius)
        Column(Modifier.fillMaxWidth().raised(shape).background(Colours.Card, shape).padding(horizontal = 12.dp)) {
            for (w in listOf(R.string.st_trial_view, R.string.st_trial_share, R.string.st_trial_backup)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Check, contentDescription = null, tint = Colours.Green, modifier = Modifier.size(18.dp))
                    T(stringResource(w), size = 14.sp)
                }
            }
        }
        Btn(stringResource(R.string.st_trial_open), onView, Modifier.fillMaxWidth())
    }
}

/** Something Went Wrong: a page the server could not answer. The code and time go into the report. */
@Composable
fun SomethingWrong(e: ApiError, onRetry: () -> Unit) {
    val ctx = LocalContext.current
    val home = LocalAround.current.onHome
    val hi = LocalConfiguration.current.locales[0].language == "hi"
    val now = remember(e) { java.util.Date() }
    val time = remember(e) { java.text.SimpleDateFormat("h:mm a", java.util.Locale.ENGLISH).format(now) }
    val code = if (e.code == Api.BAD_ANSWER) "BG-ANSWER" else "BG-${e.status}"
    val line = stringResource(R.string.st_wrong_code, code, "${Format.date(Format.todayIso(), hi)}, $time")
    Box(Modifier.fillMaxWidth().padding(12.dp)) {
        Stated(Icons.Close, Colours.Red, Colours.LightRed, stringResource(R.string.st_wrong), stringResource(R.string.st_wrong_text)) {
            Btn(stringResource(R.string.try_again), onRetry, Modifier.fillMaxWidth())
            Btn(stringResource(R.string.st_home), home, Modifier.fillMaxWidth(), Kind.Line)
            T(line, size = 12.sp, colour = Colours.Text2, align = TextAlign.Center)
            LinkButton(stringResource(R.string.st_report), { shareText(ctx, "BillinGo ${BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE}\n$line") })
        }
    }
}

/** The message over the open page: This Shop Is On A PC Now, Ask The Owner, Could Not Save. */
@Composable
fun NoticeBox(n: Notice, onAnswer: (again: Boolean) -> Unit) {
    Dim({ onAnswer(false) }, centre = true) {
        when (n) {
            Notice.OnPc -> OkBox(stringResource(R.string.st_pc), stringResource(R.string.st_pc_text)) { onAnswer(false) }
            Notice.AskOwner -> OkBox(stringResource(R.string.st_ask), stringResource(R.string.st_ask_text)) { onAnswer(false) }
            Notice.NotSaved -> ConfirmBox(
                stringResource(R.string.st_lost), stringResource(R.string.st_lost_text), stringResource(R.string.st_back), stringResource(R.string.try_again),
                { onAnswer(false) }, { onAnswer(true) }, danger = false,
            )
        }
    }
}

@Composable
private fun OkBox(title: String, text: String, onOk: () -> Unit) {
    val close = LocalClose.current
    val shape = RoundedCornerShape(Size.RadiusLarge)
    Column(
        Modifier.padding(16.dp).fillMaxWidth().raised(shape, more = true).background(Colours.Card, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T(title, size = 17.sp, weight = FontWeight.Bold)
        T(text, size = 13.sp, colour = Colours.Text2)
        ButtonRow { Btn(stringResource(R.string.st_ok), { close(onOk) }, Modifier.weight(1f)) }
    }
}
