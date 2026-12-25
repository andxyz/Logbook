<script lang="ts">
  import { page } from '$app/state';
  import { Heading, Text } from '@logbook/ui';
</script>

<svelte:head>
  <title>Error {page.status} | Logbook</title>
</svelte:head>

<Heading>Error {page.status}</Heading>
<Text>{page.error?.message}</Text>
