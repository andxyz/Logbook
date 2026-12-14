#!/usr/bin/env bash
set -euo pipefail

app="${1:-app}"
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ $app != all && ! -d frontend/apps/$app ]]; then
  apps=(frontend/apps/*/)
  apps=("${apps[@]#frontend/apps/}")
  echo "No app '$app' in frontend/apps. Use one of: ${apps[*]%/} or all." >&2
  exit 2
fi

if [[ -n "$(docker compose ps -q app 2>/dev/null)" ]]; then
  echo "Warning: the app container runs, and nginx prefers it over app_dev_onlocal_fs. It serves the pages of its image." >&2
fi

if [[ $app == all ]]; then
  exec pnpm --dir frontend --parallel --filter './apps/*' run dev
fi
exec pnpm --dir frontend --filter "@logbook/$app" run dev
