# Front-end as three SvelteKit apps in a pnpm workspace

- Status: accepted
- Date: 2026-12-14

## Context

The product needs a public site, a customer app with a login page, and an admin app. The developer wants a hard page
load between these three. Each page then loads little JavaScript, and none of the three keeps the state of another one in
memory.

Two limits come from the backend:

- The Kotlin app is the only server in production. No Node process runs there.
- The Kotlin app serves the pages and `/v1` on one host, because the session cookie is host-only
  (`planning/8-api-impl-fourthpass-auth.md`).

We compared four layouts:

| Layout                                                     | Isolation                                    | Cost                                                              |
|------------------------------------------------------------|----------------------------------------------|-------------------------------------------------------------------|
| A workspace with one SvelteKit app for each of the three   | Dependencies, state and bundles are separate | A workspace tool, and each app ships the SvelteKit client runtime |
| A workspace with one Svelte + Vite project for each one    | Dependencies, state and bundles are separate | A workspace tool, and a router and data loading rules of our own  |
| One Vite project with one HTML entry for each of the three | State is separate                            | One lockfile, and the bundler shares chunks between the entries   |
| One SvelteKit project with `data-sveltekit-reload`         | State is separate after a reload             | One router and one route manifest know every route                |

SvelteKit has no option for more than one entry point in a project. Its router treats a link outside `paths.base`
as external, so one SvelteKit app for each of the three gives a hard load between them with no extra code.

## Decision

The front-end is a pnpm workspace in `frontend/` with three SvelteKit 3 apps. `adapter-static`
writes plain files, and the Kotlin app serves them.

| SvelteKit app | Where                       | How the build makes it                                           |
|---------------|-----------------------------|------------------------------------------------------------------|
| `www`         | The `www.` host             | Each page is prerendered to HTML. The runtime starts on it later |
| `app`         | The root of the `app.` host | A single-page app. The login page at `/login` is prerendered     |
| `admin`       | `/admin` on the `app.` host | A single-page app                                                |

The login page is a page of `app` and not an app of its own, because a user goes from it straight into the customer app.

Prerender is a step of `vite build`. Node runs in the build and in the dev servers of a developer, and not in
production.

pnpm is the package manager. `pnpm-workspace.yaml` holds every version in two catalogs: `devCatalog` for the dev
dependencies and the default catalog for the runtime dependencies. No `package.json` names a version, so one edit
upgrades all the apps. pnpm does not run the build script of a dependency unless the workspace allows it.

## What this isolates

- Each app has its own `package.json`, its own build and its own `_app` directory. No chunk is shared between
  apps, and an app can deploy alone later.
- Each app is a different document. No JavaScript memory is shared, and a link between two apps is a full
  load.
- The apps on one host share cookies and `localStorage`, and every bundle is a public file. The split is not a
  security boundary between the customer app and the admin app.

## What this costs

- Each app ships its own copy of the Svelte and SvelteKit runtime. `test_frontend_bundle_size` measures it.
- SvelteKit runs with no server of its own, so server `load` functions, form actions and hooks are not available.
  The apps use the router, the layouts and the prerender step.
- A link that leaves an app needs `rel="external"`. The prerender step stops the build when a page has a link to
  a path that the app does not have.
- SvelteKit 3 is new, and an example for version 2 can fail with no error. `AGENTS.md` lists the differences.

## Sources

- [SvelteKit: single-page apps](https://svelte.dev/docs/kit/single-page-apps) and
  [page options](https://svelte.dev/docs/kit/page-options)
- [SvelteKit: `adapter-static`](https://svelte.dev/docs/kit/adapter-static)
- [SvelteKit: link options](https://svelte.dev/docs/kit/link-options)
- [SvelteKit: migration to version 3](https://svelte.dev/docs/kit/migrating-to-sveltekit-3)
- [SvelteKit: `is_external_url`](https://github.com/sveltejs/kit/blob/main/packages/kit/src/runtime/client/utils.js)
- [pnpm: workspaces](https://pnpm.io/workspaces), [catalogs](https://pnpm.io/catalogs) and
  [supply chain security](https://pnpm.io/supply-chain-security)
- `planning/10-frontend-impl-firstpass.md`
