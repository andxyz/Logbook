<script lang="ts">
  import { page } from '$app/state';
</script>

<svelte:head>
  <title>Error {page.status} | Logbook</title>
</svelte:head>

<h1 class="text-2xl font-semibold">Error {page.status}</h1>
<p>{page.error?.message}</p>
