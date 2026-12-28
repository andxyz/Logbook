<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import HamburgerMenu from './HamburgerMenu.svelte';

  const { Story } = defineMeta({
    title: 'Atoms/HamburgerMenu',
    component: HamburgerMenu,
    args: { label: 'Menu' },
    parameters: { layout: 'fullscreen', docs: { story: { inline: false, height: '12rem' } } },
  });
</script>

{#snippet template({ label }: { label: string })}
  <div style="display: flex; justify-content: flex-end; min-height: 10rem; padding: 0.5rem 1rem">
    <HamburgerMenu {label}><p>The content of the menu</p></HamburgerMenu>
  </div>
{/snippet}

<Story
  name="Closed"
  {template}
  play={async ({ canvas }) => {
    const button = canvas.getByRole('button', { name: 'Menu' });
    await expect(button.offsetWidth).toBeGreaterThanOrEqual(44);
    await expect(button.offsetHeight).toBeGreaterThanOrEqual(44);
    await expect(canvas.getByText('The content of the menu')).not.toBeVisible();
  }}
/>
<Story name="Hover" parameters={{ pseudo: { hover: true } }} {template} />
<Story name="Pressed" parameters={{ pseudo: { hover: true, active: true } }} {template} />
<Story
  name="Focus"
  {template}
  play={async ({ canvas, userEvent }) => {
    await userEvent.tab();
    await expect(canvas.getByRole('button')).toHaveFocus();
    await expect(getComputedStyle(canvas.getByRole('button')).outlineStyle).toBe('solid');
  }}
/>
<Story
  name="Open"
  {template}
  play={async ({ canvas, userEvent }) => {
    const content = canvas.getByText('The content of the menu');
    await userEvent.tab();
    await userEvent.keyboard('{Enter}');
    await expect(content).toBeVisible();
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: true }));
    await expect(content).not.toBeVisible();
    await userEvent.keyboard('{Enter}');
    await expect(content).toBeVisible();
  }}
/>
