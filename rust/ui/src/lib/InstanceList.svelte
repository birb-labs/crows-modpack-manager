<script lang="ts">
  import { SvelteSet } from "svelte/reactivity";
  import type { Card, Group } from "./api";
  import { count, text, type Messages } from "./texts";
  import Tile from "./Tile.svelte";

  let {
    groups,
    messages,
    image,
    onopen,
  }: { groups: Group[]; messages: Messages; image: (id: string) => string; onopen: (card: Card) => void } = $props();

  const closed = new SvelteSet<string>();

  function toggle(key: string) {
    if (!closed.delete(key)) closed.add(key);
  }

  const size = (group: Group) =>
    group.instances.length + group.subgroups.reduce((sum, sub) => sum + sub.instances.length, 0);
</script>

{#snippet cards(list: Card[])}
  <div class="cards">
    {#each list as card (card.folder)}
      <button class="instance" aria-label={card.name} onclick={() => onopen(card)}>
        <Tile name={card.name} src={image(card.icon)} size={40} />
        <span class="words">
          <span class="title">{card.name}</span>
          <span class="muted small">
            {card.mods < 0 ? card.version : `${card.version}, ${count(messages, "modpacks.mod_count", card.mods)}`}
          </span>
        </span>
      </button>
    {/each}
  </div>
{/snippet}

{#snippet section(group: Group, key: string, title: string, sub: boolean)}
  <section class={{ sub }}>
    <button
      class="heading-toggle"
      aria-expanded={!closed.has(key)}
      style:color={/^#[0-9a-f]{6}$/i.test(group.color) ? group.color : null}
      onclick={() => toggle(key)}
    >
      <svg viewBox="0 0 24 24" class={["chevron", { open: !closed.has(key) }]} aria-hidden="true">
        <path d="m9 6 6 6-6 6" />
      </svg>
      <svg viewBox="0 0 24 24" class="folder" aria-hidden="true">
        <path d="M3 6h6l2 2h10v11H3z" />
      </svg>
      {title}&nbsp; {size(group)}
    </button>
    {#if !closed.has(key)}
      {#if group.instances.length}{@render cards(group.instances)}{/if}
      {#each group.subgroups as inner (inner.id)}
        {@render section(inner, `s:${inner.id}`, inner.name, true)}
      {/each}
    {/if}
  </section>
{/snippet}

<div class="list">
  {#if groups.every((group) => size(group) === 0 && !group.name)}
    <p class="muted">{text(messages, "modpacks.no_instances")}</p>
  {:else if groups.every((group) => !group.name)}
    {@render cards(groups.flatMap((group) => group.instances))}
  {:else}
    {#each groups as group (group.name)}
      {@render section(group, `g:${group.name}`, group.name || text(messages, "groups.none"), false)}
    {/each}
  {/if}
</div>
