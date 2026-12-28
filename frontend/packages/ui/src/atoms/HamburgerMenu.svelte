<script lang="ts">
  import type { Snippet } from 'svelte';

  let { label, children }: { label: string; children: Snippet } = $props();
  const id = $props.id();
  let panel: HTMLElement;
</script>

<svelte:window onpagehide={() => panel.hidePopover()} />

<button
  type="button"
  popovertarget={id}
  aria-label={label}
  class="grid size-11 shrink-0 place-items-center rounded-md hover:bg-on-surface/10 active:bg-on-surface/20"
>
  <svg class="size-6" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true">
    <path d="M4 6h16M4 12h16M4 18h16" />
  </svg>
</button>
<div
  bind:this={panel}
  {id}
  popover="auto"
  class="fixed inset-auto top-16 right-4 max-h-[calc(100dvh-5rem)] w-56 max-w-[calc(100%-2rem)] flex-col rounded-md border border-border bg-surface-raised px-4 py-2 text-on-surface open:flex"
>
  {@render children()}
</div>
