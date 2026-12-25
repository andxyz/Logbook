<script lang="ts">
  import GoogleLogo from '../atoms/GoogleLogo.svelte';

  let { disabled = false, onclick }: { disabled?: boolean; onclick?: () => void } = $props();
  let button: HTMLButtonElement;

  export function focus() {
    button.focus();
  }
</script>

<button
  bind:this={button}
  type="button"
  {disabled}
  onclick={() => onclick?.()}
  class="flex min-h-12 w-full items-center justify-center gap-2.5 rounded-md border border-google-border bg-google px-3 font-medium text-on-google enabled:hover:bg-google-hover disabled:opacity-50"
>
  <GoogleLogo />Continue with Google
</button>
