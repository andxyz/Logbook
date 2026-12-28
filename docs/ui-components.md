# How to add a component

The components are in [`frontend/packages/ui/src`](../frontend/packages/ui/src). The reasons for this setup are in
[`frontend-design-system.md`](arch-decision-record/frontend-design-system.md).

## Start the playground

```shell
mise run app_dev_storybook
```

Open the `storybook` address that `mise run app_urls` prints. The page updates when you save a file.

## Add a component

1. Find the stage of the component. The first "yes" is the answer:

   | Question                                                         | Stage    | Folder       |
   |------------------------------------------------------------------|----------|--------------|
   | Does it contain no other component?                              | Atom     | `atoms/`     |
   | Is it a few atoms that do one job together?                      | Molecule | `molecules/` |
   | Is it a section that can be on a page by itself?                 | Organism | `organisms/` |
   | Does it only place other components, with no text of its own?     | Template | `templates/` |
   | Does it read the URL or call the API?                            | Page     | A route      |

2. Write the component, for example `atoms/Badge.svelte`:

   ```svelte
   <script lang="ts">
     import type { Snippet } from 'svelte';

     const tones = {
       default: 'border-border',
       danger: 'border-transparent bg-danger-surface text-on-danger-surface',
     };

     let { tone = 'default', children }: { tone?: keyof typeof tones; children: Snippet } = $props();
   </script>

   <span class={['rounded-sm border px-1.5 text-sm', tones[tone]]}>{@render children()}</span>
   ```

3. Write a story for each state in a file next to it, `atoms/Badge.stories.svelte`:

   ```svelte
   <script module lang="ts">
     import { defineMeta } from '@storybook/sveltekit';
     import Badge from './Badge.svelte';

     const { Story } = defineMeta({ title: 'Atoms/Badge', component: Badge });
   </script>

   <Story name="Default">Draft</Story>
   <Story name="Danger" args={{ tone: 'danger' }}>Overdue</Story>
   ```

4. Add the component to `src/index.ts`, so the apps can import it from `@logbook/ui`.
5. Run the story tests: `mise run test_frontend_stories`.
6. Make the first snapshots: `mise run test_frontend_snapshots -- --update-snapshots`.
7. Look at each new picture in `frontend/e2e-stories/stories.spec.ts-snapshots`. A wrong picture passes from now on.
8. Run `mise run lint_only`, `mise run test_frontend_types` and `mise run test_frontend_bundle_size`.
9. Commit the component, its stories and its snapshots together.

## Rules for the code

- Write complete class names. Tailwind reads the files as text, so it does not find `` `text-${tone}` ``. Use a map, as
  `Badge` does.
- Use the tokens of `theme.css`, and no `dark:` class. For a new color, add its pair to
  `frontend/scripts/check-token-contrast.js`.
- Give the component named props, and no `{...rest}`.
- Put `motion-safe:` before each animation.
- Do not use Tailwind classes in a story file. Tailwind skips these files, so use `style` for the layout of a story.

## Rules for the stories

- A control needs a story for hover, focus and disabled, and a `play` function that uses it with the keyboard.
- `parameters={{ pseudo: { hover: true } }}` shows the hover state with no mouse.
- A component that a screen reader skips, such as an icon, needs a text next to it in its story. The snapshot of the
  accessibility tree cannot be empty.
- The tag `forced-colors` adds a picture with the colors of Windows high contrast.
- A story of a page is next to its `+page.svelte`. It sets `page.url` in `beforeEach`, as `login.stories.svelte` does.
- Use invented names and addresses only.

## Change the look of a component

1. Run `mise run test_frontend_snapshots`. It fails and prints the path of each picture that changed.
2. Compare the new picture in `frontend/test-results` with the old one.
3. If the change is correct, run `mise run test_frontend_snapshots -- --update-snapshots`.
4. Say in the commit message what changed in the look.

The screenshots are from macOS. If a macOS upgrade changes them, put the new ones in a commit of their own.
