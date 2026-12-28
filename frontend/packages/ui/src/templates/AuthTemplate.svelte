<script lang="ts">
  import type { Snippet } from 'svelte';

  let { children }: { children: Snippet } = $props();
</script>

<main class="mx-auto flex min-h-dvh max-w-96 flex-col justify-center px-6 py-12">
  {@render children()}
</main>
