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
10. Keep an ARIA snapshot and a screenshot of each story in git, in the light and the dark theme.
11. Take the screenshots on macOS only, and say so when another system skips them.
12. Test the real `/login` page through nginx, because only the built page has the content security policy.
13. Prove the tools on one small component before the first new component exists.
14. Keep the behavior of the login: the same routes, the same texts, the same `return_to` rule.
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

The login keeps its behavior. `frontend/e2e/shells.spec.ts` and `src/e2eTest/hurl/pages.hurl` stay as the proof.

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
| Atom     | `TextInput`          | An `<input>` for one line of text                                             | Empty, filled, focus, invalid, disabled                  |
| Atom     | `Label`              | A `<label>` with an optional "(optional)" mark                                | Default, optional                                        |
| Atom     | `Heading`            | `<h1>` to `<h3>`. The level and the size are separate props                   | Each size                                                |
| Atom     | `Text`               | A paragraph with the tones `default`, `muted` and `danger`                    | Each tone, long text                                     |
| Atom     | `Link`               | An `<a>`. `external` adds `rel="external"`                                    | Default, hover, focus, visited                           |
| Atom     | `Icon`               | An inline SVG from a fixed list: `alert`, `info`                              | Each icon                                                |
| Atom     | `GoogleLogo`         | The "G" of Google, from Google's own files, with no change                    | On a light and a dark surface                            |
| Atom     | `Spinner`            | A sign that work is in progress. It does not turn with reduced motion         | Moving, reduced motion                                   |
| Molecule | `FormField`          | `Label`, `TextInput`, a hint and an error text, with the `id` links between them | Default, with hint, invalid, disabled                 |
| Molecule | `Alert`              | `Icon` and a text. The tone `danger` has `role="alert"`                       | Danger, info, long text                                  |
| Molecule | `GoogleSignInButton` | `GoogleLogo` and "Sign in with Google", by Google's branding rules            | Default, focus, disabled, loading, dark                  |
| Molecule | `AppNav`             | The component that exists today. It moves to `molecules/` and uses `Link`     | Each of the three apps                                   |
| Organism | `LoginForm`          | The heading, an `Alert`, the email `FormField` and the `GoogleSignInButton`   | Ready, not ready, each error, a wrong domain, a long email, with an extra action |
| Template | `AuthTemplate`       | A centered column with the snippets `brand`, `content` and `footer`           | With placeholder blocks                                  |
| Page     | `/login`             | `(public)/login/+page.svelte` of `app`                                        | Default, `account_not_allowed`, `login_failed` |

- `LoginForm` gets `workspaceDomain`, `error` and `ready`, and it calls `onsignin` with the email. It checks the domain
  of the email, as the page does today. The page builds the address of `/v1/auth/google/start` and sets
  `location.href`.
- The dev login button is a snippet that the page gives to `LoginForm`, so the organism does not import `$app/env`.
  A built Storybook is not a dev build, so the story of the organism shows this state, not the story of the page.
- The page reads the query from `page.url` of `$app/state`, inside `onMount`. Today it reads `location.search`. A story
  can then set the error code through the mock of `$app/state`.
- Atoms and molecules have no text of their own. `LoginForm` holds the English texts of the login, and they are the
  texts of today. `pages.hurl` reads the heading, the label and the button text from the prerendered HTML, so the
  logo in the button is `aria-hidden` and has no `<title>`.
- The app shell uses `Button` and `Link` for its `Sign out` button and its `Sign in` link. The rest of the shell is
  not in this pass.

### The Google button

Google's branding page allows a button of our own, with rules. `GoogleSignInButton` follows them:

- The logo is the standard color "G" from Google's download: "you can't change the size or color of the Google "G" logo".
- The text is "Sign in with Google".
- The light button has the fill `#FFFFFF`, a 1 px stroke `#747775` and the text `#1F1F1F`. The dark button has
  `#131314`, `#8E918F` and `#E3E3E3`.
- The space is 12 px before the logo, 10 px after it, and 12 px after the text.

Check each number on the page before you build the button. A summary tool read some of them for this plan. The page
names the font "Google Sans Medium", 14 px on 20 px. The font is in "Open choices".

## The quality bar

A component is done when each line is true. Each line names its check.

| Area          | Rule                                                                                             | Check                                           |
|---------------|--------------------------------------------------------------------------------------------------|-------------------------------------------------|
| API           | Typed props with `$props()`. Other attributes go to the root element                             | `test_frontend_types`, and the docs page of the story |
| API           | No `fetch`, no `location`, no `$app/*`, no import from a higher stage                            | ESLint                                          |
| States        | One story for each state in "The components of the login"                                        | Review, and the story list in the snapshot test |
| Contrast      | Text has 4.5:1 against its background, and large text has 3:1 (WCAG 2.2, 1.4.3)                  | axe on each story, in both themes               |
| Contrast      | The border of a control and the focus ring have 3:1 against what is next to them (1.4.11)        | `test_frontend_token_contrast`                  |
| Focus         | Each control shows a focus ring when the keyboard reaches it (2.4.7)                             | A `Focus` story and its screenshot              |
| Keyboard      | Each action works with the keyboard only (2.1.1)                                                 | The `play` function of the story                |
| Target size   | Each control is at least 44 px high. WCAG asks for 24 by 24 px (2.5.8)                           | The `play` function measures the box            |
| Name and role | Each control has a name, and each input has a label that code can read (1.3.1, 3.3.2, 4.1.2)     | The ARIA snapshot                               |
| Input purpose | The email input has `autocomplete="username"` (1.3.5)                                            | The `play` function                             |
| Errors        | An error is a text next to the input, with `aria-invalid` and `aria-describedby`. Color alone is not the sign (3.3.1, 1.4.1) | The ARIA snapshot of the invalid story |
| Messages      | A message that appears has `role="alert"` (4.1.3)                                                | The ARIA snapshot                               |
| Reflow        | At a width of 320 px, the story has no sideways scroll (1.4.10)                                  | The snapshot test compares `scrollWidth`        |
| Text size     | Sizes are in `rem`. At 200 % text size, no text is cut (1.4.4)                                   | The page test sets the root font size           |
| Motion        | An animation runs only under `motion-safe:`                                                      | The snapshot test with reduced motion           |
| Themes        | The component reads only theme tokens, so it has a light and a dark look with no `dark:` class   | Screenshots in both themes                      |
| Forced colors | The page is usable when the system forces its colors                                             | One screenshot of the page story                |
| Content       | A long text wraps, and it does not push the layout wider                                         | A `Long text` story                             |
| Security      | No inline script, no file from another host, no `securitypolicyviolation` event                  | `test_browser` on the built page                |
| Size          | Each app stays in its budget in `frontend/bundle-budget.json`                                    | `test_frontend_bundle_size`                     |

Our page has no puzzle and no memory test, and `autocomplete` lets a password manager fill the email. So the page meets
"Accessible Authentication" (3.3.8).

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
  | `--color-danger`             | An error text and the border of an invalid input | 4.5:1 on both surfaces     |
  | `--color-danger-surface`     | The background of a danger `Alert`          | Text keeps 4.5:1 on it          |
  | `--color-focus`              | The focus ring                              | 3:1 on both surfaces            |

  The first values come from `tokens.css`: `#1a1a1a` on `#ffffff` with the link `#0b57d0`, and `#f2f2f2` on `#121212`
  with the link `#8ab4f8`.
- A token changes its value with the theme, so a component never writes `dark:`. The theme follows
  `prefers-color-scheme`. `data-theme="light"` or `data-theme="dark"` on `<html>` forces one. Storybook and the tests
  use that attribute.
- Other tokens: `--font-sans`, the radii `--radius-sm`, `--radius-md` and `--radius-full`, one shadow, and the focus
  ring (a 2 px outline with a 2 px offset).
- A component uses classes only. Tailwind's docs say "we recommend avoiding `<style>` blocks in your components". A
  variant is a lookup in a typed map of complete class names, because "Tailwind treats all of your source files as
  plain text" and cannot see a name that code puts together.
- Preflight removes the default look of headings, lists and buttons. Step 1 gives the few existing pages the classes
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
- The title of a story starts with its stage: `Atoms/Button`, `Molecules/FormField`, `Pages/Login`. `storySorts` in
  `main.ts` has the order `Tokens`, `Atoms`, `Molecules`, `Organisms`, `Templates`, `Pages`.
- `.storybook/preview.ts` imports `../src/app.css`, and it has `tags: ['autodocs']`. Storybook then makes a docs page
  from the props of each component. This works with TypeScript 6: "Projects on TypeScript 7 get no docgen".
- A `Tokens` page shows each color, the type scale, the space scale and the radii.
- Addons: `@storybook/addon-docs`, `@storybook/addon-a11y`, `@storybook/addon-themes` with
  `withThemeByDataAttribute`, and `@storybook/addon-vitest`.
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
| Snapshot tests | `@playwright/test` against the built Storybook                    | The ARIA tree, the look, the reflow and axe, for each story in both themes  | `test_frontend_snapshots` |
| Page tests     | `@playwright/test` through nginx, in `e2e/shells.spec.ts`         | The built `/login`: the content security policy, the keyboard, axe, 200 % text | `test_browser`         |

Story tests:

- A story is a test with no extra file. The `play` function does what a user does, with `userEvent` and `expect` from
  `storybook/test`.
- `parameters.a11y.test` is `'error'` in `preview.ts`. Then "violations return a failing test in the Storybook UI and
  CLI/CI". The same findings show in the playground while you work.
- The command is `vitest --project=storybook`. It needs no running Storybook.

Snapshot tests:

- A second Playwright config, `frontend/playwright.stories.config.ts`. Its `webServer` serves
  `frontend/storybook-static`, so the test needs no nginx and no Kotlin app.
- The test reads the story list from `index.json` of the build. A new story is in the test with no edit.
- For each story, at 320 px and at 1280 px, in the light and the dark theme:
  - `toMatchAriaSnapshot`: a YAML copy of the accessibility tree.
  - `@axe-core/playwright`: no violation. This covers the dark theme, which the story tests do not run.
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

- A sign-in with the keyboard only: Tab to the input, type, Enter.
- axe finds no violation on `/login` and on `/login?error=account_not_allowed`.
- With the root font size at 200 % and a width of 320 px, the page has no sideways scroll and no cut text.

### mise tasks and `test_everything`

| Task                      | Does                                                           | Depends on                                    |
|---------------------------|----------------------------------------------------------------|-----------------------------------------------|
| `test_frontend_token_contrast` | Checks the contrast of the token pairs in `theme.css`     | `setup_frontend_deps`                         |
| `app_dev_storybook`       | Starts Storybook in the foreground on the port of the worktree | `setup_frontend_deps`, `setup_worktree_ports` |
| `app_storybook_build`     | Builds Storybook to `frontend/storybook-static`                | `setup_frontend_deps`                         |
| `test_frontend_stories`   | Runs each story as a test                                      | `setup_frontend_browser`                      |
| `test_frontend_snapshots` | Checks each story of the built Storybook                       | `setup_frontend_browser`, `app_storybook_build` |

`test_everything` gets `test_frontend_token_contrast` and `test_frontend_stories` after `test_frontend_types`, and
`test_frontend_snapshots` after `test_frontend_bundle_size`.

## Steps

Each step is one commit with its tests and a clean `mise run lint_only`.

- [x] 0. This plan
- [ ] 1. Tailwind CSS 4 and the theme
- [ ] 2. Storybook 11 with one component
- [ ] 3. Story tests
- [ ] 4. Snapshot tests
- [ ] 5. The atoms
- [ ] 6. The molecules
- [ ] 7. The organism, the template and the page
- [ ] 8. The docs and the result

### 1. Tailwind CSS 4 and the theme

- The two packages, the plugin in `vite.shared.ts`, `theme.css`, and `app.css` in each of the three apps.
- `tokens.css` goes away. The existing pages get the classes that they need after Preflight.
- `.prettierrc` gets `prettier-plugin-tailwindcss`.
- New `frontend/scripts/check-token-contrast.js`, a Node script as `check-bundle-size.js`. It reads `theme.css` and
  checks the contrast of each pair in the token table, for both themes. `test_frontend_token_contrast` runs it.
- Record the three bundle sizes before and after. If an app is over its budget, this commit raises the budget and says
  why.

### 2. Storybook 11 with one component

`AppNav` is the one component. This step proves the tools, and five facts are not in the docs that we read:

| To prove                                                                 | If it fails                                                        |
|--------------------------------------------------------------------------|--------------------------------------------------------------------|
| The framework finds the SvelteKit options in `vite.config.ts`. SvelteKit 3 has no `svelte.config.js` | Stop, and choose the playground again. `@storybook/svelte-vite` is the next choice |
| The Tailwind plugin of `vite.config.ts` also runs in Storybook           | Add the plugin in `viteFinal` of `main.ts`                         |
| A `stories` entry can name a directory outside `apps/app`                | Put `.storybook` in `frontend/`, or link the directory             |
| The dev server plugin of `vite.shared.ts` does not change the Storybook server | Take the plugin out in `viteFinal`                           |
| A story can set `page.url` of `$app/state`, with a story of the app shell page | The page stories show `AuthTemplate` and `LoginForm` with the same props |

- `AppNav` moves to `molecules/` and gets a story for each of the three apps.
- The `Tokens` page, the sidebar order, `autodocs`, the theme switch and the telemetry setting.
- `LOGBOOK_PORT_STORYBOOK`, `app_dev_storybook` and `app_storybook_build`.
- pnpm waits one day before it installs a new release, and it runs no build script of a dependency. If Storybook needs
  a build script, `allowBuilds` in `pnpm-workspace.yaml` names that one package.
- The Node stage of the image now fetches the Storybook packages too. Measure the time of `catchall_image_build`
  before and after.

### 3. Story tests

- `@storybook/addon-vitest`, `@storybook/addon-a11y` with `test: 'error'`, and `test_frontend_stories`.
- The `AppNav` stories get a `play` function. Break one on purpose and check that the task fails.
- `test_everything` gets the task.

### 4. Snapshot tests

- `playwright.stories.config.ts`, the spec, `@axe-core/playwright` and `test_frontend_snapshots`.
- The first baselines, from the `AppNav` stories. Change one class on purpose and check that the task fails.
- Prove that the build has `index.json`. If it does not, the spec gets the list of story IDs.
- `test_everything` gets the task.

### 5. The atoms

- The nine atoms of the table, each with its stories, its `play` functions and its baselines.
- The ESLint rule for the imports of each stage, and the rule against `$app/*`, `fetch` and `location` in
  `packages/ui`.

### 6. The molecules

- `FormField`, `Alert` and `GoogleSignInButton`. `AppNav` uses `Link`.
- The `G` logo comes from Google's download, and the file says where it is from.

### 7. The organism, the template and the page

- `LoginForm` and `AuthTemplate`, with their stories.
- `(public)/login/+page.svelte` uses them. It keeps the URL work, the redirect and the dev login.
- `login.stories.svelte` shows the real page in its three states.
- The app shell uses `Button` and `Link`.
- The three new page tests in `e2e/shells.spec.ts`. The tests that exist pass with no change to what they check, and
  so does `pages.hurl`.

### 8. The docs and the result

- New `docs/arch-decision-record/frontend-design-system.md`: the stages, Tailwind CSS 4, Storybook 11, the three test
  layers and the screenshots on macOS, each with the choices that we compared.
- New `docs/ui-components.md`: how to add a component, how to start the playground, and how to update a baseline.
- `AGENTS.md`, in "Front-end": the import rule, classes with no `<style>` block, complete class names, a story for each
  state, and the new tasks.
- `README.md`: the address of the playground.
- The result section of this file, with the bundle sizes and what changed from the plan.

## Not in this pass

- A design for the app shell, the admin app and the public site. They get the theme and nothing more.
- Components that the login does not need, such as a dialog, a menu or a table.
- A theme switch for the user. The theme follows the system.
- Texts in more than one language.
- Screenshots on Linux. A CI on Linux runs every check but the screenshots.

## Open choices

Each choice has a default, so no step waits. A choice that comes before its step changes the plan there.

| Choice            | Default                                                      | Other way                                                            | Before step |
|-------------------|--------------------------------------------------------------|----------------------------------------------------------------------|-------------|
| The typeface      | The system font. No file, no request, no late change of the text | One font file in each app. Screenshots then do not change with macOS, and the Google button can have Google Sans | 1 |
| The accent color  | The blue of today, `#0b57d0` and `#8ab4f8`                   | A color of the brand. The contrast test then checks it               | 1           |
| The shape         | A radius of 8 px on controls                                 | Square, or a full pill                                               | 5           |

With the system font, the text of the Google button is not in Google Sans. That is the one known difference from
Google's branding page. An `Internal` app has no brand review.

## Checks

For each step:

- `mise run lint_only`, `test_frontend_types` and `test_frontend_bundle_size`
- From step 3: `test_frontend_stories`. From step 4: `test_frontend_snapshots`
- `test_browser` and `test_hurl` against `mise run app_dev_onlocal_fs`

By hand, after step 7:

1. Run `mise run app_dev_storybook`, and open each story in the light and the dark theme.
2. Open `/login` on the address that `mise run app_urls` prints. Sign in with the keyboard only.
3. Sign in with VoiceOver on. It reads the heading, the label, the hint and the button. After a failed login, it reads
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
