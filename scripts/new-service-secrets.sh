#!/usr/bin/env bash
# Makes the services' Secret files with new random passwords, outside the repository, and the SQL that creates their
# PostgreSQL users and schemas with the same passwords. Prints no value.
#
#   scripts/new-service-secrets.sh <folder>      e.g. ~/.config/pta
#
# In <folder> (mode 700, files 600): pta-nats.env, pta-<module>.env for the six services, pta-schemas.sql. A file there
# already is kept. Then:
#   1. run pta-schemas.sql in the database pta, as its owner (phpPgAdmin or psql);
#   2. fill in the Stripe keys of pta-invoicing.env (test mode: sk_test_..., whsec_...);
#   3. create each Secret: kubectl -n pta create secret generic <name> --from-env-file=<folder>/<name>.env
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
dir=${1:?usage: scripts/new-service-secrets.sh <folder outside the repository>}
[[ "$dir" == /* ]] || dir="$PWD/$dir"
parent=$(cd "$(dirname "$dir")" 2>/dev/null && pwd -P) || { echo "no folder $(dirname "$dir")" >&2; exit 1; }
dir="$parent/$(basename "$dir")"
[[ "$dir/" != "$(cd "$root" && pwd -P)/"* ]] || { echo "$dir is inside the repository: choose a folder outside it" >&2; exit 1; }
mkdir -p "$dir" && chmod 700 "$dir"
umask 077

secret() { openssl rand -hex 32; }

# NATS's password: the one already made, else a new one
if [[ -f "$dir/pta-nats.env" ]]; then
  nats=$(sed -n 's/^PTA_NATS_PASSWORD=//p' "$dir/pta-nats.env")
else
  nats=$(secret)
  printf 'PTA_NATS_PASSWORD=%s\n' "$nats" > "$dir/pta-nats.env"
fi

sql="$dir/pta-schemas.sql"
[[ -f "$sql" ]] && keep_sql=1 || { keep_sql=0; echo "-- in the database pta, as its owner: each service's user, owning its schema only (pta-storage/README.md)" > "$sql"; }

for module in tenant shopping training customer booking invoicing; do
  file="$dir/pta-$module.env"
  if [[ -f "$file" ]]; then echo "kept $file"; continue; fi
  password=$(secret)
  {
    printf 'PTA_%s_DB_PASSWORD=%s\n' "$(tr a-z A-Z <<<"$module")" "$password"
    case $module in customer|booking|invoicing) printf 'PTA_NATS_PASSWORD=%s\n' "$nats" ;; esac
    [[ $module == invoicing ]] && printf 'STRIPE_SECRET_KEY=\nSTRIPE_WEBHOOK_SECRET=\nSTRIPE_CONNECT_WEBHOOK_SECRET=\n'
  } > "$file"
  if [[ $keep_sql == 0 ]]; then
    printf "create user %s with password '%s';\ncreate schema %s authorization %s;\nrevoke all on schema public from %s;\n" \
      "$module" "$password" "$module" "$module" "$module" >> "$sql"
  fi
  echo "made $file"
done
echo "SQL: $sql$([[ $keep_sql == 1 ]] && echo ' (kept: it may not match new files)')"
