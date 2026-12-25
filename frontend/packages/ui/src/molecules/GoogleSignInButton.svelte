<script lang="ts">
  import GoogleLogo from '../atoms/GoogleLogo.svelte';
  import Spinner from '../atoms/Spinner.svelte';

  type Props = { disabled?: boolean; loading?: boolean; onclick?: () => void };
  let { disabled = false, loading = false, onclick }: Props = $props();
  let button: HTMLButtonElement;

  export function focus() {
    button.focus();
  }
</script>

<button
  bind:this={button}
  type="button"
  {disabled}
  aria-busy={loading || undefined}
  aria-disabled={loading || undefined}
  onclick={() => !loading && onclick?.()}
  class="flex min-h-12 w-full items-center justify-center gap-2.5 rounded-md border border-google-border bg-google px-3 font-medium text-on-google enabled:not-aria-disabled:hover:bg-google-hover disabled:opacity-50"
>
  {#if loading}<Spinner />Opening Google…{:else}<GoogleLogo />Continue with Google{/if}
</button>
