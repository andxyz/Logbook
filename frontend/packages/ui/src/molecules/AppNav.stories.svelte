<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import AppNav from './AppNav.svelte';

  const { Story } = defineMeta({
    title: 'Molecules/AppNav',
    component: AppNav,
    args: { wwwOrigin: 'https://www.logbook.example' },
    play: async ({ canvas, userEvent }) => {
      for (const link of canvas.getAllByRole('link')) {
        await userEvent.tab();
        await expect(link).toHaveFocus();
        await expect(getComputedStyle(link).textDecorationThickness).toBe('2px');
      }
    },
  });
</script>

<Story name="Public site" args={{ current: 'www' }} />
<Story name="Customer app" args={{ current: 'app' }} />
<Story name="Admin app" args={{ current: 'admin' }} />
