<script lang="ts">
  import { AppNav } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
</script>

<AppNav current="app" />

<main>
  {@render children()}
</main>
