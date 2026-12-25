<script lang="ts">
  import { onMount } from 'svelte';
  import { dev } from '$app/env';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { Alert, Heading } from '@logbook/ui';

  const workspaceDomain = 'andxyz.com'; // the same as auth.google_workspace_domain in application.toml
  const returnToPattern = /^\/(?!\/)[A-Za-z0-9/_-]{0,200}$/; // the pattern of the API for return_to

  let ready = $state(false);
  let email = $state('');
  let error = $state<'account_not_allowed' | 'login_failed' | null>(null);
  let wrongDomain = $state(false);
  let returnTo = '';

  onMount(() => {
    const query = new URLSearchParams(location.search);
    if (query.has('error')) error = query.get('error') === 'account_not_allowed' ? 'account_not_allowed' : 'login_failed';
    const wanted = query.get('return_to') ?? '';
    if (returnToPattern.test(wanted)) returnTo = wanted;
    ready = true;
  });

  function signIn(event: SubmitEvent) {
    event.preventDefault();
    const loginHint = email.trim();
    if (loginHint && !loginHint.toLowerCase().endsWith(`@${workspaceDomain}`)) {
      wrongDomain = true;
      return;
    }
    const query = new URLSearchParams({
      ...(loginHint && { login_hint: loginHint }),
      ...(returnTo && { return_to: returnTo }),
    });
    location.href = `/v1/auth/google/start?${query}`; // not a form submit: form-action 'self' also stops the redirect to Google
  }

  async function devLogin() {
    const response = await fetch('/dev/login?user=pilot', { method: 'POST' });
    if (response.ok) await goto(resolve('/(shell)/[...path=page]', { path: '' }));
  }
</script>

<svelte:head>
  <title>Sign in | Logbook</title>
</svelte:head>

<main class="mx-auto max-w-2xl space-y-4 p-4">
  <Heading>Sign in to Logbook</Heading>
  {#if wrongDomain}
    <Alert>Use your @{workspaceDomain} address, or leave this empty.</Alert>
  {:else if error}
    <Alert code="error={error}">
      {#if error === 'account_not_allowed'}
        This Google account cannot use Logbook. Use your @{workspaceDomain} account. If you did, ask an administrator.
      {:else}
        The sign-in did not work. Try again.
      {/if}
    </Alert>
  {/if}
  <form class="space-y-4" onsubmit={signIn}>
    <p>
      <label for="email">Work email (optional)</label>
      <input
        id="email"
        class="min-h-11 rounded-md border border-border bg-surface-raised px-3"
        type="email"
        autocomplete="username"
        bind:value={email}
      />
    </p>
    <p>
      <button class="min-h-11 rounded-md border border-border bg-surface-raised px-4 font-medium disabled:opacity-50" disabled={!ready}>
        Sign in with Google
      </button>
    </p>
  </form>
  {#if dev}
    <p>
      <button
        type="button"
        class="min-h-11 rounded-md border border-border bg-surface-raised px-4 font-medium disabled:opacity-50"
        onclick={devLogin}
      >
        Dev login as pilot
      </button>
    </p>
  {/if}
</main>
