# Serena and IntelliJ MCP in new worktrees

Goal: every worktree that `wt` creates has an up-to-date Serena language server and index for Kotlin and TOML.

## Findings

- **Language servers are already shared.** Serena keeps them in `~/.serena/language_servers`, so every worktree uses the same
  Kotlin LSP. Each worktree only needs the Serena version that `mise.toml` pins, plus its own index.
- **The index is per worktree.** `.serena/cache` is gitignored, so a new worktree starts with no index. A build takes about
  2.5 minutes. Almost all of that is the Kotlin LSP starting up and importing the Gradle project. The symbol pass takes 1 second.
- **Do not copy the cache between worktrees.** `.serena/cache/kotlin/kotlin-lsp-system/index` is IntelliJ's own index format
  and is probably tied to one checkout's path. Rebuild it in each worktree, do not copy it with `wt step copy-ignored`.
- **mise trusts each worktree path separately.** In an untrusted worktree, `mise install` and `mise exec -- serena` stop at
  the trust prompt.
- **Serena uses whatever `taplo` is on `PATH`.** Without a pin in this repo, that is the developer's global mise version.

## Plan

### 1. Pin every language-server input in `mise.toml`

Add `taplo = "0.10.0"` next to `"pipx:serena-agent"`. Serena's version decides which Kotlin LSP it downloads. To upgrade,
change one line in `mise.toml` and merge it. Every worktree updates on its next `mise install`.

### 2. Trust the worktree folder once, in your own mise and Serena configs

In `~/.config/mise/config.toml`:

```toml
[settings]
trusted_config_paths = ["~/code/work"]
```

Do this, not `mise trust` in a hook. A hook that trusts its own config defeats the point of the trust prompt.

Serena has its own trust list. It is global only: Serena reads it from `~/.serena/serena_config.yml`, never from
`.serena/project.yml`. In `~/.serena/serena_config.yml`:

```yaml
trusted_project_path_patterns:
  - "/Users/<you>/code/work/**"
```

- Use an absolute path. Serena matches each pattern against the project's root path, and `**` matches every worktree
  below `work`.
- The default is `[]`, so no project is trusted. For an untrusted project, Serena ignores `activation_command` and
  `ls_specific_settings` in `.serena/project.yml`, and it does not follow symlinks that point outside the project.

### 3. Add worktrunk hooks to `.config/wt.toml`

```toml
[pre-start]
mise-install = "mise install --quiet"

[post-start]
serena-index = "mise run setup_serena_index"
```

- `pre-start` blocks worktree creation, so the tools are installed before you start `claude` there. Installs are usually
  instant because mise shares installed tools across worktrees.
- `post-start` builds the index in the background. If you start Claude before it finishes, Serena still works, just slower
  at first.
- Worktrunk asks you to approve both commands the first time they run.

### 4. Re-index after pulling in tool changes

Serena updates its index while it runs, but a bump to `serena-agent` or `taplo` needs a full re-run. In `.config/wt.toml`:

```toml
[post-merge]
refresh-tools = "mise install --quiet && mise run setup_serena_index"
```

For worktrees that already exist: `wt step for-each -- mise run setup_serena_index`.

### 5. Open each new worktree in IntelliJ

IntelliJ's MCP server only works with projects that are open in the IDE. This is personal, so it goes in
`~/.config/worktrunk/config.toml`:

```toml
[post-start]
intellij = "idea {{ worktree_path }}"
```

### 6. Test with a throwaway worktree

1. Run `wt switch --create test-lsp`.
2. Check that `.serena/cache/kotlin` appears. To read the background hook's log, run `wt config state logs`.
3. Check that `claude mcp list` shows `serena` connected in that worktree.
4. Remove it with `wt remove`.

## One Kotlin language server session per worktree

The Kotlin language server allows one session per workspace path. It keeps a lock in
`~/Library/Application Support/JetBrains/analyzer/workspaces/<hash>.mv.db`, and the hash comes from the worktree path.
Serena's per-instance `.serena/cache/kotlin-instance-<pid>` directory does not avoid this lock.

A second Serena on the same worktree fails about 3 seconds after `initialize` with:

```
LspException: Multiple editing sessions for one workspace are not supported yet
... Language server startup (ls_id=kotlin) failed ... (caused by cancelled (-32800))
```

The taplo `failed to fetch catalog` and `workspace/configuration` errors are noise. They also appear when Serena works.

Rules:

- Connect Serena in one Claude session per worktree. A forked or resumed session starts a second Serena while the first
  session's Serena still runs. Stop the first one, then run `/mcp` and reconnect `serena`.
- Do not run `mise run setup_serena_index` while a Claude session in that worktree has Serena connected. The `post-start` hook is
  safe, because it runs before any session starts.
- To find the holder: `lsof "$HOME/Library/Application Support/JetBrains/analyzer/workspaces/"*.mv.db`.
