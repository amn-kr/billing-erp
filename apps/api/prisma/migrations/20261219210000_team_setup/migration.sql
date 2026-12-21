-- Team setup (owner, 19 Dec 2026): staff, attendance, salaries and advances, beats and visits.
-- Adds new tables and permissions only. No saved document or total changes.

-- ── who may use it (must match DEFAULT_ROLE_PERMISSIONS in packages/shared; an API test checks this)
ALTER TABLE roles NO FORCE ROW LEVEL SECURITY;
ALTER TABLE role_permissions NO FORCE ROW LEVEL SECURITY;
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, p FROM roles, unnest(ARRAY['team.view', 'beats.work']) AS p WHERE business_id IS NULL AND key IN ('owner', 'manager');
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, 'payroll.manage' FROM roles WHERE business_id IS NULL AND key = 'owner';
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, 'beats.work' FROM roles WHERE business_id IS NULL AND key = 'field_salesman';
ALTER TABLE role_permissions FORCE ROW LEVEL SECURITY;

CREATE TABLE "staff" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "user_id" UUID,
    "name" TEXT NOT NULL,
    "phone" TEXT NOT NULL DEFAULT '',
    "job" TEXT NOT NULL DEFAULT '',
    "salary" DECIMAL(14,2) NOT NULL DEFAULT 0,
    "target" DECIMAL(14,2) NOT NULL DEFAULT 0,
    "joined_on" DATE NOT NULL,
    "left_on" DATE,
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "staff_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "attendance" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "staff_id" UUID NOT NULL,
    "date" DATE NOT NULL,
    "mark" TEXT,
    "started_at" TIMESTAMPTZ(6),
    "ended_at" TIMESTAMPTZ(6),
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "attendance_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "staff_payments" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "staff_id" UUID NOT NULL,
    "kind" TEXT NOT NULL,
    "month" TEXT NOT NULL DEFAULT '',
    "date" DATE NOT NULL,
    "mode" TEXT NOT NULL,
    "earned" DECIMAL(14,2) NOT NULL DEFAULT 0,
    "bonus" DECIMAL(14,2) NOT NULL DEFAULT 0,
    "advance_cut" DECIMAL(14,2) NOT NULL DEFAULT 0,
    "amount" DECIMAL(14,2) NOT NULL,
    "note" TEXT NOT NULL DEFAULT '',
    "expense_id" UUID,
    "cancelled_at" TIMESTAMPTZ(6),
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "staff_payments_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "beats" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "name" TEXT NOT NULL,
    "archived_at" TIMESTAMPTZ(6),
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "beats_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "beat_plans" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "beat_id" UUID NOT NULL,
    "staff_id" UUID,
    "from_date" DATE NOT NULL,
    "to_date" DATE,
    "days" JSONB NOT NULL,
    "party_ids" JSONB NOT NULL,
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "beat_plans_pkey" PRIMARY KEY ("id")
);
CREATE TABLE "beat_visits" (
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

    CONSTRAINT "beat_visits_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "staff_business_id_user_id_key" ON "staff"("business_id", "user_id");
CREATE INDEX "attendance_business_id_date_idx" ON "attendance"("business_id", "date");
CREATE UNIQUE INDEX "attendance_staff_id_date_key" ON "attendance"("staff_id", "date");
CREATE UNIQUE INDEX "staff_payments_expense_id_key" ON "staff_payments"("expense_id");
CREATE INDEX "staff_payments_business_id_staff_id_idx" ON "staff_payments"("business_id", "staff_id");
CREATE INDEX "beats_business_id_idx" ON "beats"("business_id");
CREATE INDEX "beat_plans_business_id_beat_id_idx" ON "beat_plans"("business_id", "beat_id");
CREATE INDEX "beat_visits_business_id_date_idx" ON "beat_visits"("business_id", "date");
CREATE UNIQUE INDEX "beat_visits_staff_id_party_id_date_key" ON "beat_visits"("staff_id", "party_id", "date");
ALTER TABLE "staff" ADD CONSTRAINT "staff_business_id_fkey" FOREIGN KEY ("business_id") REFERENCES "businesses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "attendance" ADD CONSTRAINT "attendance_staff_id_fkey" FOREIGN KEY ("staff_id") REFERENCES "staff"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "staff_payments" ADD CONSTRAINT "staff_payments_staff_id_fkey" FOREIGN KEY ("staff_id") REFERENCES "staff"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "staff_payments" ADD CONSTRAINT "staff_payments_expense_id_fkey" FOREIGN KEY ("expense_id") REFERENCES "expenses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beats" ADD CONSTRAINT "beats_business_id_fkey" FOREIGN KEY ("business_id") REFERENCES "businesses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_plans" ADD CONSTRAINT "beat_plans_beat_id_fkey" FOREIGN KEY ("beat_id") REFERENCES "beats"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_visits" ADD CONSTRAINT "beat_visits_staff_id_fkey" FOREIGN KEY ("staff_id") REFERENCES "staff"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "beat_visits" ADD CONSTRAINT "beat_visits_party_id_fkey" FOREIGN KEY ("party_id") REFERENCES "parties"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "attendance" ADD CONSTRAINT "attendance_mark_check" CHECK ("mark" IN ('present', 'half', 'absent', 'leave'));
ALTER TABLE "staff_payments" ADD CONSTRAINT "staff_payments_kind_check" CHECK ("kind" IN ('advance', 'salary'));

-- ── everyone already in a team gets a staff record, from the day they joined
ALTER TABLE memberships NO FORCE ROW LEVEL SECURITY;
INSERT INTO staff (business_id, user_id, name, joined_on, left_on, created_by)
SELECT m.business_id, m.user_id, COALESCE(NULLIF(m.display_name, ''), NULLIF(u.name, ''), u.email), (m.created_at AT TIME ZONE 'Asia/Kolkata')::date,
  CASE WHEN m.status = 'active' THEN NULL ELSE (COALESCE(m.removed_at, m.updated_at) AT TIME ZONE 'Asia/Kolkata')::date END, m.created_by
FROM memberships m JOIN roles r ON r.id = m.role_id JOIN users u ON u.id = m.user_id WHERE r.key <> 'owner';
ALTER TABLE memberships FORCE ROW LEVEL SECURITY;
ALTER TABLE roles FORCE ROW LEVEL SECURITY;

-- ── each shop sees only its own, and every change goes into the backup
ALTER TABLE staff ENABLE ROW LEVEL SECURITY;
ALTER TABLE staff FORCE ROW LEVEL SECURITY;
CREATE POLICY staff_tenant ON staff USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON staff TO erp_app;
CREATE TRIGGER staff_backup AFTER INSERT OR UPDATE OR DELETE ON staff FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE attendance ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance FORCE ROW LEVEL SECURITY;
CREATE POLICY attendance_tenant ON attendance USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON attendance TO erp_app;
CREATE TRIGGER attendance_backup AFTER INSERT OR UPDATE OR DELETE ON attendance FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE staff_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE staff_payments FORCE ROW LEVEL SECURITY;
CREATE POLICY staff_payments_tenant ON staff_payments USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON staff_payments TO erp_app;
CREATE TRIGGER staff_payments_backup AFTER INSERT OR UPDATE OR DELETE ON staff_payments FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE beats ENABLE ROW LEVEL SECURITY;
ALTER TABLE beats FORCE ROW LEVEL SECURITY;
CREATE POLICY beats_tenant ON beats USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON beats TO erp_app;
CREATE TRIGGER beats_backup AFTER INSERT OR UPDATE OR DELETE ON beats FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE beat_plans ENABLE ROW LEVEL SECURITY;
ALTER TABLE beat_plans FORCE ROW LEVEL SECURITY;
CREATE POLICY beat_plans_tenant ON beat_plans USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON beat_plans TO erp_app;
CREATE TRIGGER beat_plans_backup AFTER INSERT OR UPDATE OR DELETE ON beat_plans FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
ALTER TABLE beat_visits ENABLE ROW LEVEL SECURITY;
ALTER TABLE beat_visits FORCE ROW LEVEL SECURITY;
CREATE POLICY beat_visits_tenant ON beat_visits USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON beat_visits TO erp_app;
CREATE TRIGGER beat_visits_backup AFTER INSERT OR UPDATE OR DELETE ON beat_visits FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
