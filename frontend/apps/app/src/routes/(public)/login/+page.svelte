<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { dev } from '$app/env';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { Alert, AuthTemplate, Button, GoogleSignInButton, Heading, Text } from '@logbook/ui';

  const workspaceDomain = 'andxyz.com'; // the same as auth.google_workspace_domain in application.toml
  const returnToPattern = /^\/(?!\/)[A-Za-z0-9/_-]{0,200}$/; // the pattern of the API for return_to

  let ready = $state(false);
  let loading = $state(false);
  let error = $state<'account_not_allowed' | 'login_failed' | null>(null);
  let button: GoogleSignInButton;
  let returnTo = '';

  onMount(async () => {
    const query = new URLSearchParams(location.search);
    if (query.has('error')) error = query.get('error') === 'account_not_allowed' ? 'account_not_allowed' : 'login_failed';
    const wanted = query.get('return_to') ?? '';
    if (returnToPattern.test(wanted)) returnTo = wanted;
    ready = true;
    await tick(); // a disabled button cannot get the focus
    if (matchMedia('(any-pointer: fine)').matches) button.focus();
  });

  function endLoading(event: PageTransitionEvent) {
    if (event.persisted) loading = false; // the back button shows the page as it was, with the spinner
  }

  function signIn() {
    loading = true;
    const query = new URLSearchParams(returnTo ? { return_to: returnTo } : {});
    location.href = `/v1/auth/google/start?${query}`;
  }

  async function devLogin() {
    const response = await fetch('/dev/login?user=pilot', { method: 'POST' });
    if (response.ok) await goto(resolve('/(shell)/[...path=page]', { path: '' }));
  }
</script>

<svelte:head>
  <title>Sign in | Logbook</title>
</svelte:head>

<svelte:window onpageshow={endLoading} />

<AuthTemplate>
  {#snippet brand()}<div class="size-16 rounded-lg border border-border bg-surface-raised"></div>{/snippet}
  {#snippet content()}
    <Heading>Sign in to Logbook</Heading>
    {#if error}
      <Alert code="error={error}">
        {#if error === 'account_not_allowed'}
          This Google account cannot use Logbook. Use your @{workspaceDomain} account. If you did, ask an administrator.
        {:else}
          The sign-in did not work. Try again.
        {/if}
      </Alert>
    {/if}
    <GoogleSignInButton bind:this={button} disabled={!ready} {loading} onclick={signIn} />
    {#if error !== 'account_not_allowed'}
      <Text size="sm" tone="muted">Use your @{workspaceDomain} account.</Text>
    {/if}
    {#if dev}
      <Button onclick={devLogin}>Dev login as pilot</Button>
    {/if}
  {/snippet}
</AuthTemplate>
