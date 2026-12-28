<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect, waitFor } from 'storybook/test';
  import GoogleLogo from './GoogleLogo.svelte';

  const { Story } = defineMeta({
    title: 'Atoms/GoogleLogo',
    component: GoogleLogo,
    play: async ({ canvasElement }) => {
      const logo = canvasElement.querySelector('img');
      await waitFor(() => expect(logo?.complete && logo.naturalWidth).toBe(20));
    },
  });
</script>

<Story name="Next to a text" asChild>
  <p style="display: flex; gap: 0.5rem"><GoogleLogo /> The logo of Google</p>
</Story>
