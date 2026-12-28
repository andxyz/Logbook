<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import Spinner from './Spinner.svelte';

  const { Story } = defineMeta({
    title: 'Atoms/Spinner',
    component: Spinner,
    play: async ({ canvasElement }) => {
      const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
      await expect(canvasElement.getAnimations({ subtree: true })).toHaveLength(still ? 0 : 1);
    },
  });
</script>

<Story name="Next to a text" asChild>
  <p style="display: flex; gap: 0.5rem"><Spinner /> Checking the session.</p>
</Story>
