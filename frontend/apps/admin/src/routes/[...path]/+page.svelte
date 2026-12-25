<script lang="ts">
  import { page } from '$app/state';
  import { Heading, Text } from '@logbook/ui';
</script>

<svelte:head>
  <title>Logbook admin</title>
</svelte:head>

<Heading>Logbook admin</Heading>
<Text>Path: <code>{page.url.pathname}</code></Text>
<Text>The admin app has no pages yet.</Text>
