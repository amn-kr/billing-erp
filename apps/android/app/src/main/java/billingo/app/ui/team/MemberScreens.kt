package billingo.app.ui.team

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.Cancelled
import billingo.app.data.Me
import billingo.app.data.TeamEvent
import billingo.app.data.TempPassword
import billingo.app.ui.money.hindi
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Due
import billingo.app.ui.parts.EmptyState
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.T
import billingo.app.ui.parts.Tabs
import billingo.app.ui.parts.load
import billingo.app.ui.reports.Card
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.start.role
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size

/* Team (step 8.10b, design V.team, V.invite, V.pers): who can open the books. Only the owner changes anything. */

private val INVITED = listOf("billing_staff", "field_salesman")

@Composable
fun TeamScreen(api: Api, me: Me, version: Int, onBack: () -> Unit, onPerson: (TeamMaths.Someone) -> Unit, onInvite: () -> Unit) {
    val hi = hindi()
    val list = load(version = version) { api.members() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val t = list.data?.let(TeamMaths::team)
    Frame(stringResource(R.string.m_team), stringResource(R.string.stf_sub), onBack, foot = if (me.role != "owner") null else ({ Btn(stringResource(R.string.stf_invite), onInvite, Modifier.weight(1f), Kind.Blue, Icons.Plus) })) {
        LazyColumn(Modifier.fillMaxSize().clearOfBar(me.role != "owner"), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (t == null) { item { Waiting(list) }; return@LazyColumn }
            item { Tabs(listOf(stringResource(R.string.stf_working, t.working.size), stringResource(R.string.stf_invited, t.invited.size), stringResource(R.string.stf_past, t.past.size)), tab) { tab = it } }
            val shown = when (tab) { 0 -> t.working; 1 -> t.invited; else -> t.past }
            if (shown.isEmpty()) item {
                if (tab == 1) EmptyState(Icons.User, stringResource(R.string.stf_none_wait), stringResource(R.string.stf_none_wait_sub), null, null)
                else EmptyState(Icons.User, stringResource(R.string.stf_none_past), stringResource(R.string.stf_none_past_sub), null, null)
            }
            items(shown, key = { it.id }) { p ->
                val mine = p.member?.userId == me.user.id
                val line = when (p.state) {
                    TeamMaths.State.Working -> if (mine) stringResource(R.string.stf_you) else if (p.role == "owner") "" else stringResource(R.string.stf_since, Format.date(TeamMaths.since(p), hi))
                    TeamMaths.State.Invited -> p.history.firstOrNull()?.let { stringResource(R.string.stf_invited_on, Format.date(TeamMaths.day(it.at), hi)) } ?: ""
                    TeamMaths.State.Removed -> TeamMaths.periods(p.history).lastOrNull()?.let { (a, b) -> Format.date(a, hi) + (b?.let { " – " + Format.date(it, hi) } ?: "") } ?: ""
                    else -> stringResource(R.string.stf_never)
                }
                PersonRow(p.name, listOf(p.email, line), if (p.role == "owner") null else ({ onPerson(p) })) {
                    if (p.state == TeamMaths.State.Working || p.state == TeamMaths.State.Invited) Badge(role(p.role), if (p.role == "owner") BadgeKind.Info else BadgeKind.Grey) else StateBadge(p.state)
                }
            }
            item { SectionTitle(stringResource(R.string.stf_roles)) }
            item { RoleBox("billing_staff", R.string.stf_b_can, R.string.stf_b_not) }
            item { RoleBox("field_salesman", R.string.stf_f_can, R.string.stf_f_not) }
        }
    }
}

@Composable
private fun StateBadge(s: TeamMaths.State) = when (s) {
    TeamMaths.State.Working -> Badge(stringResource(R.string.stf_st_working), BadgeKind.Paid)
    TeamMaths.State.Invited -> Badge(stringResource(R.string.stf_st_wait), BadgeKind.Credit)
    TeamMaths.State.Removed -> Badge(stringResource(R.string.stf_st_removed), BadgeKind.Due)
    TeamMaths.State.Cancelled -> Badge(stringResource(R.string.b_cancelled), BadgeKind.Grey)
    TeamMaths.State.Expired -> Badge(stringResource(R.string.stf_st_expired), BadgeKind.Grey)
}

@Composable
private fun RoleBox(key: String, can: Int, not: Int) = BoxCol {
    T(role(key), weight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Check, contentDescription = null, tint = Colours.Green, modifier = Modifier.size(18.dp)); T(stringResource(can), size = 13.sp, colour = Colours.Text2) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Lock, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp)); T(stringResource(not), size = 13.sp, colour = Colours.Text2) }
}

/** Billing Staff or Field Salesman, each with what it does; the other roles are coming. */
@Composable
private fun RolePick(now: String, onPick: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    INVITED.forEach { k ->
        val on = now == k
        val shape = RoundedCornerShape(Size.Radius)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).background(if (on) Colours.LightBlue else Colours.Card, shape).border(1.dp, if (on) Colours.Blue else Colours.Border, shape)
                .clickable(role = Role.RadioButton) { onPick(k) }.semantics { selected = on }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(20.dp).border(2.dp, if (on) Colours.Blue else Colours.Text3, CircleShape), contentAlignment = Alignment.Center) { if (on) Box(Modifier.size(10.dp).background(Colours.Blue, CircleShape)) }
            Column(Modifier.weight(1f)) {
                T(role(k), weight = FontWeight.SemiBold)
                T(stringResource(if (k == "billing_staff") R.string.stf_b_line else R.string.stf_f_line), size = 12.sp, colour = Colours.Text3)
            }
        }
    }
    Hint(stringResource(R.string.stf_soon_roles))
}

@Composable
fun InviteScreen(api: Api, me: Me, onBack: () -> Unit, onSent: () -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var err by rememberSaveable { mutableStateOf<String?>(null) }
    fun send() {
        err = when (TeamMaths.inviteProblem(name, email, role, me.user.email)) {
            TeamMaths.InviteProblem.Name -> ctx.getString(R.string.stf_e_name)
            TeamMaths.InviteProblem.Email -> ctx.getString(R.string.stf_e_email)
            TeamMaths.InviteProblem.Own -> ctx.getString(R.string.stf_e_own)
            TeamMaths.InviteProblem.Role -> ctx.getString(R.string.stf_e_role)
            null -> null
        }
        if (err == null) g.run { api.invite(name.trim(), email.trim(), role); say(ctx, ctx.getString(R.string.stf_sent, name.trim())); onSent() }
    }
    Frame(stringResource(R.string.stf_invite), onBack = onBack, foot = { Btn(stringResource(R.string.stf_send), ::send, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(stringResource(R.string.stf_name), name, { name = it.take(120); err = null }, placeholder = stringResource(R.string.stf_full_name), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
            Field(stringResource(R.string.email), email, { email = it.trim(); err = null }, placeholder = "name@example.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done))
            Lab(stringResource(R.string.stf_role))
            RolePick(role) { role = it; err = null }
            Err(err)
            Hint(stringResource(R.string.stf_invite_hint))
        }
    }
}

/** A member or an invite: when they worked here, what happened when, and what the owner can do. */
@Composable
fun PersonScreen(api: Api, me: Me, id: String, name: String, version: Int, onBack: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val list = load(version = version) { api.members() }
    val g = rememberGuard()
    var ask by rememberSaveable { mutableStateOf("") }
    var pick by rememberSaveable { mutableStateOf("") }
    /** shown once, kept nowhere */
    var temp by remember { mutableStateOf<TempPassword?>(null) }
    val t = list.data?.let(TeamMaths::team)
    val p = t?.let { it.working + it.invited + it.past }?.firstOrNull { it.id == id }
    val owner = me.role == "owner"
    Box(Modifier.fillMaxSize()) {
        Frame(p?.name ?: name, p?.email, onBack) {
            if (p == null) { if (list.data == null) Waiting(list) else T(stringResource(R.string.stf_gone), Modifier.padding(12.dp), colour = Colours.Text2); return@Frame }
            Column(Modifier.fillMaxSize().clearOfBar().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BoxCol(gap = 10) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Av(p.name); T(role(p.role), Modifier.weight(1f), weight = FontWeight.SemiBold); StateBadge(p.state) }
                    TeamMaths.periods(p.history).forEach { (a, b) ->
                        Tl(stringResource(R.string.stf_from), Format.date(a, hi))
                        Tl(stringResource(R.string.stf_till), b?.let { Format.date(it, hi) } ?: stringResource(R.string.stf_still))
                    }
                }
                if (p.history.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.stf_when))
                    Grp {
                        p.history.sortedByDescending { it.at }.forEachIndexed { k, e ->
                            if (k > 0) Line()
                            Row(Modifier.fillMaxWidth().heightIn(min = Size.Tap).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                T(eventWord(e), Modifier.weight(1f), size = 14.sp)
                                T(Format.date(TeamMaths.day(e.at), hi), size = 13.sp, colour = Colours.Text3, numbers = true)
                            }
                        }
                    }
                }
                if (owner && p.role != "owner" && p.state == TeamMaths.State.Working) {
                    SectionTitle(stringResource(R.string.stf_actions))
                    Btn(stringResource(R.string.stf_change_role), { pick = p.role; ask = "role" }, Modifier.fillMaxWidth(), Kind.Line, Icons.Edit)
                    if (p.member?.inOtherShops == true) Hint(stringResource(R.string.stf_other_shop))
                    else Btn(stringResource(R.string.stf_reset), { ask = "reset" }, Modifier.fillMaxWidth(), Kind.Line, Icons.Lock, busy = g.busy && ask == "reset")
                    Btn(stringResource(R.string.stf_remove), { ask = "remove" }, Modifier.fillMaxWidth(), Kind.Delete, Icons.Trash)
                }
                if (owner && p.state == TeamMaths.State.Invited) Btn(stringResource(R.string.stf_cancel_invite), { ask = "invite" }, Modifier.fillMaxWidth(), Kind.Delete, Icons.Close)
            }
        }
        if (p != null) {
            @Composable
            fun question(title: Int, text: Int, act: Int, work: suspend () -> Unit) {
                BackHandler { ask = "" }
                Dim({ ask = "" }, centre = true, canClose = !g.busy) { ConfirmBox(stringResource(title, p.name), stringResource(text), stringResource(R.string.keep), stringResource(act), { ask = "" }, { g.run { work(); ask = "" } }) }
            }
            when (ask) {
                "role" -> { BackHandler { ask = "" }; Dim({ ask = "" }, canClose = !g.busy) {
                    Sheet(stringResource(R.string.stf_role_of, p.name)) {
                        RolePick(pick) { pick = it }
                        Hint(stringResource(R.string.stf_role_now))
                        Btn(stringResource(R.string.stf_change_role), { if (pick == p.role) ask = "" else g.run { api.changeRole(p.id, pick); say(ctx, ctx.getString(R.string.stf_role_done)); ask = ""; onChanged() } }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Check, busy = g.busy)
                    }
                } }
                "reset" -> question(R.string.stf_reset_q, R.string.stf_reset_t, R.string.stf_reset_a) { temp = api.resetPassword(p.id) }
                "remove" -> question(R.string.stf_remove_q, R.string.stf_remove_t, R.string.stf_remove) { api.removeMember(p.id); say(ctx, ctx.getString(R.string.stf_removed, p.name)); onChanged() }
                "invite" -> question(R.string.stf_cxi_q, R.string.stf_cxi_t, R.string.stf_cancel_invite) { api.cancelInvite(p.id); say(ctx, ctx.getString(R.string.stf_cxi_done)); onChanged() }
            }
            // closed only by its own button: the password can't be shown again
            temp?.let { x ->
                BackHandler { }
                Dim({ }, canClose = false) {
                    Sheet(stringResource(R.string.stf_temp) + " · " + p.name) {
                        val shape = RoundedCornerShape(Size.Radius)
                        SelectionContainer { T(x.temporaryPassword, Modifier.fillMaxWidth().background(Colours.LightSlate, shape).padding(14.dp), size = 22.sp, weight = FontWeight.Bold, align = TextAlign.Center) }
                        T(stringResource(R.string.stf_temp_t, Format.date(TeamMaths.day(x.expiresAt), hi)), size = 13.sp, colour = Colours.Text2)
                        Btn(stringResource(R.string.stf_copy), { copySecret(ctx, x.temporaryPassword); say(ctx, ctx.getString(R.string.stf_copied)) }, Modifier.fillMaxWidth(), Kind.Blue, Icons.Share)
                        Btn(stringResource(R.string.sl_done), { temp = null }, Modifier.fillMaxWidth(), Kind.Line)
                    }
                }
            }
        }
    }
}

/** To the clipboard, marked secret so the phone doesn't show it in its little preview. */
private fun copySecret(ctx: Context, text: String) {
    val clip = ClipData.newPlainText("", text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}

@Composable
private fun eventWord(e: TeamEvent) = when (e.what) {
    "invited" -> stringResource(R.string.stf_h_invited, role(e.role))
    "joined" -> stringResource(R.string.stf_h_joined, role(e.role))
    "role" -> stringResource(R.string.stf_h_role, role(e.role))
    "removed" -> stringResource(R.string.stf_h_removed)
    "expired" -> stringResource(R.string.stf_h_expired)
    else -> stringResource(R.string.stf_h_cancelled)
}
