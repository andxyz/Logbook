<script lang="ts">
  import type { Snippet } from 'svelte';

  let { children }: { children: Snippet } = $props();
</script>

<kbd class="rounded-sm border border-border px-1.5 py-0.5 font-mono text-[0.8125rem]">{@render children()}</kbd>
