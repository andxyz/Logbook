<script lang="ts">
  import { page } from '$app/state';
  import { Heading, Text } from '@logbook/ui';
</script>

<svelte:head>
  <title>Error {page.status} | Logbook</title>
</svelte:head>

<main class="mx-auto max-w-2xl space-y-4 p-4">
  <Heading>Error {page.status}</Heading>
  <Text>{page.error?.message}</Text>
</main>
