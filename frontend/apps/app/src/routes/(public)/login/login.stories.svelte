<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import { page } from '$app/state';
  import Login from './+page.svelte';

  const open = (query: string) => () => {
    page.url = new URL(`/login${query}`, 'https://app.logbook.example') as typeof page.url;
  };

  const { Story } = defineMeta({
    title: 'Pages/Login',
    component: Login,
    parameters: { layout: 'fullscreen', docs: { story: { inline: false } } },
  });
</script>

<Story
  name="Default"
  tags={['forced-colors']}
  beforeEach={open('')}
  play={async ({ canvas }) => {
    await expect(canvas.getByRole('button', { name: 'Continue with Google' })).toHaveFocus();
    await expect(canvas.queryByRole('alert')).toBeNull();
  }}
/>
<Story
  name="Account not allowed"
  beforeEach={open('?error=account_not_allowed')}
  play={async ({ canvas }) => {
    await expect(await canvas.findByRole('alert')).toHaveTextContent('error=account_not_allowed');
  }}
/>
<Story
  name="Login failed"
  tags={['forced-colors']}
  beforeEach={open('?error=something_else')}
  play={async ({ canvas }) => {
    await expect(await canvas.findByRole('alert')).toHaveTextContent('error=login_failed');
  }}
/>
