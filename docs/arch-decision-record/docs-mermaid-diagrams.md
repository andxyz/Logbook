# Diagrams as Mermaid fences, checked with agentic-mermaid

- Status: accepted
- Date: 2026-12-18

## Context

The docs of this repo have four diagrams. Each one is a ` ```mermaid ` fence: the timeline in `README.md`, the ERD in
`planning/0-erd-plan.md`, and two flowcharts in `planning/8-demo-seed-data.md`. GitHub draws a fence with its own
Mermaid renderer. Nothing checked the fences before a commit.

The developer wants better diagrams, and they must still render on GitHub.
[agentic-mermaid](https://github.com/adewale/agentic-mermaid) (MIT, npm `agentic-mermaid`, 0.5.6) checks Mermaid
source, edits it with typed operations and draws it in styled looks. It has an `am` CLI, a local live editor, an MCP
server and an agent skill. The developer wants the tool on each machine, not in this repo.

We compared four ways to show a diagram on GitHub:

| Way                                                           | What GitHub shows                       | Cost                                                                |
|---------------------------------------------------------------|-----------------------------------------|---------------------------------------------------------------------|
| A fence, drawn by GitHub. agentic-mermaid checks and previews | The GitHub Mermaid look                 | The styled looks show only on the developer's machine               |
| A `.mmd` file, with light and dark SVGs in a `<picture>`      | The agentic-mermaid look, in both modes | Generated files in git. Viewers without the font get `system-ui`    |
| A `.mmd` file, with light and dark PNGs in a `<picture>`      | The agentic-mermaid look, the same font | Binary files in git, larger diffs, blurry when zoomed               |
| A fence with a Mermaid `config:` frontmatter in our colors    | Close to our look                       | No grid and no styled ink. Timeline section colors may not follow   |

## Decision

A diagram is a ` ```mermaid ` fence in the Markdown, and the fence is its only copy. GitHub draws it. We do not
commit rendered images.

agentic-mermaid checks the fences and draws local previews:

- `mise run test_diagrams` runs `am verify --markdown --style blueprint` on each tracked Markdown file with a fence. A
  block with an error stops the task. A warning, such as `LABEL_OVERFLOW`, prints and does not stop it.
  `test_everything` runs it after `lint_only`.
- `mise run docs_diagrams <file>.md --open` renders each fence to an SVG in `build-docs/diagrams/`, with an
  `index.html`.
- `bin/mermaid_fences.go` does both jobs. It is a Go program, as `.claude/how-we-work/how-we-write-scripts.md` asks.
  It finds the fences with its own line scanner, because `am render-markdown` in 0.5.6 ignores `--style`.

The local look is `blueprint`: white lines on Prussian blue, with a drafting grid and the Share Tech Mono font. It is
the look for previews, the live editor and the SVG or PNG files that a developer exports by hand.

Agents work with diagrams through the tools of the `agentic-mermaid` MCP server (`execute`, `mutate`, `build`), not
through `am` in a shell. `AGENTS.md` says so.

## Only the local tools

The diagram source stays on our machines. We do not send our data to a third party when a local tool does the same
job, and the local tools of agentic-mermaid do every job that we need.

- Use only the local tools: the `am` CLI, the local MCP server over stdio, and the `editor.html` that the clone
  builds.
- Never use the hosted services of agentic-mermaid: the MCP endpoint `https://agentic-mermaid.dev/mcp`, the editor at
  `https://agentic-mermaid.dev/editor`, or a share link to that editor. Each hosted call sends the diagram source to
  that server, and the server can keep a result in its cache for up to 24 hours.
- Do not register the hosted MCP endpoint in Claude Code or in any other client, also when an agentic-mermaid doc or
  skill suggests it.
- The local MCP server runs over stdio. We do not start its opt-in HTTP transport.
- Reading the public docs of agentic-mermaid sends no diagram source, so that is fine. An agent gets the operating
  guide of the installed version from `am --agent-instructions`.

We checked version 0.5.6 for outbound calls. The only network module in the installed package is `http`, for the
opt-in HTTP transport. Each `agentic-mermaid.dev` URL in the package is a doc link, a schema ID or help text, and no
code requests it. The local `editor.html` has no `agentic-mermaid.dev` URL, and it loads its fonts from the clone.

## Where agentic-mermaid lives

Each part is on the developer's machine. `docs/diagrams.md` has the setup steps.

| Part                  | Where                                                                   | Version source                     |
|-----------------------|-------------------------------------------------------------------------|------------------------------------|
| `am` CLI              | A global mise npm tool in `~/.config/mise/config.toml`                  | The mise entry, `0.5.6`            |
| Live editor           | A clone at `~/code/personal/agentic-mermaid`, built with Bun            | The checked-out tag, `v0.5.6`      |
| MCP server            | User scope in Claude Code, started with `mise exec`                     | The mise entry                     |
| Agent skill           | A link from `~/.claude/skills/` into the clone                          | The checked-out tag                |

The MCP definition follows the stdio sample in the agentic-mermaid docs. The sample starts the server with `npx`. We
start the same bin with `mise exec`, so the server uses the CLI install and the version is in one place.

The mise npm backend refuses a package with fewer than 1,000 weekly downloads. On 2026-12-18 agentic-mermaid had
769, so its mise entry has `allow_low_downloads = true`. Before that, we checked the package: its npm `repository` is
`adewale/agentic-mermaid`, its maintainer owns that repo, and 0.5.6 has SLSA provenance.

## What this costs

- GitHub shows its own Mermaid look, not `blueprint`. A reader on GitHub sees no change.
- Two renderers read the same fence. `am verify` can accept a fence that GitHub cannot draw, or the other way. Look
  at a changed diagram with `go-grip <file>.md` too, which draws it like GitHub.
- `test_everything` needs `am` on the machine. Without it, `test_diagrams` stops and points to `docs/diagrams.md`.
- The developer keeps two versions in step by hand: the mise entry and the tag of the clone. The skill follows the
  clone.
- `am` 0.5.6 has no `--version` flag. `mise ls npm:agentic-mermaid` shows the version.
- The README timeline has 12 `LABEL_OVERFLOW` warnings, because its event labels are longer than 40 characters. They
  do not stop the check.
- `mise exec` reads the mise config of the folder where Claude starts. In a folder with an untrusted config, the MCP
  server can fail to start until `mise trust` runs there.
- After each upgrade of agentic-mermaid, a developer checks the new version for outbound calls again, as in "Only the
  local tools".

## Sources

- [agentic-mermaid README](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/README.md) and
  [getting started](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/getting-started.md)
- [agentic-mermaid: theming](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/theming.md) and
  [fonts in custom styles](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/custom-fonts.md)
- [agentic-mermaid: MCP Code Mode and transports](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/mcp-code-mode-rationale.md)
  and [MCP HTTP transport](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/mcp-http-transport.md)
- [agentic-mermaid: CLI help](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/src/cli/help.ts) and
  [`renderMarkdownBlocks`](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/src/cli/index.ts)
- [agentic-mermaid: `blueprint` style](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/src/scene/style-registry.ts)
- [agentic-mermaid: MCP privacy notice](https://github.com/adewale/agentic-mermaid/blob/v0.5.6/docs/MCP-PRIVACY.md)
- [GitHub: creating diagrams](https://docs.github.com/en/get-started/writing-on-github/working-with-advanced-formatting/creating-diagrams)
- `docs/diagrams.md`
