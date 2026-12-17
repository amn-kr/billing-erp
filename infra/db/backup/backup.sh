#!/usr/bin/env bash
# Nightly backup of the live database: a full pg_dump, for the R2 backup (same setup as SchoolOS and
# HotelFlex). The file is left unlocked only so that restore-check.sh can test it on the backup machine;
# r2-upload.sh then locks it with age, uploads it and deletes the unlocked file.
#   BACKUP_DATABASE_URL   the Neon owner connection (neondb_owner: it can read every shop's rows)
#   BACKUP_AGE_RECIPIENT  the age public key r2-upload.sh will lock it with (checked here, so no unlocked
#                         dump is ever made by a run that could not lock it)
#   $1                    output folder (default: ./backup-out)
# Writes  billing-erp-YYYY-MM-DD-HHMM.dump  and prints its size and table / row counts only.
set -euo pipefail
: "${BACKUP_DATABASE_URL:?set BACKUP_DATABASE_URL}" "${BACKUP_AGE_RECIPIENT:?set BACKUP_AGE_RECIPIENT}"
out="${1:-backup-out}"
mkdir -p "$out" && chmod 700 "$out"
PG="${PG_BIN:-}"   # e.g. "docker run --rm --network host postgres:16 " to use a matching client

# Row-level security is forced on every shop table, so only a role that may bypass it sees all rows.
bypass=$($PG psql "$BACKUP_DATABASE_URL" -tAX -c "SELECT rolbypassrls OR rolsuper FROM pg_roles WHERE rolname = current_user")
if [ "$bypass" != "t" ]; then
  echo "::error::The backup role cannot bypass row-level security, so the backup would miss shop data. Use the Neon owner role (neondb_owner)." >&2
  exit 1
fi

stamp=$(TZ=Asia/Kolkata date +%Y-%m-%d-%H%M)
file="$out/billing-erp-$stamp.dump"
# custom format (compressed); owners and grants are restored by the restore script
$PG pg_dump "$BACKUP_DATABASE_URL" --format=custom --no-owner > "$file"
# a backup that cannot be read back, or holds no tables, is no backup
tables=$(pg_restore --list "$file" | grep -c ' TABLE DATA ' || true)
if [ "$tables" -lt 20 ]; then
  echo "::error::The backup holds data for only $tables tables: something went wrong." >&2
  exit 1
fi

rows=$($PG psql "$BACKUP_DATABASE_URL" -tAX -c "SELECT count(*) || ' shops, ' || (SELECT count(*) FROM sales_documents) || ' sales documents, ' || (SELECT count(*) FROM journal_entries) || ' journal entries' FROM businesses")
echo "Backup written: $(basename "$file") ($(du -h "$file" | cut -f1), $tables tables) — $rows"
printf "file=%s\nstamp=%s\n" "$file" "$stamp" >> "${GITHUB_OUTPUT:-/dev/null}"
