<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import type { ComponentProps } from 'svelte';
  import { expect } from 'storybook/test';
  import AppNav from './AppNav.svelte';

  const { Story } = defineMeta({
    title: 'Organisms/AppNav',
    component: AppNav,
    args: { wwwOrigin: 'https://www.logbook.example' },
    parameters: { layout: 'fullscreen', docs: { story: { inline: false, height: '14rem' } } },
    play: async ({ canvas, userEvent }) => {
      await userEvent.tab();
      await expect(canvas.getByRole('button', { name: 'Menu' })).toHaveFocus();
      await userEvent.keyboard('{Enter}');
      for (const link of canvas.getAllByRole('link')) {
        await userEvent.tab();
        await expect(link).toHaveFocus();
        await expect(getComputedStyle(link).textDecorationThickness).toBe('2px');
        await expect(link.offsetHeight).toBeGreaterThanOrEqual(44);
      }
    },
  });
</script>

{#snippet template(args: ComponentProps<typeof AppNav>)}
  <div style="min-height: 13rem"><AppNav {...args} /></div>
{/snippet}

<Story
  name="Closed"
  args={{ current: 'app' }}
  {template}
  play={async ({ canvas }) => {
    await expect(canvas.queryAllByRole('link')).toHaveLength(0);
  }}
/>
<Story name="Public site" args={{ current: 'www' }} {template} />
<Story name="Customer app" args={{ current: 'app' }} {template} />
<Story name="Admin app" args={{ current: 'admin' }} {template} />
