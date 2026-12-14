<script lang="ts">
  import '@logbook/ui/tokens.css';
  import { AppNav } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
</script>

<AppNav current="admin" />

<main>
  {@render children()}
</main>
