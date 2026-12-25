<script lang="ts">
  import { resolve } from '$app/paths';
</script>

<svelte:head>
  <title>Page not found | Logbook</title>
</svelte:head>

<h1 class="text-2xl font-semibold">Page not found</h1>
<p><a class="text-accent underline" href={resolve('/')}>Go to the start page</a></p>
