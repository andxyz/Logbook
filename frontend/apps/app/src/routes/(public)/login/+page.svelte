<script lang="ts">
  import { onMount } from 'svelte';
  import { dev } from '$app/env';
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';

  const googleStart = '/v1/auth/google/start';
  const returnToPattern = /^\/(?!\/)[A-Za-z0-9/_-]{0,200}$/; // the pattern of the API for return_to

  let failed = $state(false);
  let googleHref = $state(googleStart);

  onMount(() => {
    const query = new URLSearchParams(location.search);
    failed = query.has('error');
    const returnTo = query.get('return_to');
    if (returnTo && returnToPattern.test(returnTo)) googleHref = `${googleStart}?return_to=${returnTo}`;
  });

  async function devLogin() {
    const response = await fetch('/dev/login?user=pilot', { method: 'POST' });
    if (response.ok) await goto(resolve('/(shell)/[...path=page]', { path: '' }));
  }
</script>

<svelte:head>
  <title>Sign in | Logbook</title>
</svelte:head>

<main>
  <h1>Sign in to Logbook</h1>
  {#if failed}
    <p role="alert">The sign-in did not work. Try again.</p>
  {/if}
  <p><a href={googleHref} rel="external">Sign in with Google</a></p>
  {#if dev}
    <p><button type="button" onclick={devLogin}>Dev login as pilot</button></p>
  {/if}
</main>
