# Slow mise tasks

`mise run test_everything` and `mise run app_services_only` run faster in a developer's own terminal than in an AI
session. A developer usually runs them and reports the result.

- An AI session runs the quick checks: `lint_only`, `test_unit`, `test_e2e`, and `test_hurl` against `app_dev`.
- At the end of a change, say that `test_everything` is still to run, and what it checks that the quick checks did not.
- When the Compose services are down, ask a developer to start them.
