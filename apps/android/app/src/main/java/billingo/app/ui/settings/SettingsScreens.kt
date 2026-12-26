package billingo.app.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Api
import billingo.app.data.ApiError
import billingo.app.data.NoPrefix
import billingo.app.data.PasscodeState
import billingo.app.data.PrefixType
import billingo.app.data.Prefixes
import billingo.app.data.Route
import billingo.app.data.ShopSettings
import billingo.app.data.Update
import billingo.app.ui.home.VersionFoot
import billingo.app.ui.money.FormSheet
import billingo.app.ui.money.hindi
import billingo.app.ui.money.rememberGuard
import billingo.app.ui.money.say
import billingo.app.ui.money.why
import billingo.app.ui.parties.Frame
import billingo.app.ui.parties.Waiting
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.Btn
import billingo.app.ui.parts.ChoiceField
import billingo.app.ui.parts.ChoiceSheet
import billingo.app.ui.parts.CodeKeys
import billingo.app.ui.parts.Field
import billingo.app.ui.parts.IconTap
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.Kind
import billingo.app.ui.parts.LinkButton
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.SectionTitle
import billingo.app.ui.parts.SwitchRow
import billingo.app.ui.parts.T
import billingo.app.ui.parts.load
import billingo.app.ui.print.STATES
import billingo.app.ui.print.upiOk
import billingo.app.ui.sale.BoxCol
import billingo.app.ui.sale.Grp
import billingo.app.ui.sale.Line
import billingo.app.ui.team.Err
import billingo.app.ui.team.Hint
import billingo.app.ui.team.clearOfBar
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Size
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/* Settings (step 8.10, design 7.4i). Part 1: the list, Business and Payment Details, Display, Transactions, Passcode. */

/** A line of the settings list (.srow): icon, words, what is chosen now, and the arrow; [soon]: not on the phone yet. */
@Composable
internal fun Go(icon: ImageVector, text: String, value: String = "", soon: Boolean = false, onTap: () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (soon) Modifier else Modifier.clickable(role = Role.Button, onClick = onTap)).padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Icon(icon, contentDescription = null, tint = if (soon) Colours.Text3 else Colours.Text2, modifier = Modifier.size(20.dp))
    T(text, Modifier.weight(1f), colour = if (soon) Colours.Text2 else Colours.Text)
    if (value.isNotEmpty()) T(value, size = 13.sp, colour = Colours.Text3)
    if (soon) Badge(stringResource(R.string.soon), BadgeKind.Grey) else Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(20.dp))
}

/** A title and its box of lines; nothing when the person can use none of them. */
@Composable
private fun Part(title: String?, vararg rows: Pair<Boolean, @Composable () -> Unit>) {
    val shown = rows.filter { it.first }
    if (shown.isEmpty()) return
    if (title != null) SectionTitle(title)
    Grp { shown.forEachIndexed { k, r -> if (k > 0) Line(); r.second() } }
}

@Composable
internal fun Body(foot: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().clearOfBar(!foot).imePadding().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
fun SettingsScreen(
    version: String, update: Update, fingerprintAvailable: Boolean, fingerprintOn: Boolean,
    onBack: () -> Unit, onLanguage: () -> Unit, onFingerprint: (Boolean) -> Unit, onCheckUpdate: () -> Unit, onDownload: (String) -> Unit, onOpen: (Route) -> Unit, owner: Boolean = false,
) {
    val can = LocalCan.current
    val manage = can("settings.manage")
    Frame(stringResource(R.string.m_settings), onBack = onBack) {
        Body {
            Part(
                null,
                true to { Go(Icons.Globe, stringResource(R.string.sm_language), if (hindi()) "हिंदी" else "English", onTap = onLanguage) },
                fingerprintAvailable to {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Fingerprint, contentDescription = null, tint = Colours.Text2, modifier = Modifier.size(20.dp))
                        SwitchRow(stringResource(R.string.fingerprint_unlock), fingerprintOn, onChange = onFingerprint)
                    }
                },
            )
            Part(
                stringResource(R.string.set_g_business),
                can("business.update") to { Go(Icons.Bill, stringResource(R.string.set_biz)) { onOpen(Route.SetBusiness) } },
                manage to { Go(Icons.Rupee, stringResource(R.string.set_pay)) { onOpen(Route.SetPayment) } },
                manage to { Go(Icons.Eye, stringResource(R.string.set_disp)) { onOpen(Route.SetDisplay) } },
            )
            Part(
                stringResource(R.string.set_g_bills),
                manage to { Go(Icons.Book, stringResource(R.string.set_txn_long)) { onOpen(Route.SetTransactions) } },
                manage to { Go(Icons.Percent, stringResource(R.string.set_tax)) { onOpen(Route.SetTax) } },
                // as on the web: the shop's owner only, not a manager
                (manage && owner) to { Go(Icons.Box, stringResource(R.string.set_items)) { onOpen(Route.SetItems) } },
                manage to { Go(Icons.Share, stringResource(R.string.set_print)) { onOpen(Route.SetPrint) } },
            )
            Part(
                stringResource(R.string.set_g_safety),
                manage to { Go(Icons.Lock, stringResource(R.string.set_pass)) { onOpen(Route.SetPasscode) } },
                can("members.view") to { Go(Icons.User, stringResource(R.string.m_team)) { onOpen(Route.Team) } },
                manage to { Go(Icons.Check, stringResource(R.string.set_drive)) { onOpen(Route.SetBackup) } },
            )
            Part(
                stringResource(R.string.set_g_soon),
                manage to { Go(Icons.Bell, stringResource(R.string.set_remind), soon = true) },
                manage to { Go(Icons.Chat, stringResource(R.string.set_msgs), soon = true) },
                manage to { Go(Icons.Globe, stringResource(R.string.set_currency), soon = true) },
                manage to { Go(Icons.Gear, stringResource(R.string.set_plan), soon = true) },
            )
            VersionFoot(version, update, onCheckUpdate, onDownload)
        }
    }
}

/* ───────── Business Details ───────── */

@Composable
fun BusinessScreen(api: Api, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val shop = load { api.shop() }
    val g = rememberGuard()
    val before = remember(shop.data) { shop.data?.let(SettingsMaths::biz) }
    var form by remember(before) { mutableStateOf(before ?: SettingsMaths.Biz()) }
    var bad by remember { mutableStateOf<SettingsMaths.BizProblem?>(null) }
    var states by remember { mutableStateOf(false) }
    fun set(b: SettingsMaths.Biz) { form = b; bad = null }
    fun save() {
        val was = before ?: return
        val b = SettingsMaths.tidy(form)
        bad = SettingsMaths.problem(b, was)
        if (bad != null) return
        val body = SettingsMaths.changes(b, was)
        if (body.isEmpty()) { onBack(); return }
        g.run { api.saveShop(body); say(ctx, ctx.getString(R.string.set_biz_saved)); onSaved(); onBack() }
    }
    @Composable
    fun wrong(p: SettingsMaths.BizProblem, text: String) = if (bad == p) text else null
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_biz), onBack = onBack, foot = if (before == null) null else ({ Btn(stringResource(R.string.pf_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })) {
            if (before == null) { Waiting(shop); return@Frame }
            val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
            Body(foot = true) {
                if (bad != null) Err(stringResource(R.string.set_check))
                Field(stringResource(R.string.set_name), form.name, { set(form.copy(name = it.take(160))) }, keyboard = words, error = wrong(SettingsMaths.BizProblem.Name, stringResource(R.string.set_e_name)))
                Field(stringResource(R.string.set_short), form.short, { set(form.copy(short = it.take(80))) }, keyboard = words)
                Field(stringResource(R.string.set_owner), form.owner, { set(form.copy(owner = it.take(120))) }, keyboard = words, error = wrong(SettingsMaths.BizProblem.Owner, stringResource(R.string.set_e_owner)))
                Field(stringResource(R.string.pf_phone), form.phone, { set(form.copy(phone = it.take(20))) }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next))
                Field(stringResource(R.string.email), form.email, { set(form.copy(email = it.take(160))) }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), error = wrong(SettingsMaths.BizProblem.Email, stringResource(R.string.set_e_email)))
                Field("GSTIN", form.gstin, { set(form.copy(gstin = it.uppercase(java.util.Locale.ROOT).take(15))) }, keyboard = CodeKeys, error = wrong(SettingsMaths.BizProblem.Gstin, stringResource(R.string.set_e_gstin)))
                Hint(stringResource(R.string.set_gstin_hint))
                Field(stringResource(R.string.set_addr), form.addr, { set(form.copy(addr = it.take(240))) }, placeholder = stringResource(R.string.set_addr_ph), keyboard = words)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(stringResource(R.string.pf_city), form.city, { set(form.copy(city = it.take(80))) }, Modifier.weight(1f), keyboard = words)
                    Field(stringResource(R.string.pf_pin), form.pin, { v -> set(form.copy(pin = v.filter { it in '0'..'9' }.take(6))) }, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), error = wrong(SettingsMaths.BizProblem.Pin, stringResource(R.string.set_e_pin)))
                }
                ChoiceField(stringResource(R.string.pf_state), SettingsMaths.stateWords(form.state)) { states = true }
                if (bad == SettingsMaths.BizProblem.State) Err(stringResource(R.string.set_e_state, SettingsMaths.tidy(form).gstin.take(2)))
            }
        }
        if (states) {
            androidx.activity.compose.BackHandler { states = false }
            ChoiceSheet(stringResource(R.string.pf_state), STATES.map { "${it.first} · ${it.second}" }, STATES.indexOfFirst { it.first == form.state }, { states = false }) { set(form.copy(state = STATES[it].first)); states = false }
        }
    }
}

/* ───────── Payment Details ───────── */

internal fun ShopSettings.text(key: String) = (data[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

@Composable
fun PaymentScreen(api: Api, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = load { api.settings() }
    val g = rememberGuard()
    var upi by remember(s.data) { mutableStateOf(s.data?.text("upi").orEmpty()) }
    var name by remember(s.data) { mutableStateOf(s.data?.text("upiName").orEmpty()) }
    var bad by remember { mutableStateOf(false) }
    fun save() {
        // empty takes the UPI ID away
        bad = upi.isNotBlank() && !upiOk(upi)
        if (!bad) g.run { api.saveSettings(buildJsonObject { put("upi", upi.trim()); put("upiName", name.trim()) }); say(ctx, ctx.getString(R.string.set_pay_saved)); onBack() }
    }
    Frame(stringResource(R.string.set_pay), onBack = onBack, foot = if (s.data == null) null else ({ Btn(stringResource(R.string.pf_save), ::save, Modifier.weight(1f), Kind.Blue, Icons.Check, busy = g.busy) })) {
        if (s.data == null) { Waiting(s); return@Frame }
        Body(foot = true) {
            Field(stringResource(R.string.set_upi), upi, { upi = it.trim().take(100); bad = false }, placeholder = "name@bank", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next), error = if (bad) stringResource(R.string.set_e_upi) else null)
            Field(stringResource(R.string.set_upi_name), name, { name = it.take(100) }, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done))
            // the web only remembers these two switches; no bill or message uses them yet
            BoxCol(gap = 0) { SoonLine(stringResource(R.string.set_qr)); SoonLine(stringResource(R.string.set_link)) }
        }
    }
}

@Composable
internal fun SoonLine(text: String) = Row(Modifier.fillMaxWidth().heightIn(min = Size.Tap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    T(text, Modifier.weight(1f), colour = Colours.Text2)
    Badge(stringResource(R.string.soon), BadgeKind.Grey)
}

/* ───────── Display And Modules, Transactions: switches that save on their own ───────── */

/** The switches and choices of a page: each shows its new side at once, is saved in the order tapped, and goes back when it was refused. */
internal class Switches(private val api: Api, private val ctx: Context, private val keep: (suspend () -> Unit) -> Unit) {
    private val shown = mutableStateMapOf<String, JsonPrimitive>()
    private val saved = mutableMapOf<String, JsonPrimitive>()
    private val order = Mutex()
    private fun now(s: ShopSettings, key: String) = shown[key] ?: s.data[key] as? JsonPrimitive
    fun on(s: ShopSettings, key: String, start: Boolean) = now(s, key)?.booleanOrNull ?: start
    fun text(s: ShopSettings, key: String) = now(s, key)?.contentOrNull.orEmpty()
    fun has(s: ShopSettings, key: String) = now(s, key)?.contentOrNull != null
    fun set(key: String, v: Boolean) = put(key to JsonPrimitive(v))
    fun put(vararg to: Pair<String, JsonPrimitive>) {
        shown.putAll(to)
        keep {
            order.withLock {
                try { api.saveSettings(JsonObject(to.toMap())); saved.putAll(to) } catch (e: ApiError) {
                    for ((k, v) in to) if (shown[k] == v) saved[k].let { if (it == null) shown.remove(k) else shown[k] = it }
                    say(ctx, why(ctx, e))
                }
            }
        }
    }
}

@Composable
internal fun rememberSwitches(api: Api, keep: (suspend () -> Unit) -> Unit): Switches { val ctx = LocalContext.current; return remember { Switches(api, ctx.applicationContext, keep) } }

/** A switch and, under it, what it does. */
@Composable
internal fun Opt(text: String, hint: String?, on: Boolean, onChange: (Boolean) -> Unit) = Column(Modifier.fillMaxWidth()) {
    SwitchRow(text, on, onChange = onChange)
    if (hint != null) Box(Modifier.padding(end = 54.dp, bottom = 6.dp)) { Hint(hint) }
}

@Composable
fun DisplayScreen(api: Api, features: List<String>, keep: (suspend () -> Unit) -> Unit, onBack: () -> Unit) {
    val s = load { api.settings() }
    val sw = rememberSwitches(api, keep)
    Frame(stringResource(R.string.set_disp), onBack = onBack) {
        val d = s.data ?: run { Waiting(s); return@Frame }
        Body {
            SectionTitle(stringResource(R.string.set_g_display))
            BoxCol(gap = 0) {
                // with MRP on under Item Settings it always shows, as on the web
                if ("mrp" !in features) Opt(stringResource(R.string.set_mrp), stringResource(R.string.set_mrp_t), sw.on(d, "mrp", false)) { sw.set("mrp", it) }
                Opt(stringResource(R.string.set_cur), stringResource(R.string.set_cur_t), sw.on(d, "showCurrency", false)) { sw.set("showCurrency", it) }
            }
            SectionTitle(stringResource(R.string.set_g_modules))
            BoxCol(gap = 0) { Opt(stringResource(R.string.set_acct), stringResource(R.string.set_acct_t), sw.on(d, "acct", false)) { sw.set("acct", it) } }
        }
    }
}

/** The kinds of document in the phone's words; one it doesn't know keeps the server's. */
@Composable
private fun docWord(t: PrefixType) = when (t.docType) {
    "invoice" -> stringResource(R.string.t_sale_bill); "quotation" -> stringResource(R.string.t_quotation); "sale_order" -> stringResource(R.string.t_sale_order)
    "challan" -> stringResource(R.string.t_challan); "credit_note" -> stringResource(R.string.t_credit_note); "receipt" -> stringResource(R.string.t_payment_in)
    "purchase_order" -> stringResource(R.string.t_purchase_order); "bill" -> stringResource(R.string.t_purchase_bill); "debit_note" -> stringResource(R.string.t_debit_note)
    "payment" -> stringResource(R.string.t_payment_out); "expense" -> stringResource(R.string.t_expense); else -> t.label
}

private fun shown(ctx: Context, prefix: String) = prefix.ifEmpty { ctx.getString(R.string.set_none) }

@Composable
fun TransactionsScreen(api: Api, keep: (suspend () -> Unit) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = load { api.settings() }
    val p = load { api.prefixes() }
    val sw = rememberSwitches(api, keep)
    /** the server's answer to the last change, newer than what the page loaded */
    var changed by remember(p.data) { mutableStateOf<Prefixes?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    val types = (changed ?: p.data)?.types.orEmpty()
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_txn), onBack = onBack) {
            val d = s.data ?: run { Waiting(s); return@Frame }
            Body {
                SectionTitle(stringResource(R.string.set_g_header))
                BoxCol(gap = 0) {
                    Opt(stringResource(R.string.set_no), stringResource(R.string.set_no_t), sw.on(d, "txnInvNo", true)) { sw.set("txnInvNo", it) }
                    Opt(stringResource(R.string.set_time), stringResource(R.string.set_time_t), sw.on(d, "txnTime", false)) { sw.set("txnTime", it) }
                    Opt(stringResource(R.string.set_cash), stringResource(R.string.set_cash_t), sw.on(d, "txnCash", false)) { sw.set("txnCash", it) }
                    Opt(stringResource(R.string.set_bname), stringResource(R.string.set_bname_t), sw.on(d, "txnBillName", false)) { sw.set("txnBillName", it) }
                }
                SectionTitle(stringResource(R.string.set_g_prefix))
                if (types.isEmpty()) Waiting(p) else Grp {
                    types.forEachIndexed { k, t ->
                        if (k > 0) Line()
                        val a = t.prefixes.firstOrNull { it.active }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { open = t.docType }.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                T(docWord(t), weight = FontWeight.SemiBold)
                                T(stringResource(R.string.set_next, a?.next.orEmpty()), size = 12.sp, colour = Colours.Text3, numbers = true)
                            }
                            T(shown(ctx, a?.prefix.orEmpty()), size = 13.sp, colour = Colours.Text2)
                            Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Hint(stringResource(R.string.set_prefix_hint))
            }
        }
        types.firstOrNull { it.docType == open }?.let { t -> PrefixSheet(api, t, { open = null }) { changed = it } }
    }
}

/** One document's prefixes: a used one is locked; another can be used, changed or deleted; a new one is used at once. */
@Composable
private fun PrefixSheet(api: Api, t: PrefixType, onClose: () -> Unit, onChanged: (Prefixes) -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var text by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<NoPrefix?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    /** a refusal stays in the sheet, next to what was typed */
    fun run(done: String, work: suspend () -> Prefixes) = g.run {
        try { onChanged(work()); text = ""; edit = null; err = null; say(ctx, done) } catch (e: ApiError) { err = why(ctx, e) }
    }
    fun save() {
        val p = text.trim(); val e = edit
        err = when (val x = SettingsMaths.prefixProblem(p, t.prefixes, e?.id)) {
            SettingsMaths.PrefixProblem.Letters -> ctx.getString(R.string.set_e_prefix)
            is SettingsMaths.PrefixProblem.Same -> ctx.getString(R.string.set_e_same, shown(ctx, x.with))
            is SettingsMaths.PrefixProblem.Clash -> ctx.getString(R.string.set_e_clash, shown(ctx, p), shown(ctx, x.with))
            null -> null
        }
        if (err == null) { if (e == null) run(ctx.getString(R.string.set_px_active, shown(ctx, p))) { api.addPrefix(t.docType, p) } else run(ctx.getString(R.string.set_px_changed, shown(ctx, p))) { api.changePrefix(e.id, p) } }
    }
    FormSheet(stringResource(R.string.set_px_title, docWord(t)), stringResource(if (edit == null) R.string.set_px_add else R.string.set_px_save), onClose, ::save, g.busy) {
        Grp {
            t.prefixes.forEachIndexed { k, x ->
                if (k > 0) Line()
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 12.dp, end = if (x.used > 0) 12.dp else 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        T(shown(ctx, x.prefix), weight = FontWeight.SemiBold)
                        T((if (x.used > 0) stringResource(R.string.set_px_used, x.used) else stringResource(R.string.set_px_unused)) + " · " + stringResource(R.string.set_next, x.next), size = 12.sp, colour = Colours.Text3, numbers = true)
                        if (!x.active) LinkButton(stringResource(R.string.set_px_use), { run(ctx.getString(R.string.set_px_active, shown(ctx, x.prefix))) { api.usePrefix(x.id) } })
                    }
                    if (x.active) Badge(stringResource(R.string.set_active), BadgeKind.Info)
                    if (x.used == 0) IconTap(Icons.Edit, stringResource(R.string.set_px_edit, shown(ctx, x.prefix)), { edit = x; text = x.prefix; err = null })
                    if (x.used == 0 && !x.active) IconTap(Icons.Trash, stringResource(R.string.set_px_del, shown(ctx, x.prefix)), { run(ctx.getString(R.string.set_px_deleted, shown(ctx, x.prefix))) { api.deletePrefix(x.id) } }, tint = Colours.Red)
                }
            }
        }
        Hint(stringResource(R.string.set_px_locked))
        Field(edit?.let { stringResource(R.string.set_px_edit, shown(ctx, it.prefix)) } ?: stringResource(R.string.set_px_new), text, { text = it.take(10); err = null }, placeholder = "INV/26-", keyboard = CodeKeys, error = err)
        if (err == null && text.isNotBlank()) Hint(stringResource(R.string.set_next, SettingsMaths.firstNumber(text.trim())))
        else if (err == null && edit == null) Hint(stringResource(R.string.set_px_empty))
    }
}

/* ───────── Transaction Passcode ───────── */

@Composable
fun PasscodeScreen(api: Api, owner: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val l = load { api.passcodeState() }
    val g = rememberGuard()
    var changed by remember(l.data) { mutableStateOf<PasscodeState?>(null) }
    /** set, off, change or forgot */
    var ask by remember { mutableStateOf("") }
    val st = changed ?: l.data
    Box(Modifier.fillMaxSize()) {
        Frame(stringResource(R.string.set_pass), onBack = onBack) {
            if (st == null) { Waiting(l); return@Frame }
            Body {
                BoxCol(gap = 0) {
                    Opt(stringResource(R.string.set_pass_on), stringResource(R.string.set_pass_on_t), st.enabled) { v ->
                        if (!v) ask = "off" else if (!st.set) ask = "set" else g.run { changed = api.passcodeOn(); say(ctx, ctx.getString(R.string.set_pass_is_on)) }
                    }
                }
                if (st.enabled) {
                    Btn(stringResource(R.string.set_pass_change), { ask = "change" }, Modifier.fillMaxWidth(), Kind.Line, Icons.Lock)
                    if (owner) LinkButton(stringResource(R.string.set_pass_forgot), { ask = "forgot" })
                }
            }
        }
        if (ask.isNotEmpty()) PasscodeForm(api, ask, { ask = "" }) { state, words -> changed = state; ask = ""; say(ctx, ctx.getString(words)) }
    }
}

@Composable
private fun PasscodeForm(api: Api, ask: String, onClose: () -> Unit, onDone: (PasscodeState, Int) -> Unit) {
    val ctx = LocalContext.current
    val g = rememberGuard()
    var first by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val makes = ask != "off"
    val old = ask == "off" || ask == "change"
    fun save() {
        err = when {
            old && first.length < 4 -> ctx.getString(R.string.set_e_digits)
            ask == "forgot" && first.isEmpty() -> ctx.getString(R.string.set_e_account)
            makes -> when (SettingsMaths.codeProblem(code, again)) {
                SettingsMaths.CodeProblem.Digits -> ctx.getString(R.string.set_e_digits); SettingsMaths.CodeProblem.Again -> ctx.getString(R.string.set_e_again); null -> null
            }
            else -> null
        }
        if (err == null) g.run {
            // a wrong passcode is said here ("3 tries left"), so it is not left to the usual number pad
            try {
                when (ask) {
                    "set" -> onDone(api.passcodeOn(code), R.string.set_pass_is_on)
                    "off" -> onDone(api.passcodeOff(first), R.string.set_pass_is_off)
                    "change" -> onDone(api.changePasscode(first, code), R.string.set_pass_new_saved)
                    else -> onDone(api.resetPasscode(first, code), R.string.set_pass_new_saved)
                }
            } catch (e: ApiError) { err = why(ctx, e); if (e.code == Api.PASSCODE) first = "" }
        }
    }
    val title = when (ask) { "set" -> R.string.set_pass_choose; "off" -> R.string.set_pass_off_q; "change" -> R.string.set_pass_change; else -> R.string.set_pass_forgot }
    val act = when (ask) { "set" -> R.string.set_pass_go_on; "off" -> R.string.set_pass_go_off; else -> R.string.set_pass_go_new }
    @Composable
    fun code(label: Int, v: String, next: Boolean, onChange: (String) -> Unit) =
        Field(stringResource(label), v, { onChange(SettingsMaths.digits(it)); err = null }, password = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = if (next) ImeAction.Next else ImeAction.Done))
    FormSheet(stringResource(title), stringResource(act), onClose, ::save, g.busy) {
        Hint(stringResource(when (ask) { "set" -> R.string.set_pass_choose_t; "off" -> R.string.set_pass_off_t; "change" -> R.string.set_pass_change_t; else -> R.string.set_pass_forgot_t }))
        if (old) code(R.string.set_pass_now, first, makes) { first = it }
        if (ask == "forgot") Field(stringResource(R.string.set_account_pw), first, { first = it; err = null }, password = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next))
        if (makes) { code(R.string.set_pass_new, code, true) { code = it }; code(R.string.np_again, again, false) { again = it } }
        Err(err)
    }
}
