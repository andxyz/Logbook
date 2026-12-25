<script lang="ts">
  import Link from '../atoms/Link.svelte';

  let { current, wwwOrigin = null }: { current: 'www' | 'app' | 'admin'; wwwOrigin?: string | null } = $props();
</script>

<nav class="flex gap-4 py-4" aria-label="Sites">
  {#if current === 'www'}
    <Link href="/login" external>Sign in</Link>
  {:else}
    {#if current !== 'app'}<Link href="/" external>App</Link>{/if}
    {#if current !== 'admin'}<Link href="/admin" external>Admin</Link>{/if}
    {#if wwwOrigin}<Link href="{wwwOrigin}/" external>Public site</Link>{/if}
  {/if}
</nav>
