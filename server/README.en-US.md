# Account server

[Português](README.md) | English | [Español](README.es.md)

A Cloudflare Worker with a D1 database that holds the Crow's Modpack Manager accounts. The free plan
is enough: the password is derived on the computer of the person signing in, so the server uses
little CPU.

## What you need

- A Cloudflare account
- Node 22 and pnpm
- An https address for the server (your own domain or `workers.dev`)

## Setup

Everything runs inside the `server` folder.

1. Install the dependencies and sign in to Cloudflare:

   ```sh
   pnpm install
   pnpm wrangler login
   ```

2. Create the database and copy the printed `database_id` into `wrangler.jsonc`:

   ```sh
   pnpm wrangler d1 create crows
   ```

3. In `wrangler.jsonc`, adjust:

   - `SITE_ORIGIN`: the exact address of the server, for example `https://accounts.example.com`
   - `SERVER_NAME`: the name the server reports on `/api/info`
   - `routes`: your domain, or delete the line to use the `workers.dev` address

4. Create the tables and publish:

   ```sh
   pnpm wrangler d1 migrations apply crows --remote
   pnpm wrangler deploy
   ```

5. Store `PEPPER`, a secret that protects the saved passwords. Generate it with
   `openssl rand -base64 32`, paste it when asked and **keep a copy**: without it no password works
   again.

   ```sh
   pnpm wrangler secret put PEPPER
   ```

6. Create the Root user. The command prints a link, valid for 24 hours, to set the password:

   ```sh
   pnpm exec node scripts/create-root.mjs --remote --origin https://accounts.example.com \
     --username your_name --email you@example.com
   ```

7. In the program, open **Settings > Server** (or **Change** on the entry screen) and type the
   address.

## CurseForge (optional)

For the program to show CurseForge mods, ask for a key at https://console.curseforge.com, store it
as a secret and publish again:

```sh
pnpm wrangler secret put CURSEFORGE_KEY
pnpm wrangler deploy
```

The server only relays requests of signed-in users, at most 300 every 15 minutes, and keeps none of
the answers. Without the key, the program uses only Modrinth.

The other users are created on the **Users** page of the program, where registration can also be
opened to anyone.

If Root loses the password or the two-step verification, run step 6 again: it removes the two-step
verification and the passkeys, ends the sessions and creates a new link.

## Updating

After getting the new code, run these again, in this order, so the database changes are applied
before publishing:

```sh
pnpm install
pnpm wrangler d1 migrations apply crows --remote
pnpm wrangler deploy
```

## Development

Create `.dev.vars` with:

```
PEPPER=any-local-value
CURSEFORGE_KEY=your-key-optional
SITE_ORIGIN=http://localhost:8787
```

```sh
pnpm wrangler d1 migrations apply crows --local
pnpm dev
pnpm exec node scripts/create-root.mjs --username your_name --email you@example.com
pnpm test && pnpm typecheck
```
