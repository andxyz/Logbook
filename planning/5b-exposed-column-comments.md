# Column comments from Exposed again

## Goal

The text of each column comment is in Kotlin again, as a `.comment()` on an Exposed table. The `COMMENT ON COLUMN`
statements are in the migration that adds each column. All queries stay in `.sq` files owned by sqldelight.

## Scope

- Nothing has run in `staging` or `prod`, so this is the first Flyway run there. The migrations can change.
- Exposed `1.6.1` is back in `main`. The table objects are next to the models in the slices.
- Exposed is only for comments. No code queries through it.
