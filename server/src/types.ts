export interface Env {
  DB: D1Database;
  ASSETS: Fetcher;
  SITE_ORIGIN: string;
  SERVER_NAME: string;
  PEPPER: string;
  CURSEFORGE_KEY?: string;
}

export type Role = 'root' | 'admin' | 'editor' | 'member';

export type AppEnv = {
  Bindings: Env;
  Variables: { userId: string; sessionId: string };
};
