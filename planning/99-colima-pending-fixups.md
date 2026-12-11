# Colima pending fixups

## Things I noticed in the config

- **No TLS in the `app` container:** its `APP_DB_URL` and `APP_REDIS_URL` in `compose.yaml` go straight to `postgres:5432` and plain `redis:6379`. Only the app on the host tests TLS through nginx. That only works because Redis still serves the plain port 6379 next to TLS on 6380.
- **Every local image build makes two platforms:** `app_stack` and `app_dev_incontainer` also build `linux/amd64`, which a Mac never runs.
- **Dead nginx route:** `config/nginx.conf` sends `webapp.logbook.localhost` to `webapp:80`, but `compose.yaml` has no `webapp` service, so that host name returns 502.
- **Two ways in to Vault:** port 8200 is published straight to the host, and nginx also serves it at `vault.logbook.localhost`.
