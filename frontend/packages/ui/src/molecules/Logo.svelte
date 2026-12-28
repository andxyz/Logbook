<script lang="ts">
  const sizes = {
    sm: 'size-8 rounded-md',
    lg: 'size-16 rounded-lg',
  };

  let { size = 'lg' }: { size?: keyof typeof sizes } = $props();
</script>

<div class={['shrink-0 border border-border bg-surface-raised', sizes[size]]}></div>
