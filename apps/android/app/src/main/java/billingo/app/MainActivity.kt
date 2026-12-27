package billingo.app

import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import billingo.app.data.Api
import billingo.app.data.AppModel
import billingo.app.data.Rights
import billingo.app.data.Route
import billingo.app.data.SafeStore
import billingo.app.data.Screen
import billingo.app.ui.blocks.BlocksScreen
import billingo.app.ui.docs.AgentScreen
import billingo.app.ui.docs.AskedPayScreen
import billingo.app.ui.docs.BillScreen
import billingo.app.ui.docs.BrandQuoteScreen
import billingo.app.ui.docs.ChallanFormScreen
import billingo.app.ui.docs.ChallanScreen
import billingo.app.ui.docs.ChallansScreen
import billingo.app.ui.docs.CommissionScreen
import billingo.app.ui.docs.CreditFormScreen
import billingo.app.ui.docs.CreditScreen
import billingo.app.ui.docs.CreditsScreen
import billingo.app.ui.docs.DebitFormScreen
import billingo.app.ui.docs.DebitNoteScreen
import billingo.app.ui.docs.DebitNotesScreen
import billingo.app.ui.docs.PayScreen
import billingo.app.ui.docs.PaymentMadeScreen
import billingo.app.ui.docs.PaymentsMadeScreen
import billingo.app.ui.docs.PaymentsScreen
import billingo.app.ui.docs.PurchaseBillScreen
import billingo.app.ui.docs.PurchaseBillsScreen
import billingo.app.ui.docs.PurchaseOrderScreen
import billingo.app.ui.docs.PurchaseOrdersScreen
import billingo.app.ui.docs.QuoteScreen
import billingo.app.ui.docs.QuotesScreen
import billingo.app.ui.docs.ReceiptScreen
import billingo.app.ui.docs.ReceiveScreen
import billingo.app.ui.docs.SaleBillsScreen
import billingo.app.ui.docs.SaleOrderFormScreen
import billingo.app.ui.docs.SaleOrderScreen
import billingo.app.ui.docs.SaleOrdersScreen
import billingo.app.ui.home.CreateNewSheet
import billingo.app.ui.home.Go
import billingo.app.ui.home.HomeScreen
import billingo.app.ui.home.LanguageSheet
import billingo.app.ui.home.Make
import billingo.app.ui.home.SideMenu
import billingo.app.ui.home.SignOutBox
import billingo.app.ui.items.AdjustScreen
import billingo.app.ui.items.AdjustmentsScreen
import billingo.app.ui.items.BrandsScreen
import billingo.app.ui.items.BulkActiveScreen
import billingo.app.ui.items.GodownsScreen
import billingo.app.ui.items.ItemFormScreen
import billingo.app.ui.items.ItemScreen
import billingo.app.ui.items.ItemsScreen
import billingo.app.ui.items.PriceManagerScreen
import billingo.app.ui.items.TransferScreen
import billingo.app.ui.money.AccountFormScreen
import billingo.app.ui.money.AccountScreen
import billingo.app.ui.money.AccountsScreen
import billingo.app.ui.money.ChequeScreen
import billingo.app.ui.money.ChequesScreen
import billingo.app.ui.money.ExpenseFormScreen
import billingo.app.ui.money.ExpenseScreen
import billingo.app.ui.money.ExpensesScreen
import billingo.app.ui.parties.PartiesScreen
import billingo.app.ui.parties.PartyFormScreen
import billingo.app.ui.parties.PartyScreen
import billingo.app.ui.parties.StatementScreen
import billingo.app.ui.parts.Loaded
import billingo.app.ui.parts.Around
import billingo.app.ui.parts.LocalAround
import billingo.app.ui.parts.LocalCan
import billingo.app.ui.parts.LocalKept
import billingo.app.ui.parts.Page
import billingo.app.ui.parts.Pop
import billingo.app.ui.parts.pageMove
import billingo.app.ui.parts.still
import billingo.app.ui.reports.ReportLinks
import billingo.app.ui.reports.ReportScreen
import billingo.app.ui.reports.ReportsScreen
import billingo.app.ui.sale.CustomerScreen
import billingo.app.ui.sale.SaleLineScreen
import billingo.app.ui.sale.SaleScreen
import billingo.app.ui.sale.SavedScreen
import billingo.app.ui.settings.BackupScreen
import billingo.app.ui.settings.BusinessScreen
import billingo.app.ui.settings.DisplayScreen
import billingo.app.ui.settings.ItemSettingsScreen
import billingo.app.ui.settings.PasscodeScreen
import billingo.app.ui.settings.PaymentScreen
import billingo.app.ui.settings.PrintScreen
import billingo.app.ui.settings.SettingsScreen
import billingo.app.ui.settings.TaxScreen
import billingo.app.ui.settings.TransactionsScreen
import billingo.app.ui.signin.DemoSheet
import billingo.app.ui.signin.SignInScreen
import billingo.app.ui.start.ChooseCompanyScreen
import billingo.app.ui.start.JoinScreen
import billingo.app.ui.start.NewPasswordScreen
import billingo.app.ui.start.LockScreen
import billingo.app.ui.start.NoticeBox
import billingo.app.ui.start.SignedOutScreen
import billingo.app.ui.start.StartingScreen
import billingo.app.ui.start.TrialEndedScreen
import billingo.app.ui.start.UpdateNeededScreen
import billingo.app.ui.start.role
import billingo.app.ui.start.words
import billingo.app.ui.team.AddToBeatScreen
import billingo.app.ui.team.AdvanceScreen
import billingo.app.ui.team.AttendanceMonthScreen
import billingo.app.ui.team.BeatFormScreen
import billingo.app.ui.team.BeatScreen
import billingo.app.ui.team.BeatSetupScreen
import billingo.app.ui.team.InviteScreen
import billingo.app.ui.team.PaySalaryScreen
import billingo.app.ui.team.PayrollScreen
import billingo.app.ui.team.PersonScreen
import billingo.app.ui.team.SalaryScreen
import billingo.app.ui.team.StaffFormScreen
import billingo.app.ui.team.TeamOverviewScreen
import billingo.app.ui.team.TeamScreen
import billingo.app.ui.theme.BillinGoTheme
import billingo.app.ui.theme.Colours

class MainActivity : AppCompatActivity() {
    private lateinit var api: Api

    private val model: AppModel by lazy {
        val store = SafeStore(applicationContext)
        api = Api(BuildConfig.API_URL, store)
        ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppModel(api, store, BuildConfig.VERSION_NAME, ::fingerprintReady) as T
        })[AppModel::class.java]
    }

    /** "No Internet" (design 7.4j): Android tells us when the phone loses or finds a network. */
    private var online by mutableStateOf(true)
    private val net = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread { val was = online; online = true; if (!was && model.screen is Screen.Home) model.loadHome() }
        }
        // the phone's main network is gone; when another one takes over, onAvailable comes next
        override fun onLost(network: Network) { runOnUiThread { online = false } }
    }
    private fun hasNetwork(): Boolean = getSystemService(ConnectivityManager::class.java).activeNetwork != null

    /** Retry on the No Internet banner */
    private fun lookAgain() {
        online = hasNetwork()
        if (online) { model.loadHome(); model.docsChanged() } else Toast.makeText(this, R.string.st_still_off, Toast.LENGTH_SHORT).show()
    }

    /** The phone has a fingerprint (or face) or a screen lock set up. */
    private fun fingerprintReady(): Boolean =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    /** Android's own fingerprint window; the phone's screen lock (PIN or pattern) is offered too. */
    private fun unlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = model.resume()
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.unlock_title))
                .setSubtitle(getString(R.string.unlock_sub))
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build(),
        )
    }

    /** English or Hindi for the whole app; Android keeps the choice (also on Android 7 to 12). */
    private fun setLanguage(code: String) = AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))

    private fun pageNow() = Page(model.screen, model.stack.lastOrNull().takeIf { model.screen is Screen.Home }, if (model.screen is Screen.Home) model.stack.size else 0)

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val m = model
        online = hasNetwork()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(net)
        val later = { Toast.makeText(this, R.string.later_step, Toast.LENGTH_SHORT).show() }
        val gst = { Toast.makeText(this, R.string.gst_soon, Toast.LENGTH_SHORT).show() }
        setContent {
            BillinGoTheme {
                // test builds can open the Building Blocks page: --ez blocks true, or 5 taps on the version line
                var blocks by rememberSaveable { mutableStateOf(BuildConfig.DEBUG && intent.getBooleanExtra("blocks", false)) }
                var demoOpen by rememberSaveable { mutableStateOf(false) }
                var languageOpen by rememberSaveable { mutableStateOf(false) }
                var menuOpen by rememberSaveable { mutableStateOf(false) }
                var createOpen by rememberSaveable { mutableStateOf(false) }
                var signOutOpen by rememberSaveable { mutableStateOf(false) }
                val waking by m.server.slow.collectAsState()
                val holder = rememberSaveableStateHolder()
                val kept = remember { mutableMapOf<String, MutableMap<Any, Loaded<*>>>() }
                val hindi = resources.configuration.locales[0].language == "hi"
                if (blocks) { BlocksScreen(onBack = { blocks = false }); return@BillinGoTheme }
                val problem = words(m.problem)
                val now = pageNow()
                // a closed page forgets what it kept, so a second New Item opens empty
                val live = if (now.screen is Screen.Home) m.stack.mapIndexed { i, r -> "${i + 1}:$r" }.toSet() + now.copy(route = null, depth = 0).key else emptySet()
                SideEffect { kept.keys.filter { it !in live }.forEach { holder.removeState(it); kept.remove(it) }; live.forEach { kept.getOrPut(it) { mutableMapOf() } } }
                // with the keyboard open, Back only closes the keyboard (what was typed stays)
                val imeOpen = WindowInsets.isImeVisible
                val keyboard = LocalSoftwareKeyboardController.current
                val focus = LocalFocusManager.current
                BackHandler(enabled = now.route != null) { if (imeOpen) { focus.clearFocus(); keyboard?.hide() } else m.back() }
                Box(Modifier.fillMaxSize().background(Colours.Page)) {
                    AnimatedContent(now, transitionSpec = { pageMove() }, contentKey = { it.key }, label = "page") { p ->
                    // a page on its way out no longer opens, closes or replaces anything
                    fun here() = pageNow().key == p.key
                    fun close() { if (here()) m.back() }
                    fun swap(r: Route) { if (here()) m.replace(r) }
                    CompositionLocalProvider(
                        LocalKept provides if (p.screen is Screen.Home) kept.getOrPut(p.key) { mutableMapOf() } else null,
                        LocalCan provides ((p.screen as? Screen.Home)?.let { Rights.of(it.me) } ?: Rights.All),
                        LocalAround provides Around(!online, m.viewOnly, onRetry = ::lookAgain, onHome = { m.stack.clear(); m.loadHome() }),
                    ) {
                    Box(Modifier.fillMaxSize().still(now.key != p.key)) {
                    when (val s = p.screen) {
                        is Screen.Starting -> StartingScreen(s.problem, m::resume, { m.signOut() })
                        is Screen.SignedOut -> SignedOutScreen(s.reset, m::toSignIn)
                        Screen.SignIn -> SignInScreen(
                            version = BuildConfig.VERSION_NAME,
                            busy = m.busy,
                            problem = problem,
                            onSignIn = m::signIn,
                            onRegister = m::register,
                            onLanguage = { languageOpen = true },
                            onDemo = { demoOpen = true },
                            onSecret = if (BuildConfig.DEBUG) ({ blocks = true }) else null,
                        )
                        is Screen.NewPassword -> NewPasswordScreen(s.ask, m.busy, problem, m::newPassword, { m.signOut() }, { languageOpen = true })
                        is Screen.Join -> JoinScreen(s.me, s.invite, m.busy, problem, m::join, m::notNow, { m.signOut() }, { languageOpen = true })
                        is Screen.Choose -> ChooseCompanyScreen(s.me, m.busy, problem, m::choose, if (s.fromHome) ({ m.backHome(s.me) }) else null)
                        is Screen.Lock -> {
                            LockScreen(s.company, ::unlock, ::unlock) { m.signOut() }
                            LaunchedEffect(Unit) { unlock() }
                        }
                        is Screen.Home -> {
                            val shop = s.me.business?.name ?: ""
                            val features = s.me.business?.features.orEmpty()
                            // a screen opened above Home; the phone's Back closes it
                            val top = p.route
                            if (top != null) {
                                // each open screen keeps its own choices (tab, filter, search) while another is on top
                                holder.SaveableStateProvider(p.key) {
                                when (top) {
                                    is Route.Parties -> PartiesScreen(m.server, top.bal, { close() }, { p -> m.open(Route.Party(p.id, p.name)) }, { m.open(Route.PartyForm(null)) })
                                    is Route.Party -> PartyScreen(
                                        m.server, top.id, top.name, shop, { close() }, { m.open(Route.Statement(top.id, top.name)) }, { m.open(Route.PartyForm(top.id)) }, later,
                                        onBill = { id, no -> m.open(Route.Bill(id, no)) }, onNewBill = { m.newSale(features, partyId = top.id) },
                                        onTakePayment = { m.open(Route.Receive(partyId = top.id)) },
                                        onCredit = { id, no -> m.open(Route.Credit(id, no)) },
                                        onNewPurchase = { m.newPurchase(features, partyId = top.id) },
                                        onPurchase = { id, no -> m.open(Route.PurchaseBill(id, no)) },
                                        onPay = { m.open(Route.Pay(partyId = top.id)) },
                                        onPaymentMade = { id, no -> m.open(Route.PaidOut(id, no)) },
                                        onReceipt = { id, no -> m.open(Route.Receipt(id, no)) },
                                        onDebit = { id, no -> m.open(Route.DebitNote(id, no)) },
                                    )
                                    Route.Settings -> SettingsScreen(
                                        BuildConfig.VERSION_NAME, m.update, fingerprintReady(), m.fingerprintOn, { close() }, { languageOpen = true }, m::setFingerprint,
                                        { m.checkUpdate(BuildConfig.VERSION_NAME) }, { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }, { r -> m.open(r) }, owner = s.me.role == "owner",
                                    )
                                    Route.SetTax -> TaxScreen(m.server, m::keepGoing, { close() }, { m.open(Route.SetBusiness) }) { m.shopChanged() }
                                    Route.SetItems -> ItemSettingsScreen(m.server, features, s.me.business?.itemOptions, m::keepGoing, { close() }) { m.shopChanged() }
                                    Route.SetPrint -> PrintScreen(m.server, features, s.me.business?.itemOptions, m::keepGoing) { close() }
                                    Route.SetBackup -> BackupScreen(m.server, { close() }, { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }, { m.shopChanged() }, m::openBooks)
                                    Route.SetBusiness -> BusinessScreen(m.server, { close() }) { m.shopChanged() }
                                    Route.SetPayment -> PaymentScreen(m.server) { close() }
                                    Route.SetDisplay -> DisplayScreen(m.server, features, m::keepGoing) { close() }
                                    Route.SetTransactions -> TransactionsScreen(m.server, m::keepGoing) { close() }
                                    Route.SetPasscode -> PasscodeScreen(m.server, s.me.role == "owner") { close() }
                                    Route.Items -> ItemsScreen(m.server, features, { close() }, { i -> m.open(Route.Item(i.id, i.name)) }, { code -> m.open(Route.ItemForm(null, code)) }) { n ->
                                        // Items › More: Price Manager, Bulk Active / Inactive, Brands And Series, Stock Adjustments, Godowns; the rate list comes with the PDF (8.5)
                                        when (n) { 0 -> m.open(Route.Prices); 1 -> m.open(Route.BulkActive); 2 -> m.open(Route.Brands); 3 -> m.open(Route.Adjustments); 4 -> m.open(Route.Godowns); else -> later() }
                                    }
                                    Route.Prices -> PriceManagerScreen(m.server, features, { close() }, later)
                                    Route.BulkActive -> BulkActiveScreen(m.server, { close() }) { m.loadHome() }
                                    Route.Brands -> BrandsScreen(m.server) { close() }
                                    Route.Adjustments -> AdjustmentsScreen(m.server, { close() }, { id, name -> m.open(Route.Item(id, name)) }) { id -> m.open(Route.Adjust(id)) }
                                    Route.Godowns -> GodownsScreen(m.server, { close() }) { m.open(Route.Transfer) }
                                    Route.Transfer -> TransferScreen(m.server, { close() }) { close(); m.loadHome() }
                                    is Route.Item -> ItemScreen(m.server, top.id, top.name, { close() }, { m.open(Route.Adjust(top.id)) }, { m.open(Route.ItemForm(top.id)) }, later) { m.newSale(features, itemId = top.id) }
                                    is Route.ItemForm -> ItemFormScreen(
                                        m.server, top.id, top.code, features, s.me.business?.itemOptions, { close() },
                                        onSaved = { id, name -> swap(Route.Item(id, name)); m.loadHome() },
                                        onGone = { top.id?.let(m::leaveItem); m.loadHome() },
                                    )
                                    is Route.Adjust -> AdjustScreen(m.server, top.id) { close(); m.loadHome() }
                                    is Route.PartyForm -> PartyFormScreen(
                                        m.server, top.id, { close() }, supplier = top.forSale && m.sale.draft?.pur != null,
                                        // from Choose Customer: back to the bill, with the new party on it
                                        onSaved = { id, name -> if (top.forSale) { if (here()) { m.back(); m.back(); m.saleParty(features, id) } } else swap(Route.Party(id, name)); m.loadHome() },
                                        onGone = { top.id?.let(m::leaveParty); m.loadHome() },
                                    )
                                    is Route.Statement -> StatementScreen(m.server, top.id, top.name) { close() }
                                    Route.Reports -> ReportsScreen(features, { close() }) { k -> m.open(Route.Report(k)) }
                                    is Route.Report -> ReportScreen(
                                        m.server, top.key, top.arg, top.name, top.per, top.from, top.to, m.docsVersion, features, s.me.business?.itemOptions, { close() },
                                        ReportLinks(
                                            report = { k, a, n, per, f, t -> m.open(Route.Report(k, a, n, per, f, t)) },
                                            item = { id, n -> m.open(Route.Item(id, n)) },
                                            expense = { id, no -> m.open(Route.Expense(id, no)) },
                                            doc = { t, id, no ->
                                                m.open(when (t) {
                                                    "Purchase" -> Route.PurchaseBill(id, no); "Payment-In" -> Route.Receipt(id, no); "Payment-Out" -> Route.PaidOut(id, no)
                                                    "Credit note" -> Route.Credit(id, no); "Debit note" -> Route.DebitNote(id, no); else -> Route.Bill(id, no)
                                                })
                                            },
                                        ),
                                    )
                                    Route.Sale -> SaleScreen(
                                        m.sale, { close() }, { m.open(Route.SaleCustomer) }, { k, item -> m.open(Route.SaleLine(k, item)) },
                                        onSaved = {
                                            val q = m.sale.saved
                                            // a quotation opens its own page once saved (design 7.4e); a bill shows Bill Saved
                                            // a purchase bill or order opens its own page (design 7.4f)
                                            if (q != null && q.second.pur != null) {
                                                if (q.second.edit != null) close() else swap(if (q.second.pur?.order == true) Route.PurchaseOrder(q.first.id, q.first.number) else Route.PurchaseBill(q.first.id, q.first.number))
                                                android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, q.first.number), android.widget.Toast.LENGTH_SHORT).show()
                                            } else if (q != null && q.second.quote) {
                                                if (q.second.edit != null) close() else swap(Route.Quote(q.first.id, q.first.number, m.sale.after))
                                                android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, q.first.number), android.widget.Toast.LENGTH_SHORT).show()
                                            } else swap(Route.SaleSaved)
                                            m.loadHome(); m.docsChanged()
                                        },
                                        onNew = { m.saleAgain(features); m.loadHome(); m.docsChanged() },
                                        onTryAgain = { m.saleRetry(features) },
                                        onLater = later,
                                    )
                                    Route.SaleCustomer -> CustomerScreen(m.sale, { close() }) { m.open(Route.PartyForm(null, forSale = true)) }
                                    is Route.SaleLine -> SaleLineScreen(m.sale, top.index, top.itemId) { close() }
                                    Route.SaleBills -> SaleBillsScreen(m.server, { close() }, { b -> m.open(Route.Bill(b.id, b.number)) }) { m.newSale(features) }
                                    is Route.Bill -> BillScreen(
                                        m.server, top.id, top.number, features, s.me.business?.itemOptions, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                        onEdit = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.editSale(features, top.id) },
                                        onLater = later,
                                        onTakePayment = { p -> m.open(Route.Receive(partyId = p)) },
                                    )
                                    is Route.Quotes -> QuotesScreen(
                                        m.server, top.pick, { close() }, { q -> m.open(Route.Quote(q.id, q.number)) },
                                        onItems = { m.newQuote(features) }, onBrand = { m.open(Route.BrandQuote()) },
                                    )
                                    is Route.Quote -> QuoteScreen(
                                        m.server, top.id, top.number, top.after, features, s.me.business?.itemOptions, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.Bill(id, no)) },
                                        onEdit = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.editSale(features, top.id) },
                                        onCopy = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.copyQuote(features, top.id) },
                                        onConvert = { m.quoteToBill(features, top.id) },
                                        onBrandEdit = { m.open(Route.BrandQuote(id = top.id)) },
                                        onBrandCopy = { m.open(Route.BrandQuote(copyOf = top.id)) },
                                        onBrandBill = { ser -> m.brandToBill(features, top.id, ser) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                        onLater = later,
                                    )
                                    is Route.BrandQuote -> BrandQuoteScreen(m.server, features, top.id, top.copyOf, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page (design 7.4e)
                                        if (top.id != null) close() else swap(Route.Quote(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.Challans -> ChallansScreen(m.server, { close() }, { c -> m.open(Route.Challan(c.id, c.number)) }) { m.newChallan(features) }
                                    is Route.Challan -> ChallanScreen(
                                        m.server, top.id, top.number, m.docsVersion, features, s.me.business?.itemOptions, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.Bill(id, no)) },
                                        onEdit = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.editChallan(features, top.id) },
                                        onConvert = { m.challanToBill(features, top.id) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                        onLater = later,
                                    )
                                    Route.ChallanForm -> ChallanFormScreen(
                                        m.sale, { close() }, { m.open(Route.SaleCustomer) }, { k, item -> m.open(Route.SaleLine(k, item)) },
                                        onSaved = { id, no ->
                                            // a changed one goes back to its page; a new one opens its page (design 7.4e)
                                            if (m.sale.draft?.edit != null) close() else swap(Route.Challan(id, no))
                                            android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                            m.loadHome(); m.docsChanged()
                                        },
                                        onTryAgain = { m.saleRetry(features) },
                                    )
                                    Route.Payments -> PaymentsScreen(
                                        m.server, m.docsVersion, { close() }, { r -> m.open(Route.Receipt(r.id, r.number)) },
                                        onAsked = { p -> m.open(Route.AskedPay(p.id, p.number)) }, onChanged = { m.docsChanged(); m.loadHome() },
                                    ) { m.open(Route.Receive()) }
                                    // 8.10b: staff work
                                    is Route.AskedPay -> AskedPayScreen(m.server, top.id, top.number, m.docsVersion, { close() }, { id, name -> m.open(Route.Party(id, name)) }) { m.docsChanged(); m.loadHome() }
                                    Route.SaleOrders -> SaleOrdersScreen(m.server, m.docsVersion, { close() }, { o -> m.open(Route.SaleOrder(o.id, o.number)) }) { m.open(Route.SaleOrderForm()) }
                                    is Route.SaleOrder -> SaleOrderScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onEdit = { m.open(Route.SaleOrderForm(top.id)) },
                                        onConvert = { m.saleOrderToBill(features, top.id) },
                                        onChanged = { m.docsChanged() }, onGone = { close(); m.docsChanged() },
                                    )
                                    is Route.SaleOrderForm -> SaleOrderFormScreen(m.server, features, top.editId, top.partyId, { close() }) { id, no ->
                                        m.docsChanged()
                                        // a changed one goes back to its page; a new one opens its page
                                        if (top.editId != null) close() else m.replace(Route.SaleOrder(id, no))
                                    }
                                    is Route.TeamOverview -> TeamOverviewScreen(m.server, m.docsVersion, { close() }, onBeat = { b, per -> m.open(Route.TeamBeat(b.id, b.name, per)) }, onEditBeat = { m.open(Route.BeatForm(it)) }, onAddLoose = { m.open(Route.AddToBeat) })
                                    is Route.TeamBeat -> BeatScreen(m.server, top.id, top.name, top.per, m.docsVersion, { close() }, onParty = { id, name -> m.open(Route.Party(id, name)) }) { m.open(Route.BeatForm(top.id)) }
                                    Route.Team -> TeamScreen(m.server, s.me, m.docsVersion, { close() }, { p -> m.open(Route.Person(p.id, p.name)) }) { m.open(Route.Invite) }
                                    Route.Invite -> InviteScreen(m.server, s.me, { close() }) { close(); m.docsChanged() }
                                    is Route.Person -> PersonScreen(m.server, s.me, top.id, top.name, m.docsVersion, { close() }) { m.docsChanged() }
                                    is Route.Payroll -> PayrollScreen(m.server, top.day, m.docsVersion, { close() }, onPerson = { id, month -> m.open(Route.Salary(id, month)) }, onMonth = { id, month -> m.open(Route.AttendanceMonth(id, month)) }, onChanged = { m.docsChanged() }) { m.open(Route.StaffForm()) }
                                    is Route.Salary -> SalaryScreen(
                                        m.server, top.staffId, top.month, m.docsVersion, { close() }, onEdit = { m.open(Route.StaffForm(top.staffId)) }, onAdvance = { m.open(Route.Advance(top.staffId, it)) },
                                        onAttendance = { m.open(Route.AttendanceMonth(top.staffId, top.month)) }, onPay = { m.open(Route.PaySalary(top.staffId, top.month)) }, onChanged = { m.docsChanged(); m.loadHome() },
                                    )
                                    is Route.PaySalary -> PaySalaryScreen(m.server, top.staffId, top.month, { close() }) { close(); m.docsChanged(); m.loadHome() }
                                    is Route.Advance -> AdvanceScreen(m.server, top.staffId, top.name, { close() }) { close(); m.docsChanged(); m.loadHome() }
                                    is Route.StaffForm -> StaffFormScreen(m.server, top.id, { close() }) { close(); m.docsChanged() }
                                    is Route.AttendanceMonth -> AttendanceMonthScreen(m.server, top.staffId, top.month, m.docsVersion, { close() }) { day -> m.open(Route.Payroll(day)) }
                                    is Route.BeatSetup -> BeatSetupScreen(m.server, m.docsVersion, { close() }, onBeat = { b -> m.open(Route.TeamBeat(b.id, b.name)) }, onAddLoose = { m.open(Route.AddToBeat) }, onChanged = { m.docsChanged() }, start = top.tab) { m.open(Route.BeatForm()) }
                                    is Route.BeatForm -> BeatFormScreen(m.server, top.id, { close() }, onRemoved = { m.closeBeat(top.id); m.docsChanged() }) { close(); m.docsChanged() }
                                    Route.AddToBeat -> AddToBeatScreen(m.server, { close() }) { close(); m.docsChanged() }
                                    is Route.Receipt -> ReceiptScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.Bill(id, no)) },
                                        onEdit = { m.open(Route.Receive(editId = top.id)) },
                                        onGone = { close(); m.loadHome(); m.docsChanged() },
                                    )
                                    is Route.Receive -> ReceiveScreen(m.server, top.partyId, top.editId, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page
                                        if (top.editId != null) close() else swap(Route.Receipt(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.Credits -> CreditsScreen(m.server, m.docsVersion, { close() }, { c -> m.open(Route.Credit(c.id, c.number)) }) { m.open(Route.CreditForm()) }
                                    is Route.Credit -> CreditScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onEdit = { m.open(Route.CreditForm(editId = top.id)) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                    )
                                    is Route.CreditForm -> CreditFormScreen(m.server, features, top.editId, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page (design 7.4e)
                                        if (top.editId != null) close() else swap(Route.Credit(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.Commission -> CommissionScreen(m.server, m.docsVersion, { close() }, { e -> m.open(Route.Agent(e.id, e.name)) }) { m.loadHome(); m.docsChanged() }
                                    is Route.Agent -> AgentScreen(
                                        m.server, top.id, top.name, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.Bill(id, no)) },
                                        onCredit = { id, no -> m.open(Route.Credit(id, no)) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                    )
                                    Route.PurchaseBills -> PurchaseBillsScreen(m.server, m.docsVersion, { close() }, { b -> m.open(Route.PurchaseBill(b.id, b.number)) }) { m.newPurchase(features) }
                                    is Route.PurchaseBill -> PurchaseBillScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                        onEdit = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.editPurchase(features, top.id) },
                                        onOrder = { id, no -> m.open(Route.PurchaseOrder(id, no)) },
                                        onPay = { p -> m.open(Route.Pay(partyId = p, billId = top.id)) },
                                        onPayment = { id, no -> m.open(Route.PaidOut(id, no)) },
                                        onReturn = { p -> m.open(Route.DebitForm(partyId = p, billId = top.id)) },
                                        onNote = { id, no -> m.open(Route.DebitNote(id, no)) },
                                        onLater = later,
                                    )
                                    Route.PurchaseOrders -> PurchaseOrdersScreen(m.server, m.docsVersion, { close() }, { o -> m.open(Route.PurchaseOrder(o.id, o.number)) }) { m.sale.orderNote = getString(R.string.po_note); m.newOrder(features) }
                                    is Route.PurchaseOrder -> PurchaseOrderScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.PurchaseBill(id, no)) },
                                        onEdit = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.editPurchase(features, top.id) },
                                        onConvert = { m.sale.missingWords = { getString(R.string.eb_missing, it.joinToString(", ")) }; m.orderToBill(features, top.id) },
                                        onChanged = { m.docsChanged() },
                                        onLater = later,
                                    )
                                    Route.DebitNotes -> DebitNotesScreen(m.server, m.docsVersion, { close() }, { x -> m.open(Route.DebitNote(x.id, x.number)) }) { m.open(Route.DebitForm()) }
                                    is Route.DebitNote -> DebitNoteScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.PurchaseBill(id, no)) },
                                        onEdit = { m.open(Route.DebitForm(editId = top.id)) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                    )
                                    is Route.DebitForm -> DebitFormScreen(m.server, top.partyId, top.billId, top.editId, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page (design 7.4f)
                                        if (top.editId != null) close() else swap(Route.DebitNote(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.PaymentsMade -> PaymentsMadeScreen(m.server, m.docsVersion, { close() }, { x -> m.open(Route.PaidOut(x.id, x.number)) }) { m.open(Route.Pay()) }
                                    is Route.PaidOut -> PaymentMadeScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onBill = { id, no -> m.open(Route.PurchaseBill(id, no)) },
                                        onEdit = { m.open(Route.Pay(editId = top.id)) },
                                        onGone = { close(); m.loadHome(); m.docsChanged() },
                                    )
                                    is Route.Pay -> PayScreen(m.server, top.partyId, top.billId, top.editId, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page
                                        if (top.editId != null) close() else swap(Route.PaidOut(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.Expenses -> ExpensesScreen(m.server, m.docsVersion, { close() }, { x -> m.open(Route.Expense(x.id, x.number)) }) { m.open(Route.ExpenseForm()) }
                                    is Route.Expense -> ExpenseScreen(
                                        m.server, top.id, top.number, m.docsVersion, { close() },
                                        onAccount = { a -> m.open(Route.Account(a.id)) },
                                        onEdit = { m.open(Route.ExpenseForm(top.id)) },
                                        onGone = { close(); m.loadHome(); m.docsChanged() },
                                    )
                                    is Route.ExpenseForm -> ExpenseFormScreen(m.server, top.editId, { close() }) { id, no ->
                                        // a changed one goes back to its page; a new one opens its page
                                        if (top.editId != null) close() else swap(Route.Expense(id, no))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, no), android.widget.Toast.LENGTH_SHORT).show()
                                        m.loadHome(); m.docsChanged()
                                    }
                                    Route.Accounts -> AccountsScreen(m.server, m.docsVersion, { close() }, { a -> m.open(Route.Account(a.id)) }, { m.open(Route.AccountForm()) }) { m.loadHome(); m.docsChanged() }
                                    is Route.Account -> AccountScreen(
                                        m.server, top.id, m.docsVersion, { close() },
                                        onEdit = { id -> m.open(Route.AccountForm(id)) },
                                        // each entry opens what made it (a transfer or hand entry opens in the book itself)
                                        onOpen = { e ->
                                            val into = !e.amt.startsWith("-")
                                            when (e.src) {
                                                "payment" -> m.open(if (into) Route.Receipt(e.sourceId, e.doc) else Route.PaidOut(e.sourceId, e.doc))
                                                "expense" -> m.open(Route.Expense(e.sourceId, e.doc))
                                                "cheque" -> m.open(Route.ChequeView(e.sourceId))
                                                "sales_document" -> m.open(if (into) Route.Bill(e.sourceId, e.doc) else Route.Credit(e.sourceId, e.doc))
                                                "purchase_document" -> m.open(if (into) Route.DebitNote(e.sourceId, e.doc) else Route.PurchaseBill(e.sourceId, e.doc))
                                                "commission_payout" -> m.open(Route.Commission)
                                            }
                                        },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                        onGone = { close(); m.docsChanged() },
                                    )
                                    is Route.AccountForm -> AccountFormScreen(m.server, top.editId, { close() }) { id, name ->
                                        if (top.editId != null) close() else swap(Route.Account(id))
                                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.qt_saved, name), android.widget.Toast.LENGTH_SHORT).show()
                                        m.docsChanged()
                                    }
                                    Route.Cheques -> ChequesScreen(m.server, m.docsVersion, { close() }) { c -> m.open(Route.ChequeView(c.id)) }
                                    is Route.ChequeView -> ChequeScreen(
                                        m.server, top.id, m.docsVersion, { close() },
                                        onParty = { id, name -> m.open(Route.Party(id, name)) },
                                        onDoc = { what, id, no -> m.open(when (what) { "in" -> Route.Receipt(id, no); "out" -> Route.PaidOut(id, no); else -> Route.Expense(id, no) }) },
                                        onChanged = { m.loadHome(); m.docsChanged() },
                                    )
                                    Route.SaleSaved -> SavedScreen(m.sale, features, s.me.business?.itemOptions, onNew = { m.saleAgain(features); swap(Route.Sale) }, onDone = { close() })
                                }
                                }
                                return@Box
                            }
                            // a field salesman has their own app (8.10b-3, reference/design/mobile-salesman.html)
                            val salesman = m.salesman
                            if (salesman != null) {
                                billingo.app.ui.salesman.SalesmanApp(
                                    salesman,
                                    billingo.app.ui.salesman.SmSettings(
                                        shop = shop, name = s.me.user.name, version = BuildConfig.VERSION_NAME, update = m.update, navy = m.navy,
                                        fingerprintAvailable = fingerprintReady(), fingerprintOn = m.fingerprintOn, canChangeCompany = s.me.memberships.size > 1,
                                        onNavy = m::chooseNavy, onLanguage = ::setLanguage, onFingerprint = m::setFingerprint,
                                        onCheckUpdate = { m.checkUpdate(BuildConfig.VERSION_NAME) }, onDownload = { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                                        onChangeCompany = m::switchCompany, onSignOut = { m.signOut() },
                                    ),
                                    offline = !online, waking = waking > 0, onLater = later,
                                )
                                return@Box
                            }
                            holder.SaveableStateProvider(p.key) {
                            HomeScreen(
                                me = s.me,
                                data = m.home,
                                loading = m.homeLoading,
                                offline = !online,
                                waking = waking > 0,
                                onMenu = { menuOpen = true },
                                onCreate = { createOpen = true },
                                onRefresh = m::loadHome,
                                onLater = later,
                                onParties = { bal -> m.open(Route.Parties(bal)) },
                                onParty = { p -> m.open(Route.Party(p.id, p.name)) },
                                onItem = { i -> m.open(Route.Item(i.id, i.name)) },
                                onNewBill = { m.newSale(features) },
                                onBill = { b -> m.open(Route.Bill(b.id, b.number)) },
                                onTakePayment = { m.open(Route.Receive()) },
                                onNewParty = { m.open(Route.PartyForm(null)) },
                                onNewItem = { m.open(Route.ItemForm(null)) },
                            )
                            }
                            Pop(menuOpen) {
                                SideMenu(
                                    company = s.me.business?.name ?: "",
                                    role = s.me.role?.let { role(it) }.orEmpty(),
                                    canChange = s.me.memberships.size > 1,
                                    onClose = { menuOpen = false },
                                    onChangeCompany = { menuOpen = false; m.switchCompany() },
                                    onGo = { g ->
                                        if (g == Go.Gst) gst() else {
                                            menuOpen = false
                                            m.open(when (g) {
                                                Go.Items -> Route.Items; Go.Prices -> Route.Prices; Go.Adjustments -> Route.Adjustments; Go.Godowns -> Route.Godowns
                                                Go.Quotes -> Route.Quotes(); Go.SaleOrders -> Route.SaleOrders; Go.SaleBills -> Route.SaleBills; Go.Challans -> Route.Challans
                                                Go.Payments -> Route.Payments; Go.Credits -> Route.Credits; Go.Commission -> Route.Commission
                                                Go.PurchaseOrders -> Route.PurchaseOrders; Go.PurchaseBills -> Route.PurchaseBills; Go.PaymentsMade -> Route.PaymentsMade; Go.DebitNotes -> Route.DebitNotes
                                                Go.Expenses -> Route.Expenses; Go.Banks -> Route.Accounts; Go.Cash -> Route.Account(); Go.Cheques -> Route.Cheques; Go.Reports -> Route.Reports
                                                Go.TeamOverview -> Route.TeamOverview; Go.Team -> Route.Team; Go.Payroll -> Route.Payroll(); Go.BeatSetup -> Route.BeatSetup()
                                                Go.Settings -> Route.Settings
                                                Go.Parties, Go.Gst -> Route.Parties()
                                            })
                                        }
                                    },
                                    onSignOut = { menuOpen = false; signOutOpen = true },
                                )
                            }
                            Pop(createOpen) {
                                CreateNewSheet({ createOpen = false }) { t ->
                                    createOpen = false
                                    when (t) {
                                        Make.SaleBill -> m.newSale(features)
                                        Make.Quotation -> m.open(Route.Quotes(pick = true))
                                        Make.SaleOrder -> m.open(Route.SaleOrderForm())
                                        Make.Challan -> m.newChallan(features)
                                        Make.PaymentIn -> m.open(Route.Receive())
                                        Make.CreditNote -> m.open(Route.CreditForm())
                                        Make.PurchaseBill -> m.newPurchase(features)
                                        Make.PurchaseOrder -> { m.sale.orderNote = getString(R.string.po_note); m.newOrder(features) }
                                        Make.PaymentOut -> m.open(Route.Pay())
                                        Make.Expense -> m.open(Route.ExpenseForm())
                                        Make.NewParty -> m.open(Route.PartyForm(null))
                                        Make.NewItem -> m.open(Route.ItemForm(null))
                                        Make.DebitNote -> m.open(Route.DebitForm())
                                    }
                                }
                            }
                            Pop(signOutOpen) {
                                SignOutBox({ signOutOpen = false }) { signOutOpen = false; m.signOut() }
                            }
                        }
                    }
                    }
                    }
                    }
                    Pop(demoOpen) {
                        DemoSheet({ demoOpen = false }) { role -> demoOpen = false; m.demo(role) }
                    }
                    if (m.trialEnded && m.screen is Screen.Home) {
                        BackHandler { m.viewBooks() }
                        TrialEndedScreen(m::viewBooks)
                    }
                    m.notice?.let { NoticeBox(it, m::answer) }
                    m.mustUpdate?.let { url ->
                        BackHandler { finish() }
                        UpdateNeededScreen { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                    Pop(languageOpen) {
                        LanguageSheet(hindi, { languageOpen = false }) { code -> languageOpen = false; setLanguage(code) }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(net)
        super.onDestroy()
    }
}
