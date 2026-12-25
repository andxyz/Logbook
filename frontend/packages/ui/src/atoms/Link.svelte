<script lang="ts">
  import type { Snippet } from 'svelte';

  type Props = { href: string; external?: boolean; children: Snippet };
  let { href, external = false, children }: Props = $props();
</script>

<a
  {href}
  rel={external ? 'external' : undefined}
  class="text-accent underline hover:decoration-2 focus-visible:decoration-on-surface focus-visible:decoration-2 focus-visible:outline-hidden"
>
  {@render children()}
</a>
