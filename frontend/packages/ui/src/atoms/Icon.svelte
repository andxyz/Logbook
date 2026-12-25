<script lang="ts">
  const icons = {
    alert: 'M10 6v5M10 14h.01',
    info: 'M10 14V9M10 6h.01',
  };

  let { name }: { name: keyof typeof icons } = $props();
</script>

<svg
  class="size-5 shrink-0"
  viewBox="0 0 20 20"
  fill="none"
  stroke="currentColor"
  stroke-width="1.75"
  stroke-linecap="round"
  aria-hidden="true"
>
  <circle cx="10" cy="10" r="8" />
  <path d={icons[name]} />
</svg>
