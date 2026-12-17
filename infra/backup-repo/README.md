# Nightly database backup: separate private repository, files in Cloudflare R2

The app's code repository is public, so the nightly backup of the live database runs from a separate
**private** repository, `amn-kr/billing-erp-backups`. That repository holds just one file
(`db-backup.yml` from this folder) and the secrets. The backup scripts stay in the app's repository
(`infra/db/backup/`) and are read from `main` on every run, so they always match the app's current tables.

Since Dec 2026 the backup works like SchoolOS and HotelFlex: every night at 03:00 India time it
1. checks row-level security on the live database as `erp_app` (read-only),
2. takes a full `pg_dump` as `neondb_owner`,
3. restores it into an empty throwaway database on GitHub's machine and checks it (tables, row-level
   security, no shop sees another shop's rows),
4. cuts **one file per shop** from that tested copy (only that shop's rows and its members' accounts; each
   file is restored again and its rows counted before it counts as made),
5. locks everything with [age](https://age-encryption.org) using a **public** key (only the owner's private
   key, kept off GitHub and off R2, can open it) and uploads it to the private Cloudflare R2 bucket
   `billingo-backups`: the whole database as `daily/billing-erp-<date>.dump.age`, and each shop as
   `shops/<shop code>/billing-erp-<shop code>-<date>.dump.age` (for example `shops/BE-1001/…`).

Nothing unlocked is kept anywhere: the unlocked file lives only on GitHub's machine during the run and
is deleted at its end, also when a step fails. R2 deletes each file after 30 days.

## Owner steps (about 20 minutes, free)

### 1. Encryption key (on the Mac)
A **new** key for Billingo, not SchoolOS's or HotelFlex's.

```bash
age-keygen -o ~/billingo-backup-key.txt
```

age 1.4 makes a post-quantum key (`age1pq1...`, about 2000 characters); the workflow installs age 1.4 to
match. The file holds the **private key**: put it in a **locked note** in Apple Notes named
"Billingo backup key", plus your password manager or an offline copy (USB / printed), then delete the
file from the Mac (after step 4). Without it no backup can be opened. Never put it in GitHub, the repo or R2.

### 2. R2 bucket (Cloudflare dashboard, sandparc account)
- R2 › **Create bucket** `billingo-backups` (location: Asia-Pacific). Keep public access **off**.
- Bucket › Settings › **Object lifecycle rules** › two rules: delete objects with prefix `daily/` after
  **30 days**, and the same for prefix `shops/`.
- Bucket › Settings › **Bucket lock** › two rules: keep objects with prefix `daily/` for **7 days**, and the
  same for prefix `shops/` (nobody can delete them earlier, not even with a stolen token).
- R2 › **Manage API tokens** › Create token: **Object Read & Write**, only bucket `billingo-backups`
  (not the SchoolOS or HotelFlex bucket). Note the Access Key ID, Secret Access Key and Account ID.

### 3. Secrets in `amn-kr/billing-erp-backups` (Settings › Secrets and variables › Actions)

| Secret | Value |
|---|---|
| `NEON_BACKUP_URL` | already there (Neon › Connect › role `neondb_owner`, pooling off) |
| `NEON_APP_URL` | already there (Neon › Connect › role `erp_app`, the same as Render's `DATABASE_URL`) |
| `BACKUP_AGE_RECIPIENT` | the `age1...` public key. Set it straight from the key file, not by copying from Notes (Notes adds an invisible character and age then fails with "malformed recipient"), in Terminal: `printf %s "$(grep '^# public key' ~/billingo-backup-key.txt \| cut -d' ' -f4)" \| gh secret set BACKUP_AGE_RECIPIENT -R amn-kr/billing-erp-backups` |
| `R2_ACCOUNT_ID` | Cloudflare account ID |
| `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` | from the R2 token |
| `R2_BUCKET` | `billingo-backups` |

### 5. Remove the old backup (after step 4 works)
Until Dec 2026 the backup was locked with a passphrase and kept as run files in this repository. Once the
first R2 backup is in the bucket and opens on the Mac, Claude deletes, with the owner's yes: the old run
files (`db-backup-…` under Actions), the `BACKUP_PASSPHRASE` secret, and the passphrase's note.

### 4. New workflow and first run
1. In `amn-kr/billing-erp-backups`: open `.github/workflows/db-backup.yml` › edit › replace everything with
   the whole of `infra/backup-repo/db-backup.yml` from `main` › **Commit changes** (Claude can do this
   for you once you say yes).
2. **Actions › Daily database backup › Run workflow**. Wait for green (about 2–3 minutes). The log shows
   the tables, the restore test, one line per shop file, `Uploaded daily/…` and the totals in R2.
3. Cloudflare › R2 › `billingo-backups` › `daily/` and `shops/`: the files are there. Download it and open it once on the
   Mac (*Restoring* in `docs/DEPLOY.md`, step 2) to be sure the private key works.

Keep 2FA on for GitHub and Cloudflare.

## Good to know
- **Cost:** free. A run takes about 2–3 minutes plus about 1 second per shop, so about 1.5 hours a month (today) of the 2,000 free
  private-repository minutes (shared with the other private repositories: when they run out late in a
  month, runs stop until the allowance resets, as in Nov 2026). The whole-database file is about 0.5–1.5 MB and a shop file about 50 KB today; R2 is free
  up to 10 GB for the whole Cloudflare account, SchoolOS and HotelFlex included.
- **Restoring:** `docs/DEPLOY.md` › *Restoring*.
- **Safety:** each run uses the scripts on the app's `main` branch with these secrets, so only merge
  pull requests you trust into `main` (branch protection makes `main` change only through pull requests).
- The workflow stops (red, before it reads the database) if this repository is ever made public.
