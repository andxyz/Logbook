<script lang="ts">
  import '../app.css';
  import { AppNav } from '@logbook/ui';
  import type { LayoutProps } from './$types';

  let { children }: LayoutProps = $props();
</script>

<div class="mx-auto max-w-2xl p-4">
  <AppNav current="admin" />

  <main class="space-y-4">
    {@render children()}
  </main>
</div>
