package billingo.app.ui.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.BackupCheck
import billingo.app.data.BackupStatus
import billingo.app.data.NewBooks
import billingo.app.ui.money.FormBox
import billingo.app.ui.money.Note
import billingo.app.ui.money.hindi
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.CheckRow
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.Format
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.Spinner
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.team.Err
import billingo.app.ui.team.Hint
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Google Drive Backup (step 8.10, part 4; design 7.4i). The server sends the backups; the phone shows how they go,
 * connects Google Drive through the phone's browser (Google allows no sign-in inside an app), and restores into new books.
 */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(api: Api, onBack: () -> Unit, onBrowser: (String) -> Unit, onBooksMade: () -> Unit, openBooks: suspend (String) -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    // choosing, connecting and restoring: the owner only, as the server asks
    val may = LocalCan.current("business.update")
    var version by remember { mutableIntStateOf(0) }
    val l = load(version = version) { api.backup() }
    /** the server's answer to a change, newer than what the page loaded */
    var changed by remember(l.data) { mutableStateOf<BackupStatus?>(null) }
    var connecting by rememberSaveable { mutableStateOf(false) }
    var stop by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf<Boolean?>(null) }
    val g = rememberGuard()
    val s = changed ?: l.data
    val state = s?.let(BackupMaths::state)

    // asked again on coming back from the browser, and every 20 seconds while the page is open, as on the web
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { version++; delay(20_000) } } }
    LaunchedEffect(state, connecting) {
        if (connecting && state != null && state != BackupMaths.State.NotConnected && state != BackupMaths.State.Reconnect) { connecting = false; say(ctx, ctx.getString(R.string.set_bk_joined)) }
    }

    fun choose(on: Boolean) = g.run { changed = api.backupTo(BackupMaths.dest(s?.dest, on)); stop = false }
    fun connect() = g.run {
        if (s?.drive?.enabled != true) changed = api.backupTo(BackupMaths.dest(s?.dest, true))
        val url = api.connectDrive()
        try { onBrowser(url); connecting = true; say(ctx, ctx.getString(R.string.set_bk_browser)) } catch (_: ActivityNotFoundException) { say(ctx, ctx.getString(R.string.set_bk_no_browser)) }
    }
    fun now() = g.run {
        val r = api.backupNow()
        changed = r.status
        say(ctx, when (r.results["drive"]) {
            "sent" -> ctx.getString(R.string.set_bk_done)
            "up_to_date" -> ctx.getString(R.string.set_bk_fresh)
            "busy" -> ctx.getString(R.string.set_bk_busy)
            "off" -> ctx.getString(R.string.set_bk_off_server)
            "failed" -> r.status.drive?.error ?: ctx.getString(R.string.set_bk_failed)
            else -> ctx.getString(R.string.set_bk_b_not)
        })
    }

    val foot: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = if (!may) null else when (state) {
        null, BackupMaths.State.NotSetUp, BackupMaths.State.Off -> null
        BackupMaths.State.NotConnected -> ({ Btn(stringResource(R.string.set_bk_connect), ::connect, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })
        BackupMaths.State.Reconnect -> ({ Btn(stringResource(R.string.set_bk_again), ::connect, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })
        else -> ({ Btn(stringResource(R.string.set_bk_now), ::now, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })
    }
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_drive), onBack = onBack, foot = foot) {
            if (s == null || state == null) { Waiting(l); return@Frame }
            val d = s.drive
            val joined = d != null && d.connected
            Body(foot = foot != null) {
                if (state == BackupMaths.State.NotSetUp) Note(stringResource(R.string.set_bk_off_server))
                val shape = RoundedCornerShape(Size.Radius)
                FlowRow(
                    Modifier.fillMaxWidth().background(Colours.Card, shape).border(1.dp, Colours.Border, shape).padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column {
                        T(stringResource(R.string.set_bk_up_to), size = 12.sp, colour = Colours.Text3)
                        T(BackupMaths.at(d?.lastOkAt, hi).ifEmpty { stringResource(R.string.set_bk_none) }, size = 17.sp, weight = FontWeight.Bold)
                    }
                    Box(Modifier.align(Alignment.CenterVertically)) {
                        when (state) {
                            BackupMaths.State.Working -> Badge(stringResource(R.string.set_bk_b_working), BadgeKind.Paid)
                            BackupMaths.State.First -> Badge(stringResource(R.string.set_bk_b_first), BadgeKind.Info)
                            BackupMaths.State.Retrying -> Badge(stringResource(R.string.set_bk_b_retry), BadgeKind.Credit)
                            BackupMaths.State.Failing, BackupMaths.State.Reconnect -> Badge(stringResource(R.string.set_bk_b_failing), BadgeKind.Due)
                            else -> Badge(stringResource(R.string.set_bk_b_off), BadgeKind.Grey)
                        }
                    }
                    if (d != null && d.enabled && joined && (d.failingSince != null || d.waiting > 0)) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (d.failingSince != null) { Err(d.error); Hint(stringResource(if (d.reconnect) R.string.set_bk_safe_only else R.string.set_bk_safe)) }
                        if (d.waiting > 0) Hint(stringResource(R.string.set_bk_waiting, d.waiting))
                    }
                }
                BoxCol(gap = 0) {
                    Row(Modifier.fillMaxWidth().heightIn(min = Size.Tap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            T("Google Drive")
                            if (joined && d!!.account.isNotEmpty()) Hint(d.account)
                        }
                        when {
                            !joined -> Badge(stringResource(R.string.set_bk_b_not), BadgeKind.Grey)
                            d!!.reconnect -> Badge(stringResource(R.string.set_bk_b_again), BadgeKind.Due)
                            else -> Badge(stringResource(R.string.set_bk_b_on), BadgeKind.Paid)
                        }
                    }
                    if (!joined) Hint(stringResource(R.string.set_bk_not_t))
                    else {
                        if (d!!.folder.isNotEmpty()) Hint(stringResource(R.string.set_bk_folder, d.folder))
                        if (may && state != BackupMaths.State.NotSetUp) Opt(stringResource(R.string.set_bk_auto), stringResource(R.string.set_bk_auto_t), d.enabled) { on -> if (on) choose(true) else stop = true }
                        if (d.lastSnapshotAt != null) Fact(stringResource(R.string.set_bk_last_full), BackupMaths.at(d.lastSnapshotAt, hi))
                    }
                }
                Hint(stringResource(R.string.set_bk_hint))
                if (!may) Hint(stringResource(R.string.set_bk_owner))
                if (may && BackupMaths.canRestore(s)) Grp {
                    Go(Icons.Eye, stringResource(R.string.set_bk_check)) { restore = false }
                    Line()
                    Go(Icons.Import, stringResource(R.string.set_bk_restore)) { restore = true }
                }
                BoxCol(gap = 0) {
                    Fact(stringResource(R.string.set_bk_space), stringResource(R.string.set_bk_space_v, s.space.usedMb, s.space.limitMb))
                    if (BackupMaths.spaceLow(s)) Err(stringResource(R.string.set_bk_space_full))
                }
            }
        }
        if (stop) FormBox(stringResource(R.string.set_bk_stop_q), stringResource(R.string.set_bk_stop_t), stringResource(R.string.set_bk_stop_keep), stringResource(R.string.set_bk_stop), { stop = false }, { choose(false) }, g.busy, danger = true) {}
        restore?.let { RestoreSheet(api, it, { restore = null }, onBooksMade, openBooks) }
    }
}

/** A word and its value on one line; a long value goes under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fact(word: String, value: String) = FlowRow(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    T(word, Modifier.padding(end = 8.dp), size = 14.sp, colour = Colours.Text2)
    T(value, size = 14.sp, weight = FontWeight.SemiBold, numbers = true)
}

/** Check Backup and Restore From Backup: the backup is always opened and compared first; only then can it become new books. */
@Composable
private fun RestoreSheet(api: Api, restore: Boolean, onClose: () -> Unit, onBooksMade: () -> Unit, openBooks: suspend (String) -> Unit) {
    val ctx = LocalContext.current
    val hi = hindi()
    val scope = rememberCoroutineScope()
    var check by remember { mutableStateOf<BackupCheck?>(null) }
    var made by remember { mutableStateOf<NewBooks?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { try { check = api.checkBackup() } catch (e: ApiError) { err = why(ctx, e) } }
    fun go() {
        if (busy) return
        busy = true; err = null
        scope.launch {
            // no answer is not a no: the server may still be making the books
            try { made = api.restoreBackup(); onBooksMade() } catch (e: ApiError) { err = if (e.status == 0) ctx.getString(R.string.set_bk_lost) else e.message; ok = false } finally { busy = false }
        }
    }
    fun open(b: NewBooks) {
        if (busy) return
        busy = true; err = null
        scope.launch { try { openBooks(b.businessId) } catch (e: ApiError) { err = why(ctx, e) } finally { busy = false } }
    }
    BackHandler { if (!busy) onClose() }
    Dim({ onClose() }, canClose = !busy) {
        Box(Modifier.statusBarsPadding()) {
            Sheet(stringResource(if (restore) R.string.set_bk_restore else R.string.set_bk_check), close = { IconBtn(Icons.Close, stringResource(R.string.close), { if (!busy) onClose() }) }) {
                val c = check
                val b = made
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        b != null -> Note(stringResource(R.string.set_bk_made, b.name, b.code), good = true)
                        c != null -> {
                            Note(stringResource(if (c.matches) R.string.set_bk_ok else R.string.set_bk_differs), good = c.matches)
                            Column {
                                Fact(stringResource(R.string.set_bk_up_to), BackupMaths.at(c.upTo, hi))
                                Fact(stringResource(R.string.set_bk_c_inv), c.invoices.toString())
                                Fact(stringResource(R.string.set_bk_c_pur), c.purchaseBills.toString())
                                Fact(stringResource(R.string.set_bk_c_pay), c.paymentsReceived.toString())
                                Fact(stringResource(R.string.set_bk_c_par), c.parties.toString())
                                Fact(stringResource(R.string.set_bk_c_items), c.items.toString())
                                Fact(stringResource(R.string.set_bk_c_sales), "₹" + Format.inr(c.salesTotalThisYear))
                            }
                            if (restore) { Hint(stringResource(R.string.set_bk_new_t)); CheckRow(stringResource(R.string.set_bk_tick), ok) { if (!busy) ok = it } }
                        }
                        err == null -> Row(Modifier.heightIn(min = Size.Tap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Spinner(Colours.Blue); T(stringResource(R.string.set_bk_checking), colour = Colours.Text2) }
                    }
                    Err(err)
                }
                when {
                    b != null -> {
                        Btn(stringResource(R.string.set_bk_open), { open(b) }, Modifier.fillMaxWidth(), Kind.Blue, busy = busy)
                        Btn(stringResource(R.string.set_bk_stay), { if (!busy) onClose() }, Modifier.fillMaxWidth(), Kind.Line)
                    }
                    restore && c != null && ok -> Btn(stringResource(R.string.set_bk_go), ::go, Modifier.fillMaxWidth(), Kind.Blue, Icons.Import, busy = busy)
                }
            }
        }
    }
}
