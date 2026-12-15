# Front-end implementation: first pass, three SvelteKit apps

The decision behind this plan is in `docs/arch-decision-record/frontend-sveltekit-apps.md`.

A front-end expert and a staff engineer reviewed the last draft. This text has their fixes.

## Status

- [x] 0. Pull request #32 merges first: the `www` name in the certificate
- [x] 1. This plan and the decision record
- [x] 2. Kotlin: `[web_pages]`, `routes/WebPages.kt` and `WebPagesTest`
- [x] 3. Kotlin: the two headers in `configureHttp`
- [x] 4. nginx `$http_host`, the `www` server name, the port and URL variables
- [x] 5. The workspace with pnpm, `packages/ui` and the `www` site
- [x] 6. The customer app (`app`) with the login page
- [x] 7. The admin app (`admin`)
- [x] 8. The hk steps
- [x] 9. Compression
- [x] 10. `test_frontend_bundle_size` with the measured budgets
- [x] 11. The `Dockerfile` stage
- [x] 12. `pages.hurl` and the `test_hurl` change
- [x] 13. Playwright, `test_browser` and the step in `catchall_image_smoke`
- [x] 14. The other doc corrections and the result section, after `mise run test_everything` passes

## 1. Context

The repo has no front-end. The goal is several SvelteKit apps with a hard page load between them, so each page loads
little JavaScript and none of them keeps state of another one in memory.

The developer chose:

- SvelteKit 3 for all of them, one project for each, in a pnpm workspace.
- Three SvelteKit apps: the public site `www`, the customer app `app` and the admin app `admin`. The login page is
  a page of `app`, not an app of its own.
- The customer app at the root of the host, as `planning/1-planning-api.md` says.
- This ticket builds the pipeline and a shell for each app. Real pages come later.
- No Node in the backend. Node runs in the build and in the dev servers of a developer.
- Each dev server has TLS and its own port, and it proxies what it does not own to the Kotlin app. nginx does not
  know Vite.

| SvelteKit app | URL                                         | Mode                             | The browser gets                             |
|---------------|---------------------------------------------|----------------------------------|----------------------------------------------|
| `www`         | each page of the `www.` host                | Prerendered, then Svelte powered | The HTML of the page, then the runtime       |
| `app`         | `/`, `/{slug}/...`, `/settings`, `/welcome` | Svelte powered (SPA)             | A shell and the Svelte and SvelteKit runtime |
| `app`         | `/login`                                    | Prerendered, then Svelte powered | The HTML of the page, then the runtime       |
| `admin`       | `/admin/...`                                | Svelte powered (SPA)             | A shell and the Svelte and SvelteKit runtime |

`main` already decided that the Kotlin app serves the pages and `/v1` on one host, with the host-only cookie
`__Host-LOGBOOK_SESSION` and no CORS, and it names SvelteKit (`planning/8-api-impl-fourthpass-auth.md`).

Versions today: `@sveltejs/kit` 3.5.2, `@sveltejs/adapter-static` 4.0.1, `svelte` 5.61.0, `vite` 8.4.2, `pnpm`
12.29.0. The `minimal` template of `sv create` pins `typescript` `^6.0.3`.

The branch `andxyz/lb-5-40-sveltekit-mono` starts at `aa39fd6` (the worktree ports).

## 2. URLs

Local URLs have the ports of the worktree. `mise run app_urls` prints them.

| What                     | Worktree with slot 11                                                            | Main checkout                   |
|--------------------------|----------------------------------------------------------------------------------|---------------------------------|
| Login page               | `https://app.logbook.localhost:11443/login`                                      | the same on port 443            |
| Customer app             | `https://app.logbook.localhost:11443/` and every other page path                 | the same on port 443            |
| Admin                    | `https://app.logbook.localhost:11443/admin` and `/admin/...`                     | the same on port 443            |
| Public site              | `https://www.logbook.localhost:11443/` and each prerendered page (new host name) | the same on port 443            |
| Files of an app          | `/_app/...` on each host, and `/admin/_app/...`                                  | the same paths                  |
| API for the pages        | `https://app.logbook.localhost:11443/v1/...`                                     | the same on port 443            |
| API for Hurl and scripts | `$LOGBOOK_URL_API`: `https://api.logbook.localhost:11443`                        | `https://api.logbook.localhost` |
| Dev server of `app`      | `https://app.logbook.localhost:11173/`                                           | port 5173                       |
| Dev server of `admin`    | `https://app.logbook.localhost:11174/admin`                                      | port 5174                       |
| Dev server of `www`      | `https://www.logbook.localhost:11175/`                                           | port 5175                       |
| Kotlin app with no nginx | `http://localhost:11080`                                                         | `http://localhost:8080`         |

- Port 11443 (nginx) always shows the built pages. A dev server port shows its own app from source with hot
  reload, and every other request from the Kotlin app.
- `/login` and `/login/` return the same page with no redirect. The same is true for `/admin`.
- In production the hosts are `app.` and `www.` of the production domain, with no port. No host name is in the code
  or in the build. The OpenAPI spec lists `logbook.andxyz.com`.

## 3. The `frontend/` workspace

```text
frontend/
├── pnpm-workspace.yaml     the packages and the two catalogs with every version
├── package.json            private root: prettier, eslint, Playwright, the scripts
├── pnpm-lock.yaml
├── vite.shared.ts          the SvelteKit options and the dev server settings of each app
├── eslint.config.js  .prettierrc  .prettierignore  playwright.config.ts  bundle-budget.json
├── apps/
│   ├── www/     package.json  vite.config.ts  tsconfig.json  src/app.html  src/routes/  static/
│   ├── app/     the same, plus src/params.ts
│   └── admin/   the same
├── packages/
│   └── ui/      CSS tokens, `AppNav.svelte`, `hosts.ts` and the list of paths that are not pages
├── scripts/check-bundle-size.js
└── e2e/shells.spec.ts
```

- Each app starts from `sv create --template minimal --types ts --no-add-ons`. `adapter-static` replaces
  `adapter-auto`.
- SvelteKit 3 has its config in `vite.config.ts`, in the `sveltekit({...})` plugin. It does not read
  `svelte.config.js`. `vite.shared.ts` returns the options of an app (base path, fallback, output directory,
  content security policy), so each `vite.config.ts` is about ten lines and the three files cannot drift.
- `pnpm-workspace.yaml` has two catalogs. `devCatalog` has the version of every dev dependency, and the default
  catalog has the version of every runtime dependency. A `package.json` writes `"svelte": "catalog:devCatalog"` or
  `"@svgrid/grid": "catalog:"` and names no version, so one edit upgrades all three apps.
- pnpm 12 does not run the build script of a dependency unless `allowBuilds` lists it, and it waits one day before
  it installs a new release (`minimumReleaseAge`). Both stay at their defaults.
- `mise.toml` pins `pnpm = "12.29.0"`, and the root `package.json` has the same version in `packageManager`.
- Each app writes its build to `frontend/dist/<app>` (`pages` and `assets` of `adapter-static`), so the Kotlin
  app reads one directory.
- Node runs only in the build. `vite build` prerenders the pages of `www` and the login page and writes plain
  files. In production the Kotlin app serves those files, and the runtime image has no Node.
- Each app has `paths.relative: false`, so a page asks for its files with a root path and works at any depth.
- Each app has `precompress: true` in `adapter-static`. The build then writes a `.br` and a `.gz` copy of each
  file, and the Kotlin app sends the copy that the browser accepts (section 6).

Rules for the code, because a mistake here fails in a way that is hard to see:

- A link that leaves its app, or that goes to a Kotlin path such as `/v1/auth/google/start`, has
  `rel="external"`. The prerender step follows every other link and stops the build on a 404, so a forgotten
  attribute fails the build. Code that goes to another app uses `location.href`, never `goto`.
- `ssr = false` does not mean "never runs in Node". The build still loads layout modules. So no module reads
  `window` or `location` at the top level. Browser code goes into `onMount`.
- `packages/ui` is used as source. Its `package.json` has `exports` with the `types` and `svelte` conditions, and
  `svelte` as a peer dependency from the catalog. It has its own `tsconfig.json` and `check` script. It imports
  nothing from `$app/*` or `#lib`. Each app allows the directory in `server.fs.allow`.

What this layout isolates, and what it does not:

- Each app has its own `package.json`, its own build and its own `_app` directory. No chunk is shared between
  apps, and an app can deploy alone later.
- Each app ships its own copy of the Svelte and SvelteKit runtime. The bundle test of section 8 measures it.
- A link between apps is a full page load. SvelteKit treats a link outside `paths.base` as external.
- All apps on `app.` share cookies and `localStorage`, and the admin bundle is a public file. The split is not a
  security boundary between the customer app and the admin app.

## 4. The three SvelteKit apps

Each app has a `<title>` of its own, a root `+error.svelte`, `static/favicon.svg` with its `<link rel="icon">`,
and `<meta name="logbook-app" content="...">` in `src/app.html`, which the tests read. `app` and `admin` have a
`<noscript>` line.

### `www`: prerendered, then Svelte powered

- `paths.base` is empty, and `src/routes/+layout.ts` has `prerender = true`. The build writes one HTML file for each
  page, with the text in it. The browser shows that HTML, and then the runtime starts and makes the page interactive.
- `adapter-static` has no fallback here, so the build fails when a page cannot be prerendered.
- A page of `www` can hold only what the build knows. It cannot read the query string or the signed-in user while
  the build runs.
- Content: a heading and a link to `/login` with `rel="external"`. The build has no host name in it, so the link
  stays on the `www.` host, and the Kotlin app redirects it to the app host (section 6). It works with no
  JavaScript too.
- A `/404` route is prerendered to `404.html`, and the Kotlin app sends it for an unknown path on the `www.` host.
- `static/robots.txt` allows everything.

### `app`: Svelte powered, with a prerendered login page

- `paths.base` is empty. `adapter-static` writes the fallback `200.html`, as the SvelteKit docs say for a
  single-page app.
- The routes are in two groups, so the login page and the shell do not share server settings:
  - `src/routes/(shell)/+layout.ts` has `ssr = false`. `(shell)/[...path=page]/+page.svelte` is the shell for every
    app path.
  - `src/routes/(public)/login/+page.ts` has `prerender = true`. The build writes `login.html` with the link to
    `/v1/auth/google/start` in it.
- The matcher `page` in `src/params.ts` refuses a path that belongs to `admin` or to the API. In SvelteKit 3 a
  matcher refuses with `undefined`: a matcher that returns `false` matches. A link to `/admin` with no
  `rel="external"` then matches no route, and SvelteKit loads it from the server.
- The shell calls `GET /v1/logbooks?limit=1`. A 200 shows "Signed in", and a 401 shows a link to `/login`. It also
  shows the path. `GET /v1/me` is a 501 stub for every caller, so the shell asks for the logbook list.
- After the runtime starts, the login page reads `location.search` in `onMount`. It shows the message of a fixed
  `error` code in a `role="alert"` element. It checks `return_to` against the pattern of the API
  (`^/(?!/)[A-Za-z0-9/_-]{0,200}$`) and adds it to the Google link. It never writes text from the URL into the page.
- In the dev server only, the login page shows a dev login button (`{#if dev}`, with `dev` from `$app/env`). The
  built page has none.
- `static/robots.txt` disallows everything, because this host answers 200 for any path.

### `admin`: Svelte powered

- `paths.base` is `/admin`, with `ssr = false` and the fallback `200.html`. One catch-all route shows a heading and
  the path. It has no content until an admin API exists.

### Content security policy

- Each app sets `csp` with `default-src 'self'`, `img-src 'self' data:` and `style-src-attr 'unsafe-inline'`.
  SvelteKit writes the policy into a `<meta>` tag with a hash for each inline script and style block that it makes.
- `style-src-attr` is open because `style=` attributes come from the template and from the `style:` directive of
  Svelte. The dev server allows them in any case, so a strict rule would fail only in a built page.
- The Kotlin app adds what a `<meta>` tag cannot carry (section 6). The header never has `default-src` or
  `script-src`: the browser enforces both policies, and a header with no hash would block the start script.

## 5. Dev servers

`vite.shared.ts` makes the `server` settings only for a dev server. A build needs no certificate and no port. It
checks for a missing variable when the dev server starts, and then says "start it with `mise run app_dev_frontend`".

- `host: '127.0.0.1'`, `strictPort: true`, and the port of the app: `LOGBOOK_PORT_VITE_APP`, `_ADMIN` or `_WWW`.
- `https` with the paths of the mkcert certificate and key in `LOGBOOK_TLS_DIR`, the files that nginx uses. The
  session cookie is `Secure` and has the `__Host-` prefix, so the browser needs HTTPS. A cookie is for a host name
  and not for a port, so one login works on every port.
- `proxy`: one rule for every path, with a `bypass` function. A dev server answers only for its own host name and
  its own base path. Every other request goes to the Kotlin app at `http://127.0.0.1:$LOGBOOK_PORT_APP`, with the
  `Host` header as it came. The function uses the path list of `packages/ui`.

So a dev server shows its own app live and the last build of the other apps.

- `mise run app_dev_frontend` starts the dev server of `app` in the foreground. Ctrl-C stops it, as with
  `app_dev_onlocal_fs`. `mise run app_dev_frontend admin` starts another app, and `all` starts the three.
- Front-end work uses `app_dev_onlocal_fs` for the Kotlin app. A leftover `app` container wins over it in nginx and
  serves the pages of its image, so `app_dev_frontend` prints a warning when that container runs.
- A dev server reads the certificate when it starts. Start it again after `setup_local_tls` makes a new one.
- A dev server is a Node process on the machine of the developer. It is not in Compose, because a container needs
  its own `node_modules`, and hot reload would depend on file events through the VM.

## 6. The Kotlin app serves the built files

The config is `web_pages.static_files_dir` (`APP_WEB_DIR`). It is blank by default, `frontend/dist` in `dev` and
`/app/web` in the image. A blank value installs no page routes, and the `test` environment keeps it blank, so no
test result depends on a local build.

`routes/WebPages.kt` picks the SvelteKit app first, with a pure function:

1. The first segment is `api`, `dev`, `health`, `openapi`, `swagger` or `v1`: no SvelteKit app.
2. The host starts with `www.`: `www`.
3. The first segment is `admin`: `admin`, and the rest of the path is inside it.
4. Every other path: `app`.

Then it answers a `GET` or a `HEAD` from the directory of the SvelteKit app, with one rule for all three:

1. The rest of the path is a file in the directory, and not an `.html`, `.br` or `.gz` file: that file. It covers
   `_app/...`, `robots.txt` and the favicon.
2. Else the last segment has a `.`: the `application/problem+json` 404.
3. Else the directory has a prerendered page for that path: that page. `/` is `index.html`, and `/a/b` is
   `a/b.html`. It covers every page of `www` and `/login`.
4. Else the directory has a `200.html`: that file. `app` and `admin` have one.
5. Else the directory has a `404.html`: that file with the status 404. `www` has one.
6. Else: the problem 404.

- "No SvelteKit app" means the request gets the answer that it gets today. `api` is in the list because
  `JsonLoggingE2ETest` expects `GET /api/missing` to be a 404.
- One custom `RouteSelector` at the root calls the function. It returns `FailedPath` for "no SvelteKit app", so an unknown
  `/v1/...` path keeps its problem 404 and `GET /dev/login` keeps its 405. Its fixed `toString()` gives the metrics
  one route label for all pages.
- We do not use a plain `get("{...}")`: Ktor goes back to the root when no child of `/v1` matches, so an unknown API
  path would get HTML. The page routes are not in `configureRouting`, because `OpenApiRoutesTest` compares every
  route there with the spec.
- On the `www.` host, `/login` is a 302 to `https://app.<rest of the Host header>/login`, with the port and the
  query string. The scheme is always `https`, because the Kotlin app sees `http` behind nginx.
- The file lookup must not leave the directory of the SvelteKit app.
- A file under `_app/immutable/` has `Cache-Control: public, max-age=31536000, immutable`, because its name has a
  hash. A 404 never has that header. Every other file and page has `Cache-Control: no-cache`. A missing chunk must
  be a real 404, not `200.html`: SvelteKit then loads the page again from the server after a deploy.
- Compression: when the file or page has a `.br` or a `.gz` copy and the `Accept-Encoding` header of the request
  allows it, the Kotlin app sends that copy with `Content-Encoding` and `Vary: Accept-Encoding`. It prefers `.br`.
  The Kotlin app does not compress anything itself, so the API responses stay as they are.
- Each HTML response has `Content-Security-Policy: frame-ancestors 'none'; base-uri 'none'; object-src 'none';
  form-action 'self'`.
- `_app` cannot be a user slug, because a slug has no `_`.
- `api/response/HttpConfig.kt` gets two headers for every response: `X-Content-Type-Options: nosniff` and
  `Referrer-Policy: strict-origin-when-cross-origin`.

## 7. Ports, nginx, TLS and the image

`mise.toml`, below the `_.file` line and next to `LOGBOOK_URL_API`:

- `LOGBOOK_PORT_VITE_APP`, `LOGBOOK_PORT_VITE_ADMIN` and `LOGBOOK_PORT_VITE_WWW`: the slot followed by `173`, `174`
  and `175`, or 5173 to 5175 in the main checkout. They are derived from `LOGBOOK_PORT_SLOT`, so
  `bin/setup_worktree_ports.sh` and each existing `.env` stay as they are.
- `LOGBOOK_URL_APP` and `LOGBOOK_URL_WWW`, for `app_urls`, Hurl and Playwright.

`config/nginx.conf.template`:

- `proxy_set_header Host $http_host;` replaces `$host`. `$host` has no port, so the redirect of section 6 would
  leave the worktree and go to port 443.
- `server_name` gets `www.logbook.localhost`.

The certificate:

- `bin/setup_local_tls.sh` gets the name `www.logbook.localhost`. All worktrees share one certificate. Today a
  branch with the new name and a branch without it each make a new certificate and start their Postgres, Redis and
  nginx again.
- So this change is its own small pull request, and it merges before the other work. In the same change, the check
  becomes "every name that this branch needs is in the certificate", so the next new name does not cause this.

`Dockerfile`, the recipe of the pnpm Docker guide:

- `ARG NODE_IMAGE=node:26.7.0-slim` and `ARG PNPM_IMAGE=ghcr.io/pnpm/pnpm:12.29.0`, as the other images are pinned.
- A stage `web` on `$BUILDPLATFORM` copies pnpm from its image, copies `pnpm-lock.yaml` and `pnpm-workspace.yaml`,
  and runs `pnpm fetch`. Then it copies `frontend/` and runs `pnpm install --offline --frozen-lockfile` and
  `pnpm run -r build`. It runs one time on the build host, as the Gradle stage does.
- The runtime stage gets `COPY --from=web /src/frontend/dist web` and `ENV APP_WEB_DIR=/app/web`.
- `.dockerignore` gets `**/node_modules`, `**/.svelte-kit`, `frontend/dist`, `frontend/test-results` and
  `frontend/playwright-report`. A line with no `**/` matches only the top of the repo, and the macOS `node_modules`
  would then replace the Linux one in the image. `.gitignore` gets the same names.
- `compose.yaml` gets no new service and no mount. Each task that starts the `app` container builds the image
  first, and a mount would make the image smoke test check the host build.

## 8. mise tasks, linters and tests

New file `tasks/frontend-tasks.toml`, added to `[task_config] includes` in `mise.toml`:

| Task                        | Does                                                                                | Depends on                                                       |
|-----------------------------|-------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `setup_frontend_deps`       | `pnpm install --frozen-lockfile`. pnpm does nothing when the lockfile has no change | none                                                             |
| `setup_frontend_browser`    | `playwright install chromium --only-shell`                                          | `setup_frontend_deps`                                            |
| `app_dev_frontend`          | Starts a dev server in the foreground                                               | `setup_frontend_deps`, `setup_local_tls`, `setup_worktree_ports` |
| `app_frontend_build`        | Builds every app to `frontend/dist`. It runs each time and takes a few seconds      | `setup_frontend_deps`                                            |
| `test_frontend_types`       | `svelte-kit sync` and `svelte-check` in each package                                | `setup_frontend_deps`                                            |
| `test_frontend_bundle_size` | Checks the size of each built app                                                   | `app_frontend_build`                                             |
| `test_browser`              | Playwright smoke test. It needs a running app, as `test_hurl`                       | `setup_worktree_ports`, `setup_frontend_browser`                 |

- `.config/hk.pkl` gets two steps with `dir = "frontend"`: `prettier` (with `prettier-plugin-svelte`) and `eslint`
  (with `eslint-plugin-svelte`). So `lint_only` and `lint_fix` depend on `setup_frontend_deps`.
- ESLint uses the rule sets that need no type information. Rules with types need a `tsconfig` for every file and a
  `svelte-kit sync` first. `svelte-check` in `test_frontend_types` finds the type errors.
- Prettier reads `.editorconfig`, which gets a section for `svelte`, `ts`, `js`, `css`, `html` and `json` with 2
  spaces and 140 columns. `yamllint` skips `pnpm-lock.yaml`, from the commit that adds the lockfile.
- `test_frontend_bundle_size` adds the size of the `.gz` copy of every `.js` and `.css` file under
  `dist/<app>/_app/immutable` and compares it with `frontend/bundle-budget.json`: the first measured size plus
  some room. These are bytes that the Kotlin app really sends. The start page of an app loads only a part of
  these files, so the sum is the upper limit. The planning doc records the sizes.

  | SvelteKit app | JS and CSS with gzip | Budget       |
  |---------------|----------------------|--------------|
  | `www`         | 36,872 bytes         | 45,000 bytes |
  | `app`         | 38,883 bytes         | 47,000 bytes |
  | `admin`       | 36,127 bytes         | 44,000 bytes |

  These are the sizes of the shells. Almost all of it is the Svelte and SvelteKit runtime.
- `test_browser` uses the nginx port, so it always sees the built pages. One spec file, Chromium only. It proves:
  - Each app starts.
  - A link from one app to the next gives a new document.
  - A plain `<a href="/admin">` put into the `app` shell also gives the admin page. This tests the matcher.
  - `app` shows "Signed in" after `POST /dev/login`.
  - `/login?error=...` shows its message.
  - No page has an uncaught error or a `securitypolicyviolation` event. It does not fail on every console line,
    because Chromium logs the expected 401 of the signed-out shell as an error.
- `test_browser` sets `NODE_EXTRA_CA_CERTS` to the mkcert root for its own requests. If Chromium rejects the
  certificate, the config gets `ignoreHTTPSErrors`, and `pages.hurl` on `{{www_host}}` is then the proof of the
  `www` name.
- `test_hurl` depends on `app_frontend_build` and gets the variables `app_host` and `www_host`. A new
  `src/e2eTest/hurl/pages.hurl` checks the app marker and the headers of `/login`, `/login/`, `/admin`,
  `/admin/users/7`, `/`, `/pilot/lb_123`, `/settings` and `{{www_host}}/`. It also checks:
  - The HTML of `/login` has the Google link, and the HTML of `{{www_host}}/` has the heading text. This proves the
    prerender.
  - `{{www_host}}/login` is a 302 with the full `Location`, port included.
  - `{{www_host}}/nope` is the HTML 404 page.
  - `/v1/nope`, a missing file and `/login.html` are the problem 404.
  - One file under `_app/immutable/` has the cache header, and with `Accept-Encoding: br` it has
    `Content-Encoding: br`.
- `WebPagesTest` is reworked for section 6: the table of SvelteKit apps, the six answers, a path that tries to leave the
  directory, the redirect with a port in the `Host` header, the `.br` and `.gz` copies, the API answers that must
  not change, `HEAD`, "pages off" and the config of each environment.

`test_everything`, new steps in bold:

1. `setup_worktree_ports`, then `lint_only`, which now also runs prettier and eslint
2. `lint_nginx`, `catchall_compile`, **`test_frontend_types`**
3. **`app_frontend_build`**, **`test_frontend_bundle_size`**
4. `test_unit --rerun`, `test_e2e_all`, `catchall_test_no_skips`
5. `catchall_image_build`, which now also proves the Node stage
6. `catchall_image_smoke`, which runs `test_hurl` and then **`test_browser`** before it removes the container

## 9. Docs

- `planning/10-frontend-impl-firstpass.md`: this plan with a status list.
- `docs/arch-decision-record/frontend-sveltekit-apps.md`: why one SvelteKit app for each of the three in a pnpm
  workspace, the mode of each app, and what the split isolates.
- `AGENTS.md`: the new task file, pnpm, the rules of section 3, and a short list "SvelteKit 3 is not SvelteKit 2"
  with the link to the migration guide. The list has `#lib` for `$lib`, `$app/env` for `$app/environment`,
  `$app/state` for `$app/stores`, no `svelte.config.js`, and the matcher that refuses with `undefined`.
- Lines that this change makes wrong:
  - `planning/1-planning-api.md`: the reserved slugs `dev`, `health`, `openapi`, `swagger` and `v1`, and which
    SvelteKit app serves each route.
  - `README.md`, `planning/9-worktree-ports.md` and `planning/local-tls-plan.md`: the dev ports in the port table,
    the `www.` host and the new tasks.
  - `docs/why-mise-tasks.md`, `.claude/how-we-work/working-with-mise-tasks.md` and three comments in
    `tasks/backend-tasks.toml`: the task list and the order of `test_everything`.
  - `docs/why-vm-and-containers.md` and `docs/why-multiplatform-builds.md`: the number of image stages.

## 10. Steps

Each step is one working commit. Docs and commit messages use the `ste80-humanizer` skill.

First, as its own pull request that merges before the rest:

- Pull request #32: the `www` name in the certificate and the new check in `bin/setup_local_tls.sh`.

The front-end adds about 2 GB to a developer machine: the pnpm store, Chromium and a Node base image. A developer
with a nearly full disk runs `mise run cleanup_disk` before step 5.

1. This plan and the decision record.
2. Kotlin: the `[web_pages]` config, the serving of section 6 and `WebPagesTest`. This is green with no front-end.
3. Kotlin: the two headers in `configureHttp`.
4. nginx: `$http_host` and the `www` server name. `mise.toml`: the port and URL variables, and `app_urls`.
5. The workspace with pnpm, `packages/ui`, the `www` site, `tasks/frontend-tasks.toml`, the ignore files, the
   `yamllint` skip and the build steps in `test_everything`. After this step the Kotlin app serves a real built
   page.
6. The customer app (`app`) with the login page.
7. The admin app (`admin`).
8. The hk steps and the `lint_only` dependency.
9. Compression: `precompress` in each app, and the `.br` and `.gz` copies in the Kotlin app with their tests.
10. `test_frontend_bundle_size` with the measured budgets.
11. The `Dockerfile` stage and the two `docs/why-*` files.
12. `pages.hurl` and the `test_hurl` change.
13. Playwright, `test_browser`, `setup_frontend_browser` and the step in `catchall_image_smoke`.
14. The other doc corrections. Record the result of `mise run test_everything`.

After the certificate, the work can be cut into three pull requests: steps 1 to 5 and 8, steps 6 and 7, and steps 9
to 14.

## 11. Verification

- `mise run app_services_only`, `mise run app_dev_onlocal_fs`, `mise run app_frontend_build` and
  `mise run app_dev_frontend`. Open the dev address of `app` that `mise run app_urls` prints, with `/login`. Use the
  dev login, and follow the links to `/admin` and to the `www.` host. Each link to another app is a full load in
  the network panel.
- An edit of a page shows through hot reload on the dev port of that app.
- Open the same paths on the nginx port. They come from the Kotlin app and `frontend/dist`, and the login from the
  dev port still counts.
- On the nginx port of this worktree, the link from `www` to `/login` ends on port 11443, not on 443.
- View the source of the built `www` page and of the built login page: the text of the page is in the HTML.
- `mise run test_hurl` and `mise run test_browser` pass against `app_dev_onlocal_fs`.
- `curl -i "$LOGBOOK_URL_API/v1/nope"` still returns the `application/problem+json` 404.
- `mise run lint_only` passes.
- `mise run test_everything` passes at the end, which also proves that the image serves the pages.

## 12. Facts from the SvelteKit source

The front-end reviewer read these in the source of `@sveltejs/kit` 3.5.2 and `adapter-static` 4.0.1. Nothing ran,
so the first build of step 5 and step 6 is the check.

1. With `paths.base = '/admin'`, the pages are at the top of the output directory, not in an `admin/` directory.
2. The fallback `200.html` has an inline start script, and the page has its hash.
3. A route with `prerender = true` under a group with no `ssr = false` is written as an HTML file, and the runtime
   starts on it with no flash.
4. The prerendered page of `/login` is `login.html`.
5. A rest parameter with a matcher matches `/`.
6. The Vite proxy runs before SvelteKit. It picks by host name only through `bypass`.
7. A link with no `rel="external"` that matches no route gets a full load from the server.

## 13. Other risks

- Chrome must accept the certificate on a dev port.
- The `Set-Cookie` of `/dev/login` must pass through the Vite proxy with no change.
- `pnpm install` stops when a dependency has a build script that `allowBuilds` does not list. The fix is one line
  for each such package.
- The list of paths that are not pages has two copies: Kotlin, and one constant in `packages/ui` for the matcher
  and the proxy. `WebPagesTest` covers the first, and `test_browser` covers the second.
- SvelteKit 3 is new, and an example for version 2 can fail with no error. The list in `AGENTS.md` is the guard.
- `test_everything` gets about 2 to 3 minutes longer. This is an estimate of the reviewer.

## 14. Later work that this ticket makes more important

- The `Origin` check for cookie writes (`planning/99-future-plans.md`): `www` is a second origin on the same site,
  and the `www` host still answers `/v1`.
- Validators (`ETag`), so a `no-cache` page can answer 304.
- A redirect from `/x/` to `/x`, so each page of `www` has one address.
- Canonical links, a sitemap and share images for `www`. They need the address of the site in the build.
- A typed API client from the OpenAPI spec, unit tests for `hosts.ts`, and an accessibility check in `test_browser`.

## Result

### Changes from the plan

- The browser test of step 13 came before the linters, the compression and the size check. So a browser test
  covered the page changes of those steps. Its step in `catchall_image_smoke` came with the image stage.
- `app_frontend_build` and `setup_frontend_deps` run each time. mise did not skip them with `sources` and `outputs`.
  The build takes about 2 seconds, and pnpm stops early when the lockfile has no change.
- The login page shows one fixed message for any `?error=`. The API plan has no list of error codes yet.
- The `bypass` function of a dev server reads the host name from `:authority` when the request has no `Host`
  header. HTTP/2 has no `Host` header, so the first version sent every request to the Kotlin app. No automated test
  covers the dev servers.
- Chromium accepts the mkcert certificate, so `playwright.config.ts` has no `ignoreHTTPSErrors`.
- Every version is in a catalog of `pnpm-workspace.yaml`: `devCatalog` for the dev dependencies and the default
  catalog for the runtime dependencies. The plan had one catalog for the shared versions only, and the root
  `package.json` named the versions of the linters and of Playwright.
- `@logbook/ui` has its first runtime dependency, the data grid `@svgrid/grid`. No page uses it yet.
- `setup_frontend_lockfile` is a new task. It updates `frontend/pnpm-lock.yaml` after a change of a `package.json`,
  so nobody runs `pnpm` by hand.
- The disk space for the image stage came from a trim, not from a prune: `fstrim` on `/mnt/lima-colima` in the
  Colima VM returned 33.2 GiB to the Mac.

### Checks that passed

On 2026-12-14, in an AI session, each mise task in a Rex pane beside the session. The branch was on top of `main`
with pull request #32, and the certificate had the `www.logbook.localhost` name.

- `mise run test_everything`. Every step passed: the worktree ports, lint with prettier and eslint, the nginx check,
  compile, `svelte-check` with 0 errors in the 4 packages, the size check with the sizes of section 8, 219 unit
  tests, 8 e2e tests, no skipped tests, the image build with the `web` stage, and `catchall_image_smoke`. That last
  step ran 145 Hurl requests in 7 files and the 9 browser tests against the image `logbooklb-5mandrill-app`. With
  warm caches the run took about 1.5 minutes. The first `pnpm fetch` in the image took 67 seconds.
- The image has the three SvelteKit apps in `/app/web`, which is 1.2 MB. It runs as `app` and has no `node` command.
- With `mise run app_dev_onlocal_fs`, through nginx on port 11443: `mise run test_hurl` and `mise run test_browser`
  passed with strict certificate checks. `pages.hurl` got a 302 from
  `https://www.logbook.localhost:11443/login?return_to=/pilot` to
  `https://app.logbook.localhost:11443/login?return_to=/pilot`, and the `application/problem+json` 404 for an
  unknown `/v1` path.
- Compression: the largest chunk went from 41,443 bytes to 14,523 bytes with brotli.
- The dev servers, with `curl`: each of the three answered for its own app from source and sent every other
  request to the Kotlin app. The `X-Content-Type-Options` header showed which server answered, because only the
  Kotlin app sends it. The `Set-Cookie` of `/dev/login` passed through the proxy with no change.

### Not checked

- Hot reload in a browser, and the full page load between apps in the network panel of a browser. Section 11
  lists both. The browser test proves the full load between apps on the built pages only.
- Chrome on a dev port. The browser test uses the nginx port.
