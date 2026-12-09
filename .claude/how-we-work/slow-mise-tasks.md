# Slow mise tasks

`mise run test_everything` runs faster in a developer's own terminal than in an AI session. A developer usually runs
it and reports the result.

- An AI session runs the quick checks: `lint_only`, `test_unit`, `test_e2e`, and `test_hurl` against `app_dev`.
- An AI session may start `mise run app_services_only` and `mise run app_dev` itself.
- In a Rex terminal, start them in a Rex pane beside the session (`rex split`), so a developer can watch the output.
- At the end of a change, say that `test_everything` is still to run, and what it checks that the quick checks did not.
