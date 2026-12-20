# How we write scripts

We write each new script in `bin/` as a Go program. We do not add bash scripts to `bin/`.

- A script is one file, `bin/<name>.go`, with `package main`. It uses only the Go standard library, because the repo
  has no `go.mod`.
- Run it with `go run bin/<name>.go`. A mise task runs it the same way: `run = "go run bin/<name>.go"`. Outside a
  task, run `mise x -- go run bin/<name>.go`.
- `bin/osx-setup-docker.go` is the model to follow.
- Keep the `run` of a mise task short. When a task needs more than a few lines of logic, put the logic in a Go program
  in `bin/`.
- The `bin/*.sh` scripts that exist stay as they are, unless a task asks to rewrite one.
- `lint_only` checks each `bin/*.go` file with `gofmt` and `go vet`.
