<script lang="ts">
  import { onMount } from 'svelte';
  import { siblingOrigin } from './hosts.ts';

  let { current }: { current: 'www' | 'app' | 'admin' } = $props();
  let wwwOrigin = $state<string | null>(null);

  onMount(() => {
    wwwOrigin = siblingOrigin(location.host, 'www');
  });
</script>

<nav aria-label="Sites">
  {#if current === 'www'}
    <a href="/login" rel="external">Sign in</a>
  {:else}
    {#if current !== 'app'}<a href="/" rel="external">App</a>{/if}
    {#if current !== 'admin'}<a href="/admin" rel="external">Admin</a>{/if}
    {#if wwwOrigin}<a href="{wwwOrigin}/" rel="external">Public site</a>{/if}
  {/if}
</nav>

<style>
  nav {
    display: flex;
    gap: var(--space);
    padding: var(--space) 0;
  }
</style>
