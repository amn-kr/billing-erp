package billingo.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import billingo.app.R
import billingo.app.data.Update
import billingo.app.ui.parts.Badge
import billingo.app.ui.parts.BadgeKind
import billingo.app.ui.parts.ConfirmBox
import billingo.app.ui.parts.Dim
import billingo.app.ui.parts.IconBtn
import billingo.app.ui.parts.Icons
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.Sheet
import billingo.app.ui.parts.Spinner
import billingo.app.ui.parts.SwitchRow
import billingo.app.ui.parts.T
import billingo.app.ui.parts.TileGrid
import billingo.app.ui.start.initials
import billingo.app.ui.theme.Colours
import billingo.app.ui.theme.Colours.see
import billingo.app.ui.theme.Size

/** One menu line: icon, words on one line, an optional badge or arrow; [on] = the open screen (a light blue pill). */
@Composable
private fun MenuLine(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), on: Boolean = false, end: (@Composable () -> Unit)? = null) {
    Row(
        modifier
            .heightIn(min = Size.Tap)
            .clip(RoundedCornerShape(Size.Radius))
            .background(if (on) Colours.Selected else Colours.Card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (on) Colours.Blue else Colours.Text2, modifier = Modifier.size(20.dp))
        T(text, Modifier.weight(1f), size = 14.sp, weight = FontWeight.SemiBold, colour = if (on) Colours.Blue else Colours.Text, oneLine = true)
        end?.invoke()
    }
}

/** A menu group that opens to show its lines beside a thin line (Items & Stock, Sales, Purchases, Banking & Cash, Team Setup). */
@Composable
private fun MenuGroup(icon: ImageVector, text: String, lines: List<Go>, onGo: (Go) -> Unit) {
    if (lines.isEmpty()) return
    var open by rememberSaveable(text) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "arrow")
    MenuLine(icon, text, { open = !open }) {
        Icon(Icons.Next, contentDescription = null, tint = Colours.Text3, modifier = Modifier.size(18.dp).rotate(turn))
    }
    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.drawBehind { drawRect(Colours.Border, Offset(21.dp.toPx(), 0f), GeometrySize(2.dp.toPx(), size.height)) }.padding(start = 36.dp)) {
            lines.forEach { l ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = Size.Tap).clip(RoundedCornerShape(Size.Radius)).clickable(role = Role.Button, onClick = { onGo(l) }).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { T(stringResource(l.word), size = 14.sp, weight = FontWeight.Medium, colour = Colours.Text2, oneLine = true) }
            }
        }
    }
}

/** Takes the width the menu's lines give it and never asks for more (a long shop name ends with "…"). */
private object NoWidth : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) { p.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
}

/**
 * The side menu ("Shop Card", owner, 20 Dec 2026): the shop on navy with Change Company, then every
 * part of the app as on the web, and Settings and Sign Out fixed at the foot. It is as wide as its
 * longest line, from 60% to 86% of the phone. Tapping outside closes it (owner, 17 Nov 2026). Under the
 * list, for now: the version, Check For Update and Fingerprint Unlock (they move to Settings in 8.10).
 */
@Composable
fun SideMenu(
    company: String,
    role: String,
    canChange: Boolean,
    version: String,
    update: Update,
    onClose: () -> Unit,
    onChangeCompany: () -> Unit,
    onGo: (Go) -> Unit,
    onSignOut: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownload: (String) -> Unit,
    fingerprintAvailable: Boolean,
    fingerprintOn: Boolean,
    onFingerprint: (Boolean) -> Unit,
) {
    val can = LocalCan.current
    val phone = LocalConfiguration.current.screenWidthDp
    val shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
    Dim(onClose, left = true) {
        Column(
            Modifier
                .fillMaxHeight()
                .widthIn(min = (phone * 0.6f).dp, max = (phone * 0.86f).dp)
                .width(IntrinsicSize.Max)
                .shadow(16.dp, shape, ambientColor = see(Colours.Text, 0.35f), spotColor = see(Colours.Text, 0.35f))
                .background(Colours.Card, shape)
                .clip(shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            // the shop on navy: its letters, name and the person's role; Change Company
            Row(
                Modifier.fillMaxWidth().background(Colours.Navy).statusBarsPadding().padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 14.dp).heightIn(min = Size.Tap),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(36.dp).background(Colours.OnColour, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    T(initials(company), size = 13.sp, weight = FontWeight.Bold, colour = Colours.Navy)
                }
                Column(Modifier.weight(1f).then(NoWidth)) {
                    T(company, size = 16.sp, weight = FontWeight.Bold, colour = Colours.OnColour, oneLine = true)
                    if (role.isNotEmpty()) T(role, size = 12.sp, colour = see(Colours.OnColour, 0.8f), oneLine = true)
                }
                if (canChange) Box(
                    Modifier.size(Size.Tap).clip(RoundedCornerShape(Size.Radius)).background(see(Colours.OnColour, 0.12f)).clickable(role = Role.Button, onClick = onChangeCompany),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Swap, contentDescription = stringResource(R.string.change_company), tint = Colours.OnColour, modifier = Modifier.size(20.dp)) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp)) {
                MenuLine(Icons.Home, stringResource(R.string.m_home), onClose, on = true)
                @Composable
                fun line(icon: ImageVector, g: Go, word: Int = g.word, end: (@Composable () -> Unit)? = null) { if (MenuPlan.shows(g, can)) MenuLine(icon, stringResource(word), { onGo(g) }, end = end) }
                line(Icons.User, Go.Parties, if (MenuPlan.customersOnly(can)) R.string.p_customers else R.string.m_parties)
                val stock = MenuPlan.lines(MenuPlan.STOCK, can)
                if (stock.size == 1) line(Icons.Box, stock[0]) else MenuGroup(Icons.Box, stringResource(R.string.m_items_stock), stock, onGo)
                MenuGroup(Icons.Bill, stringResource(R.string.m_sales), MenuPlan.lines(MenuPlan.SALES, can), onGo)
                MenuGroup(Icons.Cart, stringResource(R.string.m_purchases), MenuPlan.lines(MenuPlan.PURCHASES, can), onGo)
                line(Icons.Wallet, Go.Expenses)
                MenuGroup(Icons.Rupee, stringResource(R.string.m_banking), MenuPlan.lines(MenuPlan.BANKING, can), onGo)
                line(Icons.Chart, Go.Reports)
                line(Icons.Percent, Go.Gst) { Badge(stringResource(R.string.soon), BadgeKind.Grey) }
                MenuGroup(Icons.User, stringResource(R.string.m_team_setup), MenuPlan.lines(MenuPlan.TEAM, can), onGo)
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Colours.Border))
                // for now here; they move to Settings in 8.10 (design 7.4i)
                if (fingerprintAvailable) Box(Modifier.padding(horizontal = 12.dp).then(NoWidth)) {
                    SwitchRow(stringResource(R.string.fingerprint_unlock), fingerprintOn, onFingerprint)
                }
                Box(Modifier.then(NoWidth)) { VersionFoot(version, update, onCheckUpdate, onDownload) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Colours.Border))
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                if (MenuPlan.shows(Go.Settings, can)) MenuLine(Icons.Gear, stringResource(R.string.m_settings), { onGo(Go.Settings) }, Modifier.weight(1f))
                MenuLine(Icons.SignOut, stringResource(R.string.sign_out), onSignOut, Modifier.weight(1f))
            }
        }
    }
}

/** "BillinGo v1.0.0" and a half-size Check For Update pill (design 7.4i, owner 18 Nov 2026). */
@Composable
private fun VersionFoot(version: String, update: Update, onCheck: () -> Unit, onDownload: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(stringResource(R.string.version_line, version), size = 12.sp, colour = Colours.Text3, numbers = true)
        when (update) {
            is Update.Available -> {
                T(stringResource(R.string.update_available, update.version), size = 12.sp, weight = FontWeight.SemiBold, colour = Colours.Green)
                SmallPill(stringResource(R.string.download_update), Colours.Green) { onDownload(update.download) }
            }
            Update.Checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Spinner(Colours.Blue, 12.dp)
                T(stringResource(R.string.checking), size = 12.sp, colour = Colours.Text3)
            }
            else -> {
                if (update == Update.Latest) T(stringResource(R.string.latest_version), size = 12.sp, colour = Colours.Text3)
                if (update is Update.Failed) T(stringResource(R.string.no_internet), size = 12.sp, colour = Colours.Red)
                SmallPill(stringResource(R.string.check_update), Colours.Blue, onCheck)
            }
        }
    }
}

/** The half-size pill of the version box: 32 dp tall, with a 44 dp tap area around it. */
@Composable
private fun SmallPill(text: String, colour: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = Size.Tap).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.background(see(colour, 0.08f), RoundedCornerShape(999.dp)).border(1.dp, see(colour, 0.35f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            T(text, size = 12.sp, weight = FontWeight.SemiBold, colour = colour)
        }
    }
}

private fun Make.icon() = when (this) {
    Make.SaleBill, Make.Quotation, Make.SaleOrder -> Icons.Bill
    Make.Challan, Make.NewItem -> Icons.Box
    Make.PaymentIn, Make.PaymentOut -> Icons.Rupee
    Make.CreditNote -> Icons.Back
    Make.PurchaseBill, Make.PurchaseOrder -> Icons.Cart
    Make.Expense -> Icons.Wallet
    Make.NewParty -> Icons.User
    Make.DebitNote -> Icons.Next
}

/** Create New (+): the tiles this person can use (design 7.4a; all thirteen for the owner). */
@Composable
fun CreateNewSheet(onClose: () -> Unit, onTile: (Make) -> Unit) {
    val tiles = MenuPlan.tiles(LocalCan.current)
    Dim(onClose) {
        Sheet(stringResource(R.string.create_new), close = { IconBtn(Icons.Close, stringResource(R.string.close), onClose) }) {
            TileGrid(tiles.map { it.icon() to stringResource(it.word) }) { onTile(tiles[it]) }
        }
    }
}

/** Choose Language: English or हिंदी (radio choices, design .opt). */
@Composable
fun LanguageSheet(hindi: Boolean, onClose: () -> Unit, onPick: (String) -> Unit) {
    Dim(onClose) {
        Sheet(stringResource(R.string.choose_language)) {
            listOf("en" to "English", "hi" to "हिंदी").forEach { (code, name) ->
                val on = (code == "hi") == hindi
                val shape = RoundedCornerShape(Size.Radius)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .background(if (on) Colours.LightBlue else Colours.Card, shape)
                        .border(1.dp, if (on) Colours.Blue else Colours.Border, shape)
                        .clickable(role = Role.RadioButton) { onPick(code) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(20.dp).border(2.dp, if (on) Colours.Blue else Colours.Text3, CircleShape).padding(4.dp).background(if (on) Colours.Blue else Colours.Card, CircleShape))
                    T(name, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Sign Out? (design 7.4a): Keep, or Sign Out in blue (signing out is not a deletion). */
@Composable
fun SignOutBox(onKeep: () -> Unit, onSignOut: () -> Unit) {
    Dim(onKeep, centre = true) {
        ConfirmBox(
            stringResource(R.string.sign_out_q),
            stringResource(R.string.sign_out_text),
            stringResource(R.string.keep),
            stringResource(R.string.sign_out),
            onKeep,
            onSignOut,
            danger = false,
        )
    }
}
