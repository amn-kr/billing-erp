-- GST data the returns need (owner, 16 Dec 2026). Additive only: every new column is empty or off,
-- so saved documents, totals and the books stay exactly as they are.

-- GST on transport and labour. On a sale it follows Settings › Taxes & GST when the bill is made; on a purchase it is ticked per bill.
ALTER TABLE "sales_documents" ADD COLUMN "charge_gst" BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE "purchase_documents" ADD COLUMN "charge_gst" BOOLEAN NOT NULL DEFAULT false;

-- The party's GSTIN and GST type when the document was saved. NULL = saved before this was kept (the party's own is used).
ALTER TABLE "sales_documents" ADD COLUMN "party_gstin" TEXT, ADD COLUMN "party_gst_type" TEXT;
ALTER TABLE "purchase_documents" ADD COLUMN "party_gstin" TEXT, ADD COLUMN "party_gst_type" TEXT;

-- Nil-rated, exempt or outside GST, for items and lines at 0%.
ALTER TABLE "items" ADD COLUMN "tax_class" TEXT NOT NULL DEFAULT '' CONSTRAINT "items_tax_class_check" CHECK ("tax_class" IN ('', 'exempt', 'nongst'));
ALTER TABLE "sales_document_lines" ADD COLUMN "tax_class" TEXT CONSTRAINT "sales_lines_tax_class_check" CHECK ("tax_class" IN ('taxable', 'nil', 'exempt', 'nongst'));
ALTER TABLE "purchase_document_lines" ADD COLUMN "tax_class" TEXT CONSTRAINT "purchase_lines_tax_class_check" CHECK ("tax_class" IN ('taxable', 'nil', 'exempt', 'nongst'));

-- The GST portal's unit code chosen for a unit ('' = the usual match for its short name).
ALTER TABLE "units" ADD COLUMN "uqc" TEXT NOT NULL DEFAULT '';

-- The date on the supplier's own bill, and reverse charge (the shop pays the GST, not the supplier).
ALTER TABLE "purchase_documents" ADD COLUMN "supplier_date" DATE, ADD COLUMN "reverse_charge" BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE "expenses" ADD COLUMN "supplier_gstin" TEXT NOT NULL DEFAULT '', ADD COLUMN "inter_state" BOOLEAN NOT NULL DEFAULT false, ADD COLUMN "reverse_charge" BOOLEAN NOT NULL DEFAULT false;

-- GST returns are filed up to this day: documents dated on or before it can't change.
ALTER TABLE "business_settings" ADD COLUMN "gst_filed_till" DATE;
