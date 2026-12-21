-- Staff roles, payments that wait for approval, and sale orders (owner, 18 Dec 2026).
-- Adds new rows, one new table and one new kind of document. No saved document or total changes.

-- ── roles: what each may do (must match DEFAULT_ROLE_PERMISSIONS in packages/shared; an API test checks this)
ALTER TABLE roles NO FORCE ROW LEVEL SECURITY;
ALTER TABLE role_permissions NO FORCE ROW LEVEL SECURITY;
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, p FROM roles, unnest(ARRAY['customers.create', 'statement.view', 'sales.edit_all', 'orders.view', 'orders.create', 'receipts.create', 'receipts.request', 'receipts.manage']) AS p WHERE business_id IS NULL AND key IN ('owner', 'manager');
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, p FROM roles, unnest(ARRAY['statement.view', 'orders.view']) AS p WHERE business_id IS NULL AND key = 'accountant';
-- Billing Staff: no cash and bank any more; payments, customers and sale orders added
DELETE FROM role_permissions WHERE permission = 'money.view' AND role_id IN (SELECT id FROM roles WHERE business_id IS NULL AND key = 'billing_staff');
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, p FROM roles, unnest(ARRAY['customers.create', 'orders.view', 'orders.create', 'receipts.create']) AS p WHERE business_id IS NULL AND key = 'billing_staff';
UPDATE roles SET name = 'Billing Staff' WHERE business_id IS NULL AND key = 'billing_staff';
INSERT INTO roles (business_id, key, name) VALUES (NULL, 'field_salesman', 'Field Salesman');
INSERT INTO role_permissions (role_id, business_id, permission) SELECT id, NULL, p FROM roles, unnest(ARRAY['business.view', 'masters.view', 'statement.view', 'orders.view', 'orders.create', 'receipts.request']) AS p WHERE business_id IS NULL AND key = 'field_salesman';
ALTER TABLE roles FORCE ROW LEVEL SECURITY;
ALTER TABLE role_permissions FORCE ROW LEVEL SECURITY;

-- ── sale orders: a kind of sales document that changes neither stock nor dues
ALTER TABLE sales_documents DROP CONSTRAINT sales_documents_kind;
ALTER TABLE sales_documents ADD CONSTRAINT sales_documents_kind CHECK (kind IN ('quotation', 'challan', 'invoice', 'credit_note', 'order'));

-- ── payments a salesman took, waiting for the owner or a manager.
-- Kept apart from payments on purpose: until one is approved no list, report or balance can count it.
CREATE TABLE "receipt_requests" (
    "id" UUID NOT NULL DEFAULT gen_random_uuid(),
    "business_id" UUID NOT NULL,
    "number" TEXT NOT NULL,
    "date" DATE NOT NULL,
    "party_id" UUID NOT NULL,
    "amount" DECIMAL(14,2) NOT NULL,
    "mode" TEXT NOT NULL,
    "account_id" UUID,
    "reference" TEXT NOT NULL DEFAULT '',
    "notes" TEXT NOT NULL DEFAULT '',
    "allocations" JSONB NOT NULL DEFAULT '[]',
    "status" TEXT NOT NULL DEFAULT 'pending' CONSTRAINT "receipt_requests_status_check" CHECK ("status" IN ('pending', 'approved', 'rejected')),
    "edit_allowed" BOOLEAN NOT NULL DEFAULT false,
    "payment_id" UUID,
    "decided_by" UUID,
    "decided_at" TIMESTAMPTZ(6),
    "decide_note" TEXT NOT NULL DEFAULT '',
    "created_by" UUID NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "receipt_requests_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "receipt_requests_business_id_number_key" ON "receipt_requests"("business_id", "number");
CREATE UNIQUE INDEX "receipt_requests_payment_id_key" ON "receipt_requests"("payment_id");
CREATE INDEX "receipt_requests_business_id_status_idx" ON "receipt_requests"("business_id", "status");
CREATE INDEX "receipt_requests_business_id_party_id_idx" ON "receipt_requests"("business_id", "party_id");
ALTER TABLE "receipt_requests" ADD CONSTRAINT "receipt_requests_business_id_fkey" FOREIGN KEY ("business_id") REFERENCES "businesses"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "receipt_requests" ADD CONSTRAINT "receipt_requests_party_id_fkey" FOREIGN KEY ("party_id") REFERENCES "parties"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "receipt_requests" ADD CONSTRAINT "receipt_requests_payment_id_fkey" FOREIGN KEY ("payment_id") REFERENCES "payments"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

ALTER TABLE receipt_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE receipt_requests FORCE ROW LEVEL SECURITY;
CREATE POLICY receipt_requests_tenant ON receipt_requests USING (business_id = app_business_id()) WITH CHECK (business_id = app_business_id());
GRANT SELECT, INSERT, UPDATE ON receipt_requests TO erp_app;
CREATE TRIGGER receipt_requests_backup AFTER INSERT OR UPDATE OR DELETE ON receipt_requests FOR EACH ROW EXECUTE FUNCTION log_change('business_id');
