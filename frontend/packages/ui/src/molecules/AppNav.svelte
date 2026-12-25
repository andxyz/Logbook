<script lang="ts">
  let { current, wwwOrigin = null }: { current: 'www' | 'app' | 'admin'; wwwOrigin?: string | null } = $props();
</script>

<nav class="flex gap-4 py-4" aria-label="Sites">
  {#if current === 'www'}
    <a class="text-accent underline" href="/login" rel="external">Sign in</a>
  {:else}
    {#if current !== 'app'}<a class="text-accent underline" href="/" rel="external">App</a>{/if}
    {#if current !== 'admin'}<a class="text-accent underline" href="/admin" rel="external">Admin</a>{/if}
    {#if wwwOrigin}<a class="text-accent underline" href="{wwwOrigin}/" rel="external">Public site</a>{/if}
  {/if}
</nav>
