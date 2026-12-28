
AI should use the "ste80 skill" to simplify wording when writing technical documentation.
This includes:
- git commit msgs
- README.md
- Everything under /docs or /support
- Anywhere else that you use the judgement that this is "Technical" in nature

## Git commits

- AI should use the "ste80 skill" to simplify git commit msgs
- However, still follow best practices for git commit messages
- You are free to separate sections using Markdown titles like "## Title here" or "### Title here"
- Put anything a reader could type or search for in backticks: code, class and function names, variables, config keys,
  env vars, file names, paths, commands and literal values (for example `KtorEnv.TEST`, `APP_KTOR_ENV`, `application-test.toml`)
- It is a well-documented rule in technical writing. The Google developer documentation style guide and Microsoft's writing style guide both say to put code, file names, paths, commands and similar items in code font. Commit messages are technical writing, so the same reasons apply: a reader can tell code from prose at a glance and can copy or search for the exact text.

## Code comments

Only modify existing code comments if your change makes a comment wrong, either update or remove it.

Do not add new lengthy explanatory comments to code, config, build files or docs examples.

This rule covers:

- Code comments `//`, `/* */`, `#` and `<!-- -->` comments
- KDoc on code that you write
- Markdown documentation

Always put the explanation in the body of the git commit for the change.

Reword any git commits to mention more of the "Why" than the "How".

To work around these "code comments" rules, if the git commit does not merit this comment, prefer using inline comments; After the code itself, but ensure the total line-length is no longer than 140 chars (including the code)

## Mise tasks

- Use the mise tasks in `tasks/backend-tasks.toml` to run Gradle. Run `mise tasks` to list them
- Use the mise tasks in `tasks/frontend-tasks.toml` to run pnpm, Vite and Playwright
- Do not run a one-off `./gradlew` or `pnpm` command when a mise task does the same job
- If no mise task fits, add one to the task file of that side and then run it
- Human developers use the same mise tasks as an entrypoint, so keep them working
- Name tasks with underscore prefixes (`app_`, `docs_`, `test_`) where the prefix answers "What am I trying to do?" rather than naming the underlying tool
- Any task involving tests must start with `test_` (except `catchall_` steps used only by `test_everything`)
- `mise run test_everything` runs every check in order and stops at the first failure. When you add a new kind of check,
  such as a build, a test suite or a smoke test, add it to `test_everything` in the best place in the order
- Prefix a new task with `catchall_` when only `test_everything` uses it. Human developers then know it is a one-off test step
- `selfheal_` tasks unblock an AI agent that is stuck, for example `selfheal_fix_serena`
- `cleanup_` tasks are mostly for human developers, for example `cleanup_disk` frees Colima disk space
- `ez_` tasks are for human developers only. Do not run an `ez_` task, and do not suggest one to the user

## Linting

- Run `mise run lint_only` before you commit. It checks every tracked file and changes nothing
- Run `mise run lint_fix` to apply the fixes. Then fix by hand what it still reports
- `.config/hk.pkl` lists the linters. Do not install `hk` as a git hook
- `ktfmt` formats Kotlin in Google style with a 2-space indent and 140 columns from `.editorconfig`
- `prettier` and `eslint` check `frontend/`. Prettier takes the 2-space indent and the 140 columns from `.editorconfig`
- The `intellij` `reformat_file` tool formats Kotlin with the ktfmt IntelliJ plugin and `.idea/ktfmt.xml`, the same as `mise run lint_fix`

## Front-end

The front-end is a pnpm workspace in `frontend/` with three SvelteKit 3 apps: the public site `www`, the customer app
`app` and the admin app `admin`. The Kotlin app serves the built files. See
`docs/arch-decision-record/frontend-sveltekit-apps.md`.

- A link that leaves its SvelteKit app, or that goes to a Kotlin path such as `/v1/auth/google/start`, needs
  `rel="external"`. The prerender step stops the build on a link to a path that the SvelteKit app does not have
- A link to a page of the same SvelteKit app uses `resolve()` from `$app/paths` with the route ID, for example
  `resolve('/(public)/login')`
- Code that goes to another SvelteKit app uses `location.href`, never `goto()`
- `ssr = false` does not mean "never runs in Node". The build loads layout modules, so no module reads `window` or
  `location` at the top level. Put browser code in `onMount`
- `frontend/packages/ui` imports nothing from `$app/*` or `#lib`
- To add or change a component, follow `docs/ui-components.md`. The reasons are in
  `docs/arch-decision-record/frontend-design-system.md`
- The folders `atoms/`, `molecules/`, `organisms/` and `templates/` are stages. An import goes only to a lower stage, or
  from an organism to an organism. Only a page uses `fetch` or `location`
- Style a component with Tailwind classes that read `theme.css`. Do not use a `<style>` block, a `dark:` class or
  `{...rest}`. Write complete class names, because Tailwind reads the files as text
- Each state of a component has a story. After a change, run `mise run test_frontend_stories` and
  `mise run test_frontend_snapshots`. Look at each new picture before you commit it
- The list of paths that are not pages has two copies: `notPagePrefixes` in `routes/WebPages.kt` and `API_PREFIXES` in
  `frontend/packages/ui/src/paths.ts`. Change both
- When a SvelteKit app goes over its budget in `frontend/bundle-budget.json`, raise the budget in a commit that says why
- No `package.json` in `frontend/` names a version. The versions are in two catalogs of `frontend/pnpm-workspace.yaml`:
  a dev dependency is `"catalog:devCatalog"`, and a runtime dependency is `"catalog:"`, the default catalog. After a
  change, run `mise run setup_frontend_lockfile`

### SvelteKit 3 is not SvelteKit 2

Most examples are for version 2, and some of them fail with no error. Read the
[migration guide](https://svelte.dev/docs/kit/migrating-to-sveltekit-3) before you copy one.

| Version 2 | Version 3 |
|---|---|
| `svelte.config.js` | The options of `sveltekit({...})` in `vite.config.ts` |
| `$lib` | `#lib`, from `imports` in `package.json` |
| `$app/environment` | `$app/env` |
| `$app/stores` | `$app/state` |
| `src/params/name.ts` that returns `true` or `false` | `src/params.ts` with `defineParams`. A matcher refuses with `undefined`, and `false` matches |
| `base` from `$app/paths` | `resolve()` with a route ID |

## Diagrams

- A diagram is a ` ```mermaid ` fence in the Markdown. GitHub draws it. Keep the fence as the only copy of the diagram
- To render, check or edit a diagram, use the tools of the `agentic-mermaid` MCP server: `execute`, `mutate` and
  `build`. The user-level `agentic-mermaid-diagram-workflow` skill gives the workflow
- Use only the local agentic-mermaid tools. Never send a diagram to `agentic-mermaid.dev`: not its MCP endpoint, its
  editor or a share link. See "Only the local tools" in `docs/arch-decision-record/docs-mermaid-diagrams.md`
- After a change to a fence, run `mise run test_diagrams`
- See `docs/diagrams.md` for the local previews and the machine setup

## App Config Rules

- Give each config key a full, descriptive name in the proper file (.yaml .toml .json etc.)
- Give each Environment Variable (`APP_*`) a short name
- Start the env var with a short group prefix, such as `DB_`, `HTTP_` or `BREAKER_`
- Do not use abbreviations that a human reader cannot guess

## How the team likes to work

These notes are guiding suggestions, not hard rules. Use judgement when a note does not fit the task.

@.claude/how-we-work/design-choices.md
@.claude/how-we-work/planning-docs.md
@.claude/how-we-work/markdown-file-names.md
@.claude/how-we-work/standard-names.md
@.claude/how-we-work/privacy-law.md
@.claude/how-we-work/working-with-mise-tasks.md
@.claude/how-we-work/colima-testcontainers.md
@.claude/how-we-work/worktree-ports.md
@.claude/how-we-work/push-and-pull-request.md
@.claude/how-we-work/how-we-write-scripts.md

## MCP servers: `intellij` and `serena`

### Which server to use

- Prefer `intellij` for Kotlin navigation and refactoring. It uses the same index as the IDE, so its results are exact
- Use `serena` when `intellij` cannot do the job, or when `intellij` is not connected
- Do not use grep, sed or a text replace to rename or move a Kotlin symbol

| Job                           | First choice                                              | Fallback                                |
|-------------------------------|-----------------------------------------------------------|-----------------------------------------|
| Find a symbol                 | `intellij` `search_symbol`                                | `serena` `lsp.find_symbol`              |
| Callers and callees           | `intellij` `analyze_calls`                                | `serena` `lsp.find_referencing_symbols` |
| Type, signature and docs      | `intellij` `get_symbol_info`                              | `serena` `lsp.find_symbol`              |
| Rename                        | `intellij` `rename_refactoring` with `preview=true` first | `serena` `lsp.rename_symbol`            |
| Delete a symbol               | `serena` `lsp.safe_delete_symbol`                         | none                                    |
| File outline                  | `serena` `lsp.get_symbols_overview`                       | none                                    |
| Replace a whole function body | `serena` `edit.replace_symbol_body`                       | the built-in Edit tool                  |
| Errors after an edit          | `intellij` `lint_files`                                   | the mise build task                     |
| Postgres schema and data      | `intellij` database tools                                 | `docker compose exec postgres psql`     |
| Debugging                     | `intellij` `xdebug_*` and `jvm_debug_*`                   | none                                    |
| Notes for later sessions      | `serena` `mem.*`                                          | none                                    |

### `intellij`

- It works only while IntelliJ IDEA has this worktree open. Before the first edit, run `get_repositories` and check that
  the path is this worktree, not the main checkout
- After edits, run `lint_files` on the changed files and fix the errors before you run tests
- `build_project` is a quick compile check. Run the real build and tests with the mise tasks
- Do not use `execute_terminal_command`. Use the Bash tool
- Line and column numbers start at 1

### `serena`

- Serena runs in REPL mode. Call its tools through `serena_repl`, for example `lsp.find_symbol`
- Line numbers start at 0. Convert them before you pass them to an `intellij` tool
- Only one Serena can run on a worktree. See `planning/mcp-serena-plan.md` for the Kotlin language server lock
- After you add or move many files, run `mise run setup_serena_index`. Do not run it while a Claude session in this
  worktree has Serena connected
- Store architecture notes with `mem.write_memory`. Do not copy facts there that the code or git history already shows

### Postgres

- Use the `intellij` database tools only for reads: schema lookups and `SELECT` queries
- Change the schema only with a new Flyway migration in `src/main/resources/db/migration`
- When the migration creates or changes a type, a table or a column, also edit `V1__sqldelight_final_schema.sqm` in
  `src/main/kotlin/com/andxyz/logbook/db/migrations` to match the final schema. Do not add a second `.sqm` file.
  See `docs/arch-decision-record/db-sqldelight.md`
- Give each new column a `.comment()` in the Exposed table of its slice, then run `mise run app_db_comments`. It
  writes the `COMMENT ON COLUMN` into the migration that adds the column. Do not write that statement by hand
- After each new migration, run `mise run app_db_dump_schema test` and commit `db/test_schema.sql`
- Do not run `app_db_dump_schema staging` or `prod`. A human developer runs them with the database credentials
- Keep the migrations, `V1__sqldelight_final_schema.sqm` and the Exposed tables in step. See "Three files keep the
  schema" in `docs/arch-decision-record/db-sqldelight.md`
- Never query through Exposed. All queries are in `.sq` files
- Nothing has run in `staging` or `prod` yet, so `app_db_comments` may change an existing migration. Change one by
  hand only when the user asks

### When a server is not connected

- If `intellij` is not connected, use the `serena` fallback in the table and tell the user that IntelliJ is not running
- If a `serena` call fails, for example with "Multiple editing sessions" or a language server that hangs or stopped:
  1. Run `mise run selfheal_fix_serena`. Do not ask the user first
  2. If it prints `s.lsp.restart_language_server()`, run that in `serena_repl`, then retry the failed call
  3. If it says to run `/mcp`, ask the user to reconnect `serena`. Your own tools cannot reconnect it
  4. If the call fails again, stop and tell the user. Do not repeat these steps in a loop
- Never stop the Serena process of your own session with `kill`. Only the user can reconnect it with `/mcp`
