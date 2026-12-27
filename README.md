<div align="center">

# Shop Billing App

**GST billing, stock and accounting for Indian shops and small businesses.**

Web · Windows (works offline) · Android and iPhone (coming)

[![CI](https://github.com/amn-kr/billing-erp/actions/workflows/ci.yml/badge.svg)](https://github.com/amn-kr/billing-erp/actions/workflows/ci.yml)
![Status](https://img.shields.io/badge/status-Windows%20trial%20pending-orange)
![Windows app](https://img.shields.io/badge/Windows%20app-v0.1.2-blue)
![License](https://img.shields.io/badge/license-all%20rights%20reserved-lightgrey)

</div>

> The app's name, as people see it, is set in one place: `packages/shared/src/brand.ts` (how to rename: [`docs/RENAME.md`](docs/RENAME.md)).

## Contents

- [Latest](#latest)
- [Features](#features)
- [Ways to use it](#ways-to-use-it)
- [Technology](#technology)
- [Architecture](#architecture)
- [Project structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Setup and installation](#setup-and-installation)
- [Environment variables](#environment-variables)
- [Database and migrations](#database-and-migrations)
- [Start the server](#start-the-server)
- [Security and CORS](#security-and-cors)
- [Testing](#testing)
- [Deployment, releases and backups](#deployment-releases-and-backups)
- [Progress](#progress)
- [The one hard rule](#the-one-hard-rule)
- [Documentation](#documentation)
- [Copyright](#copyright)

---

## Latest

_Last updated: 27 Dec 2026. Details: [`docs/STATUS.md`](docs/STATUS.md)._

| | |
|---|---|
| **Where we are** | Phases 0 to 4 are done. The Windows app (Phase 6) is built. Real-PC checks are under way: install (Windows 10 and 11), This PC only, printing, restore and update passed (18 Nov 2026). Left: backups, cloud move, connect to cloud and uninstall, then a two-week trial in the owner's shop, after the phone app is launched. Web and Windows now use the **Inter** font, like the phone app (owner, 19 Nov 2026); installed Windows apps get it with v0.1.2. The side menu has a new light look with the version, shop, backup status and account menu in it (owner, 16 Dec 2026); installed Windows apps get this with v0.1.2 too. The look rule changed (owner, 22 Nov 2026): the look now comes from the app's own theme, and how things work still follows the prototype; all 3 parts are merged (PRs #155, #156, #157): a test fails on any colour or font outside the theme, and nothing runs again after a merge. Since 16 Dec 2026 screens are no longer compared with approved pictures, and the Windows installer is made once for 10 to 15 merges. GST returns: GST Check and GSTR-1 are live since 16 Dec 2026 (PR #176); GSTR-3B is merged too (PR #177); the returns for Composition shops come next. The new Home dashboard (the owner's "Sample A") is merged since 17 Dec 2026 (PR #183); installed Windows apps get it with v0.1.2. The Settings page is now in eight tabs with small cards and a search (the owner's "Design 2", 19 Dec 2026); installed Windows apps get it with the next release. Staff roles (Billing Staff and Field Salesman), sale orders and the Team pages (overview, payroll, beats) are merged since 21 Dec 2026 (PR #202); installed Windows apps get them with the next release. Printed documents now use **Arial**, with fewer bold places in the Tally layout, and the phone app's PDF has the Tally layout too (PR #224, 25 Dec 2026); Tally now also fits **A5** and landscape paper; the Windows and phone apps get this with their next releases. |
| **Latest Windows release** | **v0.1.2** (19 Dec 2026): the new Home dashboard, the light side menu, the dark / light button, the Inter font, GST Check, GSTR-1 and GSTR-3B, the Tally invoice layout, and any final rate on a sale bill. Installed apps find it by themselves. Installers are on the [releases page](https://github.com/amn-kr/billing-erp-releases/releases). |
| **Live web app** | https://billing-erp-ynqf.onrender.com (free plans; the first open after 15 idle minutes can take about a minute). While the server wakes, the sign-in page says "The server is starting" instead of a false "Too many tries" (PR #217, 24 Dec 2026). The demo shop now also opens as Salesman (Billing Staff) or Field Salesman (PR #207, 22 Dec 2026); the phone's Sign In page has the link since phone app 1.0.18. |
| **Needs attention** | Nightly backups go to Cloudflare R2 since 17 Dec 2026, like SchoolOS and HotelFlex: the whole database plus one file per shop, locked with age, kept 30 days (first run green: 10 shops, 10 shop files). A shop file was opened on the Mac with the key from the owner's locked note; the old passphrase backups and secret are deleted. The GST Excel files have not been tried on the GST portal yet. |
| **Latest phone release** | **Android app 1.0.24** (26 Dec 2026): the staff pages (roles, sale orders, payment approval, team, payroll and beats; PR #228), and joining a shop from an invite and choosing a new password after a reset (PR #229). Not tried on a real phone yet. 1.0.23 (24 Dec 2026): Reports, the 12 built ones, with PDF, Excel and WhatsApp (step 8.9, PR #223). Not tried on a real phone or in WhatsApp yet. 1.0.22 (the same day): the field salesman's payment receipt, shared as a JPG (PR #216). Not tried on a real phone or in WhatsApp yet. 1.0.21 (the same day): Expenses, Bank And Cash (books, Transfer Money, Count Cash) and Cheques (step 8.8, PR #213). Not tried on a real phone yet. 1.0.20 (the same day): the Shop Opening animation while the free server wakes up, and no more false "Too many tries" (PR #214). 1.0.19 (22 Dec 2026): the Field Salesman app's second design (Beats, new customer page, split payment, Shift Customer; PR #211). 1.0.18 (the same day): *Just Looking? Open The Demo Shop* on the Sign In page, as Owner, Salesman or Field Salesman, with no account needed (PR #207). 1.0.17 (the same day) had the Field Salesman's own app. On the [releases page](https://github.com/amn-kr/billing-erp-releases/releases); *Check For Update* in the app finds it. |
| **Next** | Android app (Phase 8) in **Kotlin**. Done and merged: 8.1 (server groundwork), 8.2 (app frame, sign-in, Home, signed APK), 8.3 (Parties), 8.4a (items list, item page, Adjust Stock) 8.4b (add and edit items, variants, new brand and category, barcode scan) and 8.4c (Price Manager with PIN, brands and series, godowns and transfers, bulk active / inactive, stock adjustments list). 8.5 is merged: 8.5a (the bill maths, matching the web on all shared examples), 8.5b (the New Sale screen), 8.5c (batches, last prices, referral, quotation import, bill details) and 8.5d (the invoice PDF, Share On WhatsApp, Share and Print). 8.6 is done in six parts; 8.6a (Sale Bills, the bill's page, Cancel Bill), 8.6b (Edit Bill), 8.6c (Quotations: item-wise and brand-wise, Convert To Bill) 8.6d (Delivery Challans, with the challan PDF), 8.6e-1 (Payments Received) and 8.6e-2 (Credit Notes, PR #186) are merged. The phone's sale bill now works out GST like the server: GST on transport and labour, IGST for SEZ and overseas parties, and the GST table on the PDF (PR #194). 8.6f (Agent Commission, PR #196) and the new side menu with smooth page movement (PR #198) are in phone app 1.0.15. 8.7 (Purchases) has five parts; 8.7a (Purchase Bills, the bill's page, cancel), 8.7b (new and edit purchase bill), 8.7c (purchase orders, convert to bill), 8.7d (payments made, Pay Supplier) and 8.7e (debit notes) are merged (PR #200) and in phone app 1.0.16. 8.8 (Expenses, Bank And Cash, Transfer Money, Count Cash and Cheques) is merged (PR #213) and in phone app 1.0.21. 8.9 (the 12 reports with PDF, Excel and WhatsApp) is merged (PR #223) and in phone app 1.0.23. The Field Salesman's own phone app (8.10b-3) is merged (PR #204) and in phone app 1.0.17; its payment receipt, shared as a JPG, is merged (PR #216) and in phone app 1.0.22; the other staff pages (8.10b-1 roles, 8.10b-2 sale orders and payment approval, 8.10b-4 team, payroll and beats) are merged (PR #228, 25 Dec 2026) and in phone app 1.0.24. Joining a shop from an invite and choosing a new password after a reset on the phone are merged too (PR #229, 26 Dec 2026) and in phone app 1.0.24. Settings (8.10) is merged in five parts (26 Dec 2026), not in a released phone app yet: business, payment, display, transactions and passcode (PR #232), Taxes And GST and Item Settings (PR #233), Print And Invoice with a preview (PR #234), Google Drive Backup (PR #235) and the special states, such as no internet, view only and signed out (PR #236). Plan: [`docs/PHASE8-PLAN.md`](docs/PHASE8-PLAN.md). The rest of the Windows trial comes after the phone app is launched (owner, 18 Nov 2026). Selling (Phase 5) starts only when the owner asks. |

---

## Features

### Sales
- GST invoices: credit and cash (counter) sales, items grid with rapid entry, any final rate (0, below or above the sale price, of any size; the sale price itself never changes; owner, 21 Nov 2026), discount and charges, TCS, round off, amount in words
- Payment taken at the time of sale, split across Cash, UPI, Bank transfer, Cheque and Card; extra money settles the party's older dues
- Several bills open at once, one tab each; Quick sale (Alt+N)
- Quotations: brand-wise grid (rows × brand ranges, rates from the price manager) and item-wise; convert to invoice; share by WhatsApp, PDF or Excel
- Delivery challans (convert to invoice), credit notes (adjust against dues or refund), payments received
- Sale orders (SO-0001): taken by a salesman or at the counter, no effect on stock or dues, one click to an invoice
- Payments taken by a salesman wait for the owner's approval before they lower the dues; the receipt says *Pending confirmation* until then. In the phone app a salesman shares the receipt as a JPG (phone app 1.0.22)
- Referral (agent) commission loaded on the bill, import from a quotation, previous rates, profit and loss for the bill
- Invoices are edited or cancelled, never deleted; every change goes to an audit log

### Purchases
- Purchase bills, orders, debit notes, payments made
- Fill a purchase bill from a photo or PDF of the supplier's bill, check it, then save (built 27 Dec 2026; off until the owner's Claude API key is set; not tried on real bills yet)
- Stock before → after, price changes, last purchase rate per supplier, dues, converting an order to a bill

### Parties
- Customers and suppliers with groups, addresses, contacts, credit limits and credit days
- Party statement with opening and closing balance and overdue amounts, in two views: the app's own, and Accounting (payment status, running balance and a summary on screen; a Tally ledger when printed)
- Import Parties from Excel or CSV, or by bulk entry (up to 1,000 at once)

### Items, stock and prices
- Products and services, brands and sizes, HSN codes, units, MRP, batches and expiry, packs
- Godowns, stock transfers, stock adjustments, low-stock alerts
- Price lists, brand rules, price manager with PIN lock, undo and history; rate list as Excel, PDF, WhatsApp or print
- Bulk price update and bulk active/inactive; Excel import of items
- Profit is worked out from purchase-rate lots, oldest first

### Money
- Expenses with categories and GST input credit
- Bank accounts, cash in hand (count cash, move money), cheques (deposited, cleared, bounced), bank reconciliation
- Double-entry books behind every document; the database refuses an unbalanced entry

### Agent commission
- Commission rules by category, earned as customers pay, less returns
- Pay out in cash, UPI or bank, or adjust against the agent's own bills

### Reports and Home
- Home: six tiles, sales this year by month against last year, stock value by category, low stock, highest dues, top parties by sales, top selling items, cash and bank, and "Needs a look" (GST, out of stock, overdue bills, cheques, expiring stock)
- 9 built reports (party statement, party-wise profit and loss, all parties, party report by item, sale/purchase by party and by party group, expense, expense category, expense item), plus batch, expiry and batch-wise sales reports
- The prototype's catalogue lists 39 reports; the other ~30 stay "being built" until the owner asks

### Settings, security and backup
- Settings in eight tabs with small cards side by side, and a search that opens the right tab
- GST returns: GST Check (what to put right before filing), GSTR-1 by month or quarter with an Excel file, GSTR-3B with the input credit and an estimate of the tax to pay, and locking a filed month
- Business details, taxes and GST (GST/TCS/TDS, GSTIN check), item and price settings, transaction prefixes, print and invoice options (Classic, Simple and Tally invoice layouts; long Tally bills repeat the header on every page), transaction passcode
- Staff invites with a role, the same for every shop: **Billing Staff** and **Field Salesman** can be chosen now; Manager, Accountant and Stock Keeper say *Coming soon*. Menus and buttons a role can't use are hidden, and the server refuses them too
- Team pages: overview (sales, payments and visits per salesman), payroll (attendance, salaries, advances) and beats, with a *My beat* page for the salesman
- 14-day free trial
- Real-time encrypted backup to Google Drive, a pen drive or a folder, with a printed recovery key; restore from files into new books
- Import from the old prototype's backup file; *Start fresh* never deletes anything

### Windows app only
- Installer with automatic updates and a title bar showing the version and *Check for updates*
- **This PC only** mode: books on the PC, no internet needed, its own bill numbers
- Direct A4/A5 printing to the printer chosen on this PC
- *Move to cloud* and *Bring online books to this PC* (one way each, never two-way sync)

### Coming
- Android app (iPhone later): everything above except a few computer-only items, plus fingerprint unlock, camera barcode scan and picking parties from phone contacts. See [`docs/MOBILE-PLAN.md`](docs/MOBILE-PLAN.md) on `main`.
- On hold until the owner asks: Cashfree payments and the SaaS launch (Phase 5), e-invoice and e-way bill, loans, thermal receipts.

## Ways to use it

| | Where the data lives | Internet | For |
|---|---|---|---|
| **Web app** | Cloud server | Needed | Owner and staff, any device |
| **Windows app, "Connect to cloud"** | Cloud server | Needed | Counter staff |
| **Windows app, "This PC only"** | On that PC (bundled PostgreSQL) | Not needed | A single shop PC, direct A4/A5 printing |
| **Android app** *(in design)* | Cloud server | Needed | Staff, field salesmen, owner; invoices shared as PDF on WhatsApp |

There is no two-way sync. A shop can *Move to cloud* once, or *Bring online books to this PC*; the old place then becomes view-only so nobody bills in two places.

## Technology

| Part | Technology |
|---|---|
| Web app | React 18, TypeScript, Vite, React Router, TanStack Query, React Hook Form + Zod, Zustand; ExcelJS and jsPDF for Excel and PDF files |
| Styling | The app's own theme: the prototype's CSS, copied unchanged. No Tailwind, no UI kit |
| Server | Node 22, NestJS 10, Prisma 6 (raw SQL for reports), Zod validation, `@nestjs/throttler` rate limits |
| Database | PostgreSQL 16 with row-level security per shop |
| Login | argon2id passwords, JWT access token plus refresh token in an httpOnly cookie |
| Windows app | Electron 44, bundled PostgreSQL 16, electron-builder installer, updates from GitHub Releases |
| Phone app | Kotlin + Jetpack Compose (planned, `apps/android`) |
| Quality | Vitest, Supertest-style API tests, Playwright (flows and pixel comparison), GitHub Actions, Dependabot |
| Repo | pnpm 10 workspaces + Turborepo 2, TypeScript 5.7 strict |
| Live hosting (free plans) | Render (screens and server), Neon (database), GitHub Actions + Cloudflare R2 (nightly backup) |
| Planned, not built yet | Redis + BullMQ jobs, S3 files, Socket.IO, Cashfree, MSG91 OTP, AWS Mumbai + Cloudflare Pages, Sentry |

## Architecture

```mermaid
flowchart TB
  subgraph Online["Online: Render + Neon"]
    API["API server<br/>NestJS"] --> DB[("PostgreSQL 16<br/>row-level security")]
  end
  Web["Web app<br/>React"] --> API
  Phone["Phone app<br/>(planned)"] -.-> API
  subgraph PC["Windows PC"]
    Win["Windows app<br/>Electron"] --> LAPI["Same API<br/>inside the app"] --> LDB[("Bundled<br/>PostgreSQL 16")]
  end
  Win -. "Connect to cloud" .-> API
  Shared["packages/shared<br/>money, GST, dates, roles"] -.-> Web
  Shared -.-> API
```

- **One API, two homes.** The same NestJS code runs on the cloud server and inside the Windows app; only the database location differs.
- **Every request is scoped to one shop.** Each shop-owned table has `business_id`, and the API sets the shop inside every database transaction (`DbService.scoped()`), so row-level security always applies.
- **One transaction per document.** Saving an invoice or bill moves stock, the party balance, cash/bank and a balanced journal entry together. Bill numbers come from the server, one counter per prefix, never reused.
- **Documents are never deleted.** They are cancelled (`cancelled_at`); on screen "Delete" only hides them from lists (`deleted_at`).
- **Shared rules live in `packages/shared`:** money (Decimal, never floats), GST and rounding, Indian number format, April–March years, IST dates, roles.
- **Real-time backup:** a database trigger writes every change to `change_log`; the server sends the changes (compressed, AES-256) to the shop's chosen place about every minute, plus a full copy each day.
- **The old prototype is only a reference.** The importer opens it in a headless browser, so the new app never re-implements its calculations.

Full plan and the roughly 45 tables: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Project structure

```
apps/web/            Web app (React). index.html = app, login.html = sign-in
                     src/styles/ = prototype CSS, unchanged · e2e/ = Playwright tests
apps/api/            Server (NestJS)
                     src/modules/ = auth, businesses, members, parties, items, stock, pricing,
                       sales, purchases, banking, expenses, commission, reports, settings,
                       backup, imports, audit, health, ...
                     src/common/ = database scoping, ledger, numbering, audit, auth guard
                     prisma/ = schema, migrations, demo seed · scripts/ · test/
apps/desktop/        Windows app (Electron): window and link rules, local server, installer
apps/android/        Phone app, Kotlin (not created yet)
packages/shared/     Money, GST and rounding maths, dates, roles, form rules, app name
packages/importer/   Brings the old prototype's backup file into the new database
infra/db/            Database roles and test databases, backup and restore-check scripts
infra/backup-repo/   Workflow for the nightly backup to R2 (runs in a separate private repo)
reference/design/    app.html = the prototype: how every screen works, and where the theme came from · mobile.html = phone design
reference/firebase-site/  Old interim website version
reference/tests/     Playwright scripts used on the prototype
tools/               design-baseline (screenshot tool) · brand-check.mjs
docs/                Plans, status, deployment and development guides
.github/workflows/   ci.yml (checks) · desktop.yml (Windows build and release)
```

## Prerequisites

| Need | Version | For |
|---|---|---|
| Node.js | 22 or newer | Everything |
| pnpm | 10 (the repo pins 10.28.0) | Installing and running tasks |
| PostgreSQL | 16 (tools and server) | The database; also `pg_dump` and `pg_restore` for backups |
| Git | any recent | The repository |
| Chrome / Chromium | installed by Playwright | Browser tests and screenshots |
| Windows PC | Windows 10 or 11 | Only to try the installed Windows app |

## Setup and installation

1. **Get the code and install packages** (this also generates the Prisma client):
   ```bash
   git clone https://github.com/amn-kr/billing-erp.git
   cd billing-erp
   pnpm install
   ```
2. **Create the database roles and databases** (roles `erp_owner` and `erp_app`, plus the dev and test databases):
   ```bash
   psql -U postgres -f infra/db/init-ci.sql
   ```
3. **Create the API settings file** and set a secret:
   ```bash
   cp apps/api/.env.example apps/api/.env
   openssl rand -base64 48        # paste the result as JWT_SECRET in apps/api/.env
   ```
4. **Apply the migrations and load the demo shop** (see [Database and migrations](#database-and-migrations)).
5. **Start the server and the web app** (see [Start the server](#start-the-server)).

The demo shop sign-in is `aman@sharma.example.com` / `demo-password-1`.

More detail: [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md).

## Environment variables

The API reads `apps/api/.env` (copy of `apps/api/.env.example`). **Never commit the real `.env`.**

| Variable | Meaning | Default / note |
|---|---|---|
| `NODE_ENV` | `development`, `test` or `production` | `development` |
| `PORT` | Port the API listens on | `3000` |
| `DATABASE_URL` | Connection as the **app** role `erp_app` (row-level security applies) | Local example in `.env.example` |
| `MIGRATE_DATABASE_URL` | Connection as the **owner** role, used only to run migrations | Local example in `.env.example` |
| `JWT_SECRET` | Signs login tokens. At least 32 random characters | Must be set |
| `ACCESS_TOKEN_MINUTES` | Life of the access token | `15` |
| `REFRESH_TOKEN_DAYS` | Life of the refresh token | `30` |
| `COOKIE_SECURE` | Send the login cookie over HTTPS only | `false` locally, `true` in production |
| `WEB_ORIGINS` | Allowed web addresses (comma separated), used for CORS | `http://localhost:5173` |
| `APP_URL` | The address people open the app at | First of `WEB_ORIGINS` |
| `TRIAL_DAYS` | Free trial length for a new shop | `14` |
| `DEMO_ENABLED`, `DEMO_EMAIL`, `DEMO_PASSWORD` | "Open the demo shop" on the sign-in page (web and phone; the phone asks Login As) | On locally, `false` in production |
| `BACKUP_MASTER_KEY` | Locks every backup file. At least 32 random characters. Keep a copy somewhere safe; empty switches backups off | Empty |
| `DB_SPACE_LIMIT_MB` | Database size limit, for the "space" warning | `500` (Neon free plan) |
| `BILL_SCAN_API_KEY` | Claude API key for filling a purchase bill from a photo or PDF; each reading is paid from its account (see [`docs/DEPLOY.md`](docs/DEPLOY.md)) | Empty switches it off |
| `BILL_SCAN_MONTHLY_USD`, `BILL_SCAN_PAID_LIMIT`, `BILL_SCAN_TRIAL_LIMIT` | Its limits: all shops' cost per month in US dollars, and bills per shop and month on a paid plan and in the trial | `5`, `100`, `10` |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google Drive backups (see [`docs/DEPLOY.md`](docs/DEPLOY.md)) | Empty switches Drive off |

Other places that use settings:
- **Windows app:** `BILLING_APP_URL` (open a local copy of the web app, for example `http://localhost:5173`) and `BILLING_MODE` (for tests and support). The installer's Google client comes from the GitHub secrets `DESKTOP_GOOGLE_CLIENT_ID` and `DESKTOP_GOOGLE_CLIENT_SECRET`. The releases access key is the secret `RELEASES_TOKEN`.
- **Live server (Render):** also `NODE_VERSION=22`, `DEMO_ENABLED=false`, `COOKIE_SECURE=true` and `WEB_ORIGINS` set to the live address. No secret values are written in this repository.

## Database and migrations

Two database roles keep the app safe:

| Role | Used by | Can |
|---|---|---|
| `erp_owner` (live: `neondb_owner`) | Migrations and backups | Create and change tables; may read past row-level security |
| `erp_app` | The API | Read, add and change rows. **Never delete.** Always subject to row-level security |

```bash
cd apps/api
set -a; . ./.env; set +a
pnpm db:migrate        # applies the migrations in prisma/migrations as the owner role
pnpm db:seed           # demo shop
pnpm db:reset-test     # empties and rebuilds the test database
```

- Migrations are plain SQL folders in `apps/api/prisma/migrations` (37 so far), applied in order, each in one transaction and recorded in Prisma's `_prisma_migrations` table.
- **Live database:** the server's build runs `pnpm db:migrate` on every deploy, and anything merged to `main` deploys. Treat any pull request with a new migration as a change to the live books: take a fresh backup first.
- A migration that writes shop rows without a shop chosen must lift `FORCE ROW LEVEL SECURITY` on the tables it fills, including `change_log`. A new shop table needs the backup trigger `log_change('business_id')`; an API test fails until it has it.
- Moving data in: `pnpm import` brings the old prototype's backup file into an **empty** shop, all or nothing. `pnpm db:demo-reset` rebuilds the demo shop, with its staff; `pnpm db:seed-demo-staff` adds only the staff logins and beats to a demo shop that is already there.

## Start the server

```bash
# terminal 1: the API  → http://localhost:3000/api   (health check: /api/health)
pnpm --filter @billing/api dev

# terminal 2: the web app → http://localhost:5173    (sign-in at /login)
pnpm --filter @billing/web dev
```

| Task | Command |
|---|---|
| Both API and web in parallel | `pnpm dev` |
| Build everything | `pnpm build` |
| Run the built API (production) | `cd apps/api && NODE_ENV=production node dist/main.js` |
| Windows app on the live app | `pnpm --filter @billing/desktop start` (Electron downloads on first run; `BILLING_APP_URL` for a local copy) |
| Build a Windows installer | `pnpm --filter @billing/desktop package` |

All API routes live under `/api`. The first open of the free live server after 15 idle minutes can take about a minute while it wakes.

## Security and CORS

- **Shop separation:** `business_id` on every shop table, plus PostgreSQL row-level security. The app role cannot bypass it and cannot delete. The audit log accepts inserts only. The database refuses an unbalanced journal entry.
- **Passwords:** hashed with argon2id (OWASP-recommended settings). The transaction passcode and the price PIN are checked on the server, not in the browser; the price PIN allows 5 tries, then a 60-second wait.
- **Login tokens:** a short access token (15 minutes) and a refresh token (30 days) that lives only in an `httpOnly`, `SameSite=lax` cookie (`Secure` in production), out of reach of page scripts.
- **Rate limits:** sign-in, sign-up, password reset and other sensitive endpoints are limited to 5 to 10 requests a minute per client.
- **CORS:** the API accepts browser calls only from the addresses listed in `WEB_ORIGINS`, with cookies allowed. The live site serves screens and server under one address (`/api/*` is passed on), so the sign-in cookie works.
- **Permissions:** checked on the server for every endpoint; what each role may do is in one place, `packages/shared/src/permissions.ts`.
- **Backups:** every file is locked with AES-256 using `BACKUP_MASTER_KEY` (each shop with its own derived key). The Windows app adds a printed recovery key. The nightly backup runs only in a private repository and is locked with an age public key before it goes to Cloudflare R2; only the owner's private key opens it.
- **Secrets:** never committed; only `.env.example` is in the repository. Dependabot alerts and security updates are on.
- **Known gaps:** about 23 package advisories are being merged one by one; the Windows installer is not yet code-signed (Windows shows "Unknown publisher" on first install).
- **Reporting a problem:** use the contact address in `apps/web/privacy.html`.

## Testing

| Layer | What it checks | Where | Command |
|---|---|---|---|
| Unit tests | Money, GST, dates, roles, form rules, copied CSS, app-name rename | `packages/shared`, `apps/web`, `apps/desktop` (Vitest) | `pnpm test` |
| API tests | Every endpoint with a real PostgreSQL: rules, row-level security, numbering, backups, importers | `apps/api/test/*.test.ts` (Vitest) | `pnpm test` |
| Browser flow tests | Business flows end to end; ports of the prototype's own checks (`reference/tests/flows.js`) | `apps/web/e2e/*.flows.spec.ts` (Playwright) | `pnpm --filter @billing/web e2e` |
| Picture tests (off) | Each screen against its approved picture at 1366 px, plus fit checks. Off since 16 Dec 2026: only the changed place is checked (see `CLAUDE.md`) | `apps/web/e2e/*.visual.spec.ts` | `PICTURES=1 pnpm --filter @billing/web e2e` |
| Windows app tests | Electron app with real PostgreSQL, printing, backups, move to cloud and back | `apps/desktop` (Playwright) | `pnpm --filter @billing/desktop e2e` |
| Prototype tests | The old app's own checks | `reference/tests` | see its scripts |
| Type check | TypeScript strict across the repo | everywhere | `pnpm typecheck` |

- **Own sandbox:** the browser tests start their own API (port 3100, database `billing_erp_e2e`, reset on every run) and web server (port 5174).
- **Checking a change:** only the changed place, and the places it affects, are checked on the computer where the work is done (owner, 16 Dec 2026).
- **Copied CSS is protected:** a test fails if anyone edits the copied stylesheets.
- **GitHub checks (CI):** `.github/workflows/ci.yml` runs on every pull request and every push to `main`: a change detector, quick checks (brand check, typecheck, unit and API tests, build), the browser flow tests in 4 parallel parts, and the Windows app tests. The final gate named `test` is green only when everything passed. What failed is under the run's *Artifacts* as `browser-failures`.
- **Windows build:** `.github/workflows/desktop.yml` builds the installer on Windows, installs it, opens it and checks it before a release goes public. It runs for a release or when started by hand, not on pull requests: one release for 10 to 15 merges together, or at once for a big change (owner, 16 Dec 2026).
- **Real-PC checklist:** [`docs/WINDOWS-TRIAL.md`](docs/WINDOWS-TRIAL.md).

### Try the prototype and its tests
Open `reference/design/app.html` in Chrome. It starts with a sample shop; use **Settings › General › Start fresh** for empty books.

```bash
cd reference/tests
npm init -y && npm install playwright@1 && npx playwright install chromium
mkdir -p out
node flows.js     # 16 business-flow checks
node crawl.js     # opens every page and button, reports errors
node empty.js     # same with empty books
node saas.js      # website version (needs: cd ../firebase-site/public && python3 -m http.server 8765)
```

## Deployment, releases and backups

- **Live (free plans, set up by the owner 5 Oct 2026):** screens on a Render Static Site, server on a Render Web Service (Singapore), database on Neon PostgreSQL 16. **Anything merged into `main` goes live within minutes.** Steps and limits: [`docs/DEPLOY.md`](docs/DEPLOY.md).
- **Windows release:** raise `version` in `apps/desktop/package.json`, merge, tag `main` (for example `git tag v0.1.2 && git push origin v0.1.2`), and GitHub builds, checks and publishes the installer to [billing-erp-releases](https://github.com/amn-kr/billing-erp-releases). Installed apps update themselves. A release is public, so the owner says yes first.
- **Backups, three layers:** nightly encrypted whole-database backup with a restore test (private repo `amn-kr/billing-erp-backups`, files to Cloudflare R2, the whole database and one file per shop, kept 30 days); each shop's real-time copy to Google Drive, a pen drive or a folder; and on the Windows PC a pen drive or folder plus Google Drive with a printed recovery key.

## Progress

| Phase | What | Status |
|---|---|---|
| 0 | Prepare: design frozen, screenshots approved | ✅ Done |
| 1 | Foundations: repo, CI, sign-in, shops and roles, app frame | ✅ Done |
| 2 | Masters: parties, items, prices, godowns, settings, importer | ✅ Done |
| 3 | Transactions: sales, purchases, payments, banking, expenses, commission | ✅ Done |
| 4 | Reports and Home | ✅ Done |
| 5 | SaaS and launch: Cashfree, admin console, onboarding, beta | ⏸ On hold until the owner asks |
| 6 | Windows app and single-PC offline mode | 🔄 Built; real-PC checks half done (18 Nov), trial pending |
| 7 | Mobile design | ✅ Done (17 Nov 2026): colours, building blocks, app map and every screen (7.4a to 7.4j) approved |
| 8 | Android app | 🔄 In progress: 8.1–8.5, 8.6a–8.6f and 8.7a–8.7e (Purchases) merged; 8.8 (expenses, bank, cash, cheques) merged; 8.9 (the 12 reports with PDF, Excel and WhatsApp) merged; new side menu and smooth page movement merged; the Field Salesman's own app (8.10b-3) merged, with its JPG payment receipt; the other staff pages (8.10b), joining from an invite and choosing a new password merged; Settings merged in five parts (8.10-1 to 8.10-5), not released yet; phone app 1.0.24 released (26 Dec 2026) |
| 9 | iPhone and Mac builds | ⏳ Later |

Each phase has a gate that must pass before the next starts. Full plan: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## The one hard rule

**The look comes from the app's own theme. How things work comes from the prototype** (owner, 22 Nov 2026).

| | |
|---|---|
| **Look** | The app's own theme: its stylesheets, the Inter font, its buttons, tables and forms. It was copied unchanged from the prototype, so today the app looks exactly like it. New screens use only this theme; anything new in the look needs the owner's OK. |
| **How it works** | Calculations, formulas, taxes, stock, numbers, reports, flows, backup and import still follow the prototype, `reference/design/app.html`. A look change never touches them. |
| **Checks** | Only the changed place and the places it affects are checked, and the owner sees a picture of it (owner, 16 Dec 2026). A test fails on any colour or font outside the theme. |

The phone app has its own approved mobile design. Details: [`CLAUDE.md`](CLAUDE.md).

## Documentation

| Read | For |
|---|---|
| [`docs/STATUS.md`](docs/STATUS.md) | Where every phase stands, owner decisions, on-hold items |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | The plan: technology, database, phases, Windows and mobile decisions |
| [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) | Running and testing locally |
| [`docs/DEPLOY.md`](docs/DEPLOY.md) | Live app, backups, Windows releases, free-plan limits |
| [`docs/WINDOWS-TRIAL.md`](docs/WINDOWS-TRIAL.md) | Checklist for testing the Windows app on real PCs |
| [`docs/MOBILE-PLAN.md`](docs/MOBILE-PLAN.md) | The phone app: owner's decisions, colours, design and checks |
| [`docs/PHASE8-PLAN.md`](docs/PHASE8-PLAN.md) | Phase 8 step by step: building the Android app in Kotlin |
| [`docs/RENAME.md`](docs/RENAME.md) | Changing the app's name |
| [`docs/PHASE3-SALES.md`](docs/PHASE3-SALES.md) | How sales work, as read from the prototype |
| [`docs/prototype-data.md`](docs/prototype-data.md) | The old backup file's structure, for the importer |
| [`CLAUDE.md`](CLAUDE.md) | Working rules for anyone (human or AI) building the rebuild |

## Keeping this page current

This README is updated after every merge to `main`, every deployment and every Windows build or release: the **Latest** table, the **Progress** table and the date line. See the rule in [`CLAUDE.md`](CLAUDE.md).

## Copyright

Copyright © 2026 Aman Kumar. **All rights reserved.**

This repository is public so people can read the code. It is **not** open source: there is no licence to copy, change, share or use it, in whole or in part, without written permission. See `NOTICE`. To ask for permission or to report a security problem, use the contact address in `apps/web/privacy.html`.
