<script lang="ts">
  import type { Snippet } from 'svelte';

  const tones = { default: '', muted: 'text-on-surface-muted' };
  const sizes = { sm: 'text-sm', md: 'text-base' };

  type Props = { tone?: keyof typeof tones; size?: keyof typeof sizes; children: Snippet };
  let { tone = 'default', size = 'md', children }: Props = $props();
</script>

<p class={['wrap-break-word', tones[tone], sizes[size]]}>{@render children()}</p>
