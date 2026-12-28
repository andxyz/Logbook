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

<AppNav current="admin" {wwwOrigin} />

<main class="mx-auto max-w-2xl space-y-4 p-4">
  {@render children()}
</main>
