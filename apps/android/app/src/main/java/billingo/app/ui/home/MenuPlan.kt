package billingo.app.ui.home

import billingo.app.R
import billingo.app.data.Rights

/** The pages the side menu opens. [need]: any one of these permissions, the same list as the web's menu (nav.ts). */
enum class Go(val word: Int, vararg val need: String) {
    Parties(R.string.m_parties, "masters.view"),
    Items(R.string.m_items, "masters.view"),
    Prices(R.string.m_prices, "purchases.view"),
    Adjustments(R.string.m_adjust, "purchases.view"),
    Godowns(R.string.m_godowns, "purchases.view"),
    Quotes(R.string.m_quotations, "sales.view"),
    SaleOrders(R.string.m_sale_orders, "orders.view"),
    SaleBills(R.string.m_sale_bills, "sales.view"),
    Challans(R.string.m_challans, "sales.view"),
    Payments(R.string.m_paid_in, "sales.view", "receipts.request"),
    Credits(R.string.m_credit_notes, "sales.view"),
    Commission(R.string.m_commission, "reports.view"),
    PurchaseOrders(R.string.m_orders, "purchases.view"),
    PurchaseBills(R.string.m_purchase_bills, "purchases.view"),
    PaymentsMade(R.string.m_paid_out, "purchases.view"),
    DebitNotes(R.string.m_debit_notes, "purchases.view"),
    Expenses(R.string.m_expenses, "money.view"),
    Banks(R.string.m_banks, "money.view"),
    Cash(R.string.m_cash, "money.view"),
    Cheques(R.string.m_cheques, "money.view"),
    Reports(R.string.m_reports, "reports.view"),
    Gst(R.string.m_gst, "reports.view"),
    TeamOverview(R.string.m_team_overview, "team.view"),
    Team(R.string.m_team, "members.view"),
    Payroll(R.string.m_payroll, "payroll.manage"),
    BeatSetup(R.string.m_beat_setup, "team.view"),
    /** everyone: the language, the fingerprint and updates are there; the shop's own settings show only to who may change them */
    Settings(R.string.m_settings, "business.view"),
}

/** The tiles of Create New (+), in the design's order. */
enum class Make(val word: Int, vararg val need: String) {
    SaleBill(R.string.t_sale_bill, "sales.create"),
    Quotation(R.string.t_quotation, "sales.create"),
    SaleOrder(R.string.t_sale_order, "orders.create"),
    Challan(R.string.t_challan, "sales.create"),
    PaymentIn(R.string.t_payment_in, "receipts.create"),
    CreditNote(R.string.t_credit_note, "sales.create"),
    PurchaseBill(R.string.t_purchase_bill, "purchases.manage"),
    PurchaseOrder(R.string.t_purchase_order, "purchases.manage"),
    PaymentOut(R.string.t_payment_out, "purchases.manage"),
    Expense(R.string.t_expense, "money.manage"),
    NewParty(R.string.t_new_party, "masters.manage", "customers.create"),
    NewItem(R.string.t_new_item, "masters.manage"),
    DebitNote(R.string.t_debit_note, "purchases.manage"),
}

/** Who sees what in the side menu and in Create New. */
object MenuPlan {
    val STOCK = listOf(Go.Items, Go.Prices, Go.Adjustments, Go.Godowns)
    val SALES = listOf(Go.Quotes, Go.SaleOrders, Go.SaleBills, Go.Challans, Go.Payments, Go.Credits, Go.Commission)
    val PURCHASES = listOf(Go.PurchaseOrders, Go.PurchaseBills, Go.PaymentsMade, Go.DebitNotes)
    val BANKING = listOf(Go.Banks, Go.Cash, Go.Cheques)
    val TEAM = listOf(Go.TeamOverview, Go.Team, Go.Payroll, Go.BeatSetup)

    fun shows(g: Go, can: Rights): Boolean = can(*g.need)
    fun lines(group: List<Go>, can: Rights): List<Go> = group.filter { shows(it, can) }
    fun tiles(can: Rights): List<Make> = Make.entries.filter { can(*it.need) }
    /** someone who never sees suppliers has customers, not parties */
    fun customersOnly(can: Rights): Boolean = !can("purchases.view")
}
