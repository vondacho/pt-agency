#!/usr/bin/env bash
# The backups (pta-backup): which there are, one brought to this machine, one restored in a database of its own.
#
#   scripts/restore-backup.sh list                       the backups in the store, the oldest first
#   scripts/restore-backup.sh fetch <name|pta|zitadel>   that one, or the last of that database, decrypted into the
#                                                        current folder; it asks for the key (AGE-SECRET-KEY-...)
#   scripts/restore-backup.sh load <file> <database>     restores it on the server, into a NEW database: an existing one is
#                                                        refused, so the live ones are never touched. Through the pod
#                                                        pgtools, as PTA_POSTGRESQL_ADMIN (deploy/PLAYBOOK.md, section 8)
#
# The bucket and its access are those of .env/secrets/pta-backup.env (another file: PTA_BACKUP_ENV). A decrypted file holds
# everything about everyone: delete it once used.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
usage() { sed -n '4,10s/^# \{0,1\}//p' "$0" >&2; exit 2; }

owner() {
  (
    set -a
    # shellcheck disable=SC1090
    source "${PTA_BACKUP_ENV:-$root/.env/secrets/pta-backup.env}"
    set +a
    cd "$root" && node --import tsx pta-backup/src/owner.ts "$@"
  )
}

case ${1:-} in
  list) owner list ;;
  fetch)
    name=${2:-}
    [[ -n $name ]] || usage
    if [[ $name != */* ]]; then
      name=$(owner list | grep "^$name/" | tail -1) || { echo "no backup of $2" >&2; exit 1; }
    fi
    file="$PWD/$(tr / - <<<"${name%.age}")"
    if [[ -z ${PTA_BACKUP_KEY:-} ]]; then
      read -rsp "The key to $name: " PTA_BACKUP_KEY && echo >&2
    fi
    export PTA_BACKUP_KEY
    owner fetch "$name" "$file"
    echo "$file"
    ;;
  load)
    file=${2:-} database=${3:-}
    [[ -f $file && $database =~ ^[a-z][a-z0-9_]*$ ]] || usage
    : "${PTA_POSTGRESQL_HOST:?see deploy/PLAYBOOK.md, section 0}" "${PTA_POSTGRESQL_ADMIN:?the database administrator}"
    namespace=${PTA_NAMESPACE:-pta}
    kubectl -n "$namespace" cp "$file" pgtools:/tmp/restore.dump
    # both ask for the administrator's password
    kubectl -n "$namespace" exec -it pgtools -- createdb -h "$PTA_POSTGRESQL_HOST" -U "$PTA_POSTGRESQL_ADMIN" --template=template0 "$database"
    kubectl -n "$namespace" exec -it pgtools -- pg_restore -h "$PTA_POSTGRESQL_HOST" -U "$PTA_POSTGRESQL_ADMIN" --exit-on-error \
      -d "$database" /tmp/restore.dump
    kubectl -n "$namespace" exec pgtools -- rm /tmp/restore.dump
    echo "restored as $database, beside the others"
    ;;
  *) usage ;;
esac
