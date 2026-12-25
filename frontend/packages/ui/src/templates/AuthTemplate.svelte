<script lang="ts">
  import type { Snippet } from 'svelte';

  let { brand, content }: { brand: Snippet; content: Snippet } = $props();
</script>

<main class="mx-auto flex min-h-dvh max-w-96 flex-col justify-center gap-8 px-6 py-12">
  <div class="flex justify-center">{@render brand()}</div>
  {@render content()}
</main>
