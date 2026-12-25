<script lang="ts">
  import { onMount } from 'svelte';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';

  let session = $state<'checking' | 'signed-in' | 'signed-out' | 'no-answer'>('checking');
  let signOutFailed = $state(false);

  onMount(async () => {
    try {
      const response = await fetch('/v1/logbooks?limit=1', { headers: { accept: 'application/json' } });
      session = response.ok ? 'signed-in' : response.status === 401 ? 'signed-out' : 'no-answer';
    } catch {
      session = 'no-answer';
    }
  });

  async function signOut() {
    const status = await fetch('/v1/auth/logout', { method: 'POST' }).then(
      (response) => response.status,
      () => 0,
    );
    signOutFailed = status !== 204 && status !== 401; // a 401 means that the session has ended already
    if (!signOutFailed) location.href = '/';
  }
</script>

<svelte:head>
  <title>Logbook app</title>
</svelte:head>

<h1 class="text-2xl font-semibold">Logbook app</h1>
<p>Path: <code>{page.url.pathname}</code></p>

<p data-session={session}>
  {#if session === 'checking'}
    Checking the session.
  {:else if session === 'signed-in'}
    Signed in. <button
      type="button"
      class="min-h-11 rounded-md border border-border bg-surface-raised px-4 font-medium disabled:opacity-50"
      onclick={signOut}
    >
      Sign out
    </button>
  {:else if session === 'signed-out'}
    Not signed in. <a class="text-accent underline" href="{resolve('/(public)/login')}?return_to={page.url.pathname}">Sign in</a>
  {:else}
    The API did not answer.
  {/if}
</p>
{#if signOutFailed}
  <p role="alert">The sign-out did not work. Try again.</p>
{/if}
