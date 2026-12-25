<script lang="ts">
  import { onMount } from 'svelte';
  import { dev } from '$app/env';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import { AuthTemplate, Button, LoginForm, type LoginError } from '@logbook/ui';

  const workspaceDomain = 'andxyz.com'; // the same as auth.google_workspace_domain in application.toml
  const returnToPattern = /^\/(?!\/)[A-Za-z0-9/_-]{0,200}$/; // the pattern of the API for return_to

  let ready = $state(false);
  let loading = $state(false);
  let error = $state<LoginError | null>(null);
  let returnTo = '';

  onMount(() => {
    const query = page.url.searchParams;
    if (query.has('error')) error = query.get('error') === 'account_not_allowed' ? 'account_not_allowed' : 'login_failed';
    const wanted = query.get('return_to') ?? '';
    if (returnToPattern.test(wanted)) returnTo = wanted;
    ready = true;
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

{#snippet devAction()}
  <Button onclick={devLogin}>Dev login as pilot</Button>
{/snippet}

<AuthTemplate>
  {#snippet brand()}<div class="size-16 rounded-lg border border-border bg-surface-raised"></div>{/snippet}
  {#snippet content()}
    <LoginForm {workspaceDomain} {error} {ready} {loading} onsignin={signIn} extra={dev ? devAction : undefined} />
  {/snippet}
</AuthTemplate>
