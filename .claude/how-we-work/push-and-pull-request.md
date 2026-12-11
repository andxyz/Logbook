# Push and open a pull request

When a developer asks to push and open a pull request, run these two commands:

```shell
git push origin
gh pr create --fill-verbose --base main
```

- `--fill-verbose` takes the pull request title and body from the commit message. Write the commit message for the
  pull request reader.
- `git push origin` sets the upstream of a new branch only when git has `push.autoSetupRemote = true`. Without it, run
  `git push --set-upstream origin HEAD`.
