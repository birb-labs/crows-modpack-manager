import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/svelte";
import { afterEach, expect, test, vi } from "vitest";
import english from "../../../core/src/main/resources/com/birblabs/crows/core/messages_en_US.properties?raw";
import spanish from "../../../core/src/main/resources/com/birblabs/crows/core/messages_es.properties?raw";
import portuguese from "../../../core/src/main/resources/com/birblabs/crows/core/messages_pt_BR.properties?raw";
import App from "../src/App.svelte";
import type { Api, Card, Group, Item } from "../src/lib/api";
import InstanceList from "../src/lib/InstanceList.svelte";
import ModTable from "../src/lib/ModTable.svelte";

afterEach(cleanup);

function bundle(text: string): Record<string, string> {
  return Object.fromEntries(
    text
      .split(/\r?\n/)
      .filter((line) => line && !line.startsWith("#"))
      .map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]),
  );
}

const messages = bundle(portuguese);
const image = (id: string) => `img:${id}`;

const card: Card = { folder: "Sky", name: "Sky Block", version: "1.20.1 Forge", mods: 2, icon: "icon-sky" };

function group(name: string, instances: Card[], subgroups: Group[] = []): Group {
  return { name, color: "", icon: "", id: "", instances, subgroups };
}

const items: Item[] = [
  { key: "a.jar.disabled", name: "apple", fileName: "a.jar", version: "", enabled: false },
  { key: "b.jar", name: "Better", fileName: "b.jar", version: "2.0", enabled: true },
];

function api(over: Partial<Api> = {}): Api {
  return {
    bootstrap: async () => ({ language: "pt-BR", theme: "light", messages }),
    instances: async () => [group("", [card])],
    installed: async () => items,
    icons: async () => ({ "b.jar": "icon-b" }),
    painted: vi.fn(async () => {}),
    image,
    ...over,
  };
}

test.each([
  [portuguese, "1.20.1 Forge, 2 mods", "1.21, 1 mod"],
  [english, "1.20.1 Forge, 2 mods", "1.21, 1 mod"],
  [spanish, "1.20.1 Forge, 2 mods", "1.21, 1 mod"],
])("a card shows the name, version and mod count", (text, two, one) => {
  const other = { ...card, folder: "Other", name: "Other", version: "1.21", mods: 1 };
  const broken = { ...card, folder: "Broken", name: "Broken", version: "1.8", mods: -1 };

  render(InstanceList, { groups: [group("", [card, other, broken])], messages: bundle(text), image, onopen: () => {} });

  expect(screen.getByRole("button", { name: "Sky Block" }).textContent).toContain(two);
  expect(screen.getByRole("button", { name: "Other" }).textContent).toContain(one);
  expect(screen.getByRole("button", { name: "Broken" }).textContent?.trim()).toMatch(/1\.8$/);
});

test("groups are sections that close, and the ungrouped say so", async () => {
  const inner = { ...group("Forge", [{ ...card, folder: "In", name: "Inner" }]), id: "s1" };
  const groups = [group("Modded", [card], [inner]), group("", [{ ...card, folder: "Loose", name: "Loose" }])];

  render(InstanceList, { groups, messages, image, onopen: () => {} });

  const header = screen.getByRole("button", { name: /^Modded\s+2$/ });
  expect(screen.getByRole("button", { name: /^Sem grupo\s+1$/ })).toBeTruthy();
  expect(screen.getByRole("button", { name: "Inner" })).toBeTruthy();

  await fireEvent.click(header);

  expect(screen.queryByRole("button", { name: "Sky Block" })).toBeNull();
  expect(screen.queryByRole("button", { name: "Inner" })).toBeNull();
  expect(screen.getByRole("button", { name: "Loose" })).toBeTruthy();
});

test("no instance at all is said in words", () => {
  render(InstanceList, { groups: [], messages, image, onopen: () => {} });

  expect(screen.getByText("Nenhuma instância do Prism encontrada.")).toBeTruthy();
});

test("the table shows name, version and whether each mod is on", () => {
  render(ModTable, { items, icons: {}, messages, image });

  const rows = screen.getAllByRole<HTMLTableRowElement>("row").slice(1);
  const cells = rows.map((row) => [...row.cells].map((cell) => cell.textContent?.trim()).filter(Boolean));
  expect(cells).toEqual([["A", "apple"], ["B", "Better", "2.0"]]);
  expect(screen.getAllByRole("switch").map((mark) => mark.getAttribute("aria-checked"))).toEqual(["false", "true"]);
  expect(rows[0].classList.contains("off")).toBe(true);
});

test("a mod without a picture, or whose picture fails, shows its initial", async () => {
  const view = render(ModTable, { items, icons: { "b.jar": "icon-b" }, messages, image });

  const picture = view.container.querySelector("img")!;
  expect(picture.getAttribute("src")).toBe("img:icon-b");
  expect(view.container.querySelectorAll(".avatar")).toHaveLength(1);

  await fireEvent.error(picture);

  expect([...view.container.querySelectorAll(".avatar")].map((mark) => mark.textContent)).toEqual(["A", "B"]);
});

test("the window says it is painted only once the list is on screen", async () => {
  let listed!: (groups: Group[]) => void;
  let seen = "";
  const painted = vi.fn(async () => {
    seen = document.body.textContent ?? "";
  });

  render(App, { api: api({ instances: () => new Promise((resolve) => (listed = resolve)), painted }) });
  await waitFor(() => expect(screen.getByText("Carregando...")).toBeTruthy());
  await new Promise((resolve) => setTimeout(resolve, 200));
  expect(painted).not.toHaveBeenCalled();

  listed([group("", [card])]);

  await waitFor(() => expect(painted).toHaveBeenCalledTimes(1));
  expect(seen).toContain("Sky Block");
  expect(document.documentElement.dataset.theme).toBe("light");
});

test("a list that cannot be read still lets the game start", async () => {
  const painted = vi.fn(async () => {});

  render(App, { api: api({ instances: () => Promise.reject("disk gone"), painted }) });

  await waitFor(() => expect(painted).toHaveBeenCalledTimes(1));
  expect(screen.getByRole("alert").textContent).toContain("disk gone");
});

test("opening an instance shows its mods, then their pictures, and goes back", async () => {
  const view = render(App, { api: api() });

  await fireEvent.click(await screen.findByRole("button", { name: "Sky Block" }));

  await waitFor(() => expect(view.container.querySelector('img[src="img:icon-b"]')).toBeTruthy());
  expect(screen.getByText("Better")).toBeTruthy();

  await fireEvent.click(screen.getByRole("button", { name: "Voltar" }));

  expect(screen.queryByText("Better")).toBeNull();
  expect(screen.getByRole("button", { name: "Sky Block" })).toBeTruthy();
});

test("pictures of an instance left behind are not put on the next one", async () => {
  let late!: (icons: Record<string, string>) => void;
  const other = { ...card, folder: "Other", name: "Other" };
  const view = render(App, {
    api: api({
      instances: async () => [group("", [card, other])],
      icons: (folder) => (folder === "Sky" ? new Promise((resolve) => (late = resolve)) : Promise.resolve({})),
    }),
  });

  await fireEvent.click(await screen.findByRole("button", { name: "Sky Block" }));
  await screen.findByText("Better");
  await fireEvent.click(screen.getByRole("button", { name: "Voltar" }));
  await fireEvent.click(screen.getByRole("button", { name: "Other" }));
  await screen.findByText("Better");
  late({ "b.jar": "icon-of-sky" });
  await new Promise((resolve) => setTimeout(resolve, 20));

  expect(view.container.querySelector('img[src="img:icon-of-sky"]')).toBeNull();
});
