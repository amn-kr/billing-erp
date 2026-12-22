-- The salesman's beats (owner, 22 Dec 2026): why there was no payment, and asking to move a customer
-- to another beat. Adds two new tables only. No saved document, beat or total changes.
CREATE TABLE "beat_no_payments" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "staff_id" UUID NOT NULL,
    "party_id" UUID NOT NULL,
    "date" DATE NOT NULL,
    "reason" TEXT NOT NULL,
    "note" TEXT NOT NULL DEFAULT '',
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "beat_no_payments_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "beat_shifts" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "staff_id" UUID NOT NULL,
    "party_id" UUID NOT NULL,
    "from_beat_id" UUID NOT NULL,
    "to_beat_id" UUID NOT NULL,
    "reason" TEXT NOT NULL,
    "note" TEXT NOT NULL DEFAULT '',
    "status" TEXT NOT NULL DEFAULT 'pending',
    "starts_on" DATE,
    "decided_by" UUID,
    "decided_at" TIMESTAMPTZ(6),
    "decide_note" TEXT NOT NULL DEFAULT '',
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "beat_shifts_pkey" PRIMARY KEY ("id")
);
CREATE INDEX "beat_no_payments_business_id_date_idx" ON "beat_no_payments"("business_id", "date");
CREATE UNIQUE INDEX "beat_no_payments_staff_id_party_id_date_key" ON "beat_no_payments"("staff_id", "party_id", "date");
CREATE INDEX "beat_shifts_business_id_status_idx" ON "beat_shifts"("business_id", "status");
-- a customer waits for one answer at a time
CREATE UNIQUE INDEX "beat_shifts_one_pending" ON "beat_shifts"("business_id", "party_id") WHERE "status" = 'pending';
ALTER TABLE "beat_shifts" ADD CONSTRAINT "beat_shifts_status_check" CHECK ("status" IN ('pending', 'approved', 'rejected', 'withdrawn'));
ALTER TABLE "beat_no_payments" ADD CONSTRAINT "beat_no_payments_staff_id_fkey" FOREIGN KEY ("staff_id") REFERENCES "staff"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_no_payments" ADD CONSTRAINT "beat_no_payments_party_id_fkey" FOREIGN KEY ("party_id") REFERENCES "parties"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_shifts" ADD CONSTRAINT "beat_shifts_staff_id_fkey" FOREIGN KEY ("staff_id") REFERENCES "staff"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_shifts" ADD CONSTRAINT "beat_shifts_party_id_fkey" FOREIGN KEY ("party_id") REFERENCES "parties"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_shifts" ADD CONSTRAINT "beat_shifts_from_beat_id_fkey" FOREIGN KEY ("from_beat_id") REFERENCES "beats"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_shifts" ADD CONSTRAINT "beat_shifts_to_beat_id_fkey" FOREIGN KEY ("to_beat_id") REFERENCES "beats"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- each shop sees only its own, and every change goes into the backup
ALTER TABLE beat_no_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE beat_no_payments FORCE ROW LEVEL SECURITY;
CREATE POLICY beat_no_payments_tenant ON beat_no_payments USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON beat_no_payments TO erp_app;
CREATE TRIGGER beat_no_payments_backup AFTER INSERT OR UPDATE OR DELETE ON beat_no_payments FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE beat_shifts ENABLE ROW LEVEL SECURITY;
ALTER TABLE beat_shifts FORCE ROW LEVEL SECURITY;
CREATE POLICY beat_shifts_tenant ON beat_shifts USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON beat_shifts TO erp_app;
CREATE TRIGGER beat_shifts_backup AFTER INSERT OR UPDATE OR DELETE ON beat_shifts FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
