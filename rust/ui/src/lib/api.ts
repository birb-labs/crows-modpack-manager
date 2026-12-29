import { convertFileSrc, invoke } from "@tauri-apps/api/core";

export type Card = { folder: string; name: string; version: string; mods: number; icon: string };
export type Group = { name: string; color: string; icon: string; id: string; instances: Card[]; subgroups: Group[] };
export type Item = { key: string; name: string; fileName: string; version: string; enabled: boolean };
export type Boot = { language: string; theme: "dark" | "light"; messages: Record<string, string> };

export interface Api {
  bootstrap(): Promise<Boot>;
  instances(): Promise<Group[]>;
  installed(folder: string): Promise<Item[]>;
  /** Picture ids by item key. */
  icons(folder: string): Promise<Record<string, string>>;
  painted(): Promise<void>;
  image(id: string): string;
}

export const native: Api = {
  bootstrap: () => invoke("bootstrap"),
  instances: () => invoke("instances"),
  installed: (folder) => invoke("installed", { folder }),
  icons: (folder) => invoke("icons", { folder }),
  painted: () => invoke("painted"),
  image: (id) => convertFileSrc(id, "crows-img"),
};
