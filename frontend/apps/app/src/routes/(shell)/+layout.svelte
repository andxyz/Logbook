<script lang="ts">
  import { onMount } from 'svelte';
  import { AppNav, siblingOrigin } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
  let wwwOrigin = $state<string | null>(null);

  onMount(() => {
    wwwOrigin = siblingOrigin(location.host, 'www');
  });

  function reloadOldPage(event: PageTransitionEvent) {
    if (event.persisted) location.reload(); // the back button can show the page of a session that has ended
  }
</script>

<svelte:window onpageshow={reloadOldPage} />

<div class="mx-auto max-w-2xl p-4">
  <AppNav current="app" {wwwOrigin} />

  <main class="space-y-4">
    {@render children()}
  </main>
</div>
