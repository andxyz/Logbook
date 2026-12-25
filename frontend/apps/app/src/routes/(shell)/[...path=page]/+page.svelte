<script lang="ts">
  import { onMount } from 'svelte';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import { Heading, Link, Text } from '@logbook/ui';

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

<Heading>Logbook app</Heading>
<Text>Path: <code>{page.url.pathname}</code></Text>

<div data-session={session}>
  <Text>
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
      Not signed in. <Link href="{resolve('/(public)/login')}?return_to={page.url.pathname}">Sign in</Link>
    {:else}
      The API did not answer.
    {/if}
  </Text>
</div>
{#if signOutFailed}
  <div role="alert"><Text>The sign-out did not work. Try again.</Text></div>
{/if}
