package billingo.app.ui.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Me
import billingo.app.data.MyInvite
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.Logo
import billingo.app.ui.parts.RaisedCard
import billingo.app.ui.parts.T
import billingo.app.ui.signin.LanguageChip
import billingo.app.ui.signin.StartPage
import billingo.app.ui.theme.Colours

/* The two pages between Sign In and Home, for staff (design reference/design/mobile-join.html, 25 Dec 2026). */

@Composable
private fun Head(title: String, sub: String) {
    Logo(size = 72.dp, corner = 22.dp, letter = 32f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        T(title, size = 22.sp, weight = FontWeight.Bold, align = TextAlign.Center)
        T(sub, size = 13.sp, colour = Colours.Text2, align = TextAlign.Center)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) = RaisedCard(Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

/** Choose A New Password: after signing in with a temporary one. [ask]: the temporary one too. */
@Composable
fun NewPasswordScreen(ask: Boolean, busy: Boolean, problem: String?, onSave: (temporary: String, password: String, again: String) -> Unit, onSignOut: () -> Unit, onLanguage: () -> Unit) = StartPage {
    var temporary by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var again by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun Secret(label: Int, value: String, onChange: (String) -> Unit, hint: Int? = null, eye: Boolean = false, last: Boolean = false) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Field(
            stringResource(label), value, onChange,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (last) ImeAction.Done else ImeAction.Next),
            password = true, shown = shown, onToggleShown = { shown = !shown },
            showLabel = if (eye) stringResource(R.string.show_password) else "", hideLabel = stringResource(R.string.hide_password),
        )
        if (hint != null) T(stringResource(hint), size = 12.sp, colour = Colours.Text3)
    }

    Head(stringResource(R.string.np_title), stringResource(R.string.np_sub))
    Card {
        if (ask) Secret(R.string.stf_temp, temporary, { temporary = it }, R.string.np_temporary_hint)
        Secret(R.string.np_new, password, { password = it }, R.string.np_new_hint, eye = true)
        Secret(R.string.np_again, again, { again = it }, last = true)
        if (problem != null) T(problem, colour = Colours.Red, size = 13.sp)
        Btn(stringResource(R.string.np_save), { onSave(temporary, password, again) }, Modifier.fillMaxWidth(), pill = true, busy = busy)
    }
    LinkButton(stringResource(R.string.sign_out), { if (!busy) onSignOut() })
    LanguageChip(stringResource(R.string.language_name), onLanguage)
}

/** Join This Shop: an invite is waiting. Not Now only for someone who already has a shop to open. */
@Composable
fun JoinScreen(me: Me, invite: MyInvite, busy: Boolean, problem: String?, onJoin: (name: String) -> Unit, onNotNow: () -> Unit, onSignOut: () -> Unit, onLanguage: () -> Unit) = StartPage {
    var name by rememberSaveable { mutableStateOf(me.user.name.ifBlank { invite.name }) }
    Head(stringResource(R.string.join_title), stringResource(R.string.join_sub))
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShopCircle(invite.businessName)
            Column(Modifier.weight(1f)) {
                T(invite.businessName, weight = FontWeight.Bold)
                T(stringResource(R.string.join_as, role(invite.role)), size = 12.sp, colour = Colours.Text3)
            }
        }
        when (invite.role) { "billing_staff" -> R.string.stf_b_line; "field_salesman" -> R.string.stf_f_line; else -> null }
            ?.let { T(stringResource(it), size = 13.sp, colour = Colours.Text2) }
        Field(
            stringResource(R.string.your_name), name, { name = it.take(120) },
            keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )
        if (problem != null) T(problem, colour = Colours.Red, size = 13.sp)
        Btn(stringResource(R.string.join_go), { onJoin(name) }, Modifier.fillMaxWidth(), pill = true, busy = busy)
    }
    if (me.business != null) LinkButton(stringResource(R.string.join_not_now), onNotNow)
    LinkButton(stringResource(R.string.sign_out), { if (!busy) onSignOut() })
    LanguageChip(stringResource(R.string.language_name), onLanguage)
}
