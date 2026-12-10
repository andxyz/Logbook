#!/usr/bin/env bash
set -euo pipefail

java_homes="$(python3 -c 'import json, os
for tool in json.loads(os.environ.get("MISE_INSTALLED_TOOLS") or "[]"):
    if tool["name"] == "java":
        print(tool["install_path"])')"
for java_home in $java_homes; do
  JAVA_HOME="$java_home" TRUST_STORES=java mise exec mkcert -- mkcert -install
done
