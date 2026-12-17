#!/usr/bin/env bash
# Locks a tested backup with age and puts it in the private Cloudflare R2 bucket (same setup as SchoolOS
# and HotelFlex). Only the owner's private key, kept off GitHub and off R2, can open the file.
#   BACKUP_AGE_RECIPIENT   the age public key (age1...)
#   R2_ACCOUNT_ID          Cloudflare account ID
#   R2_BUCKET              the bucket (billingo-backups)
#   AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY   the R2 token (Object Read & Write, this bucket only)
#   $1                     the unlocked .dump file from backup.sh (deleted here, whatever happens)
# Uploads  daily/billing-erp-YYYY-MM-DD-HHMM.dump.age  and prints the total kept in daily/.
set -euo pipefail
src="${1:?pass the .dump file}"
trap 'rm -f "$src"' EXIT
: "${BACKUP_AGE_RECIPIENT:?set BACKUP_AGE_RECIPIENT}" "${R2_ACCOUNT_ID:?set R2_ACCOUNT_ID}" "${R2_BUCKET:?set R2_BUCKET}"
: "${AWS_ACCESS_KEY_ID:?set AWS_ACCESS_KEY_ID}" "${AWS_SECRET_ACCESS_KEY:?set AWS_SECRET_ACCESS_KEY}"
export AWS_DEFAULT_REGION=auto AWS_REQUEST_CHECKSUM_CALCULATION=when_required AWS_RESPONSE_CHECKSUM_VALIDATION=when_required
endpoint="https://$R2_ACCOUNT_ID.r2.cloudflarestorage.com"

locked="$src.age"
age -r "$BACKUP_AGE_RECIPIENT" -o "$locked" "$src"
rm -f "$src"
# a locked file starts with the age header; an empty or broken one is no backup
head -c 22 "$locked" | grep -q '^age-encryption.org/v1' || { echo "::error::The locked backup file is not an age file." >&2; exit 1; }
name="$(basename "$locked")"

aws s3 cp "$locked" "s3://$R2_BUCKET/daily/$name" --endpoint-url "$endpoint" --only-show-errors
rm -f "$locked"
echo "Uploaded daily/$name"
# Total kept in daily/ (R2 free tier: 10 GB for the whole Cloudflare account, SchoolOS and HotelFlex included).
aws s3 ls "s3://$R2_BUCKET/daily/" --recursive --summarize --endpoint-url "$endpoint" | tail -2
