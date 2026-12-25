<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect, fn } from 'storybook/test';
  import GoogleSignInButton from './GoogleSignInButton.svelte';

  const { Story } = defineMeta({
    title: 'Molecules/GoogleSignInButton',
    component: GoogleSignInButton,
    args: { onclick: fn() },
    play: async ({ canvas }) => {
      await expect(canvas.getByRole('button', { name: 'Continue with Google' }).offsetHeight).toBeGreaterThanOrEqual(48);
    },
  });
</script>

{#snippet template(args: { disabled?: boolean; loading?: boolean; onclick?: () => void })}
  <div style="max-width: 21rem"><GoogleSignInButton {...args} /></div>
{/snippet}

<Story
  name="Default"
  {template}
  play={async ({ args, canvas, userEvent }) => {
    const button = canvas.getByRole('button', { name: 'Continue with Google' });
    await expect(button.offsetHeight).toBeGreaterThanOrEqual(48);
    button.focus();
    await userEvent.keyboard('{Enter}');
    await expect(args.onclick).toHaveBeenCalledOnce();
    button.blur();
  }}
/>
<Story name="Hover" parameters={{ pseudo: { hover: true } }} {template} />
<Story
  name="Focus"
  {template}
  play={async ({ canvas, userEvent }) => {
    await userEvent.tab();
    await expect(canvas.getByRole('button')).toHaveFocus();
    await expect(getComputedStyle(canvas.getByRole('button')).outlineStyle).toBe('solid');
  }}
/>
<Story name="Disabled" args={{ disabled: true }} {template} />
<Story
  name="Loading"
  args={{ loading: true }}
  {template}
  play={async ({ args, canvas }) => {
    const button = canvas.getByRole('button', { name: 'Opening Google…' });
    await expect(button).toHaveAttribute('aria-busy', 'true');
    button.focus();
    await expect(button).toHaveFocus();
    button.click();
    await expect(args.onclick).not.toHaveBeenCalled();
    button.blur();
  }}
/>
