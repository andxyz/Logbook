<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect, fn } from 'storybook/test';
  import Button from './Button.svelte';

  const clicked = fn();

  const { Story } = defineMeta({
    title: 'Atoms/Button',
    component: Button,
    args: { onclick: fn() },
    play: async ({ canvas }) => {
      await expect(canvas.getAllByRole('button')[0].offsetHeight).toBeGreaterThanOrEqual(44);
    },
  });
</script>

<Story
  name="Primary"
  args={{ variant: 'primary' }}
  play={async ({ args, canvas, userEvent }) => {
    const button = canvas.getByRole('button', { name: 'Save' });
    await expect(button.offsetHeight).toBeGreaterThanOrEqual(44);
    button.focus();
    await userEvent.keyboard('{Enter}');
    await userEvent.keyboard(' ');
    await expect(args.onclick).toHaveBeenCalledTimes(2);
    button.blur();
  }}
>
  Save
</Story>
<Story name="Primary, hover" args={{ variant: 'primary' }} parameters={{ pseudo: { hover: true } }}>Save</Story>
<Story name="Primary, pressed" args={{ variant: 'primary' }} parameters={{ pseudo: { hover: true, active: true } }}>Save</Story>
<Story name="Secondary">Sign out</Story>
<Story name="Secondary, hover" parameters={{ pseudo: { hover: true } }}>Sign out</Story>
<Story name="Secondary, pressed" parameters={{ pseudo: { hover: true, active: true } }}>Sign out</Story>
<Story name="Quiet" args={{ variant: 'quiet' }}>Cancel</Story>
<Story name="Quiet, hover" args={{ variant: 'quiet' }} parameters={{ pseudo: { hover: true } }}>Cancel</Story>
<Story name="Quiet, pressed" args={{ variant: 'quiet' }} parameters={{ pseudo: { hover: true, active: true } }}>Cancel</Story>
<Story
  name="Focus"
  play={async ({ canvas, userEvent }) => {
    await userEvent.tab();
    await expect(canvas.getByRole('button')).toHaveFocus();
    await expect(getComputedStyle(canvas.getByRole('button')).outlineStyle).toBe('solid');
  }}
>
  Sign out
</Story>
<Story
  name="Disabled"
  args={{ disabled: true }}
  play={async ({ args, canvas }) => {
    canvas.getByRole('button').click();
    await expect(args.onclick).not.toHaveBeenCalled();
  }}
>
  Sign out
</Story>
<Story
  name="Loading"
  asChild
  play={async ({ canvas }) => {
    const [ready, loading] = canvas.getAllByRole('button', { name: 'Sign out' });
    await expect(loading.offsetWidth).toBe(ready.offsetWidth);
    await expect(loading).toHaveAttribute('aria-busy', 'true');
    loading.focus();
    await expect(loading).toHaveFocus();
    loading.click();
    await expect(clicked).not.toHaveBeenCalled();
    loading.blur();
  }}
>
  <div style="display: grid; justify-items: start; gap: 1rem">
    <Button>Sign out</Button>
    <Button loading onclick={clicked}>Sign out</Button>
    <Button variant="primary" loading>Save</Button>
    <Button variant="quiet" loading>Cancel</Button>
  </div>
</Story>
<Story name="Long text">Sign out of this device and of Donaudampfschifffahrtsgesellschaftskapitän, and go back to the start page</Story>
