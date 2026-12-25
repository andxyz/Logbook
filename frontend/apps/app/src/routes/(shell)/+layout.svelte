<script lang="ts">
  import { AppNav } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();

  function reloadOldPage(event: PageTransitionEvent) {
    if (event.persisted) location.reload(); // the back button can show the page of a session that has ended
  }
</script>

<svelte:window onpageshow={reloadOldPage} />

<div class="mx-auto max-w-2xl p-4">
  <AppNav current="app" />

  <main class="space-y-4">
    {@render children()}
  </main>
</div>
