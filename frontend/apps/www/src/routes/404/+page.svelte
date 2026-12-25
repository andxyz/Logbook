<script lang="ts">
  import { resolve } from '$app/paths';
  import { Heading, Link, Text } from '@logbook/ui';
</script>

<svelte:head>
  <title>Page not found | Logbook</title>
</svelte:head>

<Heading>Page not found</Heading>
<Text><Link href={resolve('/')}>Go to the start page</Link></Text>
