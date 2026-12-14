#!/usr/bin/env bash
set -euo pipefail

names=(
  app.logbook.localhost
  api.logbook.localhost
  www.logbook.localhost
  postgres.logbook.localhost
  redis.logbook.localhost
  vault.logbook.localhost
)
dir="${LOGBOOK_TLS_DIR:-$HOME/.local/share/logbook/tls}"
lock="$dir.lock"
caroot="$(mkcert -CAROOT)"

mkdir -p "$(dirname "$dir")"
for _ in $(seq 1 30); do
  mkdir "$lock" 2>/dev/null && break
  sleep 1
done
[[ -d $lock ]] || {
  echo "Could not get the lock $lock. Remove it if no other setup_local_tls is running." >&2
  exit 1
}
trap 'rmdir "$lock"' EXIT

leaf_names=""
[[ -f $dir/names.txt ]] && leaf_names="$(cat "$dir/names.txt")"

leaf_has_every_name() {
  local name
  for name in "${names[@]}"; do
    [[ " $leaf_names " == *" $name "* ]] || return 1
  done
}

leaf_is_current() {
  [[ -f $dir/logbook-local.pem && -f $dir/logbook-local-key.pem && -f $dir/names.txt && -f $caroot/rootCA.pem ]] &&
    leaf_has_every_name &&
    openssl x509 -checkend 2592000 -noout -in "$dir/logbook-local.pem" >/dev/null &&
    openssl verify -CAfile "$caroot/rootCA.pem" "$dir/logbook-local.pem" >/dev/null 2>&1
}

made_new_leaf=false
if ! leaf_is_current; then
  for name in $leaf_names; do # keep the names of the old leaf, so two branches do not replace each other's leaf
    [[ " ${names[*]} " == *" $name "* ]] || names+=("$name")
  done
  new="$(mktemp -d "$dir.new.XXXXXX")"
  mkcert -cert-file "$new/logbook-local.pem" -key-file "$new/logbook-local-key.pem" "${names[@]}"
  echo "${names[*]}" >"$new/names.txt"
  mkdir -p "$dir"
  mv -f "$new"/* "$dir"/
  rmdir "$new"
  made_new_leaf=true
fi

cmp -s "$caroot/rootCA.pem" "$dir/rootCA.pem" || cp "$caroot/rootCA.pem" "$dir/rootCA.pem"

if $made_new_leaf && [[ -n "$(docker compose ps -q postgres redis nginx 2>/dev/null)" ]]; then
  docker compose up -d --no-deps --force-recreate postgres redis nginx
fi

fingerprint="$(openssl x509 -noout -fingerprint -sha256 -in "$caroot/rootCA.pem" | cut -d= -f2)"
if ! grep -qi "$fingerprint" < <("${JAVA_HOME:?JAVA_HOME is not set}/bin/keytool" -list -cacerts -storepass changeit 2>/dev/null); then
  echo "The JVM in $JAVA_HOME does not trust the mkcert CA. Run: mise exec -- mkcert -install" >&2
  exit 1
fi
