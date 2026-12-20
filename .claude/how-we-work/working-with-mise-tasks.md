# Working with mise tasks

## Rex panes

- In a Rex terminal, run each mise task in a Rex pane beside the session (`rex split`), so a developer can watch the
  output.
- Tag each pane that you open with the label `claude:<id>:<task>`. `<id>` is the last 8 characters of your own
  `$REX_BLOCK`, so your tag differs from the tag of another session:
  `rex split --label "claude:${REX_BLOCK: -8}:<task>" -- mise run <task>`. Rex gives every pane the same `owner`, so
  the label is the only mark that a pane is yours.
- Rex gives the command the login shell's environment, where mise is active. For a pipe or a redirect, wrap it in
  `sh -c '...'`. Do not wrap it in `bash -l` or `bash -lc`. On macOS, `/etc/profile` runs `path_helper`, which puts
  `/opt/homebrew/bin` ahead of the mise tools.
- Close a pane when there is no more output to wait for. A pane from `rex split --keep-open` stays open after its
  command exits, and `ctrl+d` does not close it. Use `rex block close <block>`.
- When the work is done, and before you report back, close every pane with your tag. This includes a server pane that
  you started, unless the developer asks you to keep it:

  ```sh
  rex block ls --json \
    | jq -r --arg p "claude:${REX_BLOCK: -8}:" '.blocks[] | select(.label | startswith($p)) | .block_id' \
    | xargs -r rex block close
  ```

- Close only panes with your own tag. A pane without a `claude:` label belongs to the developer. A `claude:` pane with
  another `<id>` belongs to another session, or to a session that ended. Ask the developer before you close it.

## Which tasks to run

- An AI session may start `mise run app_services_only` and `mise run app_dev_onlocal_fs` itself.
- While working, run the quick checks: `lint_only`, `test_unit`, `test_e2e`, and `test_hurl` against `app_dev_onlocal_fs`.
- For front-end work, the quick checks are `lint_only`, `test_frontend_types`, `test_frontend_bundle_size`, and `test_browser`
  against `app_dev_onlocal_fs`.
- At the end of an implementation, run `mise run test_everything` and wait for it to pass before you report the work
  as done.
