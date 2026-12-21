import { createBrowserRouter, Navigate } from 'react-router-dom';
import { AppShell } from '../features/shell/AppShell';
import { HomePage } from '../features/home/HomePage';
import { PartiesPage } from '../features/parties/PartiesPage';
import { ImportChoicePage } from '../features/parties/ImportChoicePage';
import { ImportExcelPage } from '../features/parties/ImportExcelPage';
import { BulkEntryPage } from '../features/parties/BulkEntryPage';
import { ItemsPage } from '../features/items/ItemsPage';
import { BrandsPage } from '../features/items/BrandsPage';
import { ImportPage } from '../features/items/ImportPage';
import { BulkUpdatePage } from '../features/items/BulkUpdatePage';
import { BulkActivePage } from '../features/items/BulkActivePage';
import { AdjustmentsPage } from '../features/stock/AdjustmentsPage';
import { PricesPage } from '../features/prices/PricesPage';
import { OldFeaturesPage, SettingsPage } from '../features/settings/SettingsPage';
import { GodownsPage } from '../features/stock/GodownsPage';
import { SalesPage } from '../features/sales/SalesPage';
import { PaymentsReceivedPage } from '../features/sales/PaymentsReceivedPage';
import { CreditNotesPage } from '../features/sales/CreditNotesPage';
import { ChallansPage } from '../features/sales/ChallansPage';
import { SaleOrdersPage } from '../features/sales/SaleOrdersPage';
import { SaleEditor } from '../features/sales/editor/SaleEditor';
import { QuotationsPage } from '../features/quotations/QuotationsPage';
import { CommissionPage } from '../features/commission/CommissionPage';
import { ChequesPage, ReconciliationPage } from '../features/banking/ChequesPages';
import { ExpensesPage } from '../features/expenses/ExpensesPage';
import { BankAccountsPage, CashPage } from '../features/banking/BankingPages';
import { PurchaseEditor } from '../features/purchases/PurchaseEditor';
import { DebitNotesPage, PaymentsMadePage, PurchaseBillsPage, PurchaseOrdersPage } from '../features/purchases/PurchaseLists';
import { GstCheckPage } from '../features/gst/GstCheckPage';
import { Gstr1Page } from '../features/gst/Gstr1Page';
import { Gstr3bPage } from '../features/gst/Gstr3bPage';
import { ReportsPage } from '../features/reports/ReportsPage';
import { TeamOverviewPage } from '../features/team/TeamOverviewPage';
import { TeamPage } from '../features/team/TeamPage';
import { PayrollPage } from '../features/team/PayrollPage';
import { BeatsPage } from '../features/team/BeatsPage';
import { MyBeatPage } from '../features/team/MyBeatPage';

export const router = createBrowserRouter([
  {
    path: '/',
    element: <AppShell />,
    children: [
      { index: true, element: <HomePage /> },
      { path: 'parties', element: <PartiesPage /> },
      { path: 'parties/import', element: <ImportChoicePage /> },
      { path: 'parties/import/excel', element: <ImportExcelPage /> },
      { path: 'parties/import/bulk', element: <BulkEntryPage /> },
      { path: 'items', element: <ItemsPage /> },
      { path: 'items/brands', element: <BrandsPage /> },
      { path: 'items/import', element: <ImportPage /> },
      { path: 'items/bulk-update', element: <BulkUpdatePage /> },
      { path: 'items/bulk-active', element: <BulkActivePage /> },
      { path: 'prices', element: <PricesPage /> },
      { path: 'settings', element: <SettingsPage /> },
      { path: 'settings/features', element: <OldFeaturesPage /> },
      { path: 'stock-adjustments', element: <AdjustmentsPage /> },
      { path: 'godowns', element: <GodownsPage /> },
      { path: 'sales', element: <SalesPage /> },
      { path: 'sales/new', element: <SaleEditor /> },
      { path: 'sale-orders', element: <SaleOrdersPage /> },
      { path: 'quotations', element: <QuotationsPage /> },
      { path: 'payments-received', element: <PaymentsReceivedPage /> },
      { path: 'credit-notes', element: <CreditNotesPage /> },
      { path: 'delivery-challans', element: <ChallansPage /> },
      { path: 'purchase-bills', element: <PurchaseBillsPage /> },
      { path: 'purchase-orders', element: <PurchaseOrdersPage /> },
      { path: 'payments-made', element: <PaymentsMadePage /> },
      { path: 'debit-notes', element: <DebitNotesPage /> },
      { path: 'purchases/new', element: <PurchaseEditor /> },
      { path: 'bank-accounts', element: <BankAccountsPage /> },
      { path: 'cash-in-hand', element: <CashPage /> },
      { path: 'expenses', element: <ExpensesPage /> },
      { path: 'cheques', element: <ChequesPage /> },
      { path: 'reconciliation', element: <ReconciliationPage /> },
      { path: 'commission', element: <CommissionPage /> },
      { path: 'gst-check', element: <GstCheckPage /> },
      { path: 'gstr-1', element: <Gstr1Page /> },
      { path: 'gstr-3b', element: <Gstr3bPage /> },
      { path: 'reports', element: <ReportsPage /> },
      { path: 'team-overview', element: <TeamOverviewPage /> },
      { path: 'team', element: <TeamPage /> },
      { path: 'payroll', element: <PayrollPage /> },
      { path: 'beat-setup', element: <BeatsPage /> },
      { path: 'my-beat', element: <MyBeatPage /> },
      { path: '*', element: <Navigate to="/" replace /> },
    ],
  },
]);
