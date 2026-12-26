# Design system in `frontend/packages/ui`, with Tailwind CSS and Storybook

- Status: accepted
- Date: 2026-12-25

## Context

The three SvelteKit apps had no common look, and a developer could see a component only on a page with the Kotlin app
running. The login page was the first page with a design. Its components are the model for each later component.

## Decision

`frontend/packages/ui` holds the components and one theme file. Storybook shows each component in each state, and
each story is also a test.

### Five stages

The folders of `packages/ui/src` are the stages of [Atomic Design](https://atomicdesign.bradfrost.com/chapter-2/).

| Stage    | Folder       | Can import                         | Example              |
|----------|--------------|------------------------------------|----------------------|
| Atom     | `atoms/`     | No component                       | `Button`             |
| Molecule | `molecules/` | Atoms                              | `GoogleSignInButton` |
| Organism | `organisms/` | Atoms, molecules, other organisms  | `LoginForm`          |
| Template | `templates/` | All of them                        | `AuthTemplate`       |
| Page     | A route      | `@logbook/ui`                      | `/login`             |

Only a page reads the URL, calls the API or moves the browser. The other stages get props and call back. A story can then
show each state with no server. ESLint checks the imports, and it stops `fetch` and `location` in `packages/ui`.

### Styles

| Choice                                 | For                                                             | Against                                                    |
|----------------------------------------|-----------------------------------------------------------------|------------------------------------------------------------|
| Tailwind CSS 4 with one theme file     | The values are in one place, and a class cannot name an unknown color | Long class lists. Each app gets the classes of all components |
| CSS variables and `<style>` blocks     | No new tool                                                     | Nothing stops a value that is not in the theme             |

We use Tailwind CSS 4. `packages/ui/src/theme.css` has all the colors, and `--color-*: initial` removes the colors that
Tailwind brings. The look is dark for everyone, and it ignores `prefers-color-scheme`. Light values come with the page that
lets a user choose them.

A component has a short list of named props and no `{...rest}`. One use of rest props or of `<svelte:element>` brings
2.8 kB of Svelte into each app, after gzip.

### Playground

| Choice                      | For                                                            | Against                                               |
|-----------------------------|----------------------------------------------------------------|-------------------------------------------------------|
| `@storybook/sveltekit` 11   | It has mocks of `$app/state` and `$app/navigation`, so a story can show a real page | Many packages. It sends telemetry until we turn it off |
| `@storybook/svelte-vite` 11 | The same playground                                            | No mocks for SvelteKit, so no story of a page         |
| Histoire                    | Made for Vite, with Svelte 5                                   | Version 1.0 is a beta                                 |
| `mount` of Playwright       | No new package                                                 | We build and keep the gallery page                    |

We use `@storybook/sveltekit`. It is in `apps/app/.storybook`, because it needs a SvelteKit app and the login is a page of
`app`. The production image does not have it.

### Three layers of tests

| Layer     | Task                      | What it finds                                                                  |
|-----------|---------------------------|--------------------------------------------------------------------------------|
| Stories   | `test_frontend_stories`   | A `play` function that fails, or an accessibility violation                    |
| Snapshots | `test_frontend_snapshots` | A change of the look or of the accessibility tree, at 320 px and at 1280 px    |
| Pages     | `test_browser`            | A problem of the built page behind nginx, with its content security policy     |

`test_frontend_token_contrast` also measures the contrast of the theme, with no browser.

### Screenshots from macOS

[Playwright says](https://playwright.dev/docs/test-snapshots) that "Screenshots differ between browsers and platforms".

| Choice                       | For                                    | Against                                                  |
|------------------------------|----------------------------------------|----------------------------------------------------------|
| On macOS only                | Fast, and the developers use macOS     | A macOS upgrade can change them. A CI on Linux skips them |
| In a Linux container         | The same on each machine               | Slower, and the font is not the one that a developer sees |
| No screenshots               | No image files in git                  | A review does not show a change of the look              |

We make them on macOS only. On another system the test list shows them as skipped, and the other
checks run.

## What this costs

- The screenshots are in git. A change of a color in the theme changes many of them.
- Each app has the CSS of all the components, because Tailwind reads all of `packages/ui/src`.
- Storybook adds packages to the lockfile. The Node stage of the image fetches them too.

## Sources

- [Storybook: SvelteKit](https://storybook.js.org/docs/get-started/frameworks/sveltekit),
  [Vitest addon](https://storybook.js.org/docs/writing-tests/integrations/vitest-addon) and
  [telemetry](https://storybook.js.org/docs/configure/telemetry)
- [Tailwind CSS: theme](https://tailwindcss.com/docs/theme) and
  [detecting classes](https://tailwindcss.com/docs/detecting-classes-in-source-files)
- [Playwright: component testing](https://playwright.dev/docs/test-components),
  [screenshots](https://playwright.dev/docs/test-snapshots) and
  [ARIA snapshots](https://playwright.dev/docs/aria-snapshots)
- [Histoire: releases](https://github.com/histoire-dev/histoire/releases)
- `planning/11c-login-ui-components.md`
