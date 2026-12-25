<script lang="ts">
  let { current, wwwOrigin = null }: { current: 'www' | 'app' | 'admin'; wwwOrigin?: string | null } = $props();

  const link = 'text-accent underline focus-visible:decoration-on-surface focus-visible:decoration-2 focus-visible:outline-hidden';
</script>

<nav class="flex gap-4 py-4" aria-label="Sites">
  {#if current === 'www'}
    <a class={link} href="/login" rel="external">Sign in</a>
  {:else}
    {#if current !== 'app'}<a class={link} href="/" rel="external">App</a>{/if}
    {#if current !== 'admin'}<a class={link} href="/admin" rel="external">Admin</a>{/if}
    {#if wwwOrigin}<a class={link} href="{wwwOrigin}/" rel="external">Public site</a>{/if}
  {/if}
</nav>
