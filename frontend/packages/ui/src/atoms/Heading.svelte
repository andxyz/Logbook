<script lang="ts">
  import type { Snippet } from 'svelte';

  const sizes = {
    sm: 'text-base',
    md: 'text-lg',
    lg: 'text-2xl tracking-[-0.015em]',
  };

  type Props = { level?: 1 | 2 | 3; size?: keyof typeof sizes; children: Snippet };
  let { level = 1, size = 'lg', children }: Props = $props();
  const look = $derived(['font-semibold wrap-break-word', sizes[size]]);
</script>

{#if level === 1}
  <h1 class={look}>{@render children()}</h1>
{:else if level === 2}
  <h2 class={look}>{@render children()}</h2>
{:else}
  <h3 class={look}>{@render children()}</h3>
{/if}
