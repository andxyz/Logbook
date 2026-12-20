# Working with mise tasks

- In a Rex terminal, run each mise task in a Rex pane beside the session (`rex split`), so a developer can watch the
  output. Close the pane when there is no more output to wait for.
- When you are done with a test pane, close it with `rex block close <block>`. A pane from `rex split --keep-open`
  stays open after its command exits, and `ctrl+d` does not close it. Before you report back, run `rex block ls` and
  close each pane that you opened and no longer use. Leave the developer's own panes open.
- Start the pane with `rex split -- mise run <task>`. Rex gives the command the login shell's environment, where mise
  is active. For a pipe or a redirect, wrap it in `sh -c '...'`. Do not wrap it in `bash -l` or `bash -lc`. On macOS,
  `/etc/profile` runs `path_helper`, which puts `/opt/homebrew/bin` ahead of the mise tools.
- An AI session may start `mise run app_services_only` and `mise run app_dev_onlocal_fs` itself.
- While working, run the quick checks: `lint_only`, `test_unit`, `test_e2e`, and `test_hurl` against `app_dev_onlocal_fs`.
- For front-end work, the quick checks are `lint_only`, `test_frontend_types`, `test_frontend_bundle_size`, and `test_browser`
  against `app_dev_onlocal_fs`.
- At the end of an implementation, run `mise run test_everything` and wait for it to pass before you report the work
  as done.
