<script lang="ts">
  import type { Snippet } from 'svelte';

  type Props = { href: string; external?: boolean; block?: boolean; children: Snippet };
  let { href, external = false, block = false, children }: Props = $props();
</script>

<a
  {href}
  rel={external ? 'external' : undefined}
  class={[
    'text-accent underline hover:decoration-2 focus-visible:decoration-on-surface focus-visible:decoration-2 focus-visible:outline-hidden',
    block && 'flex min-h-11 items-center',
  ]}
>
  {@render children()}
</a>
