<script lang="ts">
  import HamburgerMenu from '../atoms/HamburgerMenu.svelte';
  import Link from '../atoms/Link.svelte';
  import Logo from '../molecules/Logo.svelte';

  let { current, wwwOrigin = null }: { current: 'www' | 'app' | 'admin'; wwwOrigin?: string | null } = $props();
</script>

<nav
  class="@container sticky top-0 z-10 flex min-h-14 items-center justify-between gap-4 border-b border-on-surface/15 bg-surface px-4"
  aria-label="Sites"
>
  <span class="flex items-center gap-3 text-lg font-semibold"><span class="@max-[12rem]:hidden"><Logo size="sm" /></span>Logbook</span>
  <div class="-mr-2.5">
    <HamburgerMenu label="Menu">
      {#if current === 'www'}
        <Link href="/login" external block>Sign in</Link>
      {:else}
        {#if current !== 'app'}<Link href="/" external block>App</Link>{/if}
        {#if current !== 'admin'}<Link href="/admin" external block>Admin</Link>{/if}
        {#if wwwOrigin}<Link href="{wwwOrigin}/" external block>Public site</Link>{/if}
      {/if}
    </HamburgerMenu>
  </div>
</nav>
