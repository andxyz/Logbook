# Google sign-in and a plain login page

## The todo list

1. Write this plan to `planning/11-login-ui.md` first, and tick off each step as it lands.
2. Sign in to the Google consoles with an `@andxyz.com` administrator account, not with a Gmail account.
3. Make one Google Cloud project for dev and one for prod, so a laptop never holds the prod secret.
4. Choose the user type `Internal`, so Google refuses every account outside the Workspace.
5. Register the exact callback address of each environment, because Google compares every character.
6. Keep the client secret out of git: Vault in prod, and one file in the home directory on a laptop.
7. Make each commit one working change, with its spec, its tests and a clean `mise run lint_only`.
8. Fix the sessions first: a new ID at each login, a fixed end after 8 hours, and a way to sign out.
9. Read our cookies by their exact name, so another host under the domain cannot plant one.
10. Ask for a login from the last 10 minutes before the API creates an API token.
11. Check the ID token on the server, and find the user by the Google ID, because an email can change hands.
12. Put every new SQL statement in `Users.sq`. Kotlin code writes no SQL.
13. Add the config and the secrets in their own commit, because every environment then needs them to boot.
14. Let Ktor's `oauth` provider do the redirect and the code exchange, and add the checks that it leaves out.
15. Tie each login to the browser that started it, with a cookie that works once and lives for 10 minutes.
16. Send a failed login back to the login page with a fixed code, and log a reason from our own list.
17. Bring a local login home through `http://localhost`, because Google refuses `app.logbook.localhost`.
18. Keep the page plain: one email input, one button, no CSS and no component.
19. Test against a fake Google, with the attacks from the review. Then sign in once for real.
20. Run `mise run test_everything`, and write down the result and what changed.

## Context

`staging` and `prod` have no login today. The three routes under `/v1/auth` are 501 stubs, and only `dev` and `test`
allow the dev login. The page at `/login` exists, but its Google link leads to a stub.

After this pass, a person with an `@andxyz.com` Workspace account signs in on `https://app.logbook.andxyz.com`, and
locally on `https://app.logbook.localhost`. The page stays plain HTML: one email input and one button, with no CSS.

A staff engineer, a front-end engineer and a pentester reviewed the first draft. This text has their fixes.

## Part 1: Setting up OAuth

You do this part in a browser. Two things need it: the real login in step 7, and the first prod deploy that has
commit 4. From that commit on, the app does not boot without the client ID and the secret.

### What you sign in to

| Where                                                    | Account                                 | What it is for                                               |
|----------------------------------------------------------|-----------------------------------------|--------------------------------------------------------------|
| Google Admin console, <https://admin.google.com>         | A super administrator, `you@andxyz.com` | Manages the Workspace: its people and the services they get  |
| Google Cloud console, <https://console.cloud.google.com> | The same account                        | Holds the projects, the consent screen and the OAuth clients |
| The production Vault                                     | An operator token                       | Gives the Kotlin app the client ID and the secret            |

Use the Workspace account in both consoles. A Gmail account has no organization, so it cannot choose `Internal` below.
An `Internal` app needs no review by Google.

### A. Check the Workspace (Admin console)

1. Sign in to <https://admin.google.com>. It opens only for an administrator account.
2. In `Directory` > `Users`, check that each person who needs the app has an `@andxyz.com` account.
3. In `Apps` > `Additional Google services`, check that the Google Cloud service is on for your account.
4. In `Security` > `Authentication` > `2-step verification`, turn it on for everyone. Google is the only way into prod.

### B. Make two projects (Cloud console)

1. Sign in to <https://console.cloud.google.com> and accept the terms. The first sign-in makes your organization.
2. Open `Manage resources` and click `Create project`. Name it `logbook-dev`.
3. In `Parent resource`, choose `andxyz.com`, not `No organization`. If the page says that you do not have the
   `resourcemanager.projects.create` permission, a super administrator opens `IAM & Admin` > `IAM` for `andxyz.com`
   and gives your account the roles `Organization Administrator` and `Project Creator`.
4. Do steps 2 and 3 again for `logbook-prod`. Google's policy asks for one project for each deployment tier.

Staging gets its own project, `logbook-staging`, when you first deploy it. Until then staging does not boot.

### C. Set up the consent screen, in each project

1. Open `Google Auth Platform` > `Branding` and click `Get started`.
2. `App Information`: the name `Logbook` (`Logbook dev` in the dev project), and your address as the support email.
3. `Audience`: choose `Internal`. If you cannot, the project is not in your organization. Go back to B.
4. `Contact Information`: your address.
5. `Finish`: agree to the user data policy, click `Continue`, then `Create`.
6. Only in `logbook-prod`: add `andxyz.com` to `Authorized domains` on the `Branding` page.

Leave `Data Access` empty. An app for your own Workspace does not list its scopes.

### D. Make the OAuth client, in each project

1. Open `Clients`, click `Create client` and choose `Web application`.
2. Paste the addresses below into `Authorized redirect URIs`. Leave `Authorized JavaScript origins` empty.
3. Click `Create`. Copy the client ID and the secret at once, because Google shows the full secret only this time.

```text
logbook-prod
  https://app.logbook.andxyz.com/v1/auth/google/callback

logbook-dev (the main checkout, then the worktree slots 11 to 15)
  http://localhost/v1/auth/google/callback
  http://localhost:11800/v1/auth/google/callback
  http://localhost:12800/v1/auth/google/callback
  http://localhost:13800/v1/auth/google/callback
  http://localhost:14800/v1/auth/google/callback
  http://localhost:15800/v1/auth/google/callback
```

- You still develop on `https://app.logbook.localhost`. Google accepts only a public top-level domain or plain
  `localhost` here. So Google sends the browser to `http://localhost`, and nginx sends it on to `app.logbook.localhost`.
- A change here can take from 5 minutes to a few hours to work.
- Google deletes a client that nobody uses for six months. It sends an email 30 days before.

### E. Put the values where the app reads them

On a laptop, in `~/.local/share/logbook/google.env`. The tasks that start the app read this one file in every worktree,
and it is not in git. Run `chmod 600` on it.

```text
APP_GOOGLE_CLIENT_ID=<the client ID of logbook-dev>
APP_GOOGLE_CLIENT_SECRET=<the secret of logbook-dev>
```

In prod, in the Vault secret that has the database password. Copy the secret of `logbook-prod` to the clipboard, then
run this command. `pbpaste` keeps the secret out of the shell history and adds no line break to it:

```shell
pbpaste | vault kv patch -mount=secret logbook/prod \
  APP_GOOGLE_CLIENT_ID=<the client ID of logbook-prod> APP_GOOGLE_CLIENT_SECRET=-
```

Also in prod: keep the query string of `/v1/auth/google/` out of the access log of the proxy that ends TLS. It holds
the login code and the email.

### When a login fails

| What you see                          | Cause                                                                                  |
|---------------------------------------|----------------------------------------------------------------------------------------|
| `redirect_uri_mismatch` at Google     | The address is not in the client, or the change does not work yet                      |
| `org_internal` at Google              | The account is not in the Workspace, for example a Gmail account                       |
| `invalid_client` at Google            | The client ID is wrong, or it is still the placeholder `not-set`                       |
| `admin_policy_enforced` at Google     | A Workspace setting: `Security` > `Access and data control` > `API controls`           |
| Our login page with an error          | The app log has the reason. `token_request_failed` can be a wrong client secret        |

### Two jobs by hand, later

- A person leaves the Workspace: delete their rows in `api_tokens`. Google stops the login, but a token works until its
  end date.
- An old address goes to a new person, whose login then fails: change only the `email` of the old row. Never change its
  `google_subject`, or the new person gets the logbooks of the old one.

## Part 2: The steps

### Status

Steps 1 to 6 do not need part 1. Step 7 needs the client ID and the secret of `logbook-dev` in
`~/.local/share/logbook/google.env`. The first prod deploy with commit 4 needs the values of `logbook-prod` in Vault.

- [x] 0. This plan
- [x] 1. Sessions: a new ID at each login, a fixed end, exact cookie names and sign-out
- [x] 2. `POST /v1/api_tokens` needs a recent login
- [x] 3. A Google ID token becomes a user
- [x] 4. The config and the secrets of the Google client
- [x] 5. `/v1/auth/google/start` and `/v1/auth/google/callback`
- [x] 6. The login page
- [x] 7. A real login with `logbook-dev`, and the result section after `mise run test_everything` passes

### Not in this pass

- `/v1/me`, `/welcome` and the redirect to `/{slug}` (future-plans item 11). A login opens `return_to`, or `/`.
- Login events (item 7) and rate limits (item 12). Until then the app log has one line for each login.
- The `Origin` check (item 10). Until then, a page on another `andxyz.com` host can sign a user out.
- Hashed session IDs in Redis (item 9), and a login page that notices a live session.

### How a login runs

1. On `/login`, the user types an email or leaves the input empty, and clicks `Sign in with Google`.
2. `GET /v1/auth/google/start` sets the login cookie and sends the browser to Google.
3. Google asks for the account and sends the browser to the redirect URI. Locally, nginx sends it on to the app host.
4. `GET /v1/auth/google/callback` checks `state`, trades the code for an ID token and checks the token.
5. The app finds or creates the user, starts a session and opens `return_to`, or `/`.

A failure opens `/login?error=<code>`, with the `return_to` of that login. The code is `account_not_allowed` or
`login_failed`.

### Design

The session:

- `startSession(userId)` is the one way to sign in, for the dev login and for Google. It deletes the old session and
  makes a new ID. Ktor alone keeps the ID of a session that the browser already has.
- A session ends 8 hours after the login, in the browser and in Redis. Today each request extends it in Redis, so a
  stolen session never has to end, while the browser drops its cookie after 30 minutes.
- `UserSession` gets `authenticatedAt` in epoch seconds. The default is 0, so an older session still loads. The
  serializer ignores an unknown field, so a rollback can read a newer session.
- `POST /v1/api_tokens` needs a login from the last 10 minutes, or it is 403 `reauthentication_required`. This stops a
  thief with an older session. It does not prove who sits at the computer. The list and the revoke do not need it.

The cookies:

- The login cookie is `__Host-LOGBOOK_LOGIN`: `Secure`, `HttpOnly`, `SameSite=lax`, 10 minutes. It holds `state`,
  `nonce`, the PKCE verifier and `return_to`. A start then writes nothing to Redis.
- `state`, `nonce` and the verifier are three separate random values of 32 bytes.
- A missing cookie or an empty value fails before any call to Google. The app deletes the cookie when `state` matches,
  so it works once. When `state` is wrong, the cookie and the current session stay.
- Browsers let only our own host set a `__Host-` cookie. But Netty skips a comma before a name, so it reads
  `,__Host-LOGBOOK_LOGIN` from another `andxyz.com` host as ours. A small `SessionTransport` compares the whole name.

The request to Google:

- It has `hd=andxyz.com` and the scopes `openid email profile`. With an email it has `login_hint`. With an empty input
  it has `prompt=select_account`, or one click after a sign-out would sign the same person in again.
- `return_to` must fit the pattern of the spec. The check is in `onStateCreated`, because Ktor answers the start route
  before its handler runs. A bad value is a 400 and sets no cookie. The callback checks the value again.

The ID token:

| Claim                         | Rule                                                                | If not                |
|-------------------------------|---------------------------------------------------------------------|-----------------------|
| `iss`, `aud`, `exp`, `nonce`  | Google, exactly our client ID, in the future, and the cookie value  | `login_failed`        |
| `sub`                         | Present                                                             | `login_failed`        |
| `hd`                          | Exactly `andxyz.com`                                                | `account_not_allowed` |
| `email` and `email_verified`  | Present, and `true` or `"true"`                                     | `account_not_allowed` |

- The `hd` check on the server decides who gets in. The check in the page only saves a trip to Google.
- We do not check the signature, because the token comes straight from Google over TLS. Google's docs allow this, and
  the app needs no JWT library. So the function takes Ktor's token response, and nobody can pass it a token from a
  request.

The user:

- `upsertByGoogleSubject` in `Users.sq` is one `INSERT ... ON CONFLICT (google_subject) DO UPDATE ... RETURNING *`. Two
  first logins at the same moment then make one user. `updated_at` changes at each login.
- `users` has every column already, so there is no migration.
- When another row has the email, a known Google ID signs in and keeps its stored email. A new Google ID gets
  `account_not_allowed`.
- Privacy: the app asks Google for the ID, the email and the name only, and it keeps no Google token.

The log:

- Each login, failure and sign-out is one line, with `user.id` when the app knows it.
- `login.reason` comes from a fixed list, such as `cancelled`, `no_login_cookie`, `state_mismatch`,
  `token_request_failed` and `email_taken`. Text from the URL and tokens never reach the log.
- An unexpected error in the callback, such as a database error, is logged and also opens the login page.

The config:

| Key or secret                  | Env var                    | Value                                                                        |
|--------------------------------|----------------------------|------------------------------------------------------------------------------|
| `auth.google_redirect_uri`     | `APP_GOOGLE_REDIRECT_URI`  | The addresses of part 1. Staging has no default and does not boot without it |
| `auth.google_workspace_domain` | `APP_GOOGLE_DOMAIN`        | `andxyz.com`. A blank value stops the boot                                   |
| A new `SecretKey`              | `APP_GOOGLE_CLIENT_ID`     | From the env or Vault, like the database user                                |
| A new `SecretKey`              | `APP_GOOGLE_CLIENT_SECRET` | From the env or Vault, like the database password                            |
| `sessions.ttl`                 | `APP_SESSION_TTL`          | `8h`, was `30m`                                                              |

`config/secrets/secrets-dev.json` gets the placeholder `not-set`, so the app boots for a developer with no Google
client.

The page:

- A `<form>` with the label `Work email (optional)`, an `<input type="email" autocomplete="username">` and a `<button>`.
- The button is disabled until the runtime has started. A faster click would only reload the page.
- The submit handler refuses another domain, in capital letters or not, with "Use your @andxyz.com address, or leave
  this empty."
- Then it sets `location.href`. A plain form submit can fail, because our pages send `form-action 'self'` and Chrome
  also applies it to the redirect to Google.
- `account_not_allowed` says "This Google account cannot use Logbook. Use your @andxyz.com account. If you did, ask an
  administrator." Every other code says "The sign-in did not work. Try again."
- The domain is in two places, `application.toml` and the page. A short comment next to each one says so.

### The commits

#### 1. Sessions

- `plugins/Sessions.kt`: `authenticatedAt`, `startSession`, a `SessionTracker` around `SessionTrackerById` for the new
  ID, and a `SessionTransport` around `SessionTransportCookie` for the exact name. `register(SessionProvider(...))` adds
  them.
- `sessions/RedisSessionStorage.kt` reads with `GET`, not `GETEX`. `application.toml` gets the 8 hours.
- `routes/DevLogin.kt` and `testing/RouteTestModule.kt` call `startSession`.
- New `routes/AuthRoutes.kt` with `POST /v1/auth/logout`. It takes the cookie only. The stub and its 501 go away.
- The app shell gets a plain `Sign out` button. A 204 or a 401 loads `/` again, and any other answer shows a message.
  The shell also reloads when the browser takes it from its back/forward cache.
- `planning/8-api-impl-fourthpass-auth.md`: the table row about the 30 minutes.
- Tests: a new ID at each login, and a 401 for the old ID after a second login and after a sign-out. On Redis, a session
  in constant use still ends. A new `auth.hurl` sends `,__Host-LOGBOOK_SESSION` and gets a 401. Only Hurl can test that,
  because `testApplication` has another cookie parser.

#### 2. Recent login

- `requireRecentLogin()` next to `requireSession()` in `config/AuthenticationConfig.kt`, and
  `REAUTHENTICATION_REQUIRED` in `api/response/Problem.kt`.
- Spec and `planning/1-planning-api.md`: the new use of `reauthentication_required`.
- Tests: with a login from 11 minutes ago, the create is 403, and the list and the revoke still work.

#### 3. The ID token and the user

- New `slices/users/GoogleIdToken.kt`: from Ktor's token response to a `NewUser`, or a failure with its code and reason.
  A token with no `name` gets the email as the display name, because Google does not promise a `name`.
- `Users.sq` gets `upsertByGoogleSubject`, and `UserRepository` gets `signIn(NewUser)`.
- Tests without Docker: each rule of the table, two audiences, `evil-andxyz.com`, and a malformed token. On Postgres: a
  new user, a new email for the same Google ID, and both cases of an email that another row has.

#### 4. The config

- The TOML files, `AppConfig.kt`, `SecretKey`, both `config/secrets/*.json` and `gradle/run-env.allowlist`. Dev, test
  and prod get a redirect URI.
- `compose.yaml`: the `app` container gets the two secrets and the redirect URI, with a real default for the URI.
- `tasks/backend-tasks.toml`: only `app_dev_onlocal_fs`, `app_dev_incontainer` and `app_stack` load `google.env`.
- `mise.toml`: `APP_GOOGLE_REDIRECT_URI` gets the port of the worktree.
- `config/nginx.conf.template`: a port 80 server for `localhost` that redirects to `app.logbook.localhost`. `test_hurl`
  gets that address, and one request checks the redirect.
- `JsonLoggingE2ETest`: the two secret names, and a redirect URI for every environment.
- Docs: a pointer to part 1 in `README.md`, and the redirect in `support/osx_m4/Certs-and-Ports.md`.

#### 5. Start and callback

- New `config/GoogleLoginConfig.kt`: adds the `oauth` provider with `Application.authentication { }`.
  - `onStateCreated`, `verifyState`, `authorizeUrlInterceptor` and `extraTokenParametersProvider` do `return_to`,
    `state`, `nonce`, PKCE, `login_hint` and `prompt`. `fallback` handles a failure.
  - `requestMethod` is POST, because the default is GET and puts the secret in the URL.
  - Two providers with the same settings, one for each route. `skipWhen` on the callback covers a request with no
    `error` and no `code` or `state`, because Ktor would start a new login for it. `skipWhen` on the start covers a
    request with `code` or `error`, because Ktor would read it as a callback.
  - The HTTP client and its engine close on `ApplicationStopped`.
- `routes/AuthRoutes.kt`: the two routes. `Application.kt` and `Routing.kt` add the provider before the routes. So must
  the tests that mount the routes: `testing/ApiTestModule.kt`, `OpenApiRoutesTest` and `WebPagesTest`.
- Spec: `login_hint` on the start, no 501 on both, no 400 on the callback, and `Location` can be a path.
- `planning/1-planning-api.md`: the two error codes, and `/` as the page after a login for now.
- `GoogleLoginTest`, with `MockEngine` as Google:
  - A full login, the PKCE pair, three different random values, and the cookie attributes on set and on delete.
  - No cookie, an empty `state`, a wrong `state` and the same callback twice. None calls Google or ends a live session.
  - `//evil.example`, `https://evil.example` and a line break in `return_to` are a 400 and set no cookie.
  - A sign-in as B while signed in as A ends the session of A.
  - No code, token, secret or session ID is in the log after a login or a failure.
- `auth.hurl`: the start and the failures, with no call to Google.

#### 6. The login page

- `frontend/apps/app/src/routes/(public)/login/+page.svelte`: the form and the messages.
- The `Sign in` link of the shell carries the current path as `return_to`.
- `pages.hurl` and `frontend/e2e/shells.spec.ts`: the form replaces the link. The tests keep both `return_to` cases. A
  Gmail address shows the message and sends no request. `ANDY@ANDXYZ.COM` and `andy+test@andxyz.com` arrive whole as
  `login_hint`. The test answers the start request itself.

#### 7. Result

On 2026-12-24, with the `logbook-dev` client in the worktree of slot 11, the five checks by hand in "Checks" passed:
the cancel at Google, the sign-in, the sign-out, the sign-in with an empty input, and `org_internal` for a Gmail account.
`mise run test_everything` passes.

Part 1 needed one fix: `Create project` refused `andxyz.com` until the account had `Project Creator`. Section B now
says so.

Not done yet:

- `logbook-prod`: sections B to E. The first prod deploy with commit 4 does not boot without its values in Vault.
- `logbook-staging`, when staging is first deployed.
- Each other worktree, after it gets these commits: `mise run app_stop` and `mise run app_services_only` one time.

`planning/99-future-plans.md` has what items 8, 9 and 10 still need.

### Code to reuse

- `httpClient(config, engine)` in `api/client/ResilientHttpClient.kt`. It has the timeouts and takes a `MockEngine`
- `loadSecrets` in `config/Vault.kt`. It already stops the boot with a clear message when a secret is missing
- `requireSession` and `CALLER_AUTH` in `config/AuthenticationConfig.kt`, and `ProblemException`
- `AppJson` in `config/SerializationConfig.kt`, which ignores unknown fields
- `isUniqueViolation` in `db/Constraints.kt`, `io` in `db/Transactions.kt`, `NewUser` in `slices/users/User.kt`
- `apiTestModule`, `cookieClient`, `routeTestModule` and `signedInAs` in the test package `testing`, and `testRedis`
- The `return_to` check and the `role="alert"` message that the login page already has

### Checks

For each commit:

- `intellij` `lint_files` on the changed Kotlin files, `mise run lint_only` and `mise run test_unit`
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`
- For the front-end: `test_frontend_types`, `test_frontend_bundle_size` and `test_browser`
- After commits 4 and 5: `mise run test_e2e_all`, because it boots every environment. After commit 4:
  `mise run lint_nginx`

By hand, after part 1:

1. Run `mise run app_stop` and `mise run app_services_only`. A running nginx keeps its old config.
2. Run `mise run app_frontend_build` and `mise run app_dev_onlocal_fs`. Open `/login` on the app address that
   `mise run app_urls` prints. It is `https://app.logbook.localhost:11443` here. A Vite port uses the dev login.
3. Start a login and cancel at Google. The login page shows its message.
4. Sign in with an `@andxyz.com` account. The app shows "Signed in."
5. Sign out. The app shows "Not signed in." Sign in again with an empty input. Google asks for the account.
6. Pick a Gmail account at Google. Google refuses it with `org_internal`.

At the end, `mise run test_everything`. After the deploy, sign in once on `https://app.logbook.andxyz.com/login`.

### Sources

- Google, OpenID Connect: <https://developers.google.com/identity/openid-connect/openid-connect>
- Google, OAuth for web servers and its errors: <https://developers.google.com/identity/protocols/oauth2/web-server>
- Google, redirect URI rules, secrets and unused clients: <https://support.google.com/cloud/answer/15549257>
- Google, user types: <https://support.google.com/cloud/answer/15549945>. Branding and review:
  <https://support.google.com/cloud/answer/15549049>
- Google, consent screen steps: <https://developers.google.com/workspace/guides/configure-oauth-consent>
- Google, one project for each tier: <https://developers.google.com/identity/protocols/oauth2/policies>
- Google Cloud, the organization: <https://docs.cloud.google.com/resource-manager/docs/creating-managing-organization>
- A report of the refused `*.localhost` address:
  <https://discuss.google.dev/t/a-b-localhost-redirect-uris-in-oidc-oauth2-0-authentication/101237>
- Ktor 3.6.2: <https://ktor.io/docs/server-oauth.html>, and the source files `OAuthCommon.kt`, `OAuth2.kt`,
  `OAuthProcedure.kt`, `AuthenticationInterceptors.kt`, `OidcBearer.kt`, `SessionTrackerById.kt` and `SessionData.kt`
- Netty 4.2.20, the comma before a cookie name: `ServerCookieDecoder.java`. Related research:
  <https://portswigger.net/research/cookie-chaos-how-to-bypass-host-and-secure-cookie-prefixes>
- OWASP, the length of a session:
  <https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html>
- OAuth security practice: <https://www.rfc-editor.org/rfc/rfc9700.html>
- MDN, `form-action` and redirects:
  <https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Content-Security-Policy/form-action>
- SQLDelight 2.4.1: the `upsert` fixtures of the PostgreSQL dialect
- mise, env files for a task: <https://mise.jdx.dev/tasks/task-configuration.html>
