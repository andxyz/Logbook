<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import Logo from './Logo.svelte';

  const { Story } = defineMeta({ title: 'Molecules/Logo', component: Logo });
</script>

{#snippet template({ size }: { size?: 'sm' | 'lg' })}
  <div style="display: flex; align-items: center; gap: 1rem"><Logo {size} /> The logo of Logbook</div>
{/snippet}

<Story name="Default" {template} />
<Story name="Small" args={{ size: 'sm' }} {template} />
