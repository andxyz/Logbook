<script lang="ts">
  import { page } from '$app/state';
</script>

<svelte:head>
  <title>Error {page.status} | Logbook</title>
</svelte:head>

<main class="mx-auto max-w-2xl space-y-4 p-4">
  <h1 class="text-2xl font-semibold">Error {page.status}</h1>
  <p>{page.error?.message}</p>
</main>
