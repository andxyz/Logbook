<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import Link from './Link.svelte';

  const { Story } = defineMeta({ title: 'Atoms/Link', component: Link, args: { href: '/start' } });
</script>

<Story name="Default">Go to the start page</Story>
<Story name="Hover" parameters={{ pseudo: { hover: true } }}>Go to the start page</Story>
<Story
  name="Focus"
  play={async ({ canvas, userEvent }) => {
    const link = canvas.getByRole('link');
    await userEvent.tab();
    await expect(link).toHaveFocus();
    await expect(getComputedStyle(link).textDecorationThickness).toBe('2px');
  }}
>
  Go to the start page
</Story>
<Story
  name="External"
  args={{ external: true }}
  play={async ({ canvas }) => {
    await expect(canvas.getByRole('link')).toHaveAttribute('rel', 'external');
  }}
>
  Go to the public site
</Story>
