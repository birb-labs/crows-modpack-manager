<script lang="ts">
  import type { Item } from "./api";
  import { text, type Messages } from "./texts";
  import Tile from "./Tile.svelte";

  let {
    items,
    icons,
    messages,
    image,
  }: { items: Item[]; icons: Record<string, string>; messages: Messages; image: (id: string) => string } = $props();
</script>

{#if !items.length}
  <p class="muted">{text(messages, "modpacks.empty")}</p>
{:else}
  <table>
    <thead>
      <tr>
        <th class="picture"></th>
        <th>{text(messages, "column.name")}</th>
        <th class="version">{text(messages, "column.version")}</th>
        <th class="enabled"></th>
      </tr>
    </thead>
    <tbody>
      {#each items as item (item.key)}
        <tr class={{ off: !item.enabled }}>
          <td class="picture"><Tile name={item.name} src={icons[item.key] && image(icons[item.key])} size={30} /></td>
          <td title={item.fileName}>{item.name}</td>
          <td class="version">{item.version}</td>
          <td class="enabled">
            <span
              class="switch"
              role="switch"
              aria-checked={item.enabled}
              aria-disabled="true"
              aria-label={text(messages, "column.enabled")}
            ></span>
          </td>
        </tr>
      {/each}
    </tbody>
  </table>
{/if}
