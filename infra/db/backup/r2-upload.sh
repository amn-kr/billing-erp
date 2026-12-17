#!/usr/bin/env bash
# Locks tested backup files with age and puts them in the private Cloudflare R2 bucket (same setup as
# SchoolOS and HotelFlex). Only the owner's private key, kept off GitHub and off R2, can open them.
#   BACKUP_AGE_RECIPIENT   the age public key (age1...)
#   R2_ACCOUNT_ID          Cloudflare account ID
#   R2_BUCKET              the bucket (billingo-backups)
#   AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY   the R2 token (Object Read & Write, this bucket only)
#   $1                     the unlocked whole-database .dump from backup.sh  -> daily/<name>.dump.age
#   $2                     (optional) the folder of shop files from shop-files.sh -> shops/<code>/<name>.dump.age
# Every unlocked file given is deleted here, whatever happens. Prints what was uploaded and the totals kept.
set -euo pipefail
src="${1:?pass the .dump file}"
shopdir="${2:-}"
trap 'rm -f "$src"; [ -z "$shopdir" ] || rm -rf "$shopdir"' EXIT
: "${BACKUP_AGE_RECIPIENT:?set BACKUP_AGE_RECIPIENT}" "${R2_ACCOUNT_ID:?set R2_ACCOUNT_ID}" "${R2_BUCKET:?set R2_BUCKET}"
: "${AWS_ACCESS_KEY_ID:?set AWS_ACCESS_KEY_ID}" "${AWS_SECRET_ACCESS_KEY:?set AWS_SECRET_ACCESS_KEY}"
export AWS_DEFAULT_REGION=auto AWS_REQUEST_CHECKSUM_CALCULATION=when_required AWS_RESPONSE_CHECKSUM_VALIDATION=when_required
endpoint="https://$R2_ACCOUNT_ID.r2.cloudflarestorage.com"

# lock $1 with age, check it is an age file, upload it as $2, delete both local copies
put() {
  local plain="$1" key="$2" locked="$1.age"
  age -r "$BACKUP_AGE_RECIPIENT" -o "$locked" "$plain"
  rm -f "$plain"
  head -c 22 "$locked" | grep -q '^age-encryption.org/v1' || { echo "::error::A locked backup file is not an age file." >&2; exit 1; }
  aws s3 cp "$locked" "s3://$R2_BUCKET/$key" --endpoint-url "$endpoint" --only-show-errors
  rm -f "$locked"
}

put "$src" "daily/$(basename "$src").age"
echo "Uploaded daily/$(basename "$src").age"

if [ -n "$shopdir" ]; then
  n=0
  for f in "$shopdir"/*/*.dump; do
    [ -e "$f" ] || continue
    put "$f" "shops/$(basename "$(dirname "$f")")/$(basename "$f").age"
    n=$((n+1))
  done
  echo "Uploaded $n shop files to shops/"
fi

# Totals kept (R2 free tier: 10 GB for the whole Cloudflare account, SchoolOS and HotelFlex included).
for prefix in daily shops; do
  echo "$prefix/: $(aws s3 ls "s3://$R2_BUCKET/$prefix/" --recursive --summarize --endpoint-url "$endpoint" | tail -2 | tr -s ' ' | paste -sd ';' -)"
done
