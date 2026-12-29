<script lang="ts">
  import { onMount, tick } from "svelte";
  import type { Api, Boot, Card, Group, Item } from "./lib/api";
  import InstanceList from "./lib/InstanceList.svelte";
  import ModTable from "./lib/ModTable.svelte";
  import { text } from "./lib/texts";
  import Tile from "./lib/Tile.svelte";

  let { api }: { api: Api } = $props();

  let boot = $state.raw<Boot>();
  let groups = $state.raw<Group[]>();
  let open = $state.raw<Card>();
  let items = $state.raw<Item[]>();
  let icons = $state.raw<Record<string, string>>({});
  let failure = $state("");
  let asked = 0;

  // A window that is covered may get no frames, so the wait also ends on a timer.
  const frame = () =>
    new Promise<void>((done) => {
      requestAnimationFrame(() => setTimeout(done));
      setTimeout(done, 100);
    });

  onMount(async () => {
    boot = await api.bootstrap();
    document.documentElement.lang = boot.language;
    document.documentElement.dataset.theme = boot.theme;
    try {
      groups = await api.instances();
    } catch (error) {
      failure = String(error);
      groups = [];
    }
    await tick();
    await frame();
    await api.painted();
  });

  async function show(card: Card) {
    const request = ++asked;
    open = card;
    items = undefined;
    icons = {};
    failure = "";
    try {
      const listed = await api.installed(card.folder);
      if (request !== asked) return;
      items = listed;
      const found = await api.icons(card.folder);
      if (request === asked) icons = found;
    } catch (error) {
      if (request === asked) failure = String(error);
    }
  }

  function back() {
    asked++;
    open = undefined;
    failure = "";
  }
</script>

{#if boot}
  <main>
    <header>
      {#if open}
        <button class="ghost" onclick={back}>{text(boot.messages, "modpacks.back")}</button>
        <Tile name={open.name} src={api.image(open.icon)} size={40} />
        <div class="words">
          <h1>{open.name}</h1>
          <span class="muted small">{open.version}</span>
        </div>
      {:else}
        <h1>{text(boot.messages, "nav.modpacks")}</h1>
      {/if}
    </header>

    {#if failure}<p class="failure" role="alert">{failure}</p>{/if}

    <div hidden={!!open}>
      {#if groups}
        <InstanceList {groups} messages={boot.messages} image={api.image} onopen={show} />
      {:else}
        <p class="muted">{text(boot.messages, "modpacks.loading")}</p>
      {/if}
    </div>

    {#if open}
      {#if items}
        <ModTable {items} {icons} messages={boot.messages} image={api.image} />
      {:else if !failure}
        <p class="muted">{text(boot.messages, "modpacks.loading")}</p>
      {/if}
    {/if}
  </main>
{/if}
