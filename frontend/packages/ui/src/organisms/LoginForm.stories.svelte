<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import type { ComponentProps } from 'svelte';
  import { expect, fn } from 'storybook/test';
  import Button from '../atoms/Button.svelte';
  import LoginForm from './LoginForm.svelte';

  const { Story } = defineMeta({
    title: 'Organisms/LoginForm',
    component: LoginForm,
    args: { workspaceDomain: 'example.com', ready: true, onsignin: fn() },
  });
</script>

{#snippet template(args: ComponentProps<typeof LoginForm>)}
  <div style="max-width: 21rem; margin: auto"><LoginForm {...args} /></div>
{/snippet}

<Story
  name="Ready"
  {template}
  play={async ({ args, canvas, userEvent }) => {
    const button = canvas.getByRole('button', { name: 'Continue with Google' });
    await expect(button).toHaveFocus();
    await userEvent.keyboard('{Enter}');
    await expect(args.onsignin).toHaveBeenCalledTimes(1);
    button.click();
    await expect(args.onsignin).toHaveBeenCalledTimes(2);
  }}
/>
<Story
  name="Not ready"
  args={{ ready: false }}
  {template}
  play={async ({ canvas }) => {
    await expect(canvas.getByRole('button')).toBeDisabled();
  }}
/>
<Story
  name="Loading"
  args={{ loading: true }}
  {template}
  play={async ({ args, canvas, userEvent }) => {
    const button = canvas.getByRole('button', { name: 'Opening Google…' });
    await expect(button).toHaveFocus();
    await userEvent.keyboard('{Enter}');
    button.click();
    await expect(args.onsignin).not.toHaveBeenCalled();
  }}
/>
<Story
  name="Account not allowed"
  args={{ error: 'account_not_allowed' }}
  {template}
  play={async ({ canvas }) => {
    await expect(canvas.getByRole('alert')).toHaveTextContent('error=account_not_allowed');
    await expect(canvas.queryByText('Use your @example.com account.')).toBeNull();
  }}
/>
<Story
  name="Login failed"
  args={{ error: 'login_failed' }}
  {template}
  play={async ({ canvas }) => {
    await expect(canvas.getByRole('alert')).toHaveTextContent('error=login_failed');
    await expect(canvas.getByText('Use your @example.com account.')).toBeVisible();
  }}
/>
<Story name="With an extra action" asChild>
  <div style="max-width: 21rem; margin: auto">
    <LoginForm workspaceDomain="example.com" ready>
      {#snippet extra()}<Button>Dev login as pilot</Button>{/snippet}
    </LoginForm>
  </div>
</Story>
