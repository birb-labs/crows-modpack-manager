<script lang="ts">
  let { name, src, size }: { name: string; src?: string; size: number } = $props();
  let failed = $state<string>();
</script>

{#if src && src !== failed}
  <img {src} alt="" width={size} height={size} loading="lazy" onerror={() => (failed = src)} />
{:else}
  <span class="avatar" aria-hidden="true" style:width="{size}px" style:height="{size}px">
    {(name.match(/[\p{L}\p{N}]/u)?.[0] ?? "?").toUpperCase()}
  </span>
{/if}
