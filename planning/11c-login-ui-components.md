# A design system for the SvelteKit apps, with the login page first

This file is the third of three. `planning/11a-login-local-dev.md` has the Google sign-in and a plain login page.
`planning/11b-login-prod.md` has the prod setup. This file gives the login page its design, and it gives the three
SvelteKit apps the components, the playground and the tests that every later page uses.

## The todo list

1. Sort each component into a stage of Atomic Design: atom, molecule, organism, template or page.
2. Let a component import only from its own stage or from a lower one, and let a lint rule check it.
3. Keep `fetch`, `location` and `$app/*` in the page. Every other stage gets props and calls back.
4. Put each value of the look in one theme file: color, type, space, radius and the focus ring.
5. Style with Tailwind CSS 4 classes that read the theme. A component has no `<style>` block.
6. Show each component in Storybook 11, with one story for each state.
7. Turn the telemetry of Storybook off before its first start.
8. Write down the quality bar as a list, and name the check that proves each line.
9. Run each story as a test: it renders, it works with the keyboard, and axe finds no violation.
10. Keep an ARIA snapshot and a screenshot of each story in git.
11. Take the screenshots on macOS only, and say so when another system skips them.
12. Test the real `/login` page through nginx, because only the built page has the content security policy.
13. Prove the tools on one small component before the first new component exists.
14. Make the login one button, "Continue with Google", and keep the routes and the `return_to` rule.
15. Measure the size of each app after each step, and raise a budget only in a commit that says why.
16. Run `mise run test_everything`, and write down the result and what changed.

## Context

The login page works, and it is plain HTML with no CSS (`planning/11a-login-local-dev.md`). `frontend/packages/ui`
has five CSS variables in `tokens.css` and one component, `AppNav.svelte`. No page has a design, and the workspace has
no place to look at a component alone.

After this pass:

- The login page has a design, and it is made of components from `frontend/packages/ui`.
- Each component has a stage of Atomic Design, a page in Storybook, and tests that run with one mise task.
- The components of the login are the model for each later component. "Good enough" is the list in "The quality bar",
  and a test checks each line of it.

The login keeps its routes and its `return_to` rule. It loses the email field, and its button has a new text. The API
does not change: without a `login_hint`, it already sends `prompt=select_account` to Google.
`frontend/e2e/shells.spec.ts` and `src/e2eTest/hurl/pages.hurl` are the proof. Each step names the tests that it
changes.

## The design of the login page

The design is at <https://claude.ai/code/artifact/84811542-ce33-40da-84de-1d411e98d48d>. The "Signed in" artboard there is
a part of the prototype, and it does not change the app shell.

One centered column, in the middle of the window: at most 336 px wide, 24 px of space at the sides, 32 px between the
parts. It is the same on a phone and on a desktop:

1. A placeholder for the logo, 64 px square, with a radius of 16 px
2. The `<h1>` "Sign in to Logbook", 24 px on 32 px, weight 600
3. The alert, only after a failed login
4. The Google button, as wide as the column and at least 48 px high
5. The hint "Use your @andxyz.com account.", 14 px on 20 px, 20 px under the button. It is hidden for
   `account_not_allowed`, because the alert says the same
6. "Press Enter to continue", with Enter in a `<kbd>`, only under `@media (any-pointer: fine)`. A browser cannot say
   that it has a keyboard

A dev build also has the dev login button, under the hint.

The states:

- Ready: the button is disabled until the runtime has started. Then the page focuses it, on a device with a fine
  pointer. `autofocus` does not work on a disabled button. A phone gets no focus, so it shows no focus ring.
- Loading: a spinner takes the place of the G, and the text is "Opening Google…". The button has `aria-busy` and
  `aria-disabled`, not `disabled`, so it keeps the focus.
- Failed: the alert has the text of today and a second line in monospace, `error=<code>`. The code is
  `account_not_allowed` or `login_failed`. Every other value of the query shows `login_failed`, so the page never prints
  text from the URL.

## Atomic Design in this workspace

Brad Frost gives five stages. The quotes are from chapter 2 of "Atomic Design".

| Stage     | His definition                                                                                             |
|-----------|------------------------------------------------------------------------------------------------------------|
| Atoms     | "the foundational building blocks that comprise all our user interfaces"                                   |
| Molecules | "relatively simple groups of UI elements functioning together as a unit"                                   |
| Organisms | "relatively complex UI components composed of groups of molecules and/or atoms and/or other organisms"     |
| Templates | "page-level objects that place components into a layout and articulate the design's underlying content structure" |
| Pages     | "specific instances of templates that show what a UI looks like with real representative content in place" |

The first four stages are folders of `frontend/packages/ui/src`: `atoms/`, `molecules/`, `organisms/` and
`templates/`. A page is a route of a SvelteKit app.

The design tokens are below the atoms. They are values, not components, and they are in one theme file.

Rules that follow from the stages:

- Imports go down. An atom imports no component. A molecule imports atoms. An organism imports atoms, molecules and
  other organisms. A template imports any of them. An ESLint rule for each folder stops an import that goes up.
- Only a page knows the app. Atoms, molecules, organisms and templates get their data as props and report an event
  with a callback prop. They do not call `fetch`, read `location` or import `$app/*`. This is the rule that
  `frontend/packages/ui` already has, and it lets a story show a component with no server.
- A template has no content of its own. It takes snippets and places them.
- A page is a route. It reads the URL, calls the API, and moves the browser.
- The names stay. Frost says that other names are fine. We keep his five names for the folders and for the
  Storybook sidebar, so the stage of a component is in its path.

How to find the stage of a new component:

| Question                                                             | Stage    |
|----------------------------------------------------------------------|----------|
| Does it contain no other component?                                  | Atom     |
| Is it a few atoms that do one job together?                          | Molecule |
| Is it a section of an interface that can be on a page by itself?     | Organism |
| Does it only place other components, with no content of its own?     | Template |
| Does it read the URL or call the API?                                | Page     |

Frost also says that "Atomic design is not a linear process". We design the login page and its parts together. The
steps below go from atoms to the page only because that order is easy to review.

## The components of the login

| Stage    | Component            | What it is                                                                    | States that get a story                                  |
|----------|----------------------|-------------------------------------------------------------------------------|----------------------------------------------------------|
| Atom     | `Button`             | A `<button>` with the variants `primary`, `secondary` and `quiet`             | Default, hover, focus, pressed, disabled, loading, long text |
| Atom     | `Heading`            | `<h1>` to `<h3>`. The level and the size are separate props                   | Each size, each level, long text                         |
| Atom     | `Text`               | A paragraph with the tones `default` and `muted`, in two sizes                | Each tone, each size, long text                          |
| Atom     | `Key`                | A `<kbd>` with the name of a key                                              | Default                                                  |
| Atom     | `Link`               | An `<a>`. `external` adds `rel="external"`                                    | Default, hover, focus, external                          |
| Atom     | `Icon`               | An inline SVG from a fixed list: `alert`, `info`                              | Each icon                                                |
| Atom     | `HamburgerMenu`      | A button that opens a panel under it, as a native popover                     | Closed, hover, focus, pressed, open                      |
| Atom     | `GoogleLogo`         | The "G" of Google, from Google's own files, with no change                    | Default                                                  |
| Atom     | `Spinner`            | A sign that work is in progress. It does not turn with reduced motion         | Next to a text. The tests check it with reduced motion   |
| Molecule | `Logo`               | The logo of Logbook, in two sizes. It is a placeholder now                    | Each size                                                |
| Molecule | `Alert`              | `Icon`, a text and an optional line of code. The tone `danger` has `role="alert"` | Danger, info, with a code, long text                |
| Molecule | `GoogleSignInButton` | `GoogleLogo` and "Continue with Google", by Google's branding rules           | Default, hover, focus, disabled, loading                 |
| Organism | `AppNav`             | `Logo` and the name on the left, `HamburgerMenu` with the links on the right. It stays at the top while the page scrolls | Closed, and open in each of the three apps |
| Organism | `LoginForm`          | `Logo`, the heading, the `Alert`, the `GoogleSignInButton`, the hint and the Enter line | Ready, not ready, loading, each error, with an extra action |
| Template | `AuthTemplate`       | A centered column for the content of the page                                 | With a placeholder block, with high content              |
| Page     | `/login`             | `(public)/login/+page.svelte` of `app`                                        | Default, `account_not_allowed`, `login_failed` |

- `LoginForm` gets `workspaceDomain`, `error`, `ready` and `loading`, and it calls `onsignin`. The page turns the query
  into one of the two codes or into nothing. It builds the address of `/v1/auth/google/start` and sets `location.href`.
- The dev login button is a snippet that the page gives to `LoginForm`, so the organism does not import `$app/env`.
  A built Storybook is not a dev build, so the story of the organism shows this state, not the story of the page.
- The page reads the query from `page.url` of `$app/state`, inside `onMount`. Today it reads `location.search`. A story
  can then set the error code through the mock of `$app/state`.
- Atoms and molecules have no text of their own, except the two texts of `GoogleSignInButton`. `LoginForm` holds the
  other English texts of the login. `pages.hurl` reads the heading and the button text from the prerendered HTML, so the
  logo in the button is an image with an empty `alt`.
- `Label`, `TextInput` and `FormField` come with the first page that has a form.
- The app shell uses `Button` and `Link` for its `Sign out` button and its `Sign in` link. The rest of the shell is
  not in this pass.

### The Google button

Google's branding page allows a button of our own, with rules. `GoogleSignInButton` follows them:

- The logo is the standard color "G" from Google's download, `signin-assets.zip`. The file is the dark square icon as
  SVG with a `viewBox` of `10 10 20 20` and without the two paths of the button around it. The page forbids a change
  of the size or the color of the logo, so the G stays 20 px. Google's own dark icon has the G on the fill `#131314`.
- The logo is a file in an `<img>`. The SVG has filters with an `id`, and two inline copies on a page collide.
- The text is "Continue with Google", one of the three texts that the page recommends.
- The fill is `#131314`, with a 1 px stroke `#8E918F` and the text `#E3E3E3`. On hover the fill is `#1F1F20`.
- The space is 12 px at the sides and 10 px between the logo and the text.

The page names the font "Google Sans Medium", 14 px on 20 px. Our button has the system font, 16 px on 24 px, weight
500. The page also says nothing about the spinner and "Opening Google…". An `Internal` app has no brand review.

## The quality bar

A component is done when each line is true. Each line names its check.

| Area          | Rule                                                                                             | Check                                           |
|---------------|--------------------------------------------------------------------------------------------------|-------------------------------------------------|
| API           | A short list of typed props with `$props()`, and no rest props                                  | `test_frontend_types`, and the docs page of the story |
| API           | No `fetch`, no `location`, no `$app/*`, no import from a higher stage                            | ESLint                                          |
| States        | One story for each state in "The components of the login"                                        | Review, and the story list in the snapshot test |
| Contrast      | Text has 4.5:1 against its background, and large text has 3:1 (WCAG 2.2, 1.4.3)                  | axe on each story                               |
| Contrast      | The border of a control and the focus ring have 3:1 against what is next to them (1.4.11)        | `test_frontend_token_contrast`                  |
| Focus         | Each control shows a focus ring, or a new underline on a `Link`, when the keyboard reaches it (2.4.7) | A `Focus` story and its screenshot              |
| Keyboard      | Each action works with the keyboard only (2.1.1)                                                 | The `play` function of the story                |
| Target size   | Each control is at least 44 px high, and the Google button 48 px. WCAG asks for 24 by 24 px (2.5.8) | The `play` function measures the box            |
| Name and role | Each control has a name that code can read (4.1.2)                                               | The ARIA snapshot                               |
| Errors        | An error has an icon and a text. Color alone is not the sign (1.4.1)                             | The ARIA snapshot and the screenshot of `Alert`  |
| Messages      | A message that appears has `role="alert"` (4.1.3)                                                | The ARIA snapshot                               |
| Reflow        | At a width of 320 px, the story has no sideways scroll (1.4.10)                                  | The snapshot test compares `scrollWidth`        |
| Text size     | Sizes are in `rem`. At 200 % text size, no text is cut (1.4.4)                                   | The page test sets the root font size           |
| Motion        | An animation runs only under `motion-safe:`                                                      | The snapshot test with reduced motion           |
| Themes        | The component reads only theme tokens and has no `dark:` class. `GoogleSignInButton` has the colors of Google | Review                          |
| Forced colors | The page is usable when the system forces its colors                                             | One screenshot of the page story                |
| Content       | A long text wraps, and it does not push the layout wider                                         | A `Long text` story                             |
| Security      | No inline script, no file from another host, no `securitypolicyviolation` event                  | `test_browser` on the built page                |
| Size          | Each app stays in its budget in `frontend/bundle-budget.json`                                    | `test_frontend_bundle_size`                     |

Our page has no puzzle and no memory test, so it meets "Accessible Authentication" (3.3.8).

Stories and screenshots are in git. They use invented names and addresses only.

## Design

### Theme tokens and Tailwind CSS 4

- `tailwindcss` and `@tailwindcss/vite` go in `devCatalog`. The docs show version 4.3.
- `frontend/vite.shared.ts` gives each app the Tailwind plugin. The docs put it before `sveltekit()`:
  `plugins: [tailwindcss(), sveltekit({...}), app.devServer]`.
- New `frontend/packages/ui/src/theme.css` with one `@theme` block. Tailwind's docs name this layout: "You can put
  shared theme variables like this in their own package in monorepo setups". `tokens.css` goes away.
- Each app gets `src/app.css`, and its root layout imports that file:

  ```css
  @import 'tailwindcss';
  @import '@logbook/ui/theme.css';
  @source '../../../packages/ui/src';
  @source not '../../../packages/ui/src/**/*.stories.svelte';
  ```

  Tailwind does not scan `node_modules`, and pnpm links `@logbook/ui` there. So `@source` names the real directory.
- The theme starts with `--color-*: initial`. Then only our colors exist, and a class such as `bg-red-500` makes no CSS.
  The space scale, the breakpoints and the type scale of Tailwind stay.
- The color tokens are roles, not shades:

  | Token                        | For                                         | Needs                           |
  |------------------------------|---------------------------------------------|---------------------------------|
  | `--color-surface`            | The page                                    |                                 |
  | `--color-surface-raised`     | A card or an input                          |                                 |
  | `--color-on-surface`         | Text                                        | 4.5:1 on both surfaces          |
  | `--color-on-surface-muted`   | A hint                                      | 4.5:1 on both surfaces          |
  | `--color-border`             | The border of a control                     | 3:1 on both surfaces            |
  | `--color-accent`             | The primary button and a link               | 4.5:1 as text on both surfaces  |
  | `--color-on-accent`          | Text on the accent                          | 4.5:1 on the accent             |
  | `--color-danger-surface`     | The background of a danger `Alert`          |                                 |
  | `--color-on-danger-surface`  | Its text                                    | 4.5:1 on the danger surface     |
  | `--color-danger-icon`        | Its icon                                    | 3:1 on the danger surface       |
  | `--color-focus`              | The focus ring                              | 3:1 on both surfaces            |
  | `--color-google`             | The Google button                           |                                 |
  | `--color-google-hover`       | The Google button under the mouse           |                                 |
  | `--color-google-border`      | Its border                                  | 3:1 on the page and on both fills |
  | `--color-on-google`          | Its text                                    | 4.5:1 on both fills             |

  The values: surface `#121212`, raised `#262626`, text `#f2f2f2`, muted `#a8a8a8`, border `#8a8a8a`, accent and focus
  `#8ab4f8`, text on the accent `#121212`, danger surface `#3a1d1b` with the text `#ffdad6` and the icon `#ffb4ab`.
- Dark is the look for everyone, in all three apps. The theme does not read `prefers-color-scheme`, and `color-scheme`
  is `dark`.
- There are no light values in this pass. Light is a preference that a user sets after the sign-in, and the pass that
  builds the preference adds a block for `data-theme="light"` on `<html>`. A component never writes `dark:`, so that
  pass changes only `theme.css`. `/login` stays dark then too. A link from the app shell to `/login` stays in the same
  document and keeps the attribute, so the selector of that block must not match while the login page is open. The
  background of the page is on `<html>`, so a dark wrapper is not enough.
- Other tokens: `--font-sans` and `--font-mono` are the fonts of the system, so there is no font file and no late change
  of the text. The radii are `--radius-sm` with 5 px for a key, `--radius-md` with 10 px for the controls and the alert,
  and `--radius-lg` with 16 px for the logo. The focus ring is a 2 px outline with a 2 px offset.
  A `Link` has no ring. Its underline changes to `--color-on-surface` with 2 px.
- A component uses classes only. Tailwind's docs say "we recommend avoiding `<style>` blocks in your components". A
  variant is a lookup in a typed map of complete class names, because "Tailwind treats all of your source files as
  plain text" and cannot see a name that code puts together.
- Preflight removes the default look of headings, lists and buttons. S1 gives the few existing pages the classes
  that they then need, so each control still looks like a control.
- The content security policy does not change. Tailwind writes a CSS file, and `style-src 'self'` allows it.
- Tailwind 4 needs Chrome 111, Safari 16.4 or Firefox 128. These become the oldest browsers that the apps support.
- `prettier-plugin-tailwindcss` sorts the classes. It "must be loaded last", after `prettier-plugin-svelte`, and
  `tailwindStylesheet` in `.prettierrc` names `apps/app/src/app.css`.

### Storybook 11

- The framework is `@storybook/sveltekit`. Its docs ask for "SvelteKit ≥ 3" and "Vite ≥ 8". Svelte CSF is built in, so
  the archived `@storybook/addon-svelte-csf` is not installed.
- Storybook is in `frontend/apps/app/.storybook/`. The framework needs a SvelteKit app, and `/login` is a page of
  `app`. Page stories of `www` and `admin` are not in this pass.
- `main.ts` loads the stories of two places:

  ```ts
  stories: [
    { directory: '../../../packages/ui/src', files: '**/*.@(mdx|stories.svelte)' },
    { directory: '../src/routes', files: '**/*.stories.svelte' },
  ],
  ```

- A story file is next to its component: `atoms/Button.svelte` and `atoms/Button.stories.svelte`. SvelteKit reads
  only the `+` files of `src/routes`, so `login.stories.svelte` can be next to `+page.svelte`.
- A story gets its `Story` component from `defineMeta` of `@storybook/sveltekit`, a dev dependency of `packages/ui` too.
  The docs also show `preview.meta()`, but a component package would then import a file of `apps/app`.
- The title of a story starts with its stage: `Atoms/Button`, `Molecules/Alert`, `Pages/Login`. `storySorts` in
  `main.ts` has the order `Tokens`, `Atoms`, `Molecules`, `Organisms`, `Templates`, `Pages`.
- `.storybook/preview.ts` imports `../src/app.css`, and it has `tags: ['autodocs']`. Storybook then makes a docs page
  from the props of each component. This works with TypeScript 6: "Projects on TypeScript 7 get no docgen".
- A `Tokens` page shows each color, the type scale, the space scale and the radii.
- Addons: `@storybook/addon-docs`, `@storybook/addon-a11y`, `@storybook/addon-vitest` and
  `storybook-addon-pseudo-states`.
- The page story shows the real `+page.svelte`. This is why the framework is `@storybook/sveltekit`: it supports
  `$app/env` and `$app/paths`, and it replaces `$app/navigation` and `$app/state` with mocks. A story sets a mock in
  `beforeEach`.
- Telemetry is off in two places: `core: { disableTelemetry: true }` in `main.ts`, and
  `STORYBOOK_DISABLE_TELEMETRY=true` in the `env` of each mise task. The docs say that the `boot` event leaves before
  Storybook reads the config, so only the variable stops it.
- `mise.toml` gets `LOGBOOK_PORT_STORYBOOK`: `6006` in the main checkout and `<slot>006` in a worktree.
  `mise run app_urls` prints the address.
- The build goes to `frontend/storybook-static`. `.gitignore`, `.dockerignore`, ESLint and Prettier skip it. The Kotlin
  app does not serve it, and the image does not have it.

### The tests

| Layer          | Tool                                                              | What it proves                                                              | Task                      |
|----------------|-------------------------------------------------------------------|-----------------------------------------------------------------------------|---------------------------|
| Story tests    | `@storybook/addon-vitest`: Vitest in "Playwright's Chromium browser" | Each story renders. Its `play` function passes. axe finds no violation    | `test_frontend_stories`   |
| Snapshot tests | `@playwright/test` against the built Storybook                    | The ARIA tree, the look, the reflow and axe, for each story                 | `test_frontend_snapshots` |
| Page tests     | `@playwright/test` through nginx, in `e2e/shells.spec.ts`         | The built `/login`: the content security policy, the keyboard, axe, 200 % text, a light system | `test_browser`         |

Story tests:

- A story is a test with no extra file. The `play` function does what a user does, with `userEvent` and `expect` from
  `storybook/test`.
- `parameters.a11y.test` is `'error'` in `preview.ts`. Then "violations return a failing test in the Storybook UI and
  CLI/CI". The same findings show in the playground while you work.
- The command is `vitest --project=storybook`. It needs no running Storybook.

Snapshot tests:

- A second Playwright config, `frontend/playwright.stories.config.ts`. Its `webServer` serves
  `frontend/storybook-static` on `LOGBOOK_PORT_STORYBOOK_TEST`, so the test needs no nginx and no Kotlin app.
- The test reads the story list from `index.json` of the build. A new story is in the test with no edit.
- For each story, at 320 px and at 1280 px:
  - `toMatchAriaSnapshot`: a YAML copy of the accessibility tree. The two widths share one copy.
  - `@axe-core/playwright`: no violation. This covers the width of 320 px, which the story tests do not run.
  - `scrollWidth` is not more than `clientWidth`.
  - `toHaveScreenshot`, on macOS only.
- The baselines are in git, next to the spec. Playwright puts the browser and the system in the file name, for example
  `-chromium-darwin.png`. Its docs say that "Screenshots differ between browsers and platforms", so one system makes
  and checks them. On another system the task prints that it skips the screenshots, and the other three checks run.
- `mise run test_frontend_snapshots -- --update-snapshots` writes new baselines. A commit that changes a baseline says
  what changed in the look.
- The system font is part of each screenshot. A macOS upgrade can change it. Then the baselines get a commit of their
  own.

Page tests, new in `e2e/shells.spec.ts`:

- After the load, the button has the focus, and Enter starts the login.
- A value of `error` that we do not know is not in the page, and the alert shows `error=login_failed`.
- With a light system setting, the background of the page is `#121212`.
- axe finds no violation on `/login` and on `/login?error=account_not_allowed`.
- With the root font size at 200 % and a width of 320 px, the page has no sideways scroll and no cut text.

### mise tasks and `test_everything`

| Task                      | Does                                                           | Depends on                                    |
|---------------------------|----------------------------------------------------------------|-----------------------------------------------|
| `test_frontend_token_contrast` | Checks the contrast of the token pairs in `theme.css`     | Nothing                                       |
| `app_dev_storybook`       | Starts Storybook in the foreground on the port of the worktree | `setup_frontend_deps`, `setup_worktree_ports` |
| `app_storybook_build`     | Builds Storybook to `frontend/storybook-static`                | `setup_frontend_deps`                         |
| `test_frontend_stories`   | Runs each story as a test                                      | `setup_frontend_browser`                      |
| `test_frontend_snapshots` | Checks each story of the built Storybook                       | `setup_worktree_ports`, `setup_frontend_browser`, `app_storybook_build` |

`test_everything` gets `test_frontend_token_contrast` after `test_frontend_types`. After `test_frontend_bundle_size`, it
gets `test_frontend_stories` and then `test_frontend_snapshots`.

## Steps

Each step is one commit on top of the one before it. The branch works after each step, so a review can stop at any of
them.

- A step ships something that a person can see or run. From S8 on, each step also puts its components in a real page.
- A step has about 100 to 400 lines written by hand. The lockfile and the baselines are generated, and they come on top.
- A step has its tests, a clean `mise run lint_only`, and the checks of "Checks" that exist by then.
- The commit message gives the bundle sizes when they change.

- [x] S0. This plan

Foundation: the look and the rules

- [x] S1. Tailwind CSS 4 and the theme, in the three apps
- [x] S2. The contrast check of the theme
- [x] S3. The stage folders and the lint rules of the stages

Tools: the playground and the tests

- [x] S4. Storybook 11 with the stories of `AppNav`
- [x] S5. The `Tokens` page
- [x] S6. Story tests
- [x] S7. Snapshot tests: ARIA, axe and reflow, then screenshots

Components: each one goes into a page

- [x] S8. `Heading`, `Text` and `Link`, in every page
- [x] S9. `Button` and `Spinner`, in the app shell
- [x] S10. `Icon` and `Alert`, for the messages of the login and the shell
- [x] S11. The login is one button, with no email
- [x] S12. `GoogleLogo` and `GoogleSignInButton`, for the look of the button
- [x] S13. The loading state of the button, and the way back from Google

The login page

- [x] S14. `AuthTemplate`, the layout of the login page
- [x] S15. `LoginForm`, and a page that only knows the URL and the API
- [x] S16. The story of the real page, and its last tests through nginx

The end

- [x] S17. The docs
- [x] S18. The full check and the result

### S1. Tailwind CSS 4 and the theme, in the three apps

After this commit, every page reads its colors, type and space from one theme file. The three apps are dark for
everyone, and apart from that the pages look almost as before.

- `tailwindcss`, `@tailwindcss/vite` and `prettier-plugin-tailwindcss` in `devCatalog`, and the lockfile.
- `vite.shared.ts` gives the Tailwind plugin to each `vite.config.ts`, before `sveltekit()`.
- New `packages/ui/src/theme.css`. New `src/app.css` in each app, and each root layout imports it. `tokens.css` goes
  away.
- `AppNav.svelte` changes its `<style>` block for classes.
- The existing pages get the classes that they need after Preflight: headings, links, buttons and the email input.
- `shells.spec.ts` looks for the exact text `<h1>Logbook</h1>`. The check now accepts a class and the comments of
  Svelte.
- `.prettierrc` gets the Tailwind plugin, last in the list, and `tailwindStylesheet`.
- `bundle-budget.json` changes only if an app is over its budget. Before this step, `www` has 36,869 bytes, `app` 40,202
  and `admin` 36,121.

Proof: `test_browser` and `test_hurl` pass. `test_browser` also fails on a policy violation. A new test opens each of
the three apps with a light system setting and finds a dark background.

Look at: the token values in `theme.css`, and the three apps.

### S2. The contrast check of the theme

After this commit, a color that is hard to read stops `test_everything`.

- New `frontend/scripts/check-token-contrast.js`, a Node script as `check-bundle-size.js`. It checks each pair of the
  token table.
- It also fails when the theme has a color that no pair checks, so a new token cannot skip the check.
- New task `test_frontend_token_contrast`, and its place in `test_everything`.

Proof: change one color on purpose, and the task names the token, the ratio and the ratio that it needs.

Look at: the list of pairs in the script, next to the token table of this file.

### S3. The stage folders and the lint rules of the stages

After this commit, a wrong import between two stages is a lint error, before the first new component exists.

- The folders `atoms/`, `molecules/`, `organisms/` and `templates/`. `AppNav` moves to `molecules/`.
- `AppNav` gets the origin of the public site as a prop. Today it reads `location.host`, and the new rule forbids that.
  The layouts of `app` and `admin` call `siblingOrigin` in `onMount`.
- ESLint rules for `packages/ui/src`: no import from a higher stage, no `$app/*`, no `#lib`, no `fetch` and no
  `location`.

Proof: one wrong import for each rule fails `lint_only`, and `test_browser` passes. The commit message lists the imports
that were tried.

Look at: the rules in `eslint.config.js`.

### S4. Storybook 11 with the stories of `AppNav`

After this commit, `mise run app_dev_storybook` opens the playground.

- `storybook`, `@storybook/sveltekit` and `@storybook/addon-docs` in `devCatalog`.
- `apps/app/.storybook/main.ts` and `preview.ts`: the two story directories, the sidebar order, `autodocs`,
  `../src/app.css` and `disableTelemetry`. The docs pages get the dark theme too, or a story is on a white background.
- `viteFinal` in `main.ts` removes the plugin `logbook-dev-server`. Its proxy sends every request of another host to the
  Kotlin app, so Storybook would not get its own files.
- `AppNav.stories.svelte` with a story for each of the three apps.
- Each `app.css` gets `@source not` for `*.stories.svelte`. Without it, the CSS of each app has the classes of the
  stories.
- `LOGBOOK_PORT_STORYBOOK` in `mise.toml`, the tasks `app_dev_storybook` and `app_storybook_build`, and a line in
  `app_urls`.
- `storybook-static` in `.gitignore`, `.dockerignore`, `.prettierignore` and the ignores of ESLint.
- The time of the Node stage of the image before and after, because it now fetches Storybook too.

Proof: the build has `index.json` with the three stories. The bundle sizes of the three apps do not change.

Look at: `main.ts`, and the playground itself.

What the published packages of version 11.1.0 say about the facts that this step needs:

| Fact                                                                     | Answer                                                                                       |
|--------------------------------------------------------------------------|----------------------------------------------------------------------------------------------|
| The framework works with no `svelte.config.js`                           | Yes. It loads `vite.config.ts` from the directory above `.storybook`                         |
| The Tailwind plugin of `vite.config.ts` runs in Storybook                | Yes. The framework removes only two plugins of SvelteKit                                     |
| A `stories` entry can name a directory outside `apps/app`                | Yes. The path starts at `.storybook`                                                         |
| The dev server plugin of `vite.shared.ts` leaves the Storybook server alone | No. `viteFinal` must remove it                                                            |
| A story can set `page.url` of `$app/state`                               | Yes, in `beforeEach`                                                                         |
| The static build has `index.json`                                        | Yes                                                                                          |

Each answer is also true in this workspace. Storybook brings `esbuild`, which has an install script. `allowBuilds` in
`pnpm-workspace.yaml` refuses that script, and Storybook works without it.

### S5. The `Tokens` page

After this commit, a designer can see each token in the playground.

- A `Tokens` page with the colors, the type scale, the space scale, the radii and the focus ring. It reads
  the values from the page, so it has no second copy of them.

Proof: each token of `theme.css` is on the page.

Look at: the page. This is the best moment to change a color or a size, because few components use them yet.

### S6. Story tests

After this commit, each story is a test, and an accessibility violation is a failure.

- `vitest`, `@vitest/browser-playwright`, `@storybook/addon-vitest` and `@storybook/addon-a11y`.
- `apps/app/vitest.config.ts` with the project `storybook`, and `a11y.test: 'error'` in `preview.ts`.
- `vitest.config.ts` names the Tailwind and SvelteKit plugins itself. If it extends `vite.config.ts`, it also gets
  `logbook-dev-server`, which must stay out here too.
- The stories of `AppNav` get a `play` function that reaches each link with the keyboard.
- New task `test_frontend_stories`, and its place in `test_everything`.

Proof: break the name of one link and one color on purpose. The task fails two times, one time for each reason.

Look at: `vitest.config.ts`, and one `play` function as the model for the next ones.

### S7. Snapshot tests: ARIA, axe and reflow, then screenshots

After this commit, a change in the look or in the accessibility tree of a story shows in the diff of a review.

- `playwright.stories.config.ts` and one spec, `e2e-stories/stories.spec.ts`. The spec reads `index.json`, so a new
  story needs no edit.
- `playwright.config.ts` keeps its `testDir`, so `test_browser` does not run the new spec.
- `@axe-core/playwright` in `devCatalog`.
- The four checks of "The tests", and a second run of the animations with reduced motion.
- The screenshots run on macOS only. Another system prints that it skips them.
- The first baselines, for `AppNav` and the `Tokens` page.
- New task `test_frontend_snapshots`, and its place in `test_everything`.

Proof: change one class on purpose, and the task fails. Run it two times with no change, and it passes two times.

Look at: the spec. Then look at the first images, because each later step adds more of them.

### S8. `Heading`, `Text` and `Link`, in every page

After this commit, the texts and the links of the three apps come from components.

- The three atoms with their stories, `play` functions and baselines.
- Each `<h1>`, paragraph and link of the three apps uses them, and so does `AppNav`.
- `Link` gets a ready `href`. A page calls `resolve()`, because `packages/ui` does not import `$app/paths`.

- A component has a short list of named props, and no `{...rest}`. One use of rest props or of
  `<svelte:element>` brings 2.8 kB of Svelte into each app.
- ESLint checks the `href` of a `Link` in the apps, because the rule of SvelteKit reads only an `<a>`.

Proof: `test_browser` and `pages.hurl` pass. One test of `test_browser` gets a wait that it did not have.

Look at: the props of the three atoms. Each later component follows them.

### S9. `Button` and `Spinner`, in the app shell

After this commit, `Sign out` has the design, and it shows that it works on the sign-out.

- `Spinner`, and `Button` with its three variants and the states of the table. An atom imports no atom, so the two share
  the classes in `atoms/spinner.ts`.
- A story file is not in the CSS of the apps, so a story uses `style` for its own layout, and no Tailwind class.
- A loading `Button` keeps its name and its width, has `aria-busy` and `aria-disabled`, and ignores a second click.
- The app shell uses `Button` for `Sign out`.

Proof: the `play` functions press the button with Enter and with Space, and they measure the 44 px. The two sign-out
tests of `test_browser` pass with no change.

Look at: the story of each state.

### S10. `Icon` and `Alert`, for the messages of the login and the shell

After this commit, an error is easy to see, and a screen reader still speaks it.

- `Icon` with `alert` and `info`, and `Alert` with the tones `danger` and `info`.
- The login page uses `Alert` for its errors, with the line `error=<code>`. Only the two known codes reach the page.
- The app shell uses it for a failed sign-out, with no code.

Proof: the ARIA snapshot has `role="alert"` on `danger` and not on `info`. The tests of the messages in
`shells.spec.ts` get the code line, and a new test opens `/login?error=<b>x</b>` and finds only `login_failed`.

Look at: the place where the page turns the query into a code.

### S11. The login is one button, with no email

After this commit, a person signs in with one click or with Enter. The button still has a plain look.

- The page loses the email field, the check of the domain, the message for a wrong domain, `login_hint` and the
  `<form>`.
- The button has the text "Continue with Google". The hint "Use your @andxyz.com account." is under it.
- When the runtime has started, the page enables the button and then focuses it, on a device with a fine pointer.
- `pages.hurl`: the new text, and no `<label>` and no `<input>`. `shells.spec.ts`: the new name. The test of the email
  goes away, and two tests come: the focus after the load, and Enter that starts the login.
- `planning/1-planning-api.md` says that the button sends the email. That line changes. The API and its tests keep
  `login_hint`.

Proof: `test_browser` and `test_hurl`. A start has no `login_hint` in its query.

Look at: the checks that go away in the diff of the page. The server decides who gets in, with the `hd` claim.

### S12. `GoogleLogo` and `GoogleSignInButton`, for the look of the button

After this commit, the login button follows Google's branding.

- The `G` from Google's download, as "The Google button" says. A text next to the file says where it is from.
- The file is not a simple shape. It has about 11 KB, and it draws the colors with blur filters and with HTML inside the
  SVG. This step proves that it looks the same in Chromium, Firefox and WebKit, the engine of Safari. If it does not,
  the logo is the PNG of Google's download, at four times the size.
- `test_frontend_bundle_size` counts only JS and CSS, so the commit message gives the size of the logo.
- `GoogleSignInButton` with the numbers of "The Google button", and the states default, hover, focus and disabled.
  Google chose its colors, so they have tokens of their own. The contrast check of S2 gets these pairs.
- The login page uses it.

Proof: `pages.hurl` reads exactly `Continue with Google` from the button. A picture of the logo from each of the three
engines.

Look at: the button next to the picture on Google's page.

### S13. The loading state of the button, and the way back from Google

After this commit, a click shows that something happens, and the button works again after the back button.

- `GoogleSignInButton` gets `loading`: the `Spinner` takes the place of the G, and the text is "Opening Google…". The
  button has `aria-busy` and `aria-disabled`, keeps the focus and ignores a second click.
- The login page shows the loading state after a click.
- The page ends the loading state on `pageshow` when the browser takes it from the back/forward cache. Without this, a
  user who comes back from Google has a button that never works again.

Proof: a new test in `shells.spec.ts` sees "Opening Google…", comes back from the start page and signs in again. A
second click starts no second login.

Look at: the story with reduced motion, where the spinner stays still.

### S14. `AuthTemplate`, the layout of the login page

After this commit, the login page has its final layout.

- The template, and a story with a placeholder block.
- `(public)/login/+page.svelte` uses it. The logo is in `LoginForm`, as the molecule `Logo`.

Proof: the story has no sideways scroll at 320 px. The page has one `<main>`.

Look at: the login page at 320 px, at 1280 px and at a small height.

### S15. `LoginForm`, and a page that only knows the URL and the API

After this commit, the login is as in the design, and each of its states can be seen with no server.

- `Key`, and `LoginForm` with the props of "The components of the login". It takes over the texts from the page, and it
  adds the line "Press Enter to continue".
- The page keeps `return_to`, the address of the start route, `location.href` and the dev login, which it gives to the
  form as a snippet.
- The page reads the query from `page.url` in `onMount`. The prerender step stops on a read of the query outside it.
- A story for each state, with a `play` function for a click, for Enter and for a second click while it loads.

Proof: every login test of `test_browser` and `pages.hurl` passes with no change.

Look at: this diff moves code more than it adds code. Compare the page with the artboards of the design.

### S16. The story of the real page, and its last tests through nginx

After this commit, the quality bar is proven on the page that a user gets.

- `login.stories.svelte` shows the real `+page.svelte` in its three states, and one screenshot has forced colors.
- The page tests of "The tests" that do not exist yet: axe and the text at 200 %.

Proof: `test_browser` passes against the built page.

Look at: the table of "The quality bar". Each line now has a check that runs.

### S17. The docs

After this commit, a developer can add a component with no help.

- New `docs/arch-decision-record/frontend-design-system.md`: the stages, Tailwind CSS 4, Storybook 11, the three test
  layers and the screenshots on macOS, each with the choices that we compared.
- New `docs/ui-components.md`: how to add a component, how to start the playground, and how to update a baseline.
- `AGENTS.md`, in "Front-end": the import rule, classes with no `<style>` block, complete class names, a story for each
  state, and the new tasks.
- `README.md`: the playground and the new tasks.

Proof: follow `docs/ui-components.md` one time from start to end with a component that is not committed.

### S18. The full check and the result

- `mise run test_everything`, and the checks by hand of "Checks".
- The result section of this file: the bundle sizes, the time of the image build, and what changed from the plan.
- A fix that this step finds goes in a commit of its own, before the result.

#### Result

On 2026-12-25, `mise run test_everything` passes on macOS, in the worktree of slot 11, with no skipped test. It runs 61
story tests, 372 snapshot tests and 22 page tests. The checks by hand of "Checks" are not done yet.

The size of each app, in bytes after gzip. No budget changed:

| App     | Before S1 | After S17 | Budget |
|---------|-----------|-----------|--------|
| `www`   | 36,869    | 41,393    | 45,000 |
| `app`   | 40,202    | 46,307    | 47,000 |
| `admin` | 36,121    | 40,766    | 44,000 |

`app` had 693 bytes left. The nav with its menu, which came after S18, needed a budget of 50,000 for it.

Storybook does not make the image build slower in a way that we can measure. In the Node stage, `pnpm fetch` and the
build took 5.4 s and 4.5 s before S4, and 3.2 s and 3.5 s after it. The network decides most of the first number.

What changed from the first plan:

- The logo is a part of `LoginForm`. `AuthTemplate` had a place for it at first.
- A component has no `{...rest}`. One use brings 2.8 kB to each app.
- A link shows the focus with its underline, and only the buttons have a ring.
- `AppNav` is an organism with a `HamburgerMenu`, because the apps are for phones first. S3 had it as a molecule.
- The snapshot of the accessibility tree compares the whole tree. By default, Playwright accepts an extra element.
- `storybook-addon-pseudo-states` shows the hover and the pressed state in a story.
- The file of the Google logo has a third edit, `forced-color-adjust:none`. Without it, most of the logo is gone in
  Windows high contrast.

Not checked: the logo in Safari itself. It looks the same in the WebKit of Playwright.

## Not in this pass

- A design for the app shell, the admin app and the public site. They get the theme and the nav.
- Components that the login does not need, such as a dialog, a menu or a table.
- Light values, and the preference that sets them. `users` has no column for a theme, and `/v1/me` does not exist yet.
- The logo. `Logo` shows a placeholder, and the final logo replaces it in that one file.
- Texts in more than one language.
- Screenshots on Linux. A CI on Linux runs every check but the screenshots.

## Checks

For each step:

- `mise run lint_only`, `test_frontend_types` and `test_frontend_bundle_size`
- From S2: `test_frontend_token_contrast`. From S6: `test_frontend_stories`. From S7: `test_frontend_snapshots`
- `test_browser` and `test_hurl` against `mise run app_dev_onlocal_fs`

By hand, in S18:

1. Run `mise run app_dev_storybook`, and open each story.
2. Open `/login` on the address that `mise run app_urls` prints. Sign in with the keyboard only.
3. Sign in with VoiceOver on. It reads the heading, the button and the hint. After a failed login, it reads
   the message.
4. Set the browser zoom to 200 % and then to 400 %. No text is cut.
5. Turn on "Increase contrast" and then "Reduce motion" in macOS. The page is still clear, and the spinner stays still.

At the end, `mise run test_everything`.

## Sources

- Brad Frost, "Atomic Design", chapter 2: <https://atomicdesign.bradfrost.com/chapter-2/>
- Storybook 11, the SvelteKit framework: <https://storybook.js.org/docs/get-started/frameworks/sveltekit>
- Storybook, story tests with Vitest: <https://storybook.js.org/docs/writing-tests/integrations/vitest-addon>, and the
  command for a CI: <https://storybook.js.org/docs/writing-tests/in-ci>
- Storybook, the test-runner does not work with version 11:
  <https://storybook.js.org/docs/writing-tests/integrations/test-runner>
- Storybook, accessibility tests: <https://storybook.js.org/docs/writing-tests/accessibility-testing>
- Storybook, `play` functions: <https://storybook.js.org/docs/writing-tests/interaction-testing>
- Storybook, the `stories` field: <https://storybook.js.org/docs/api/main-config/main-config-stories>. The sidebar:
  <https://storybook.js.org/docs/writing-stories/naming-components-and-hierarchy>
- Storybook, themes: <https://storybook.js.org/docs/essentials/themes>. Global CSS:
  <https://storybook.js.org/docs/configure/styling-and-css>
- Storybook 11.1.0, the published packages `@storybook/sveltekit`, `@storybook/builder-vite` and `storybook`:
  `preset.js`, the loader of `vite.config.ts`, `storySorts` and `index.json`
- Storybook, telemetry: <https://storybook.js.org/docs/configure/telemetry>
- Storybook, the archived Svelte CSF addon: <https://github.com/storybookjs/addon-svelte-csf>
- Tailwind CSS 4.3, SvelteKit: <https://tailwindcss.com/docs/installation/framework-guides/sveltekit>
- Tailwind CSS, the theme: <https://tailwindcss.com/docs/theme>. The files that it scans:
  <https://tailwindcss.com/docs/detecting-classes-in-source-files>
- Tailwind CSS, dark mode: <https://tailwindcss.com/docs/dark-mode>. Browsers and `<style>` blocks:
  <https://tailwindcss.com/docs/compatibility>. Preflight: <https://tailwindcss.com/docs/preflight>
- Tailwind CSS, the Prettier plugin: <https://github.com/tailwindlabs/prettier-plugin-tailwindcss>
- Playwright, screenshots: <https://playwright.dev/docs/test-snapshots>. ARIA snapshots:
  <https://playwright.dev/docs/aria-snapshots>. axe: <https://playwright.dev/docs/accessibility-testing>
- Vitest, browser mode: <https://vitest.dev/guide/browser/>
- Svelte, testing: <https://svelte.dev/docs/svelte/testing>
- Google, the branding of "Sign in with Google": <https://developers.google.com/identity/branding-guidelines>
- W3C, WCAG 2.2: <https://www.w3.org/TR/WCAG22/>
- Choices that we did not take: Histoire, <https://github.com/histoire-dev/histoire/releases>, and the `mount` fixture
  of Playwright, <https://playwright.dev/docs/test-components>
