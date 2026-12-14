# Ports in a worktree

Each linked worktree runs its own Compose stack on its own host ports. The main checkout keeps 443, 5432, 6379, 8200
and 8080.

- `mise run app_urls` prints the addresses of this worktree. Do not write `:443`, `:5432` or `localhost:8080` in a
  command.
- Start and test the stack only with the mise tasks. They read the ports from `.env`.
- A worktree that worktrunk made already has its slot. In any other worktree, the first mise task that needs the ports
  writes the slot and stops with "Run the command again". Run it again one time.
- Do not edit or delete `.env` while the stack runs. It holds the slot of this worktree.
- Start the app with `mise run app_dev_onlocal_fs`. An IntelliJ run configuration does not read `.env`, so it uses the
  ports of the main checkout.
- At most 5 worktrees have a slot at the same time. If no slot is free, tell a developer.
