#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
env_file="$root/.env"
[[ -f $root/.git ]] || exit 0 # only a linked worktree has a .git file. The main checkout keeps the default ports

slot_of() {
  [[ -f $1/.env ]] || return 0
  sed -n 's/^LOGBOOK_PORT_SLOT=//p' "$1/.env" | head -n 1
}

slot="$(slot_of "$root")"
if [[ -z $slot ]]; then
  lock="$HOME/.local/share/logbook/port-slot.lock"
  mkdir -p "$(dirname "$lock")"
  got_lock=false
  for _ in $(seq 1 30); do
    if mkdir "$lock" 2>/dev/null; then
      got_lock=true
      break
    fi
    sleep 1
  done
  $got_lock || {
    echo "Could not get the lock $lock. Remove it if no other setup_worktree_ports is running." >&2
    exit 1
  }
  trap 'rmdir "$lock"' EXIT

  used=" "
  holders=""
  while IFS= read -r path; do
    other="$(slot_of "$path")"
    [[ -n $other ]] || continue
    used+="$other "
    holders+="  slot $other: $path"$'\n'
  done < <(git -C "$root" worktree list --porcelain | sed -n 's/^worktree //p')

  for candidate in 11 12 13 14 15; do
    if [[ $used != *" $candidate "* ]]; then
      slot="$candidate"
      break
    fi
  done
  [[ -n $slot ]] || {
    printf 'No free port slot for %s. These worktrees hold the 5 slots:\n%s' "$root" "$holders" >&2
    exit 1
  }

  db_options="sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory"
  cat >>"$env_file" <<EOF
LOGBOOK_PORT_SLOT=$slot
LOGBOOK_PORT_HTTP=${slot}800
LOGBOOK_PORT_HTTPS=${slot}443
LOGBOOK_PORT_DB=${slot}432
LOGBOOK_PORT_REDIS=${slot}379
LOGBOOK_PORT_VAULT=${slot}200
LOGBOOK_PORT_APP=${slot}080
APP_PORT=${slot}080
APP_DB_URL=jdbc:postgresql://postgres.logbook.localhost:${slot}432/logbook?$db_options
APP_REDIS_URL=rediss://redis.logbook.localhost:${slot}379
APP_VAULT_ADDR=https://vault.logbook.localhost:${slot}443
EOF
  echo "This worktree now has port slot $slot in $env_file"
fi

if [[ ${1:-} == --loaded && ${LOGBOOK_PORT_SLOT:-} != "$slot" ]]; then
  echo "mise has not loaded port slot $slot of this worktree yet. Run the command again." >&2
  exit 1
fi
