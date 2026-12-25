<script lang="ts">
  import type { Snippet } from 'svelte';
  import type { MouseEventHandler } from 'svelte/elements';
  import { spinner } from './spinner.ts';

  const variants = {
    primary: 'border-transparent bg-accent text-on-accent',
    secondary: 'border-border bg-surface-raised',
    quiet: 'border-transparent text-accent',
  };
  const active = {
    primary: 'hover:bg-accent/90 active:bg-accent/80',
    secondary: 'hover:bg-on-surface/15 active:bg-on-surface/25',
    quiet: 'hover:bg-on-surface/10 active:bg-on-surface/20',
  };

  type Props = {
    variant?: keyof typeof variants;
    type?: 'button' | 'submit';
    disabled?: boolean;
    loading?: boolean;
    onclick?: MouseEventHandler<HTMLButtonElement>;
    children: Snippet;
  };
  let { variant = 'secondary', type = 'button', disabled = false, loading = false, onclick, children }: Props = $props();

  const click: MouseEventHandler<HTMLButtonElement> = (event) => {
    if (loading) event.preventDefault();
    else onclick?.(event);
  };
</script>

<button
  {type}
  {disabled}
  aria-busy={loading || undefined}
  aria-disabled={loading || undefined}
  onclick={click}
  class={[
    'relative inline-flex min-h-11 max-w-full items-center justify-center rounded-md border px-4 py-2 font-medium disabled:opacity-50',
    variants[variant],
    !disabled && !loading && active[variant],
  ]}
>
  <span class={['min-w-0 wrap-break-word', loading && 'opacity-0']}>{@render children()}</span>
  {#if loading}
    <span class="absolute inset-0 grid place-items-center"><span class={spinner} aria-hidden="true"></span></span>
  {/if}
</button>
