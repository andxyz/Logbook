<script module lang="ts">
  export type LoginError = 'account_not_allowed' | 'login_failed';
</script>

<script lang="ts">
  import type { Snippet } from 'svelte';
  import Heading from '../atoms/Heading.svelte';
  import Key from '../atoms/Key.svelte';
  import Text from '../atoms/Text.svelte';
  import Alert from '../molecules/Alert.svelte';
  import GoogleSignInButton from '../molecules/GoogleSignInButton.svelte';
  import Logo from '../molecules/Logo.svelte';

  type Props = {
    workspaceDomain: string;
    error?: LoginError | null;
    ready?: boolean;
    loading?: boolean;
    onsignin?: () => void;
    extra?: Snippet;
  };
  let { workspaceDomain, error = null, ready = false, loading = false, onsignin, extra }: Props = $props();
  let button: GoogleSignInButton;

  $effect(() => {
    if (ready && matchMedia('(any-pointer: fine)').matches) button.focus();
  });
</script>

<div class="flex flex-col gap-8 text-center">
  <div class="flex justify-center"><Logo /></div>
  <Heading>Sign in to Logbook</Heading>
  {#if error}
    <div class="text-left">
      <Alert code="error={error}">
        {#if error === 'account_not_allowed'}
          This Google account cannot use Logbook. Use your @{workspaceDomain} account. If you did, ask an administrator.
        {:else}
          The sign-in did not work. Try again.
        {/if}
      </Alert>
    </div>
  {/if}
  <div class="flex flex-col gap-5">
    <GoogleSignInButton bind:this={button} disabled={!ready} {loading} onclick={onsignin} />
    {#if error !== 'account_not_allowed'}
      <Text size="sm" tone="muted">Use your @{workspaceDomain} account.</Text>
    {/if}
    {@render extra?.()}
  </div>
  <div class="hidden any-pointer-fine:block">
    <Text size="sm" tone="muted">Press <Key>Enter</Key> to continue</Text>
  </div>
</div>
