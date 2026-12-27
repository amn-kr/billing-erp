# Rebuild status

## Phase 0 — Prepare ✅ (screenshots approved by the owner, 3 Oct 2026)
- `pnpm baseline` photographs the prototype: the sign-in page, 26 app screens
  and 42 dialogs (41 + the invoice drawer) at 1280, 1366 and 1920 px.
- Repeatable: clock frozen at 1 Oct 2026 14:00 IST, fonts served locally.
- The old "Price lists" screen is retired inside the prototype (it opens the
  Price manager), so it has no screenshot; its "New price list" dialog does.

## Phase 1 — Foundations ✅ (gate passed: sign-in + app frame match the screenshots)
| Item | State |
|---|---|
| Repo: pnpm + Turborepo, TypeScript strict | done |
| CI (GitHub Actions): typecheck, unit, API, e2e + screenshot tests | done |
| Shared maths: Decimal money, Indian number format, April–March years, IST | done, 26 tests |
| Database: accounts, shops, roles, invites, sessions, plans, subscriptions, settings, financial years, numbering, GST rates, audit log | done |
| Row-level security per shop; app role cannot delete; audit log insert-only | done, tested in Postgres |
| Sign-up, sign-in, refresh, sign-out, rate limit, password reset (API) | done |
| Shops: set up, switch, update; 14-day trial | done |
| Staff: invite, join, change role, remove; roles checked on every endpoint | done |
| CSS copied unchanged, checked by a test | done |
| Sign-in page + app frame (sidebar, top bar, menus, sign-out) | done — 0 pixel difference at 1280/1366/1920 |
| API tests | 41 passing |
| Browser tests | 8 flows + 12 screenshot comparisons passing |

## Owner decisions (3 Oct 2026)
- **Email provider:** not now — set up before selling starts. Until then "Forgot password"
  says reset by email isn't switched on, and staff join by signing up with the invited email.
- **Google sign-in:** not now, later. The button says it isn't set up.
- **Free trial:** 14 days (`TRIAL_DAYS=14`, the default).

## Phase 6 — Windows app (started 10 Nov 2026, before Phase 5 by the owner's decision)
Plan and steps: `docs/ARCHITECTURE.md` › *Desktop and mobile apps*.

| Step | State |
|---|---|
| 1. Windows app shell, online (`apps/desktop`, Electron 44) | done — opens the live app; screens match the prototype at 1280/1366/1920 (0 pixels differ, drawn in the app's own Chrome); WhatsApp and other websites open outside the app; "Not connected" page retries every 15 s. Tests: 7 unit + 6 in Electron (CI job *Windows app tests*) |
| 2. Installer + auto-update | done — one-click `Setup.exe` (no administrator password), desktop + Start-menu shortcuts, icon from the logo letter; checks GitHub Releases at start and every 4 h, asks "Restart now / Later". Workflow *Windows app* builds it on Windows, installs it and opens the installed app. Not signed yet (Windows shows "Unknown publisher") |
| 3. Direct printing (A4/A5) | done — card *Printer on this PC* in Settings › Print & invoice (Windows app only; the choice is saved on the PC); Print goes straight to it on the shop's paper and orientation and says "Printed on …"; no printer chosen or printer unplugged → the usual print window. Tests: 3 in Electron (stand-in printers) + a real silent print on GitHub's Windows machine (Microsoft Print to PDF, A5 landscape checked) |
| Title bar with version + Check for updates (owner, 10 Nov 2026) | done — the window's top row shows the page's title, "Version x.y.z" and a button: Check for updates → Checking… → Up to date / Downloading vX… n% → Restart to update to vX (green). No internet: "Couldn't check — try again". Quiet checks at start and every 4 h still download on their own; the old pop-up is gone. The app's screens below are unchanged. Tests: 8 unit + 5 in Electron (stand-in for GitHub); the Windows workflow checks the installed app's title bar |
| 3b. Thermal receipts (2-inch / 3-inch) | later — needs a receipt layout designed and approved first (the prototype has none) |
| 4. Server + database inside the app | done — PostgreSQL 16.14 and the server inside the app; "Opening your books…" while they start; closing the app stops both cleanly; after a crash the next start repairs the books and keeps the sign-in; an app update copies the books first; a database that cannot start shows a plain message. Chosen on the first start (step 5). Not yet: reading the old prototype's backups in this mode. Tests: 8 unit (migrations, pages) + 5 in Electron with real PostgreSQL; the Windows workflow makes a shop in single-PC mode with the installed app |
| 5. First start: "This PC only" or "Connect to cloud" | done — a new computer shows a welcome page with the two choices (a page of the Windows app itself, not of the web app); the answer is kept in `mode.json` and never asked again. "This PC only": sign-in, shop setup and bill numbers (INV-0001, 0002, … carrying on after a restart) all on this computer's own server, with no internet needed; the screens' fonts are kept with the app so they look the same offline; no "Open the demo shop" link there. "Connect to cloud": the live app. Tests: 5 unit + 4 in Electron (3 for the choice, 1 for numbering and no-internet); the Windows workflow chooses "This PC only" on the installed app |
| 6a. Backups to a pen drive or folder, recovery key, restore from files | done — Settings › Backup & data › Backup & restore in single-PC mode: *Pen drive or folder* (chosen with Windows' folder picker; backups within a minute, a full copy each day, 7 kept; pen drive out → "Waiting", and an amber line after a day), *Recovery key* (show / print on A4; reminds until printed), *Restore from files…* (folder + key → checked → new books). Online shops see no change. Tests: 7 API, 3 unit, 1 Electron restore drill across two separate app folders (2 bills → restored → next number INV-0003); the Windows workflow backs up the installed app into a folder and opens it with the key |
| 6b. Google Drive backups in single-PC mode | done in code — *Connect Google Drive* opens Google in the computer's web browser, which then says "Google Drive is connected — go back to the app"; Settings notice it by themselves; *Restore from files…* has a Google Drive choice (the newest backup the key opens, never the books' own). Tests: 3 API + 2 unit + 1 Electron restore drill with a pretend Google. The Google "Desktop app" client and its two GitHub secrets were added by the owner on 12 Nov 2026, so released apps (v0.1.0 on) include Google Drive; to be checked on a real PC in the trial (checklist section D) |
| Our own server's file storage for backups | Phase 5 (owner, 10 Nov 2026) |
| 7. Move to cloud | done — Settings › Backup & data › Cloud sync on a "This PC only" shop: *On this computer only* + **Move to cloud…** (sign in to the online account or make one, tick *I understand*); the whole books go to the online app once, the counts are checked on both sides and shown, then this PC opens the online app (and keeps doing so after a restart); the books stay on the PC, no longer used. A retry never makes a second online shop. Tests: 5 API (one server as both PC and online app) + 1 Electron across two servers (2 bills → online → INV-0003 next) |
| 7b. Bring online books to this PC | done in code (12 Nov 2026) — on a "This PC only" PC an online email now says *"There’s no account with this email on this computer yet. Your online account is separate."* with **Bring my online books to this PC** · **Create account**. Bring: sign in with the online account, choose one shop you own (staff places and shops already on a PC can't be chosen), *I understand, bring the books to this PC*; the whole books come down, the counts are compared, the same email and password then work on the PC and bill numbers carry on. Only then does the online shop become view-only: an amber line on every screen, every change refused (looking and printing still work). A retry never makes two copies. The live website's sign-in message is unchanged. Tests: 4 API, 3 browser flows, 1 Electron across two servers (2 online bills → PC → INV-0003 next; online refuses a new bill); pictures at 1280/1366/1920 approved by the owner (PR #100, merged 13 Nov 2026). Released as v0.1.1 on 13 Nov 2026 |
| 8. Full testing + trial | planned (11 Nov 2026) — installers go to the public page [amn-kr/billing-erp-releases](https://github.com/amn-kr/billing-erp-releases) (made; code stays private); no signing for the trial; trial = owner's shop, This PC only; thermal after the trial. v0.1.0 released on 12 Nov 2026 and installed by the owner; v0.1.1 (bring online books to this PC, step 7b) released on 13 Nov 2026; v0.1.2 (everything merged since, up to the new Home dashboard) released on 19 Dec 2026, after GitHub's Windows machine installed it, opened it and printed with it. **8a, 8b done; 8d update check:** the owner's installed app updated itself to v0.1.1 (13 Nov 2026). **8c real-PC checks (owner, 18 Nov 2026):** sections A (install, on Windows 11 and Windows 10), B (This PC only), C (printing), E (restore on another computer) and H (update) passed with no problems. **Left:** 8c sections D (backups: pen drive, recovery key, Google Drive), F and F2 (move to cloud and back), G (connect to cloud, uninstall), then 8e the two-week trial in the shop, by the owner. These come after the phone app is launched (owner, 18 Nov 2026). Checklist: `docs/WINDOWS-TRIAL.md` |

Owner decision (19 Nov 2026): the web and Windows apps now use the **Inter** font, the same English font as the phone app (was Plus Jakarta Sans). The design pages (`reference/design/app.html`, `owner-panel.html`) changed with them, so the screenshot checks compare Inter with Inter. Checked: on all 26 prototype screens and 42 dialogs at 1280, 1366 and 1920 px, Inter cuts no text that Plus Jakarta Sans did not; the Windows build keeps Inter inside the app for offline use. Installed Windows apps get it with the next release.

Owner decisions (10 Nov 2026): A4/A5 only for now (thermal later); the printer is chosen in a new Settings card shown only in the Windows app (an owner-approved addition to the prototype's Print & invoice screen); Print prints straight away.

Known: on the free server, the first open after 15 idle minutes shows a white screen for up to a minute while the server wakes (the same happens in a browser).

## Lighter checks (owner, 16 Dec 2026)
- The picture tests and their fit checks no longer run on GitHub. Only the changed place, and the places it affects, are checked on the computer where the work is done (`CLAUDE.md`, "Checking a change"). The 354 approved pictures are kept but no longer updated.
- The Windows installer is no longer made for each pull request: one release for 10 to 15 merges together, or at once for a big change.
- The phone app's own picture rule is unchanged.

## Look rule change (owner, 22 Nov 2026)
The look of the web and Windows apps now comes from **the app's own theme** (its stylesheets, the Inter font, its buttons, tables and forms). **How things work** (calculations, formulas, taxes, stock, numbers, reports, flows, backup, import) **still follows the prototype**, and no part below touches it. The app looks the same after every part. Rule: `CLAUDE.md`.

| Part | What | Status |
|---|---|---|
| 1. The rule | New rule written in `CLAUDE.md`, README, `docs/ARCHITECTURE.md`, `docs/MOBILE-PLAN.md` and here. Documents only | done (PR #155, 22 Nov 2026) |
| 2. Colour and font guard | The style test no longer compares the stylesheets with the prototype. `apps/web/src/styles/theme-list.ts` lists every colour (176) and font (10) the web and Windows apps use today, and `look-guard.test.ts` fails on anything else: stylesheets, screens, the printed invoice, PDF and Excel files, the Windows app's own pages | done (PR #156, 22 Nov 2026) |
| 3. Pictures and fit checks | One picture per screen at 1366 px: the 211 the owner already approved, plus 143 new pictures of the screens that were still compared with the prototype, taken on GitHub only where the app and the prototype were exactly the same on every try (the look approved in Phase 0): 354 pictures in all. The 422 pictures at 1280 and 1920 px are retired (kept in git history). Fit checks (`apps/web/e2e/fit.ts`) after every picture at 1280, 1366, 1440, 1536, 1600 and 1920 px: nothing outside the window, no control on top of another, no text cut off without "…", no button under 20 px. After a merge nothing runs again (the PR ran every check). The Windows app shows the same screens; its own test still compares its sign-in page and frame with the prototype inside the app, now at 1366 px only | done (PR #157, 22 Nov 2026) |

The prototype still decides how things work: the flow tests compare the app's results with it.

## Words for every kind of shop (owner, 22 Nov 2026)
The app is not only for electrical shops. In the web, Windows and phone apps:
- **Electrician → Agent** everywhere on screen (Commission page, "Referred by" on New Sale and Quotation, reports, Settings, the phone's Referral sheet; Hindi: एजेंट). The phone design (`reference/design/mobile.html`) uses the same words, so the phone's Commission screens get them when they are built.
- **The party group "Electricians" is now "Agents"** for new shops. Shops made earlier keep their "Electricians" group and it still counts: its parties still show on the Commission page, and new agents go into it (API test).
- **Examples in boxes** no longer use electrical goods: e.g. Steel bottle 1 L, Home delivery, Tata, Gold, Gupta Traders, Mehta Traders, Small / 1 kg / White, Dozen (DZN); the Excel sample rows for item import too. The phone's HSN box shows "8 Digits".
- **Not changed yet, waiting for the owner:** the starting item categories and their commission rules (Wires & cables, Lighting, Switches & MCBs, Fans …) and the Quotation's "Switches & accessories / Plates" sections. Test data and the hidden phone design-check screen keep their sample names.
- **Pictures:** 38 web and Windows pictures with the new words, made on GitHub, approved by the owner (22 Nov 2026).

## Dark and light mode (owner, 15 Dec 2026)
- A moon / sun button in the top bar switches the web app between light and dark. The choice is kept on that computer; until it is pressed the app follows the computer's own setting.
- Only the theme's existing dark colours are used. The chosen sub-item in the side menu got dark writing in dark mode, because it could not be read.
- Paper always prints in the light look.
- The Windows app's title bar follows the choice from the next Windows release (not yet tested in the real Windows app).

## Light sidebar (owner, 16 Dec 2026)
- The web, Windows and Mac apps' side menu is light, in the page's own colours (no new colour or font), and follows dark mode. The open screen's row is a white card.
- Under the logo: the version (the Windows / Mac release number, from `apps/desktop/package.json`) and the shop's card, which opens the shop menu. The menu is grouped: Overview, Sell, Catalog, Finance, Apps. Settings, the backup box and the person's name (account menu, Sign out) stay at the bottom.
- The open / close button sits on the sidebar's edge and shows while the mouse is on the sidebar (always, on a touch screen).
- The shop's name and the round letter left the top bar; both menus are the same as before, only opened from the sidebar.
- The backup box shows the real state: on, off or not working, and when the last backup went. A click opens Backup & restore.
- Nothing else changed: every menu row opens the same screen as before.

## Settings page in tabs (owner, 19 Dec 2026, "Design 2")
- Settings has eight tabs on top, with small cards side by side: Business, Taxes & GST, Transactions, Print & invoice, Items (owner only), Display, Team & safety, Backup & data. The old General page is split over Business, Display, Team & safety, and Backup & data.
- **Search settings** finds a setting by its name or a similar word, opens its tab and puts a ring around its card. Explanations are behind an (i) button.
- Print & invoice has two halves, *Look & paper* and *What prints*, with the live preview beside them.
- **One place for each setting:** the UPI ID is only in Payment links, and "Amount in words" has one tick. Both MRP switches are in Items: *MRP* (everywhere) and, while it is off, *Show MRP in item lists*.
- What isn't in the app yet (the thermal printer, barcode scan, serial numbers and so on) is only named in the "Coming soon" line.
- Every setting does what it did before; calculations, document numbers and printed bills are unchanged.

## Tally invoice and Accounting statement (owner, 17 Dec 2026)
- **Tally layout:** a third invoice layout in Settings › Print & invoice, after a Tally Tax Invoice the owner sent. Business block, Consignee (Ship to), Buyer (Bill to), and boxes for invoice no., challan no., payment terms, buyer's order no. and date, quotation no., e-way bill no., transport, vehicle / bilty no., delivery date, place of supply and terms of delivery. Columns: Sl No., Description, HSN/SAC, GST Rate, Quantity, Rate (Incl. of Tax), Rate, per, Disc % (only when a line has one) and Amount. The last page has the tax rows, total, amount in words, the HSN tax table, tax in words, a Declaration (editable in Settings) and the signature.
- **Long bills:** every page repeats the header, and pages before the last say "continued to page number N". Rows are measured, so a page never runs over; one row taller than a page sits alone.
- **Paper is Arial (owner, 24 Dec 2026):** every printed document and its preview (all three invoice layouts, reports, statements, rate list) uses Arial; the screens stay Inter. In the Tally layout only the title, the shop's name, the two table headings, the bill's Total row and the signature line are bold, and the shop's name is 30% smaller. The phone app's invoice and report PDFs use Arimo, Arial's free twin with the same letter widths (Arial cannot be packed into an app).
- **Tally on the phone (24 Dec 2026; merged 25 Dec 2026, PR #224, not in a phone release yet):** the phone app's PDF has the Tally layout too, with the same boxes, bold places and paise as the web.
- **Tally on A5 and landscape (25 Dec 2026):** on the web and the phone, a page that does not fit prints smaller, only as much as it must, so no column or total is cut. A4 stays full size.
- **Maths unchanged:** the Tally layout only shows what the bill already worked out (rates, discount, GST, round off). "Rate (Incl. of Tax)" is the line amount divided by the quantity; the HSN table groups the lines after the bill discount by HSN and rate.
- **New bill fields**, in the Sale page's popup, now called **Order & Dispatch details**: buyer's order no. and date, transport, vehicle, delivery date, e-way bill no. (GST only), terms of delivery, and a **Ship To** (name, GSTIN, address, state) for this bill only. Empty Ship To means the party's shipping address, else the Bill to party. The phone app does not have these fields yet.
- **Party Statement: two views**, chosen with *View: Billingo / Accounting* under the filters; the default is in Settings › Print & invoice › Party statement.
  - **Billingo** is the statement as before.
  - **Accounting** (after the owner's sample screen): Date, Txn Type, Ref No., Payment Type (receipts and payments), Payment Status (Paid / Partly Paid / Unpaid for bills, Used / Partly Used / Unused for payments and notes, the same figures as the Parties page), Debit, Credit, Running Balance, and a Print button per bill. A summary under it: Total Sale (sale less sale return), Total Purchase (purchase less purchase return), Money-In, Money-Out and Total Receivable / Payable.
  - **Printed, PDF and Excel**, the Accounting view is a Tally ledger: Dr/Cr, Particulars (Sale A/c, Purchase A/c, Cash, Bank A/c, Sales Return, Purchase Return), Vch Type, Vch No., Debit, Credit and the closing balance on the opposite side, so both columns end on the same total. Cash payments go to Cash, every other mode to Bank A/c. Cancelled bills are left out.
  - Total Expense from the owner's sample is not shown: expenses are not tied to a party in this app.

## Staff roles, sale orders and salesman payments (owner, 18–19 Dec 2026)
Merged on 21 Dec 2026 (PR #202).

- **The roles are ours, not the shop's.** What a role may do is the same for every shop (`packages/shared/src/permissions.ts`). The owner chooses a role when inviting and can change a person's role later; there are no tick lists. An invite has the person's name, email and role; cancelling it asks first. Removed staff and cancelled invites stay in the Team list with their dates, and **Details** shows from when to when a person worked, with every invite, role change and removal. Five roles are listed; **Billing Staff** and **Field Salesman** can be chosen, Manager, Accountant and Stock Keeper say *Coming soon*. Staff who joined earlier as Manager keep their access.
- **Billing Staff:** makes invoices, challans, quotations and credit notes and edits their own; takes payments (straight into the books); adds customers; sees an item's sale price and stock. Doesn't cancel or delete, change payments or rates, or see purchases, suppliers, purchase rates, profit, expenses, cash and bank, reports, GST returns or settings.
- **Field Salesman:** sees items with stock and sale price, and every customer's transactions, statement and dues; takes sale orders and payments. No invoices, no new parties, nothing of purchases or profit.
- **A salesman's payment waits for approval.** It gets its PI- number at once and keeps it. The receipt can be shared and says *Pending confirmation*. The owner or a manager approves or rejects it under Payments received; only an approval lowers the dues and enters the books. *Allow edit* lets the salesman change that one payment once, and it waits again.
- **Sale orders** (Sales › Sale orders, SO-0001): at the customer's rates, no effect on stock or dues. Owner, manager or billing staff turn one into an invoice in one click.
- What a role can't use is hidden on the screen and refused by the server. Someone who already has their own shop now sees a waiting invite when signing in.
- **Differs from the prototype on purpose:** it has no roles, sale orders or payment approval.
- **Demo shop on the phone, with Login As (owner, 22 Dec 2026, PR #207; live on the server and in phone app 1.0.18, released the same day):** the Sign In page has *Just Looking? Open The Demo Shop* under *Create An Account*. It asks who to open it as: Owner, Salesman (Billing Staff) or Field Salesman. No account or password is needed. `POST /auth/demo` takes `{ "as": ... }`; the web sends nothing and opens as the owner, as before. The demo owner can't remove, reset or change the two demo staff, because every visitor shares them. The two staff, two beats, 2 sale orders and 1 payment were added to the live demo shop on 22 Dec 2026, and all three choices open on the live server from the released 1.0.18 app (tried on an emulator; not yet on a real phone). For another server: `API_URL=<address> pnpm --filter @billing/api db:seed-demo-staff` (touches the demo shop only; safe to run again).
- **Phone app (merged on 22 Dec 2026, PR #204; in phone app 1.0.17, released the same day):** a Field Salesman who signs in gets a separate app in place of Home: My Beat, Customers, My Work, Items and Settings, with a Light and a Navy theme, in English and Hindi. Design: `reference/design/mobile-salesman.html`. Tried on an emulator with sample data; not yet on a real phone.
- **Web and Windows: no false "Too many tries" while the server wakes (owner, 24 Dec 2026; live since the same day, PR #217).** The same fix as the phone app, without the animation: when Render refuses to wake the sleeping server, the app waits about two minutes, asks again by itself and then sends the same call once more. The sign-in page says "The server is starting"; its look is unchanged. The Windows app in online mode opens the live site, so it gets this with the web; a shop kept on one PC has no sleeping server.
- **Phone app: Shop Opening while the server wakes (owner, 24 Dec 2026; merged the same day, PR #214, and released in phone app 1.0.20).** The free server sleeps, and Render sometimes refuses to wake it (a 429 with `x-render-routing: hibernate-rate-limited`). The app wrongly showed that as "Too many tries". Now it sends the same call again by itself for about two minutes and shows the Shop Opening picture: the shutter opens once, the owner comes, then customers one after another; "Starting…" after 10 seconds. After that: "The server is still starting" and Try Again. "Too many tries" is shown only when our own server says so. Checked on an emulator against a pretend sleeping server, in English and Hindi; not tried on a real phone yet.
- **Salesman app, second design (owner, 22 Dec 2026; merged the same day, PR #211: the web and server side is live, and the phone side is in phone app 1.0.19, released the same day; not tried on a real phone yet).** Bottom buttons: Today, Beats, Reports, Items, Settings. Design: `reference/design/mobile-salesman.html`.
  - **Beats:** *My Beats* (every beat with its day) and *All Customers*. A beat opens with this month's progress, then its customers.
  - **Customer page:** total dues with their age on a blue card, then Take Payment, Statement, Take Order, No Order and No Payment. *I Have Reached* opens this page. An order or a payment is saved by itself and comes back here. A reason for No Payment is kept, but is not a visit.
  - **Split payment:** 2 or 3 modes at once. Each mode is a payment of its own with its own PI- number, all saved together or not at all.
  - **Shift Customer:** the salesman asks to move a customer between his own beats, with a reason. The owner or a manager approves or rejects it on the web (Beat setup, and the bell). It starts the day after approval; today's route, dues and old records do not change.
  - **Payment receipt as a JPG (owner, 24 Dec 2026; merged the same day, PR #216; released in phone app 1.0.22 the same day; not tried on a real phone or in WhatsApp yet):** after Save Payment the receipt opens with a Share button (WhatsApp or any app that takes a picture). Send Receipt on a payment's own page opens the same receipt; it replaces the old WhatsApp text. A split payment gets one receipt with all its numbers when it is saved; from Reports each part has its own. It says *The shop will confirm this payment.* until the owner approves, then *Confirmed by the shop.* A rejected payment has no receipt. Made on the phone, always in English. Design: `reference/design/salesman-receipt.html`.
  - Approving these requests on the owner's phone app is in phone app 1.0.24 (PR #228).
  - **Later:** a move to another salesman's beat, more Reports.
- Approving a salesman's payment works on the web, the Windows app and the phone (phone app 1.0.24, PR #228).
- **Try it:** `apps/api/scripts/seed-roles-demo.mjs` makes the sample staff logins in a local test database.

## Team pages: overview, payroll and beats (owner, 19 Dec 2026; new layout 20 Dec 2026)
Merged on 21 Dec 2026 with the staff roles (PR #202). On 20 Dec 2026 the pages got the larger, easier layout the owner approved as a design first (its look is in `apps/web/src/features/team/team.css`, only the theme's colours). In the side menu the heading **Team** takes the place of *Apps* (Payment links and WhatsApp reminders are gone from the menu; the Payment links card in Settings stays).

- **Team overview:** today, this week, this month or last month. Each person: present or not, planned visits done, visits that brought an order, sale orders, bills made, payments collected, and sales against a monthly target. Each beat: the same, and per customer the last visit and why there was no order. A salesman's target counts his sale orders, anyone else's the bills made. Everything is counted from saved documents and visits.
- **Team:** three lists (Working, Invited, Past) with name, email, role and dates; the row's ⋮ has Details, Edit role, Reset password and Remove, or Cancel invite. The Team card in Settings › Team & safety stays and does the same things.
- **Payroll** (the owner only): attendance (Present, Half day, Absent, Paid leave), salaries and advances, also for helpers and drivers without a login. Salary = monthly salary ÷ days in that month × days paid, in whole rupees. Only absent and half days cut it; an unmarked day is paid. A payment becomes an expense under *Salary & wages*, so it comes out of cash or bank; it is cancelled, never deleted, and a paid month's attendance is closed. No PF, ESI or TDS.
- **Attendance by month:** the same page shows everybody's month day by day; clicking a date opens that day.
- **Beat setup:** a week table (who goes where), a card per beat, and customers on no beat can be added to one. A beat has customers, fixed days and one person. A change counts from that day on, so past figures stay as they were.
- **My beat** (the salesman): Start day and End day, today's customers with their dues, Take order, Take payment, or No order with a reason. An order or a payment is a visit by itself, counted once per customer a day.
- **Differs from the prototype on purpose:** it has none of these.
- **Ideas from other field-sales apps, not built:** location at the visit, shop photo, travel allowance, incentive by slab, working without internet. These belong to the phone app.

## Purchase bill from a photo or PDF (owner, 27 Dec 2026)
Built, not switched on: it needs the owner's Claude API key (`docs/DEPLOY.md`). **Not tried on real bills yet**; how well it reads
handwriting is not known. Web and Windows screens only (a "This PC only" shop has no key, so the button is hidden there); the phone app has no button yet.
- New purchase bill › **Fill from photo or PDF** (up to 5 photos, or a PDF). The form is the preview; nothing is saved until Save.
- Supplier found by GSTIN, phone or name; items by name or code. Different sizes (9W, 12W) never match. Nothing is added by itself:
  an unknown supplier or item is picked or added by the person, and the window starts with the bill's name, GSTIN, HSN and GST.
- Whatever is unclear is marked with an amber border. The app adds up the bill itself and says how far it is from the printed total.
  Saving with marks left, or with a different total, asks first.
- **Not right? Read again** uses the stronger model. Limits: per shop and month (owner panel can change it), and one for all shops together.

## On hold (waiting for a later phase or an owner decision)
| Item | Waiting for |
|---|---|
| **Phase 5 — SaaS + launch**: Cashfree payments (chosen by the owner on 19 Dec 2026, instead of Razorpay), admin console, shop sign-up / onboarding, security review, load test, beta. **On hold by the owner's decision (4 Oct 2026): do not start until the owner asks.** Hosting was done separately by the owner ("Phase 5-lite", below). | owner: do not start yet |
| **Paid hosting** (AWS Mumbai + Cloudflare Pages, as planned in ARCHITECTURE.md). For now the app runs on free plans set up by the owner — see *Live app* below and `docs/DEPLOY.md`. Moving to paid hosting costs money: owner approval first. | owner decision |
| **Email provider** (password reset by email, invite emails) | owner: before selling starts |
| **Google sign-in** | owner: later |
| Importing **invoices, purchases, payments and expenses** from old backups (the Restore window says so) | Phase 3 |
| **Next invoice number** must not go below invoices already made | Phase 3 (no invoices exist yet) |
| **Cash in hand** from the old backup (kept in settings) becomes the cash book's opening balance | Phase 3 |
| "Discard this …?" question for the Phase 3 documents (payment, credit note, challan, quick sale, bank/cheque entries) | Phase 3 |
| **Restoring a backup made by the new app from inside the app** (Settings › Restore). Daily database backups with a restore test now run in GitHub Actions, in the separate private repository `amn-kr/billing-erp-backups` — see *Live app* | later |
| **Security updates** for packages set up in Phase 1 (NestJS, React Router: about 23 advisories). Dependabot is on (owner, 5 Oct 2026); its pull requests are merged one by one when every check passes | ongoing |
| **Mobile app** — plan approved by the owner on 15 Nov 2026 (`docs/MOBILE-PLAN.md`). Phase 7 (design) started on 15 Nov 2026, during the Windows trial: 7.1 colours, 7.2 building blocks (with the new look: shadows and shine), 7.3 app map, 7.4a (sign in, Home, side menu, search, settings), 7.4b (parties), 7.4c (items and stock), 7.4d (new sale), 7.4e (bills, quotations, challans, payments, credit notes, commission), 7.4f (purchases), 7.4g (expenses, bank, cash, cheques), 7.4h (reports), 7.4i (settings) and 7.4j (special states), as tap-through samples, are approved (`reference/design/mobile.html`). **Phase 7 is complete (17 Nov 2026).** On 18 Nov 2026 the owner added and approved two design changes: the app version on Sign In and Settings with Check For Update, Download and Install, and tap outside to close the menu, sheets and pop-ups. Phase 8 (the app) starts now; the rest of the Windows trial comes after the phone app is launched (owner, 18 Nov 2026). The owner chose **Kotlin** (Jetpack Compose, App ID `in.billingo.app`, font Inter) on 18 Nov 2026; plan in `docs/PHASE8-PLAN.md`. The Field Salesman's own app is step 8.10b-3 | Phase 7 done; Phase 8 in progress (8.1–8.5, 8.6a–8.6f, 8.7a–8.7e and 8.10b-3 merged; 8.8 (expenses, bank and cash, cheques) merged 24 Dec 2026 (PR #213) and in phone app 1.0.21; 8.9 (reports with PDF, Excel and WhatsApp) merged 24 Dec 2026 (PR #223) and in phone app 1.0.23; phone app 1.0.22 released 24 Dec 2026, with the salesman's JPG payment receipt (PR #216); 1.0.18 released 22 Dec 2026, with the demo shop on Sign In (PR #207); 1.0.17 (22 Dec 2026) had the Field Salesman's own app (PR #204); 1.0.16 (20 Dec 2026) had Purchases (PR #200); 1.0.15 (20 Dec 2026) had Agent Commission (PR #196) and the new "Shop Card" side menu and smooth movement between pages, sheets and menus (PR #198); 1.0.14 (19 Dec 2026) had Credit Notes (PR #186) and the sale bill GST fix (PR #194); Purchases has five parts: 8.7a (Purchase Bills, the bill's page, cancel), 8.7b (new and edit purchase bill), 8.7c (purchase orders, convert to bill), 8.7d (payments made, Pay Supplier) and 8.7e (debit notes); staff on the phone (8.10b-1, 8.10b-2, 8.10b-4: roles, sale orders, payment approval, team, payroll, beats) is merged (PR #228, 25 Dec 2026) and in phone app 1.0.24; joining a shop from an invite and choosing a new password after a reset on the phone are merged too (PR #229, 26 Dec 2026; `reference/design/mobile-join.html`) and in phone app 1.0.24, released 26 Dec 2026; Settings (8.10-1 to 8.10-4) merged 26 Dec 2026 (PR #232 to #235), not released yet; the special states (8.10-5) are left) |
| **The ~30 placeholder reports** — only the 9 reports that already work in the prototype are rebuilt | owner: do not build yet |
| **Loans** | owner: do not build yet |
| **Item/stock reports** | owner: do not build yet (GSTR-1 and GSTR-3B were asked for and built in Dec 2026, see below) |

## Live app — "Phase 5-lite", free plans (set up by the owner by hand, 5 Oct 2026)
The app is live and the owner has created an account and signed in. Details (no secrets): `docs/DEPLOY.md`.

| Item | State |
|---|---|
| Database: Neon (free), project `billing-erp`, AWS Singapore, Postgres 16, database `neondb`; migrations as `neondb_owner`, the API as `erp_app` (no RLS bypass, direct connection) | done by the owner |
| Server: Render Web Service (free) `billing-erp-api`, Singapore, https://billing-erp-api.onrender.com, health check `/api/health` | done by the owner |
| Screens: Render Static Site (free) `billing-erp`, https://billing-erp-ynqf.onrender.com; `/api/*` is passed to the server, so web and API share one address and the sign-in cookie works | done by the owner |
| GitHub: Dependency graph, Dependabot alerts, security updates and grouped security updates | on (owner) |
| **Auto-deploy:** every change to `main` goes live, and the server's build runs the database migrations — merge carefully | ⚠️ standing rule |
| Row-level security on the live database (one shop cannot see another's data) | check written and tested locally (`infra/db/backup/rls-live-check.sql`); it runs against the live database every night once the owner adds the backup secrets — it cannot be run from Claude's machine, whose network does not reach Render or Neon |
| Daily backups (encrypted) with a restore test and a shop-by-shop isolation check on the restored copy | every night in the separate private repository `amn-kr/billing-erp-backups` (workflow copy and steps in `infra/backup-repo/`, see `docs/DEPLOY.md`). **Rebuilt 17 Dec 2026 the same way as SchoolOS and HotelFlex** (owner): locked with an age public key and kept 30 days in the private Cloudflare R2 bucket `billingo-backups` (bucket lock 7 days); the old passphrase (gpg) backup is removed from the code. Since 17 Dec 2026 (owner) also **one file per shop** under `shops/<shop code>/`, cut from the tested copy and checked, so a single shop's books can be given back. **Live since 17 Dec 2026** (PR #180; first run green: https://github.com/amn-kr/billing-erp-backups/actions/runs/50006109594, 10 shops, restore test and isolation check passed, 10 shop files checked, `daily/` 3.7 MB and `shops/` 3.5 MB in R2). On 17 Dec 2026 the owner opened the BE-1010 shop file on the Mac with the key from the locked note (67 tables); then the 17 old passphrase run files (1–17 Dec), `BACKUP_PASSPHRASE` and the key file on the Mac were deleted |
| Free-plan limits (server sleeps after 15 minutes, 0.5 GB database, short Neon restore window, …) | listed in `docs/DEPLOY.md` |

## Phase 2 — Masters ✅ (gate passed: the owner's real backup imports cleanly)
| Item | State |
|---|---|
| Database: parties, groups, addresses, contacts, items, units, categories, brands, item groups, HSN, godowns, stock ledger, adjustments, transfers, price lists, group rules, fixed prices, price history, electricians, commission rules, price PIN | done, row-level security on all |
| New shops start with the prototype's lists (taxes, groups, units, categories, price lists, Main shop, commission) | done |
| API for parties, items, stock, godowns, price lists, prices, price PIN, brand rules, settings, tax list, business details, backup, electricians, commission | done, 62 API tests |
| Importer: old app backup → new shop (checked first, all-or-nothing, refuses a shop that already has data); brings parties, items, opening stock and balances, prices, price lists (on/off), brand rules, godowns, electricians, commission, tax list, Settings switches, owner, cash in hand | done |
| Parties screen + Add party | done — 0 pixel difference at 1280/1366/1920 |
| Items screen + Add item (product, service, brands/sizes) + Adjust stock; sidebar and bell low-stock count | done — 0 pixel difference |
| Godowns + Add godown + Transfer stock | done — 0 pixel difference |
| Stock adjustments + New adjustment | done — 0 pixel difference |
| Price manager: Price View, price PIN, Price Setup (brand rules, fine-tune items), preview, undo, history, rate list (Excel / PDF / WhatsApp / print), Excel export and import, New price list | done — 0 pixel difference; Excel files match the prototype's cell for cell |
| Settings: Taxes & GST (GST/TCS/TDS, GSTIN check, live preview, tax list), Items & prices (price lists on/off), General (business details, ₹ and MRP display, payment links, Accounting module, backup & restore, start fresh, cloud sync) | done — 0 pixel difference |
| Import upload: Settings › Backup & data › Backup & restore › Restore from file takes the old app's backup | done — flow test from file to imported parties |
| "Discard this …?" question when closing a filled-in window (Enter twice / Esc) | done for Adjust stock, Start fresh and Restore; Phase 3 documents will use the same piece |
| Currency symbol switch (₹ hidden by default) works on every screen | done |
| Import Parties (Parties › ⋮, new screens, not in the prototype): choose Import from Excel (sample file, .xlsx / .csv upload, preview with OK / Rejected / Duplicate - skipped, rejected-rows file) or Bulk entry (type or paste from Excel / Google Sheets); up to 1,000 parties at once, one shared checker (GSTIN check digit, amounts with up to 2 decimals, duplicates by name or phone), saved in one transaction through Add party's own save code | built 21 Oct 2026 — unit, API and flow tests; pictures to be approved from the Linux run |
| **Gate:** a real backup file imports cleanly | ✅ the owner's backup imports cleanly (rechecked 4 Oct 2026; the file is not stored in the repository) |

### Differences from the prototype (on purpose)
- Unticking "comes in different brands or sizes" in Add item returns to the single-item form (the prototype's script crashes there).
- Document numbers are real (ADJ-0001, TRF-0001), from the active prefix of Settings › Transactions; the prototype makes up random ones.
- The price PIN is checked by the server, with the same 5 tries / 60-second wait; the prototype kept it in the browser.
- Prices are worked out with exact decimal maths, so a few prototype results that were off by 1 paisa (computer rounding) are now exact.
- The tax list shows how many of your items really use each rate (the prototype shows sample numbers). Removing a rate switches it off; it is kept for old documents.
- **Start fresh never deletes anything:** it starts a new, empty set of books (optionally with your item list) and keeps the current books in the shop menu. The prototype wiped all entries.
- **Restore from file** adds the old app's backup to empty books instead of replacing books. Backups made by the new app are restored with the hosting work (Phase 5).
- "Storage on this device" says the books are kept on the server (the prototype measured the browser's storage).
- The bell's low-stock count and the General settings button work straight away (in the prototype the count refreshed only when opened, and General needed another tab opened first).

### Owner decisions — Import Parties (21 Oct 2026)
- Party type is Customer or Supplier only; a "Both" row is rejected with a clear reason (the app has no "Both" party yet).
- Balance type shows "To receive / To pay", like the rest of the app; "To collect" is accepted as To receive.
- The prototype's ⋮ item "Import parties from Excel" is renamed "Import Parties" and opens the choice page.
- Opening balances are dated today (India time); there is no date column.
- A blank state is taken from the GSTIN; a GSTIN of another state rejects the row. Duplicates are checked against active parties only (archived names can be reused, as with Add party). Imported parties go into the General group; a blank credit limit means no limit. Existing parties are never changed.

### Owner decisions (4 Oct 2026)
- **Sample entries:** not needed. The old app's demo entries stay out of the import (the default).
- **New price list** asks for the price PIN and then opens (in the prototype it could no longer be reached). Prices lock again when it closes; the server checks the PIN too.

## Phase 3 — Transactions ✅ (gate passed: all flow tests pass against the API; merged in PR #3, 4 Oct 2026)
| Item | State |
|---|---|
| Invoice and bill maths (GST incl./excl., discounts, charges, TCS, round off, amount in words) in exact decimals | done — checked against the prototype's own maths on 4,000 generated bills |
| Database: sales and purchase documents, payments and settlements, cash and bank accounts, cheques, reconciliation, expenses, commission payouts, double-entry books | done, row-level security on all; the database refuses a journal entry that doesn't balance |
| Books: every sale, payment and return posts a balanced entry; party, cash and bank balances come from the books | done |
| Sales API: invoices (save, edit, cancel), payments received, credit notes, delivery challans, item-wise quotations; prototype checks and wording; numbers like the prototype (Q-0101, PI-, CN-, DC-, XP-) | done, API tests |
| Importer: invoices, payments, returns, challans and item-wise quotations from old backups | done — dues, stock and balances match the prototype's own figures for the same backup |
| Sales invoices screen (filters, actions menu, preview, cancel, history) | done — 0 pixel difference at 1280/1366/1920 |
| Payments received + Receive payment | done — 0 pixel difference |
| Credit notes + New credit note | done — 0 pixel difference |
| Delivery challans + New challan + print view | done — 0 pixel difference |
| Invoice editor: party, rapid entry, items grid, discount & charges, payment, save / save & new / save & print, edit, copy, from challan, credit-limit question | done — 0 pixel difference at 1280/1366/1920 (new, filled, charges, payment, footer); flow test saves an invoice and opens it again |
| Several open bills (tabs) in the invoice editor | done — tests for the owner's four rules (see below) |
| Editor extras: tools pop-up (transport, terms, description, attachments, profit & loss), referral (add electrician, commission on this bill), previous rates, import from quotation, Quick sale (⚡ / Alt+N) | done — matching screenshots at 1280/1366/1920; flow tests for saving |
| Quotations page: brand-wise grid (rows × brand ranges, rates from Price manager, totals and "Lowest"), saved list, convert to invoice with the chosen brand, add range / row / item, referral, WhatsApp / PDF / Excel; item-wise quotations in the editor; brand-wise quotations and the grid come across from old backups | done — matching screenshots at 1280/1366/1920; API, importer and flow tests (save → convert → locked) |
| Purchases API: bills, orders, debit notes, payments made; stock, dues and books; last purchase rates per supplier | done, API tests |
| Importer: purchase bills, orders, debit notes and payments made from old backups (the old app's demo orders are left out) | done — balances, stock and next numbers match the prototype's figures |
| Purchase bills, Purchase orders, Payments made, Debit notes, document view, Record payment made | done — matching screenshots at 1280/1366/1920 |
| Purchase editor (bill / order / debit note): supplier and item search, stock before → after, price changes, payment made with the bill, dues button, convert an order, return goods | done — matching screenshots at 1280/1366/1920; flow tests save each kind |
| Bell: overdue purchase bills and sales invoices | done |
| Banking & cash: Bank accounts and Cash in hand pages (cards, money book, periods), add / edit account, Move money, Count cash; accounts and hand entries come across from old backups | done — matching screenshots at 1280/1366/1920; API, importer and flow tests; imported balances match the prototype's |
| Expenses: list with category breakdown, Add / Edit expense (lines, GST input credit, paid from cash / bank / cheque), categories window; cash-book shop expenses, salary and bank charges listed too; expenses and categories come across from old backups | done — matching screenshots at 1280/1366/1920; API, importer and flow tests |
| Cheques (received / issued, deposited or cleared, bounced with bank charges, undo) and Reconciliation (statement date and balance, tick entries, difference); cheque states come across from old backups | done — matching screenshots at 1280/1366/1920; API, importer and flow tests |
| Electrician commission page: commission on referred bills less returns, earned as customers pay, pay in cash / UPI / bank or adjust against his own bills, electrician details, add / edit, commission rules; payouts come across from old backups | done — matching screenshots at 1280/1366/1920; API, importer and flow tests; imported figures match the prototype's |
| The prototype's own business-flow checks (`reference/tests/flows.js`) ported: sale raises the balance, cash payment settles it and reaches the cash book, credit note gives credit, purchase bill and payment made, expense lowers cash, challan → invoice, closing a bill asks first, bill number not used up, reload keeps data and screen, quoted names are safe | done — `apps/web/e2e/proto-flows.spec.ts`, 12 checks pass against the API. "No bill tabs" is replaced by the bill-tab rules (owner's request); "party statement = balance" moves to the Phase 4 statement report |
| Owner's real backup with all documents | imports cleanly; invoices, cash, bank and commission match the old app's own figures once its demo data is set aside (the owner decided how demo data and the default bank are handled — see Owner decisions below) |
| A bounced customer cheque as its own line in Receive payment (the customer's balance already goes up) | later |
| CI reliability: screenshot tests wait until the page is still (fixes the failure on main after PR #2) | done here; confirmed by CI on the Phase 3 pull request |

### Differences from the prototype (on purpose)
- **Invoices are never deleted.** "Delete" in the invoice menu is greyed out ("cancel instead"); cancelling keeps the record, returns stock and turns money received into an advance.
- Escape closes the invoice preview and the small confirmation window, as in the prototype (the rebuild had missed this).
- **Quotations are cancelled, never deleted.** The "×" in Saved quotations asks "Cancel?"; the quotation leaves the list and stays in the books. The list shows the newest first (the prototype lists them in the order it stored them).
- Opening Referral or a window on the Quotation page closes the share menu and the ranges list (the prototype left them open underneath).
- **Import from quotation keeps the quoted rates.** When the quotation's customer is filled in for you, the prototype re-prices every line from the price list, losing the rates its own message promises; the rebuild applies the price list only to lines that were already on the invoice.
- **Prototype reload quirks are not copied.** When the old app reopens its saved data it replays a debit note before the bill it was made against (so the note stops reducing that bill) and counts some saved sales twice in an item's stock. The rebuild keeps the figures the old app showed right after saving; the screenshot tests put the prototype back in that state before comparing.
- **Bank and cash entries typed by hand are cancelled, never deleted.** The entry window's button reads "Cancel entry" (the prototype says "Delete entry"); the entry leaves the book and stays in the records.
- **Expenses are cancelled, never deleted.** The edit window's button reads "Cancel expense" (the prototype says "Delete"); the money goes back into its account and the record stays.
- **No demo dates in cheques and reconciliation.** The prototype treats every cheque dated before 20 Sep 2026 as already cleared, and starts reconciliation with entries up to 25 Sep 2026 ticked and a demo statement balance. The rebuild starts cheques as pending and reconciliation with nothing ticked (statement date: the last day of last month). The screenshot tests start the prototype the same way. Your own backup has no cheques affected by this.
- **Expense numbers start at EXP-0001.** The prototype's first expense is EXP-0002 (it counts from "1 + 1"); numbers from an old backup are kept as they were.
- **Demo bank accounts are not brought across.** A shop that did not start fresh carries the old app's demo HDFC / SBI accounts and four demo entries; the import leaves them out unless the demo data is asked for. A demo account that one of your own entries uses is kept with a zero opening balance, and the import says so.
- **The demo default bank is kept when it received your money.** If your own sales, payments or expenses used UPI, card or bank, the old app put that money in its demo default bank (HDFC Bank). The import keeps that account with a zero opening balance and says so, so the money doesn't show up as cash.
- **Old bills that saved the base rate but not the commission** get the commission worked out the same way the old app worked it out when saving. **Two bills that shared a receipt number** keep both receipts; the second becomes e.g. PI-0629/2, and the import says so.
- Adding an electrician links them to the customer with the same mobile or name, or adds them as a party in "Electricians" (15 days' credit), as the prototype does; party names stay unique.

**Known occasional test flake:** the first Quotations screenshot at 1366 px came out a different size once in a full run and passed on re-run; watching it.

### Owner decisions (Phase 3)
- **Screenshot comparison allows tiny text-edge differences.** Chrome sometimes shades the edges of the same letters differently between runs, or rounds a line of text that sits on a half pixel to the pixel above or below. A differing pixel is forgiven only when its colour is one already present within 2 pixels of that spot in the other picture (a letter edge), and at most 0.5% of the picture, never more than 1,500 pixels (a few short lines of text), may be forgiven. Sizes must match exactly; any colour change on a flat area, and anything bigger, still fails. Forgiven pixels show in blue in the diff pictures (real differences in red). Rule and checks: `apps/web/e2e/compare.ts`.
- **A plain click on a sales invoice row opens its preview** (the right-click menu stays). In the prototype only the menu opened it.
- **Several bills open at once, one tab each** (the prototype had removed this; its own test checks for "no bill tabs", which the port will turn round). The tabs use the prototype's leftover bill-tab styles; the screenshot test copies the strip into the prototype so the rest is still compared pixel for pixel. Rules, each with a test:
  1. Closing the last tab just closes the editor — no new bill opens and no number is used.
  2. Closing a tab never changes or overwrites another open bill (every change is tied to its own tab).
  3. A sale number is used only when the bill is saved. Unsaved bills show the next number; when another bill is saved first, they move on to the following one. A number you type yourself is kept.
  4. A tab with unsaved changes asks "Discard this bill?" before closing (the back arrow closes the bill on screen the same way).
- Open bills stay while you visit other screens and come back with "New invoice"; they are kept in this browser window only (not on the server), and are cleared on sign-out or when switching shop. Saving a bill while others are open shows the saved invoice over the editor; saving the last one goes to the sales list as before.
- **Demo customers and items used for real count only the shop's own documents** (owner, 4 Oct 2026). The old app's built-in demo history for them (made-up sales, purchases and payments) is not brought across, so their balances and stock are opening figures plus the shop's own documents. Money received above an invoice's total settles the shop's own older bills (so the owner's INV-0414 shows paid, where the old app used that money on demo bills).

## Phase 4 — Reports + Home ✅ (gate passed on the owner's backup, 4 Oct 2026)
Scope set by the owner: only the 9 reports that already work in the prototype, plus Home. GST reports, stock reports and the ~30 placeholder reports stay on hold.

**Gate ("figures match the pilot"):** the owner decided on 4 Oct 2026 that their own shop's backup alone is the pilot, since no other shop uses the app yet. Result on that backup (checked locally, the backup is never committed):
- All 6 of the shop's own parties: the statement closes on the party balance in the books (6/6), and 5/6 match the prototype's statement and sale / purchase figures exactly.
- The 6th is listed twice in the old app under the same name (one copy holds the bills); the import merges exact duplicates (Phase 2), so the rebuild shows both together — the same closing balance the old app shows on the copy with the bills.
- Expenses: the old app lists 16, all of them its built-in demo expenses and demo cash-book entries; the shop has none of its own, so the rebuild shows none (demo data stays out, owner decision).

| Item | State |
|---|---|
| Reports screen: the prototype's catalogue of 39 reports with search, sidebar sections, hide / show the list; reports not rebuilt show the prototype's "This report is being built" | done — 0 pixel difference at 1280/1366/1920 |
| Party Statement (party, period, show items, opening / closing, overdue; print, PDF, Excel, WhatsApp) | done — 0 pixel difference; API test: every statement closes on the party balance in the books |
| Party wise Profit & Loss, All parties, Party Report By Item, Sale Purchase By Party, Sale Purchase By Party Group | done — 0 pixel difference; figures match the prototype's for the same books |
| Expense, Expense Category Report, Expense Item Report | done — 0 pixel difference |
| Links: a statement row opens the invoice, receipt or credit note; a report row opens the party's statement, the expense or the book entry; Parties page "Statement" opens the report | done — flow tests |
| Home: seven tiles, recent invoices, receivables by age, top selling items, quick actions, cash & bank, GST this month, low stock — all from the books | done — 0 pixel difference at 1280/1366/1920 (brand-new shop and a shop with books) |
| Home redesign, owner's "Sample A" (17 Dec 2026): six tiles (today's sales, this month's sales, stock value, receivables, payables, cash & bank), sales this year by month against last year, stock value by category, low stock, highest dues, top parties by sales, top selling items, cash & bank by account, "Needs a look" (GST, out of stock, overdue, bills due this week, cheques, expiring stock, expenses) | done — checked in the browser at 1440, 1280 and 1024 px, light and dark; flow tests for Home pass |

### Differences from the prototype (on purpose)
- **Purchase bill lines in a party statement show their rate and amount.** With "Show items" ticked, the prototype shows "NaN" for purchase bill lines; the rebuild shows the real figures.
- **A cancelled invoice is not a top seller.** The prototype's "Top selling items" on Home still counts the items of a cancelled invoice.
- **Home is the owner's "Sample A" layout (17 Dec 2026), not the prototype's.** The figures that were already on Home keep their rules. The new ones are plain sums: this month's sales (invoice totals, against the same days of last month), stock value by category (each item's stock value, as on the Items page), sales by month this year against last year, top parties by invoice totals this year, and the oldest unpaid bill of each party. Recent invoices, receivables by age and quick actions are no longer on Home (the Sales list, the Sale Aging report and the hero buttons cover them). Profit and "money received by mode" from the sample are left out until the Profit And Loss report is built.
- **Recent invoices on Home show how a bill was actually paid.** For a bill paid later, the prototype shows the payment choice left in the bill editor (e.g. "UPI" for a bill settled by a commission adjustment); the rebuild shows the real way it was paid ("Commission adjust", or "Cash" when it was settled by extra cash taken on another bill).

- **Profit uses the purchase-rate lots, not one purchase price (owner's rule, Oct 2026).** A sale's cost is what the lots it used up cost, oldest first — the same lot calculation as the stock value (`costOfGoods` in `packages/shared/src/stock.ts`, read through `goodsCosts` / `draftSaleCosts` in `apps/api/src/modules/stock/stock-value.ts`). A sale return gives back the cost of the lots its invoice used; an edit or cancel works the cost out again; a late bill can change older sales' profit. Stock that came in without a purchase rate costs 0 for profit (no fallback), and stock sold beyond what was in costs 0 until the purchase that fills it is entered. Today this is the sale editor's "Profit & loss · this bill" pop-up (one row per lot rate each line used) and Party wise Profit & Loss. **Any profit report built later must take its cost from this same calculation** — `apps/api/test/one-stock-value.test.ts` fails if a file multiplies a quantity by the purchase price on its own.

## GST data for the returns (Dec 2026)
What GSTR-1 and GSTR-3B need from the books. A shop that changes no setting gets the same totals as before; saved documents are not rewritten.

| Part | How it works |
|---|---|
| Bill discount by line | Worked out when needed (`netLines` in `packages/shared/src/gst.ts`), not stored. The printed "GST rate" table uses it, so it adds up to the bill's own tax. |
| GST on transport and labour | Off by default. Sales follow Settings › Taxes & GST; a saved bill keeps the choice it was made with. Purchases have a tick on each bill. The bank commission is not taxed. |
| HSN and units | A missing HSN does not stop a save; GST › GST Check lists it. Each unit has a GST portal unit (UQC). |
| Nil, exempt, non-GST | Chosen in the item's GST rate list and saved on every line (`tax_class`). |
| SEZ and overseas | Always IGST, in any state. Credit notes use the same tax as their invoice. |
| Supplier details | Purchase bills have the supplier's bill date; expenses have the supplier's GSTIN (another state = input IGST). |
| Party's GSTIN | Kept on the document as it was when saved. Older documents use the party's own. |
| Reverse charge | A tick on purchase bills and expenses (shown when the setting is on). The supplier is owed the value without GST; the GST is a liability (`rcm_payable`) and an input credit. A debit note follows its bill. |
| Filed months | GST › GST Check: the owner marks a month as filed. Invoices, credit notes, purchase bills, debit notes and expenses with GST dated in it can't be added, changed, cancelled or deleted until the owner reopens it. Importing an old backup is not blocked. |

**Not done yet:** the Composition returns (CMP-08, GSTR-4), SEZ with or without payment of tax (LUT), blocked input credit, and the phone app's screens for the new GST fields. The phone's sale bill now works out GST on transport and labour, and IGST for SEZ and overseas parties, exactly like the server (19 Dec 2026), and its printed GST table counts the bill discount and taxed charges like the web's. Reverse charge and GST on charges for purchases are in the phone's maths too; their screens come with 8.7.

### GSTR-1 (Dec 2026)
GST › GSTR-1, `GET /gst/gstr1?month=`, worked out by `gstr1()` in `packages/shared/src/gstr1.ts`.

| Part | How it works |
|---|---|
| Settings › Taxes & GST | Turnover last year (up to or above ₹5 crore) and GST returns (every month or quarter). Defaults: up to ₹5 crore, every month. Above ₹5 crore it is always monthly and HSN needs 6 digits instead of 4. |
| Month or quarter | GSTR-1, GST Check, Mark as filed, and the due dates on Home and the bell all follow the setting. |
| Tables | 4 and 6B (GSTIN and SEZ), 5 (large, above ₹1 lakh), 6A (exports), 7 (others), 8 (nil, exempt, non-GST), 9B (credit notes), 12 (HSN, with and without GSTIN), 13 (numbers used; cancelled and deleted ones count as cancelled). |
| Excel | Sheets and headings like the GST portal's offline tool. **Not yet tried in the tool or on the portal.** The portal's JSON file is not made. |
| Not included | Corrections to filed periods, GST on advances, sales through marketplaces, shipping bill details, cess, and the optional monthly invoice upload (IFF) for quarterly filers. |
| Composition shops | They don't file GSTR-1; the page says so. |

### GSTR-3B (Dec 2026)
GST › GSTR-3B, `GET /gst/gstr3b?month=`, worked out by `gstr3b()` and `gstOffset()` in `packages/shared/src/gstr3b.ts`.

| Part | How it works |
|---|---|
| Sales (3.1, 3.2) | Taken from the GSTR-1 tables, so the two returns always agree. |
| Input credit (4) | Purchase bills less debit notes, and expenses. **GST on a bill or expense with no supplier's GSTIN is not claimed**; it has its own line. The books still show it as input credit until the GSTIN is added. |
| Reverse charge | In 3.1(d) and as credit in 4(A)(3); always paid in cash. |
| Overseas suppliers | Their tax goes to import of goods, or import of services when under reverse charge. |
| Payment | An estimate, in the law's order: IGST credit first, then CGST and SGST; CGST never pays SGST. Credit already on the portal is typed on the page and is not saved. |
| Not included | Credit to be given up (4B, such as section 17(5)), matching with GSTR-2B, interest, late fee, and tax paid in the first two months of a quarter. |

## How the GitHub check (CI) works
**Since 16 Dec 2026** the picture tests are off, so a full check is shorter than the times below.

**Live since 21 Oct 2026 (PR #48):** a full check then took about 17–19 minutes (it was about 54); a PR that changes only docs takes about 5.

`.github/workflows/ci.yml` runs on every pull request and on every push to main. Since Oct 2026 it runs on
six free GitHub machines at the same time instead of one (same tests, same pictures, about 20 minutes instead of about 54):

| Job (as GitHub lists it) | What it does |
|---|---|
| What changed | Lists the changed files. If only `docs/` or `.md` files changed, the browser tests are skipped (everything else still runs). |
| Quick checks (brand, typecheck, unit and API tests, build) | The fast checks, about 4 minutes, so a mistake there shows early. |
| Browser tests (part 1 of 4) … (part 4 of 4) | The Playwright flow tests, split into 4 parts by test file (`--shard`). Each part has its own machine and its own fresh database. A failing part does not stop the others. |
| **test** | The required check of the `protect main` ruleset. It always runs, waits for all the jobs above and is green only when every one of them passed. Anything failed, cancelled or skipped by mistake makes it red (`.github/scripts/gate.sh`). |
| Same files already tested on the PR? / Full check skipped … | After a merge to main only: if a green PR run already tested exactly these files, the other jobs are skipped and `test` is green at once. |

**What failed in a run:** on the run's page, under *Artifacts*, download **browser-failures** (one folder for each failed part).

**Re-running only the part that failed:** open the run on GitHub and click **Re-run jobs › Re-run failed jobs**. GitHub
re-runs only the red part(s) and then `test`; the parts that passed are not run again.
