#!/usr/bin/env bash
# Shows, on the bucket itself, that nobody can delete or change a backup before its time: to run once, on a new bucket,
# before the first backup. It leaves a small file locked there for a day (check/...).
#
#   scripts/check-backup-store.sh
#
# The bucket and its access are those of .env/secrets/pta-backup.env (another file: PTA_BACKUP_ENV).
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
set -a
# shellcheck disable=SC1090
source "${PTA_BACKUP_ENV:-$root/.env/secrets/pta-backup.env}"
set +a
cd "$root" && exec node --import tsx pta-backup/src/owner.ts check
