-- Fill a purchase bill from a photo or PDF (owner, 27 Dec 2026). Each reading costs the software owner a little,
-- so it is counted: how many bills a shop read this month, and what all shops together cost this month.
-- No photo and nothing read from a bill is stored. Only adds; nothing existing changes.

-- the shop's own monthly limit, set in the owner panel; empty = the server's usual limit for its plan
ALTER TABLE "businesses" ADD COLUMN "bill_scan_limit" INTEGER;
ALTER TABLE "businesses" ADD CONSTRAINT "businesses_bill_scan_limit_check" CHECK ("bill_scan_limit" IS NULL OR "bill_scan_limit" BETWEEN 0 AND 100000);

-- bills read by a shop in a month (2026-12, India)
CREATE TABLE "bill_scan_counts" (
  "business_id" UUID NOT NULL REFERENCES "businesses"("id") ON DELETE CASCADE,
  "month"       TEXT NOT NULL,
  "used"        INTEGER NOT NULL DEFAULT 0 CHECK ("used" >= 0),
  PRIMARY KEY ("business_id", "month")
);
ALTER TABLE "bill_scan_counts" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "bill_scan_counts" FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_scan_counts_tenant ON "bill_scan_counts" USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
-- the owner panel shows the count; it can't change it
CREATE POLICY bill_scan_counts_owner_read ON "bill_scan_counts" FOR SELECT USING (app_owner_admin_id() IS NOT NULL);
GRANT SELECT, INSERT, UPDATE ON "bill_scan_counts" TO erp_app;

-- what all shops' readings cost in a month, in millionths of a US dollar; holds nothing about any shop
CREATE TABLE "bill_scan_spend" (
  "month"     TEXT PRIMARY KEY,
  "micro_usd" BIGINT NOT NULL DEFAULT 0 CHECK ("micro_usd" >= 0)
);
GRANT SELECT, INSERT, UPDATE ON "bill_scan_spend" TO erp_app;

-- To undo: DROP TABLE "bill_scan_spend"; DROP TABLE "bill_scan_counts"; ALTER TABLE "businesses" DROP COLUMN "bill_scan_limit";
