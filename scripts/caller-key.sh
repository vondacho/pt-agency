#!/usr/bin/env bash
# The key of one caller of the services (X-PTA-Caller-Key), worked out from the platform's main key and the caller's name,
# as pta-common's CallerKeys does. The main key comes from the environment, PTA_CALLERS_KEY: never as an argument, which
# other users of the machine could see.
#
#   PTA_CALLERS_KEY=... scripts/caller-key.sh pta-admin-portal
set -euo pipefail
[[ $# == 1 && -n "$1" ]] || { echo "usage: PTA_CALLERS_KEY=... $0 <caller>" >&2; exit 1; }
[[ ${#PTA_CALLERS_KEY} -ge 32 ]] || { echo "PTA_CALLERS_KEY, the main key, is missing or too short" >&2; exit 1; }
CALLER=$1 python3 -c 'import hashlib, hmac, os
print(hmac.new(os.environ["PTA_CALLERS_KEY"].encode(), os.environ["CALLER"].encode(), hashlib.sha256).hexdigest())'
