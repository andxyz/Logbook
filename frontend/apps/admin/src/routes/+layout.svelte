<script lang="ts">
  import '../app.css';
  import { onMount } from 'svelte';
  import { AppNav, siblingOrigin } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
  let wwwOrigin = $state<string | null>(null);

  onMount(() => {
    wwwOrigin = siblingOrigin(location.host, 'www');
  });
</script>

<div class="mx-auto max-w-2xl p-4">
  <AppNav current="admin" {wwwOrigin} />

  <main class="space-y-4">
    {@render children()}
  </main>
</div>
