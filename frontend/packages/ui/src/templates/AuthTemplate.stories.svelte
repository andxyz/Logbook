<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import AuthTemplate from './AuthTemplate.svelte';

  const { Story } = defineMeta({
    title: 'Templates/AuthTemplate',
    component: AuthTemplate,
    parameters: { layout: 'fullscreen' },
    play: async ({ canvas }) => {
      await expect(canvas.getByText('Content').offsetWidth).toBeLessThanOrEqual(336);
    },
  });
  const block = 'display: grid; place-items: center; border: 1px dashed var(--color-border)';
</script>

<Story name="With placeholder blocks" asChild>
  <AuthTemplate>
    {#snippet brand()}<div style="{block}; width: 4rem; height: 4rem">Brand</div>{/snippet}
    {#snippet content()}<div style="{block}; height: 12rem">Content</div>{/snippet}
  </AuthTemplate>
</Story>
<Story name="With high content" asChild>
  <AuthTemplate>
    {#snippet brand()}<div style="{block}; width: 4rem; height: 4rem">Brand</div>{/snippet}
    {#snippet content()}<div style="{block}; height: 60rem">Content</div>{/snippet}
  </AuthTemplate>
</Story>
