#!/usr/bin/env bash
# One backup file per shop, made from the RESTORED, TESTED copy (never from the live database), so a single
# shop's books can be given back without touching any other shop.
#   RESTORE_DATABASE_URL  superuser connection to the throwaway database restore-check.sh filled
#   $1                    output folder; writes <folder>/<shop code>/billing-erp-<shop code>-<stamp>.dump
#   BACKUP_STAMP          the stamp of the whole-database file, so all files of one night share it
# Each file holds, as data only: that shop's row of `businesses`, every row with its business_id in every
# shop table, its members' accounts in `users`, `plans`, and `_prisma_migrations` (which schema it needs).
# Other shops' rows and the platform's own tables (owner panel, super admins, password resets, recovery
# codes, sessions) are left out. Every file is restored into an empty copy of the schema and its row
# counts are checked against the full copy before it counts as made. Prints counts only.
set -euo pipefail
: "${RESTORE_DATABASE_URL:?set RESTORE_DATABASE_URL}" "${BACKUP_STAMP:?set BACKUP_STAMP}"
out="${1:?pass the output folder}"
PG="${PG_BIN:-}"
case "$RESTORE_DATABASE_URL" in *neon.tech*) echo "::error::Refusing to work on a Neon database: use the throwaway one." >&2; exit 1;; esac
mkdir -p "$out" && chmod 700 "$out"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

# same server, other databases: postgresql://u:p@host:port/<name>
base="${RESTORE_DATABASE_URL%/*}"
src_db="${RESTORE_DATABASE_URL##*/}"
psql_on() { local db="$1"; shift; PGOPTIONS="-c client_min_messages=warning" $PG psql "$base/$db" -qtAX -v ON_ERROR_STOP=1 "$@"; }

# the platform's own tables: never in a shop's file
platform="owner_audit_log owner_sessions password_resets recovery_codes super_admins sessions"
# an empty copy of the schema, to prove each file restores
$PG pg_dump "$RESTORE_DATABASE_URL" --schema-only --no-owner --format=custom > "$tmp/schema.dump"

shops=$(psql_on "$src_db" -c "SELECT id || ' ' || coalesce(code, '') FROM businesses ORDER BY created_at, id")
made=0
while read -r id code; do
  [ -n "$id" ] || continue
  # the code names the folder in R2 (e.g. BE-1001); anything unusual falls back to the shop's id
  [[ "$code" =~ ^[A-Za-z0-9-]{1,40}$ ]] || code="$id"
  work="shop_cut"; check="shop_check"
  psql_on postgres -c "DROP DATABASE IF EXISTS $work" -c "DROP DATABASE IF EXISTS $check" -c "CREATE DATABASE $work TEMPLATE $src_db"

  # keep only this shop: links between tables are not checked while cutting (replica), nothing else changes
  psql_on "$work" -v shop="$id" -v platform="$platform" <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
SET LOCAL cut.shop = :'shop';
DO $$
DECLARE t record; shop uuid := current_setting('cut.shop')::uuid;
BEGIN
  FOR t IN SELECT c.relname FROM pg_class c
           WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
             AND EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attname = 'business_id' AND NOT a.attisdropped)
  LOOP
    EXECUTE format('DELETE FROM %I WHERE business_id IS DISTINCT FROM $1', t.relname) USING shop;
  END LOOP;
  DELETE FROM users WHERE id NOT IN (SELECT user_id FROM memberships WHERE business_id = shop)
                      AND id NOT IN (SELECT owner_user_id FROM businesses WHERE id = shop AND owner_user_id IS NOT NULL);
  DELETE FROM businesses WHERE id <> shop;
END $$;
SELECT format('TRUNCATE %s', string_agg(quote_ident(x), ', ')) FROM unnest(string_to_array(:'platform', ' ')) x
WHERE to_regclass('public.' || quote_ident(x)) IS NOT NULL
\gexec
-- every public table must now be: this shop's rows only, its members, plans, migrations, or empty
DO $$
DECLARE t record; n bigint; shop uuid := current_setting('cut.shop')::uuid;
BEGIN
  FOR t IN SELECT c.relname FROM pg_class c
           WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
             AND NOT EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attname = 'business_id' AND NOT a.attisdropped)
             AND c.relname NOT IN ('businesses', 'users', 'plans', '_prisma_migrations')
  LOOP
    EXECUTE format('SELECT count(*) FROM %I', t.relname) INTO n;
    IF n > 0 THEN RAISE EXCEPTION 'Table % has no shop column and is not known: decide whether it belongs in a shop''s file (shop-files.sh).', t.relname; END IF;
  END LOOP;
  IF (SELECT count(*) FROM businesses) <> 1 THEN RAISE EXCEPTION 'The cut copy does not hold exactly one shop.'; END IF;
END $$;
COMMIT;
SQL

  dir="$out/$code"; mkdir -p "$dir"
  file="$dir/billing-erp-$code-$BACKUP_STAMP.dump"
  $PG pg_dump "$base/$work" --data-only --no-owner --format=custom > "$file"

  # proof: the file restores into an empty schema and holds exactly the cut copy's rows
  psql_on postgres -c "CREATE DATABASE $check"
  $PG pg_restore --dbname="$base/$check" --no-owner --exit-on-error "$tmp/schema.dump" 2> "$tmp/schema.err" || {
    # roles named in grants may be missing here; restore-check.sh made them in the server already
    cat "$tmp/schema.err" >&2; exit 1; }
  $PG pg_restore --data-only --no-owner --file="$tmp/data.sql" "$file"
  psql_on "$check" --single-transaction -c "SET session_replication_role = replica" -f "$tmp/data.sql" > /dev/null
  count_sql="SELECT string_agg(relname || '=' || n, ',' ORDER BY relname) FROM (
    SELECT c.relname, (xpath('/row/n/text()', query_to_xml(format('SELECT count(*) AS n FROM %I', c.relname), false, true, '')))[1]::text AS n
    FROM pg_class c WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r') x"
  want=$(psql_on "$work" -c "$count_sql")
  got=$(psql_on "$check" -c "$count_sql")
  [ "$want" = "$got" ] || { echo "::error::Shop file $code does not hold the same rows as the full copy." >&2; exit 1; }
  rows=$(psql_on "$check" -c "SELECT (SELECT count(*) FROM sales_documents) || ' sales documents, ' || (SELECT count(*) FROM journal_entries) || ' journal entries'")
  echo "Shop file $code: $(du -h "$file" | cut -f1), checked — $rows"
  psql_on postgres -c "DROP DATABASE $work" -c "DROP DATABASE $check"
  made=$((made+1))
done <<< "$shops"

total=$(grep -c . <<< "$shops" || true)
[ "$made" = "$total" ] || { echo "::error::Made $made of $total shop files." >&2; exit 1; }
echo "Shop files made and checked: $made"
