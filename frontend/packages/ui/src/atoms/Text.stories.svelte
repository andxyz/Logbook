<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import Text from './Text.svelte';

  const { Story } = defineMeta({ title: 'Atoms/Text', component: Text });
</script>

<Story name="Default">Checking the session.</Story>
<Story name="Muted" args={{ tone: 'muted' }}>Checking the session.</Story>
<Story name="Small" args={{ size: 'sm' }}>Use your @example.com account.</Story>
<Story name="Small, muted" args={{ size: 'sm', tone: 'muted' }}>Use your @example.com account.</Story>
<Story name="Long text">
  This Google account cannot use Logbook. Use your @example.com account. If you did, ask an administrator. The path was
  /pilot/lb_0123456789abcdefghijklmnopqrstuvwxyz0123456789.
</Story>
