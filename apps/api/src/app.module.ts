import { Module } from '@nestjs/common';
import { APP_GUARD, APP_INTERCEPTOR } from '@nestjs/core';
import { JwtModule } from '@nestjs/jwt';
import { ThrottlerGuard, ThrottlerModule } from '@nestjs/throttler';
import { config } from './config';
import { AuthGuard } from './common/auth.guard';
import { AuditService } from './common/audit.service';
import { DbService } from './common/db.service';
import { AuthController } from './modules/auth/auth.controller';
import { AuthService } from './modules/auth/auth.service';
import { TokensService } from './modules/auth/tokens.service';
import { BusinessesController } from './modules/businesses/businesses.controller';
import { BusinessesService } from './modules/businesses/businesses.service';
import { MeController } from './modules/me/me.controller';
import { MembersController } from './modules/members/members.controller';
import { MembersService } from './modules/members/members.service';
import { AuditController } from './modules/audit/audit.controller';
import { HistoryController } from './modules/audit/history.controller';
import { HistoryService } from './modules/audit/history.service';
import { HealthController } from './modules/health/health.controller';
import { LiveController } from './modules/live/live.controller';
import { AppVersionController } from './modules/app-version/app-version.controller';
import { ImportsController } from './modules/imports/imports.controller';
import { ImportsService } from './modules/imports/imports.service';
import { NumberingService } from './common/numbering.service';
import { LedgerService } from './common/ledger.service';
import { PartiesController } from './modules/parties/parties.controller';
import { PartiesService } from './modules/parties/parties.service';
import { PartyImportService } from './modules/parties/party-import.service';
import { ItemsController } from './modules/items/items.controller';
import { ItemsService } from './modules/items/items.service';
import { ItemImportService } from './modules/items/item-import.service';
import { BrandsController } from './modules/items/brands.controller';
import { BrandsService } from './modules/items/brands.service';
import { StockController } from './modules/stock/stock.controller';
import { BatchesController } from './modules/stock/batches.controller';
import { StockService } from './modules/stock/stock.service';
import { PricingController } from './modules/pricing/pricing.controller';
import { PricingService } from './modules/pricing/pricing.service';
import { SettingsController } from './modules/settings/settings.controller';
import { PrefixesController } from './modules/settings/prefixes.controller';
import { PasscodeController } from './modules/settings/passcode.controller';
import { FeaturesController } from './modules/settings/features.controller';
import { PasscodeService } from './modules/settings/passcode.service';
import { PasscodeInterceptor } from './modules/settings/passcode.interceptor';
import { CommissionController } from './modules/commission/commission.controller';
import { CommissionService } from './modules/commission/commission.service';
import { ReportsController } from './modules/reports/reports.controller';
import { ReportsService } from './modules/reports/reports.service';
import { GstController } from './modules/gst/gst.controller';
import { GstService } from './modules/gst/gst.service';
import { SalesController } from './modules/sales/sales.controller';
import { QuotesController } from './modules/sales/quotes.controller';
import { PurchasesController } from './modules/purchases/purchases.controller';
import { PurchasesService } from './modules/purchases/purchases.service';
import { BankingController } from './modules/banking/banking.controller';
import { BankingService } from './modules/banking/banking.service';
import { ChequesService } from './modules/banking/cheques.service';
import { ExpensesController } from './modules/expenses/expenses.controller';
import { ExpensesService } from './modules/expenses/expenses.service';
import { SalesService } from './modules/sales/sales.service';
import { ReceiptsService } from './modules/sales/receipts.service';
import { OrdersService } from './modules/sales/orders.service';
import { ReceiptRequestsService } from './modules/sales/receipt-requests.service';
import { BillScanController } from './modules/bill-scan/bill-scan.controller';
import { BillScanService } from './modules/bill-scan/bill-scan.service';
import { TeamController } from './modules/team/team.controller';
import { PayrollService } from './modules/team/payroll.service';
import { BeatsService } from './modules/team/beats.service';
import { BackupController } from './modules/backup/backup.controller';
import { BackupService } from './modules/backup/backup.service';
import { BackupWorker } from './modules/backup/backup.worker';
import { DriveController, DriveSender } from './modules/backup/drive';
import { FolderController, FolderSender } from './modules/backup/folder';
import { CloudController, CloudService } from './modules/backup/cloud';
import { OWNER_CONTROLLERS, OWNER_PROVIDERS } from './owner';
import { RequestKeyInterceptor } from './common/request-key.interceptor';
import { PhoneTokenInterceptor } from './modules/auth/cookies';

@Module({
  imports: [
    JwtModule.registerAsync({ global: true, useFactory: () => ({ secret: config().JWT_SECRET }) }),
    ThrottlerModule.forRoot({
      throttlers: [{ ttl: 60_000, limit: 300 }],
      // Tests create many accounts quickly; throttle.test.ts switches this back on.
      skipIf: () => config().NODE_ENV === 'test' && process.env.TEST_THROTTLE !== '1',
    }),
  ],
  controllers: [AuthController, MeController, BusinessesController, MembersController, AuditController, HistoryController, HealthController, LiveController, AppVersionController, ImportsController,
    PartiesController, ItemsController, BrandsController, StockController, BatchesController, PricingController, SettingsController, PrefixesController, PasscodeController, FeaturesController, CommissionController, SalesController, QuotesController, PurchasesController, BillScanController, BankingController, ExpensesController, TeamController, ReportsController, GstController, BackupController, DriveController, FolderController, CloudController, ...OWNER_CONTROLLERS],
  providers: [
    DbService,
    GstService,
    BackupService,
    BackupWorker,
    DriveSender,
    FolderSender,
    CloudService,
    AuditService,
    HistoryService,
    TokensService,
    AuthService,
    BusinessesService,
    MembersService,
    ImportsService,
    NumberingService,
    LedgerService,
    BankingService,
    CommissionService,
    ReportsService,
    ChequesService,
    ExpensesService,
    PartiesService,
    PartyImportService,
    ItemsService,
    ItemImportService,
    BrandsService,
    StockService,
    PricingService,
    SalesService,
    ReceiptsService,
    OrdersService,
    ReceiptRequestsService,
    PayrollService,
    BeatsService,
    PurchasesService,
    BillScanService,
    { provide: APP_GUARD, useClass: ThrottlerGuard },
    { provide: APP_GUARD, useClass: AuthGuard },
    PasscodeService,
    ...OWNER_PROVIDERS,
    { provide: APP_INTERCEPTOR, useClass: PasscodeInterceptor },
    { provide: APP_INTERCEPTOR, useClass: RequestKeyInterceptor },
    { provide: APP_INTERCEPTOR, useClass: PhoneTokenInterceptor },
  ],
})
export class AppModule {}
