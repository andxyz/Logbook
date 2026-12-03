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

### 2. Trust the worktree folder once, in your own mise config

In `~/.config/mise/config.toml`:

```toml
[settings]
trusted_config_paths = ["~/code/work"]
```

Do this, not `mise trust` in a hook. A hook that trusts its own config defeats the point of the trust prompt.

### 3. Add worktrunk hooks to `.config/wt.toml`

```toml
[pre-start]
mise-install = "mise install --quiet"

[post-start]
serena-index = "mise run mcp-setup"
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
refresh-tools = "mise install --quiet && mise run mcp-setup"
```

For worktrees that already exist: `wt step for-each -- mise run mcp-setup`.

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
