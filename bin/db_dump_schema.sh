#!/usr/bin/env bash
set -euo pipefail

env_id="${1:?Usage: mise run app_db_dump_schema <dev|test|staging|prod>}"
file="db/${env_id}_schema.sql"
flags=(--schema-only --no-owner --no-privileges --exclude-table=flyway_schema_history --restrict-key=logbook)

case "$env_id" in
test)
  ./gradlew test --tests com.andxyz.logbook.SchemaDumpTest --rerun -PwriteSchemaDump=true --console=auto
  exit 0
  ;;
dev)
  docker compose up -d --wait postgres
  docker compose exec -T postgres pg_dump --username=logbook --dbname=logbook "${flags[@]}" >"$file.tmp"
  ;;
staging | prod)
  : "${PGHOST:?Set PGHOST, PGUSER, PGPASSWORD and PGDATABASE (and PGPORT, PGSSLMODE if needed) for $env_id}"
  docker run --rm -e PGHOST -e PGPORT -e PGUSER -e PGPASSWORD -e PGDATABASE -e PGSSLMODE postgres:18 \
    pg_dump "${flags[@]}" >"$file.tmp"
  ;;
*)
  echo "Unknown environment: $env_id. Use dev, test, staging or prod" >&2
  exit 1
  ;;
esac

mv "$file.tmp" "$file"
if diff -u -I '^-- Dumped ' db/test_schema.sql "$file"; then
  echo "$file matches db/test_schema.sql"
else
  echo "$file differs from db/test_schema.sql, which is what the Flyway migrations produce" >&2
  exit 1
fi
