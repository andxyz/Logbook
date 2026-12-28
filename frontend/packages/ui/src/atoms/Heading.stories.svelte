<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import Heading from './Heading.svelte';

  const { Story } = defineMeta({
    title: 'Atoms/Heading',
    component: Heading,
    play: async ({ args, canvas }) => {
      await expect(canvas.getByRole('heading', { level: args.level ?? 1 })).toBeVisible();
    },
  });
</script>

<Story name="Large">Sign in to Logbook</Story>
<Story name="Medium" args={{ size: 'md' }}>Sign in to Logbook</Story>
<Story name="Small" args={{ size: 'sm' }}>Sign in to Logbook</Story>
<Story name="Level 2, large" args={{ level: 2 }}>Sign in to Logbook</Story>
<Story name="Level 3, small" args={{ level: 3, size: 'sm' }}>Sign in to Logbook</Story>
<Story name="Long text">The logbook of the flying club of Saint-Jean-Port-Joli and Donaudampfschifffahrtsgesellschaft</Story>
