<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import AppNav from './AppNav.svelte';

  const { Story } = defineMeta({
    title: 'Molecules/AppNav',
    component: AppNav,
    args: { wwwOrigin: 'https://www.logbook.example' },
  });
</script>

<Story name="Public site" args={{ current: 'www' }} />
<Story name="Customer app" args={{ current: 'app' }} />
<Story name="Admin app" args={{ current: 'admin' }} />
