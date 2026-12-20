# Diagrams

A diagram is a ` ```mermaid ` fence in a Markdown file. GitHub draws the fence with its own Mermaid renderer. We do
not commit rendered images.

[agentic-mermaid](https://github.com/adewale/agentic-mermaid) checks the fences and draws local previews. It is on
each developer's machine, not in this repo.

## Write and check a diagram

1. Write or change the ` ```mermaid ` fence in the Markdown file.
2. Run `mise run test_diagrams`. It runs `am verify` on each tracked Markdown file that contains the word `mermaid`.
   A fence that fails stops the task, and `test_everything` runs it too. Warnings, such as `LABEL_OVERFLOW`, print but
   do not stop it.
3. Look at the diagram. You can look at it in three ways:
   - The GitHub look: `go-grip <file>.md`.
   - The blueprint look: `mise run docs_diagrams <file>.md --open`. It writes one SVG for each fence and an
     `index.html` in `build-docs/diagrams/`.
   - The local live editor: paste the fence into it.

The blueprint look is white lines on Prussian blue, with a grid and a mono font. It is our look for local previews
and for SVG or PNG files that you export by hand.

## Set up this machine

You do these steps one time on each machine.

1. Add the `am` CLI to the global mise config, `~/.config/mise/config.toml`. The mise npm backend refuses a package
   with fewer than 1,000 weekly downloads, so the entry has `allow_low_downloads = true`:

   ```toml
   [tools]
   "npm:agentic-mermaid" = { version = "0.5.6", allow_low_downloads = true }
   ```

   Then run `mise install`. Check it: `mise ls npm:agentic-mermaid` shows `0.5.6`, and `am styles` lists `blueprint`.
2. Install Bun for the live editor: `mise use -g bun@latest`. The editor needs Bun 1.4.0 or later.
3. Clone the repo of agentic-mermaid at the same version as `am`, and build the editor:

   ```sh
   git clone https://github.com/adewale/agentic-mermaid ~/code/personal/agentic-mermaid
   cd ~/code/personal/agentic-mermaid
   git checkout v0.5.6
   bun install
   bun run editor
   open editor.html
   ```

   `bun run editor` writes one self-contained `editor.html`. To upgrade, change the version in step 1. Then run
   `git checkout v<new> && bun install && bun run editor` in the clone.
4. Add the local MCP server for Claude Code at user scope:

   ```sh
   claude mcp add-json --scope user agentic-mermaid \
     '{"type":"stdio","command":"mise","args":["exec","npm:agentic-mermaid","--","agentic-mermaid-mcp"]}'
   ```

   The server uses the `am` install of step 1. If Claude starts in a folder with an untrusted mise config, the server
   can fail to start. Run `mise trust` in that folder.
5. Copy the agent skill to user level, and remove its hosted channel:

   ```sh
   cp -R ~/code/personal/agentic-mermaid/skills/agentic-mermaid-diagram-workflow ~/.claude/skills/
   rm ~/.claude/skills/agentic-mermaid-diagram-workflow/references/hosted-mcp.md
   ```

   In the copy of `SKILL.md`, delete the "Hosted MCP" line and the hosted operating guide line. Add a line that says
   to use only the local MCP server and `am`. Do this step again after each upgrade.
6. Make Claude Code refuse the domain. Add these rules to `permissions.deny` in `~/.claude/settings.json`:

   ```json
   "WebFetch(domain:agentic-mermaid.dev)",
   "WebFetch(domain:*.agentic-mermaid.dev)",
   "Bash(*agentic-mermaid.dev*)"
   ```

7. Block the domain for the whole machine:

   ```sh
   printf '0.0.0.0 agentic-mermaid.dev www.agentic-mermaid.dev\n:: agentic-mermaid.dev www.agentic-mermaid.dev\n' \
     | sudo tee -a /etc/hosts
   sudo dscacheutil -flushcache && sudo killall -HUP mDNSResponder
   ```

Use only these local tools. Never use the hosted MCP endpoint or the editor at `agentic-mermaid.dev`, or a share link
to that editor. Each one sends the diagram source to that server. See "Only the local tools" in
`docs/arch-decision-record/docs-mermaid-diagrams.md`.
