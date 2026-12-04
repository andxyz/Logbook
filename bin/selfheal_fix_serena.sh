#!/usr/bin/env bash
set -euo pipefail

dry_run=false
[[ "${1:-}" == "--dry-run" ]] && dry_run=true

root="${MISE_PROJECT_ROOT:-$(git rev-parse --show-toplevel)}"

cwd_of() {
  lsof -a -p "$1" -d cwd -Fn 2>/dev/null | sed -n 's/^n//p' || true
}

claude_owner_of() {
  local p="$1"
  while [[ -n "$p" && "$p" -gt 1 ]]; do
    [[ "$(basename "$(ps -o comm= -p "$p" 2>/dev/null)")" == "claude" ]] && {
      echo "$p"; return
    }
    p="$(ps -o ppid= -p "$p" 2>/dev/null | tr -d ' ' || true)"
  done
}

descendants_of() {
  local child
  for child in $(pgrep -P "$1" 2>/dev/null); do
    echo "$child"
    descendants_of "$child"
  done
}

age_of() {
  ps -o etime= -p "$1" 2>/dev/null | awk -F'[-:]' '{s=0; for (i=1; i<=NF; i++) s=s*60+$i; if (NF==4) s=$1*86400+$2*3600+$3*60+$4; print s}' || true
}

worktree_pids() {
  local pid
  for pid in $(pgrep -f "$1" 2>/dev/null); do
    [[ "$pid" != "$$" && "$(cwd_of "$pid")" == "$root" ]] && echo "$pid"
  done
}

kill_tree() {
  kill -0 "$1" 2>/dev/null || return 0
  local pids=("$1") child
  for child in $(descendants_of "$1"); do pids+=("$child"); done
  echo "  stop $1${2:+ ($2)}: $(ps -o command= -p "$1" 2>/dev/null | cut -c1-120)"
  $dry_run && return
  kill -TERM "${pids[@]}" 2>/dev/null || true
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    kill -0 "${pids[@]}" 2>/dev/null || return 0
    sleep 0.5
  done
  kill -KILL "${pids[@]}" 2>/dev/null || true
}

my_claude="$(claude_owner_of "$$")"
echo "Worktree: $root"
echo "This Claude session: ${my_claude:-none (run outside Claude)}"

mise install --quiet

keep=()
mine=()
echo "Serena processes on this worktree:"
for pid in $(worktree_pids '^[^ ]*/python[0-9.]* [^ ]*/serena (start-mcp-server|project index)'); do
  kill -0 "$pid" 2>/dev/null || continue
  if [[ -n "$my_claude" && "$(claude_owner_of "$pid")" == "$my_claude" ]]; then
    mine+=("$pid")
  else
    kill_tree "$pid"
  fi
done

newest=""
for pid in "${mine[@]:-}"; do
  [[ -z "$pid" ]] && continue
  if [[ -z "$newest" || "$(age_of "$pid")" -lt "$(age_of "$newest")" ]]; then newest="$pid"; fi
done
for pid in "${mine[@]:-}"; do
  [[ -z "$pid" || "$pid" == "$newest" ]] && continue
  kill_tree "$pid" "older Serena of this Claude session"
done
if [[ -n "$newest" ]]; then
  echo "  keep $newest: the newest Serena of this Claude session"
  keep+=("$newest")
  for child in $(descendants_of "$newest"); do keep+=("$child"); done
fi

echo "Language servers on this worktree that no kept Serena owns:"
for pid in $(worktree_pids '^[^ ]*(KotlinLanguageServer[^ ]*/java|/taplo lsp) '); do
  [[ " ${keep[*]:-} " == *" $pid "* ]] || kill_tree "$pid"
done

holders="$(lsof -t "$root/.serena/cache/kotlin.lock" 2>/dev/null | sort -u || true)"
for pid in $holders; do
  [[ " ${keep[*]:-} " == *" $pid "* ]] || kill_tree "$pid"
done

if [[ ${#keep[@]} -gt 0 ]]; then
  echo "Next: in serena_repl, run s.lsp.restart_language_server(), then retry the failed call"
elif $dry_run; then
  echo "Dry run: no Serena of this session runs, so the next step is to rebuild a missing index"
else
  [[ -d "$root/.serena/cache/kotlin" ]] || serena project index
  [[ -n "$my_claude" ]] && echo "Next: ask the user to run /mcp and reconnect serena"
fi
exit 0
