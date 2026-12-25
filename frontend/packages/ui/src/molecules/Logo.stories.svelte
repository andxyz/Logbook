<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import Logo from './Logo.svelte';

  const { Story } = defineMeta({ title: 'Molecules/Logo', component: Logo });
</script>

<Story name="Default" asChild>
  <div style="display: flex; align-items: center; gap: 1rem"><Logo /> The logo of Logbook</div>
</Story>
