#!/usr/bin/env bash
# Makes the services' and portals' Secret files with new random passwords, in .env/secrets (ignored by git), and the SQL that
# creates the services' PostgreSQL users and schemas with the same passwords. Prints no value. A portal's file takes its
# Keycloak client's secret from <folder>/pta-auth.env (the Secret pta-auth's file), when there.
#
#   scripts/new-service-secrets.sh [folder]      default .env/secrets in the repository; a folder git does not
#                                                ignore is refused
#
# In <folder> (mode 700, files 600): pta-nats.env, pta-<module>.env for the six services and the four portals,
# pta-schemas.sql. A file there already is kept. Then:
#   1. run pta-schemas.sql in the database pta, as its owner (phpPgAdmin or psql);
#   2. fill in the Stripe keys of pta-invoicing.env (test mode: sk_test_..., whsec_...);
#   3. create each Secret: kubectl -n pta create secret generic <name> --from-env-file=<folder>/<name>.env
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
dir=${1:-$root/.env/secrets}
[[ "$dir" == /* ]] || dir="$PWD/$dir"
mkdir -p "$(dirname "$dir")"
parent=$(cd "$(dirname "$dir")" && pwd -P)
dir="$parent/$(basename "$dir")"
# inside the repository, only where git ignores it: the files must never be committed
if [[ "$dir/" == "$(cd "$root" && pwd -P)/"* ]] && ! git -C "$root" check-ignore -q "$dir/pta-nats.env"; then
  echo "$dir is not ignored by git: add it to .gitignore, or choose another folder" >&2; exit 1
fi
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
# the portals: their Keycloak client's secret (from pta-auth.env), a new session secret
auth="$dir/pta-auth.env"
from_auth() { [[ -f "$auth" ]] && sed -n "s/^$1=//p" "$auth" || true; }
for entry in customers-portal:PTA_WWW_CLIENT_SECRET backoffice-portal:PTA_BACKOFFICE_CLIENT_SECRET \
             coaches-portal:PTA_WORKSPACE_CLIENT_SECRET admin-portal:PTA_CONSOLE_CLIENT_SECRET; do
  portal=${entry%%:*} client=${entry#*:}
  file="$dir/pta-$portal.env"
  if [[ -f "$file" ]]; then echo "kept $file"; continue; fi
  {
    printf 'PTA_OIDC_SECRET=%s\n' "$(from_auth "$client")"
    [[ $portal == customers-portal ]] && printf 'PTA_REGISTRATION_CLIENT_SECRET=%s\n' "$(from_auth PTA_REGISTRATION_CLIENT_SECRET)"
    printf 'PTA_SESSION_SECRET=%s\n' "$(secret)"
  } > "$file"
  [[ -f "$auth" ]] && echo "made $file" || echo "made $file (no $auth: fill in PTA_OIDC_SECRET)"
done
echo "SQL: $sql$([[ $keep_sql == 1 ]] && echo ' (kept: it may not match new files)')"
