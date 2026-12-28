<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import Icon from './Icon.svelte';

  const { Story } = defineMeta({ title: 'Atoms/Icon', component: Icon });
</script>

{#snippet template({ name }: { name: 'alert' | 'info' })}
  <p style="display: flex; gap: 0.5rem"><Icon {name} /> {name}</p>
{/snippet}

<Story name="Alert" args={{ name: 'alert' }} {template} />
<Story name="Info" args={{ name: 'info' }} {template} />
