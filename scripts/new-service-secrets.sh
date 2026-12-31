#!/usr/bin/env bash
# Makes the services' and portals' Secret files with new random passwords, in .env/secrets (ignored by git), and the SQL that
# creates the services' PostgreSQL users and schemas with the same passwords. Prints no value. A portal's file takes its
# Zitadel app's client id and secret from <folder>/zitadel-<instance>.env, which Zitadel's setup wrote; without it the
# portals' files are not made.
#
#   scripts/new-service-secrets.sh [folder]      default .env/secrets in the repository; a folder git does not
#                                                ignore is refused
#
# In <folder> (mode 700, files 600): pta-nats.env, pta-<module>.env for the six services, pta-backup.env and pta-backup.sql,
# pta-watch.env and pta-watch.sql,
# pta-<portal>-zitadel.env for the four portals, pta-login.env for the sign-in pages, pta-callers.env (the services' main
# key; for this script only, no Secret), pta-schemas.sql. A file there already is kept; it gets the keys of the callers it
# lacks. Then:
#   1. run pta-schemas.sql in the database pta, as its owner (phpPgAdmin or psql);
#   2. fill in the Stripe keys of pta-invoicing.env (test mode: sk_test_..., whsec_...);
#      and PTA_SMTP_PASSWORD of pta-customer.env (the platform's mailbox, as given to Zitadel's setup);
#      and the store and the public key of pta-backup.env (deploy/PLAYBOOK.md, section 8);
#      and the mailbox's password and your address of pta-watch.env (deploy/PLAYBOOK.md, section 14);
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
    [[ $module == customer ]] && printf 'PTA_SMTP_PASSWORD=\nPTA_INVITATION_HASH_KEY=%s\n' "$(secret)"
    [[ $module == invoicing ]] && printf 'STRIPE_SECRET_KEY=\nSTRIPE_WEBHOOK_SECRET=\nSTRIPE_CONNECT_WEBHOOK_SECRET=\n'
  } > "$file"
  if [[ $keep_sql == 0 ]]; then
    printf "create user %s with password '%s';\ncreate schema %s authorization %s;\nrevoke all on schema public from %s;\n" \
      "$module" "$password" "$module" "$module" "$module" >> "$sql"
  fi
  echo "made $file"
done
# the backups' user reads everything, in every database of the server, and changes nothing
file="$dir/pta-backup.env"
if [[ -f "$file" ]]; then echo "kept $file"; else
  password=$(secret)
  sed "s/^PTA_BACKUP_DB_PASSWORD=$/&$password/" "$root/deploy/secrets/pta-backup.example.env" > "$file"
  printf "create role backup login password '%s';\ngrant pg_read_all_data to backup;\n" "$password" > "$dir/pta-backup.sql"
  echo "made $file and $dir/pta-backup.sql"
fi
# the watcher's user reads two tables; the name its notifications are sent to is as good as a password
file="$dir/pta-watch.env"
if [[ -f "$file" ]]; then echo "kept $file"; else
  password=$(secret)
  sed "s/^PTA_WATCH_DB_PASSWORD=$/&$password/; s/^PTA_NTFY_TOPIC=$/&operhythm-$(openssl rand -hex 16)/" \
    "$root/deploy/secrets/pta-watch.example.env" > "$file"
  sed "s/:password/$password/" "$root/scripts/watch-user.sql" > "$dir/pta-watch.sql"
  echo "made $file and $dir/pta-watch.sql"
fi
# the portals: their Zitadel app's client id and secret (from the file Zitadel's setup wrote), a new session secret
setups=("$dir"/zitadel-*.env)
setup=${setups[0]}
if [[ ${#setups[@]} -gt 1 ]]; then
  echo "several files $dir/zitadel-*.env: keep the instance's only" >&2; exit 1
elif [[ ! -f "$setup" ]]; then
  echo "no $dir/zitadel-<instance>.env (pta-auth/zitadel/README.md, Set up): the portals' files are not made"
else
  from_setup() {
    local value
    value=$(sed -n "s/^$1=//p" "$setup")
    [[ -n "$value" ]] || { echo "$setup lacks $1" >&2; exit 1; }
    printf '%s' "$value"
  }
  for entry in customers-portal:WWW backoffice-portal:BACKOFFICE coaches-portal:WORKSPACE admin-portal:CONSOLE; do
    portal=${entry%%:*} app=${entry#*:}
    file="$dir/pta-$portal-zitadel.env"
    if [[ -f "$file" ]]; then echo "kept $file"; continue; fi
    keys=("PTA_OIDC_CLIENT_ID=PTA_${app}_CLIENT_ID" "PTA_OIDC_SECRET=PTA_${app}_CLIENT_SECRET")
    case $portal in
      customers-portal) keys+=(PTA_REGISTRATION_CLIENT_SECRET=PTA_REGISTRATION_CLIENT_SECRET) ;;
      backoffice-portal) keys+=(PTA_TEAM_CLIENT_SECRET=PTA_TEAM_CLIENT_SECRET PTA_ZITADEL_PROJECT_ID=PTA_ZITADEL_PROJECT_ID) ;;
      admin-portal) keys+=(PTA_CONSOLE_SA_CLIENT_SECRET=PTA_CONSOLE_SA_CLIENT_SECRET PTA_ZITADEL_PROJECT_ID=PTA_ZITADEL_PROJECT_ID) ;;
    esac
    content=
    for key in "${keys[@]}"; do
      value=$(from_setup "${key#*=}")
      content+="${key%%=*}=$value"$'\n'
    done
    printf '%sPTA_SESSION_SECRET=%s\n' "$content" "$(secret)" > "$file"
    echo "made $file"
  done
fi
# who calls the services: the main key in each service's file, worked out from it each caller's own in the caller's
callers="$dir/pta-callers.env"
[[ -f "$callers" ]] || printf 'PTA_CALLERS_KEY=%s\n' "$(secret)" > "$callers"
main=$(sed -n 's/^PTA_CALLERS_KEY=//p' "$callers")
add_key() {
  local file=$1 name=$2 value=$3 there
  there=$(sed -n "s/^$name=//p" "$file")
  if [[ -z "$there" ]]; then
    # a file edited by hand may not end its last line; an empty key was copied from the example
    [[ -z "$(tail -c 1 "$file")" ]] || echo >> "$file"
    { grep -v "^$name=" "$file" || true; printf '%s=%s\n' "$name" "$value"; } > "$file.new" && mv "$file.new" "$file"
    echo "added $name to $file"
  elif [[ "$there" != "$value" ]]; then
    echo "$file has another $name than $callers gives: remove one of them, then run this again" >&2; exit 1
  fi
}
for module in tenant shopping training customer booking invoicing; do add_key "$dir/pta-$module.env" PTA_CALLERS_KEY "$main"; done
touch "$dir/pta-login.env"
for caller in pta-login pta-customers-portal pta-backoffice-portal pta-coaches-portal pta-admin-portal; do
  [[ $caller == *-portal ]] && file="$dir/$caller-zitadel.env" || file="$dir/$caller.env"
  if [[ -f "$file" ]]; then add_key "$file" PTA_CALLER_KEY "$(PTA_CALLERS_KEY=$main "$root/scripts/caller-key.sh" "$caller")"; fi
done
echo "SQL: $sql$([[ $keep_sql == 1 ]] && echo ' (kept: it may not match new files)')"
