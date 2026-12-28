<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import Key from './Key.svelte';

  const { Story } = defineMeta({ title: 'Atoms/Key', component: Key });
</script>

<Story name="Default">Enter</Story>
