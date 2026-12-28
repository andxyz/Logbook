<script lang="ts">
  import '../app.css';
  import { AppNav } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
</script>

<AppNav current="www" />

<main class="mx-auto max-w-2xl space-y-4 p-4">
  {@render children()}
</main>
