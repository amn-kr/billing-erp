package billingo.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Which screen the app shows. */
sealed interface Screen {
    /** opening: renewing the sign-in; [problem] when the server can't be reached */
    data class Starting(val problem: ApiError? = null) : Screen
    data object SignIn : Screen
    /** the sign-in ended by itself (design 7.4j); [reset]: because the owner reset this person's password */
    data class SignedOut(val reset: Boolean) : Screen
    /** signed in with a temporary password: their own comes first; [ask] for the temporary one too, when the phone doesn't know it */
    data class NewPassword(val ask: Boolean) : Screen
    /** an invite is waiting for this person */
    data class Join(val me: Me, val invite: MyInvite) : Screen
    /** more than one company: choose where to work */
    data class Choose(val me: Me, val fromHome: Boolean = false) : Screen
    /** fingerprint unlock is on: "Welcome Back" */
    data class Lock(val company: String) : Screen
    data class Home(val me: Me) : Screen
}

/** Screens opened on top of Home (Back closes the top one). */
sealed interface Route {
    /** the party list, maybe filtered to money to get ("rec") or to give ("pay") */
    data class Parties(val bal: String = "all") : Route
    data class Party(val id: String, val name: String) : Route
    data class Statement(val id: String, val name: String) : Route
    /** New Party ([id] null) or Edit Party */
    data class PartyForm(val id: String?, val forSale: Boolean = false) : Route
    data object Items : Route
    data class Item(val id: String, val name: String) : Route
    data class Adjust(val id: String) : Route
    /** New Item ([id] null, maybe with a scanned [code]) or Edit Item */
    data class ItemForm(val id: String?, val code: String = "") : Route
    // 8.4c
    data object Prices : Route
    data object BulkActive : Route
    data object Brands : Route
    data object Adjustments : Route
    data object Godowns : Route
    data object Transfer : Route
    // 8.5b: New Sale
    data object Sale : Route
    data object SaleCustomer : Route
    /** one line of the bill: [index] −1 = a new one, maybe with a scanned [itemId] */
    data class SaleLine(val index: Int, val itemId: String? = null) : Route
    data object SaleSaved : Route
    // 8.6a: Sale Bills and a bill's page
    data object SaleBills : Route
    data class Bill(val id: String, val number: String) : Route
    // 8.6c: Quotations; [pick] opens Choose Type first; [after] = "share" / "print" once it opens
    data class Quotes(val pick: Boolean = false) : Route
    data class Quote(val id: String, val number: String, val after: String = "") : Route
    // 8.6c-2: a brand-wise quotation, new, a saved one to change, or a copy of one
    data class BrandQuote(val id: String? = null, val copyOf: String? = null) : Route
    // 8.6d: delivery challans
    data object Challans : Route
    data class Challan(val id: String, val number: String) : Route
    data object ChallanForm : Route
    // 8.6e: payments received
    data object Payments : Route
    data class Receipt(val id: String, val number: String) : Route
    data class Receive(val partyId: String? = null, val editId: String? = null) : Route
    // 8.9: reports; [arg]: the party, group or category it opens with, [per] ≥ 0: with this period
    data object Reports : Route
    data class Report(val key: String, val arg: String = "", val name: String = "", val per: Int = -1, val from: String = "", val to: String = "") : Route
    // 8.6e-2: credit notes
    data object Credits : Route
    data class Credit(val id: String, val number: String) : Route
    data class CreditForm(val editId: String? = null) : Route
    // 8.6f: agent commission
    data object Commission : Route
    data class Agent(val id: String, val name: String) : Route
    // 8.7: purchases
    data object PurchaseBills : Route
    data class PurchaseBill(val id: String, val number: String) : Route
    data object PurchaseOrders : Route
    data class PurchaseOrder(val id: String, val number: String) : Route
    // 8.7e: debit notes
    data object DebitNotes : Route
    data class DebitNote(val id: String, val number: String) : Route
    /** [billId]: from that bill's Return Goods, so it is already chosen */
    data class DebitForm(val partyId: String? = null, val billId: String? = null, val editId: String? = null) : Route
    // 8.7d: payments made
    data object PaymentsMade : Route
    data class PaidOut(val id: String, val number: String) : Route
    /** [billId]: from that bill's Record Payment, so only that bill is ticked */
    data class Pay(val partyId: String? = null, val billId: String? = null, val editId: String? = null) : Route
    // 8.8: expenses, bank and cash, cheques
    data object Expenses : Route
    data class Expense(val id: String, val number: String) : Route
    data class ExpenseForm(val editId: String? = null) : Route
    data object Accounts : Route
    /** an account's book; [id] null: cash in hand */
    data class Account(val id: String? = null) : Route
    data class AccountForm(val editId: String? = null) : Route
    data object Cheques : Route
    data class ChequeView(val id: String) : Route
    // 8.10b: staff work. Sale orders
    data object SaleOrders : Route
    data class SaleOrder(val id: String, val number: String) : Route
    data class SaleOrderForm(val editId: String? = null, val partyId: String? = null) : Route
    /** a payment a salesman took, waiting for the owner or decided */
    data class AskedPay(val id: String, val number: String) : Route
    data object TeamOverview : Route
    data class TeamBeat(val id: String, val name: String, /** the time chosen on Team Overview */ val per: billingo.app.ui.team.TeamMaths.Per = billingo.app.ui.team.TeamMaths.Per.Month) : Route
    data object Team : Route
    data object Invite : Route
    /** a member's page, or an invite's */
    data class Person(val id: String, val name: String) : Route
    /** [day]: opens Attendance on that day */
    data class Payroll(val day: String? = null) : Route
    data class Salary(val staffId: String, val month: String) : Route
    data class PaySalary(val staffId: String, val month: String) : Route
    data class Advance(val staffId: String, val name: String) : Route
    /** Add Staff Without Login ([id] null), or a person's salary and target */
    data class StaffForm(val id: String? = null) : Route
    data class AttendanceMonth(val staffId: String, val month: String) : Route
    data class BeatSetup(val tab: Int = 0) : Route
    data class BeatForm(val id: String? = null) : Route
    data object AddToBeat : Route
    // 8.10: Settings and its pages
    data object Settings : Route
    data object SetBusiness : Route
    data object SetPayment : Route
    data object SetDisplay : Route
    data object SetTransactions : Route
    data object SetPasscode : Route
    data object SetTax : Route
    data object SetItems : Route
    data object SetPrint : Route
    data object SetBackup : Route
}

/** Home's lists; null when the server refused one (no permission) or it hasn't come yet. */
data class HomeData(
    val parties: List<Party>? = null,
    val sales: List<SaleRow>? = null,
    val items: List<Item>? = null,
    val problem: ApiError? = null,
)

/** A message over whatever page is open (design 7.4j). */
sealed interface Notice {
    /** the shop's books are on a PC: nothing can be changed here */
    data object OnPc : Notice
    /** only the shop owner may do this */
    data object AskOwner : Notice
    /** a save got no answer; what was typed is still on the page */
    data object NotSaved : Notice
}

/** The pages where something is made or changed: closed while the shop's books are on a PC. */
fun changes(r: Route): Boolean = when (r) {
    is Route.PartyForm, is Route.Adjust, is Route.ItemForm, Route.BulkActive, Route.Transfer, Route.Sale, is Route.BrandQuote, Route.ChallanForm,
    is Route.Receive, is Route.CreditForm, is Route.DebitForm, is Route.Pay, is Route.ExpenseForm, is Route.AccountForm, is Route.SaleOrderForm,
    Route.Invite, is Route.PaySalary, is Route.Advance, is Route.StaffForm, is Route.BeatForm, Route.AddToBeat -> true
    is Route.Quotes -> r.pick
    else -> false
}

/** Check For Update: what the last check found. */
sealed interface Update {
    data object Idle : Update
    data object Checking : Update
    data object Latest : Update
    data class Available(val version: String, val download: String) : Update
    data class Failed(val error: ApiError) : Update
}

/**
 * The app's sign-in journey (design 7.4a: Sign In → Choose Company → Home; next time the
 * fingerprint, when it is on). The server stays the boss: the phone keeps only the sign-in token.
 */
class AppModel(private val api: Api, private val store: Store, /** this app's version, for "Update Needed"; empty: not asked */ private val version: String = "", private val fingerprintReady: () -> Boolean) : ViewModel() {
    var screen by mutableStateOf<Screen>(Screen.Starting())
        private set
    /** a sign-in or company switch in progress */
    var busy by mutableStateOf(false)
        private set
    /** the last refusal, shown under the form (the screen turns it into words, in English or Hindi) */
    var problem by mutableStateOf<ApiError?>(null)
        private set

    /** Home's lists (loaded when Home opens, again on pull-down) */
    var home by mutableStateOf(HomeData())
        private set
    var homeLoading by mutableStateOf(false)
        private set
    var update by mutableStateOf<Update>(Update.Idle)
        private set

    /** the screens open above Home, the top one last */
    val stack = androidx.compose.runtime.mutableStateListOf<Route>()
    fun open(r: Route) { if (viewOnly && changes(r)) notice = Notice.OnPc else stack.add(r) }
    fun back(): Boolean = if (stack.isEmpty()) false else { stack.removeAt(stack.lastIndex); true }

    /** the top screen replaced by another (a new party, once saved, opens its page) */
    fun replace(r: Route) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack.add(r) }

    /** after deleting an item or making it inactive: its form and its page both close */
    fun leaveItem(id: String) {
        while (stack.isNotEmpty()) {
            val t = stack.last()
            if ((t is Route.ItemForm && t.id == id) || (t is Route.Item && t.id == id) || (t is Route.Adjust && t.id == id)) stack.removeAt(stack.lastIndex) else break
        }
    }

    /** after deleting or closing a party: its form and its page both close */
    fun leaveParty(id: String) {
        while (stack.isNotEmpty()) {
            val t = stack.last()
            if ((t is Route.PartyForm && t.id == id) || (t is Route.Party && t.id == id) || (t is Route.Statement && t.id == id)) stack.removeAt(stack.lastIndex) else break
        }
    }

    /** the server, for screens that load their own data */
    val server: Api get() = api

    /** the bill being made (8.5b) */
    val sale = billingo.app.ui.sale.SaleSession(api)

    /** New Sale: a fresh bill, maybe for a customer or with an item already on it. */
    fun newSale(features: List<String>, partyId: String? = null, itemId: String? = null) {
        sale.start(viewModelScope, features, partyId, itemId)
        open(Route.Sale)
    }

    /** Edit Bill (8.6b): the saved bill opens in Sale, keeping its number. */
    fun editSale(features: List<String>, id: String) {
        sale.edit(viewModelScope, features, id)
        open(Route.Sale)
    }

    /** goes up whenever a bill is saved, so an open Bill View loads it again */
    var docsVersion by mutableStateOf(0)
        private set
    fun docsChanged() { docsVersion++ }

    /** Try Again on Sale: the bill being edited, or a fresh one */
    fun saleRetry(features: List<String>) { sale.again(viewModelScope, features) }

    /** a bill saved with Save & New: an empty one in its place (a quotation: another quotation) */
    fun saleAgain(features: List<String>) { if (sale.draft?.pur != null) sale.startPurchase(viewModelScope, features, order = sale.draft?.pur?.order == true) else sale.start(viewModelScope, features, quote = sale.draft?.quote == true) }

    /** New Quotation, item-wise (8.6c): the Sale screen as a quotation */
    fun newQuote(features: List<String>) { sale.start(viewModelScope, features, quote = true); open(Route.Sale) }
    /** Copy As New Quotation */
    fun copyQuote(features: List<String>, id: String) { sale.copyQuote(viewModelScope, features, id); open(Route.Sale) }
    /** Convert To Bill for one brand of a brand-wise quotation */
    fun brandToBill(features: List<String>, id: String, serId: String) { sale.fromBrand(viewModelScope, features, id, serId); open(Route.Sale) }
    /** New Delivery Challan, Edit Challan, and Convert To Bill for a challan (8.6d) */
    fun newChallan(features: List<String>) { sale.startChallan(viewModelScope, features); open(Route.ChallanForm) }
    fun editChallan(features: List<String>, id: String) { sale.editChallan(viewModelScope, features, id); open(Route.ChallanForm) }
    fun challanToBill(features: List<String>, id: String) { sale.fromChallan(viewModelScope, features, id); open(Route.Sale) }
    /** a removed beat: its form and its page close (8.10b) */
    fun closeBeat(id: String?) { while (stack.lastOrNull().let { it is Route.BeatForm && it.id == id || it is Route.TeamBeat && it.id == id }) back() }
    /** Convert To Bill for a sale order (8.10b) */
    fun saleOrderToBill(features: List<String>, id: String) { sale.fromSaleOrder(viewModelScope, features, id); open(Route.Sale) }
    /** Convert To Bill (item-wise) */
    fun quoteToBill(features: List<String>, id: String) { sale.fromQuote(viewModelScope, features, id); open(Route.Sale) }

    /** New Purchase Bill, maybe from a supplier, and Edit Purchase Bill (8.7b): the Sale screen */
    fun newPurchase(features: List<String>, partyId: String? = null) { sale.startPurchase(viewModelScope, features, partyId); open(Route.Sale) }
    /** New Purchase Order, and Convert To Bill for one (8.7c); Edit Purchase Order is editPurchase */
    fun newOrder(features: List<String>) { sale.startPurchase(viewModelScope, features, order = true); open(Route.Sale) }
    fun orderToBill(features: List<String>, id: String) { sale.fromOrder(viewModelScope, features, id); open(Route.Sale) }
    fun editPurchase(features: List<String>, id: String) { sale.editPurchase(viewModelScope, features, id); open(Route.Sale) }

    /** a party just added from Choose Customer goes on the bill */
    fun saleParty(features: List<String>, id: String) { sale.addParty(viewModelScope, features, id) }

    /** the field salesman's day (8.10b-3): their own app instead of Home; null for everyone else */
    var salesman by mutableStateOf<billingo.app.ui.salesman.SmSession?>(null)
        private set
    /** the salesman's theme, chosen in Settings: Light or Navy */
    var navy by mutableStateOf(store.navy)
        private set
    fun chooseNavy(on: Boolean) { store.navy = on; navy = on }

    /** the message over the open page, if any */
    var notice by mutableStateOf<Notice?>(null)
        private set
    private var sendAgain: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    /** OK, Go Back or Try Again on the message */
    fun answer(again: Boolean = false) { notice = null; sendAgain?.complete(again); sendAgain = null }

    /** the server said the books are on a PC after this page was opened */
    private var movedNow by mutableStateOf(false)
    val viewOnly: Boolean get() = movedNow || (screen as? Screen.Home)?.me?.business?.movedToPcOn != null

    /** Your Free Trial Has Ended: shown once each time the app opens, to those who may choose a plan (as the web's bar) */
    var trialEnded by mutableStateOf(false)
        private set
    private var trialSeen = false
    fun viewBooks() { trialEnded = false }

    /** Update Needed: where to download the new version, when this one is too old for the server */
    var mustUpdate by mutableStateOf<String?>(null)
        private set

    private fun checkOldest() {
        if (version.isEmpty()) return
        viewModelScope.launch {
            val v = try { api.appVersion() } catch (_: ApiError) { return@launch }
            mustUpdate = if (tooOld(version, v)) v.download else null
        }
    }

    private fun refused(e: ApiError, write: Boolean) {
        if (screen !is Screen.Home) return
        when (e.code) {
            "moved_to_pc" -> { movedNow = true; notice = Notice.OnPc }
            "ask_owner" -> if (write) notice = Notice.AskOwner
            // the owner reset the password: the old sign-in opens nothing any more
            "change_password" -> signedOut(reset = true)
            // no longer in this shop, or the shop is paused: why, and Try Again
            "removed", "suspended" -> { leave(); screen = Screen.Starting(e) }
        }
    }

    private fun signedOut(reset: Boolean) {
        if (screen !is Screen.Home) return
        api.forget()
        leave()
        fingerprintOn = false
        screen = Screen.SignedOut(reset)
    }

    private fun leave() { answer(); stack.clear(); salesman = null; trialEnded = false }

    /** Sign In on You Were Signed Out */
    fun toSignIn() { problem = null; screen = Screen.SignIn }

    init {
        api.onRefused = ::refused
        api.onSignedOut = { signedOut(reset = false) }
        api.onNotSaved = {
            if (screen !is Screen.Home) false else {
                sendAgain?.complete(false)
                val d = kotlinx.coroutines.CompletableDeferred<Boolean>()
                sendAgain = d
                notice = Notice.NotSaved
                d.await()
            }
        }
        open()
        checkOldest()
    }

    /** Load Home's parties, bills and items, each on its own so one refusal doesn't hide the rest. */
    fun loadHome() {
        salesman?.let { it.refresh(); return }
        if (homeLoading) return
        homeLoading = true
        viewModelScope.launch {
            var problem: ApiError? = null
            suspend fun <T> one(get: suspend () -> T): T? = try { get() } catch (e: ApiError) { if (e.status != 403) problem = problem ?: e; null }
            val p = one { api.parties() }
            val s = one { api.sales() }
            val i = one { api.items() }
            // keep what was shown before when the internet is gone
            home = HomeData(p ?: home.parties, s ?: home.sales, i ?: home.items, problem)
            homeLoading = false
        }
    }

    /** Check For Update (design 7.4i): compare with the newest phone version on the releases page. */
    fun checkUpdate(current: String) {
        update = Update.Checking
        viewModelScope.launch {
            update = try {
                val v = api.appVersion()
                if (v.latest != null && v.download != null && newer(v.latest, current)) Update.Available(v.latest, v.download) else Update.Latest
            } catch (e: ApiError) { Update.Failed(e) }
        }
    }

    /** On opening: no saved sign-in → Sign In; fingerprint on → Welcome Back; else straight in. */
    fun open() {
        if (store.refreshToken == null) { screen = Screen.SignIn; return }
        if (store.fingerprint && fingerprintReady()) { screen = Screen.Lock(store.companyName ?: ""); return }
        resume()
    }

    /** After the fingerprint, or when it is off: renew the sign-in and go in. */
    fun resume() {
        screen = Screen.Starting()
        viewModelScope.launch {
            try {
                if (!api.renew()) { fingerprintOn = false; screen = Screen.SignedOut(reset = false); return@launch }
                enter(api.me(), choose = false)
            } catch (e: ApiError) {
                screen = Screen.Starting(e)
            }
        }
    }

    fun signIn(email: String, password: String) = act {
        if (email.isBlank()) throw ApiError(400, "", NEED_EMAIL)
        if (password.isEmpty()) throw ApiError(400, "", NEED_PASSWORD)
        val t = api.login(email.trim(), password)
        if (t.owner) { api.logout(); throw ApiError(403, "", OWNER_ACCOUNT) }
        signedWith = password
        enter(api.me(), choose = true)
    }

    fun register(name: String, email: String, password: String) = act {
        if (email.isBlank()) throw ApiError(400, "", NEED_EMAIL)
        if (password.isEmpty()) throw ApiError(400, "", NEED_PASSWORD)
        api.register(name.trim(), email.trim(), password)
        enter(api.me(), choose = true)
    }

    /** the password just used to sign in, only in memory: a temporary one is not asked for a second time */
    private var signedWith = ""

    /** Save And Continue on Choose A New Password. */
    fun newPassword(temporary: String, password: String, again: String) = act {
        val ask = (screen as? Screen.NewPassword)?.ask ?: return@act
        val current = if (ask) temporary else signedWith
        if (current.isEmpty()) throw ApiError(400, "", NEED_TEMPORARY)
        if (password.length < 8) throw ApiError(400, "", SHORT_PASSWORD)
        if (password != again) throw ApiError(400, "", NOT_THE_SAME)
        try { api.changePassword(current, password) } catch (e: ApiError) {
            if (e.status != 400) throw e
            // the remembered one was wrong: ask for it
            if (e.field == "current") { screen = Screen.NewPassword(ask = true); throw ApiError(400, e.message, WRONG_TEMPORARY) }
            if (password == current) throw ApiError(400, e.message, STILL_TEMPORARY)
            throw e
        }
        signedWith = ""
        goIn(choose = true)
    }

    /** Join Shop: into the shop that sent the invite. */
    fun join(name: String) = act {
        val s = screen as? Screen.Join ?: return@act
        if (name.isBlank()) throw ApiError(400, "", NEED_NAME)
        try { api.acceptInvite(s.invite.id, name.trim()) } catch (e: ApiError) {
            throw if (e.status == 404) ApiError(404, e.message, INVITE_GONE) else e
        }
        goIn(choose = false)
    }

    /** Not Now, Open My Own Shop: the invite stays and is shown again at the next sign-in. */
    fun notNow() {
        val s = screen as? Screen.Join ?: return
        if (busy) return
        problem = null
        show(s.me, afterInvite(s.me, choose = true))
    }

    /** The change is saved on the server; if only the next answer is lost, Try Again opens the app, not the same form. */
    private suspend fun goIn(choose: Boolean) {
        val me = try { api.me() } catch (e: ApiError) { screen = Screen.Starting(e); return }
        enter(me, choose)
    }

    /** Just looking: straight into the demo shop, like the web's link. */
    fun demo(role: String) = act {
        api.demo(role)
        enter(api.me(), choose = false)
    }

    fun choose(m: Membership) = act {
        api.switchCompany(m.businessId)
        enter(api.me(), choose = false)
    }

    /** Settings › Google Drive Backup: opens the books just made from a backup. */
    suspend fun openBooks(businessId: String) { api.switchCompany(businessId); enter(api.me(), choose = false) }

    /** Home's "Switch Company": the list again. */
    fun switchCompany() = act { screen = Screen.Choose(api.me(), fromHome = true) }

    /** Back from Choose Company to Home (when it was opened from Home). */
    fun backHome(me: Me) { screen = Screen.Home(me) }

    /** The shop's name or details changed in Settings: Home and the side menu show the new ones; the open pages stay. */
    fun shopChanged() {
        val was = (screen as? Screen.Home)?.me?.business?.id
        viewModelScope.launch {
            val me = try { api.me() } catch (_: ApiError) { return@launch }
            if (was == null || (screen as? Screen.Home)?.me?.business?.id != was || me.business?.id != was) return@launch
            store.companyName = me.business.name
            screen = Screen.Home(me)
        }
    }

    /** Settings › a switch or a save goes on after its page is closed. */
    fun keepGoing(work: suspend () -> Unit) { viewModelScope.launch { work() } }

    /** Fingerprint Unlock (Settings), saved on the phone. */
    var fingerprintOn by mutableStateOf(store.fingerprint)
        private set

    fun setFingerprint(on: Boolean) { store.fingerprint = on; fingerprintOn = on }

    fun signOut() = act {
        api.logout()
        signedWith = ""
        stack.clear()
        salesman = null
        fingerprintOn = false
        screen = Screen.SignIn
    }

    fun clearProblem() { problem = null }

    private fun enter(me: Me, choose: Boolean) {
        store.companyName = me.business?.name
        val next = firstScreen(me, choose, knowsPassword = signedWith.isNotEmpty())
        if (next !is Screen.NewPassword) signedWith = ""
        show(me, next)
    }

    private fun show(me: Me, next: Screen) {
        screen = next
        movedNow = false
        if (screen is Screen.Home) {
            if (me.business?.plan == "expired" && !trialSeen && Rights.of(me)("settings.manage")) { trialSeen = true; trialEnded = true }
            home = HomeData(); stack.clear()
            salesman = if (me.role == "field_salesman") billingo.app.ui.salesman.SmSession(api, viewModelScope, me.business?.features.orEmpty(), store) else null
            loadHome()
        }
    }

    private fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        viewModelScope.launch {
            try { work() } catch (e: ApiError) { problem = e } finally { busy = false }
        }
    }

    companion object {
        /** the phone's own refusals (their words are in strings.xml) */
        const val NEED_EMAIL = "need_email"
        const val NEED_PASSWORD = "need_password"
        const val OWNER_ACCOUNT = "owner_account"
        const val NEED_TEMPORARY = "need_temporary"
        const val WRONG_TEMPORARY = "wrong_temporary"
        const val STILL_TEMPORARY = "still_temporary"
        const val SHORT_PASSWORD = "short_password"
        const val NOT_THE_SAME = "not_the_same"
        const val NEED_NAME = "need_name"
        const val INVITE_GONE = "invite_gone"

        /**
         * Where a signed-in person goes, in the web's order: their own password in place of a temporary
         * one, then an invite, then their shop. [choose]: just signed in. Someone who has a shop is
         * shown an invite only then, not each time the app opens.
         */
        fun firstScreen(me: Me, choose: Boolean, knowsPassword: Boolean): Screen {
            if (me.user.mustChangePassword) return Screen.NewPassword(ask = !knowsPassword)
            val invite = me.invites.firstOrNull()
            if (invite != null && (choose || me.business == null)) return Screen.Join(me, invite)
            return afterInvite(me, choose)
        }

        fun afterInvite(me: Me, choose: Boolean): Screen = if (choose && me.memberships.size > 1) Screen.Choose(me) else Screen.Home(me)
    }
}

/** Older than the oldest version the server still talks to, and there is a newer one to download. */
fun tooOld(current: String, v: AppVersion): Boolean = v.minimum != null && v.download != null && newer(v.minimum, current)

/** "1.0.10" is newer than "1.0.9": compared as numbers. */
fun newer(a: String, b: String): Boolean {
    val x = a.split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until 3) if (x.getOrElse(i) { 0 } != y.getOrElse(i) { 0 }) return x.getOrElse(i) { 0 } > y.getOrElse(i) { 0 }
    return false
}
