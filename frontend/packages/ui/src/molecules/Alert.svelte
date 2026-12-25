<script lang="ts">
  import type { Snippet } from 'svelte';
  import Icon from '../atoms/Icon.svelte';
  import Text from '../atoms/Text.svelte';

  const tones = {
    danger: { box: 'border-transparent bg-danger-surface text-on-danger-surface', icon: 'text-danger-icon', name: 'alert' },
    info: { box: 'border-border bg-surface-raised', icon: 'text-accent', name: 'info' },
  } as const;

  let { tone = 'danger', code, children }: { tone?: keyof typeof tones; code?: string; children: Snippet } = $props();
</script>

<div role={tone === 'danger' ? 'alert' : undefined} class={['flex gap-2.5 rounded-md border px-3.5 py-3', tones[tone].box]}>
  <span class={tones[tone].icon}><Icon name={tones[tone].name} /></span>
  <div class="min-w-0 space-y-1">
    <Text size="sm">{@render children()}</Text>
    {#if code}<p class="font-mono text-[0.8125rem]/5 wrap-anywhere">{code}</p>{/if}
  </div>
</div>
