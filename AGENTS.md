## Git commits

- AI should use the "ste80 skill" to simplify git commit msgs
- However, still follow best practices for git commit messages
- You are free to separate sections using markdown titles like "## Title here" or "### Title here"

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

- Use the mise tasks in `mise.toml` to run Gradle. Run `mise tasks` to list them
- Do not run a one-off `./gradlew` command when a mise task does the same job
- If no mise task fits, add one to `mise.toml` and then run it
- Human developers use the same mise tasks as an entrypoint, so keep them working

## App Config Rules

- Give each config key a full, descriptive name in the proper file (.yaml .toml .json etc etc)
- Give each Environment Variable (`APP_*`) a short name
- Start the env var with a short group prefix, such as `DB_`, `HTTP_` or `BREAKER_`
- Do not use abbreviations that a human reader cannot guess
