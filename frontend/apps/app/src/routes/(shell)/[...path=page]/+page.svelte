<script lang="ts">
  import { onMount } from 'svelte';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';

  let session = $state<'checking' | 'signed-in' | 'signed-out' | 'no-answer'>('checking');

  onMount(async () => {
    try {
      const response = await fetch('/v1/logbooks?limit=1', { headers: { accept: 'application/json' } });
      session = response.ok ? 'signed-in' : response.status === 401 ? 'signed-out' : 'no-answer';
    } catch {
      session = 'no-answer';
    }
  });
</script>

<svelte:head>
  <title>Logbook app</title>
</svelte:head>

<h1>Logbook app</h1>
<p>Path: <code>{page.url.pathname}</code></p>

<p data-session={session}>
  {#if session === 'checking'}
    Checking the session.
  {:else if session === 'signed-in'}
    Signed in.
  {:else if session === 'signed-out'}
    Not signed in. <a href={resolve('/(public)/login')}>Sign in</a>
  {:else}
    The API did not answer.
  {/if}
</p>
