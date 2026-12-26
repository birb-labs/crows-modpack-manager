# Servidor de cuentas

[Português](README.md) | [English](README.en-US.md) | Español

Cloudflare Worker con una base D1 que guarda las cuentas de Crow's Modpack Manager. El plan gratuito
basta: la contraseña se deriva en el equipo de quien inicia sesión, así que el servidor usa poca CPU.

## Qué necesita

- Una cuenta de Cloudflare
- Node 22 y pnpm
- Una dirección https para el servidor (dominio propio o `workers.dev`)

## Instalación

Todo dentro de la carpeta `server`.

1. Instale las dependencias e inicie sesión en Cloudflare:

   ```sh
   pnpm install
   pnpm wrangler login
   ```

2. Cree la base y copie el `database_id` impreso en `wrangler.jsonc`:

   ```sh
   pnpm wrangler d1 create crows
   ```

3. En `wrangler.jsonc`, ajuste:

   - `SITE_ORIGIN`: la dirección exacta del servidor, por ejemplo `https://cuentas.ejemplo.com`
   - `SERVER_NAME`: el nombre que el servidor informa en `/api/info`
   - `routes`: su dominio, o borre la línea para usar la dirección `workers.dev`

4. Cree las tablas y publique:

   ```sh
   pnpm wrangler d1 migrations apply crows --remote
   pnpm wrangler deploy
   ```

5. Guarde `PEPPER`, un secreto que protege las contraseñas almacenadas. Genérelo con
   `openssl rand -base64 32`, péguelo cuando se pida y **conserve una copia**: sin él ninguna
   contraseña vuelve a funcionar.

   ```sh
   pnpm wrangler secret put PEPPER
   ```

6. Cree el usuario Root. El comando imprime un enlace, válido por 24 horas, para definir la
   contraseña:

   ```sh
   pnpm exec node scripts/create-root.mjs --remote --origin https://cuentas.ejemplo.com \
     --username su_nombre --email usted@ejemplo.com
   ```

7. En el programa, abra **Configuración > Servidor** (o **Cambiar** en la pantalla de entrada) y
   escriba la dirección.

## CurseForge (opcional)

Para que el programa muestre mods de CurseForge, pida una clave en https://console.curseforge.com,
guárdela como secreto y publique de nuevo:

```sh
pnpm wrangler secret put CURSEFORGE_KEY
pnpm wrangler deploy
```

El servidor solo reenvía los pedidos de quien inició sesión, con un límite de 300 cada 15 minutos,
y no guarda las respuestas. Sin la clave, el programa usa solo Modrinth.

Los demás usuarios se crean en la página **Usuarios** del programa, donde también se puede abrir el
registro a cualquier persona.

Si Root pierde la contraseña o la verificación en dos pasos, repita el paso 6: quita la verificación
en dos pasos y las passkeys, cierra las sesiones y genera un enlace nuevo.

## Actualización

Después de descargar la versión nueva del código, ejecute de nuevo, en este orden, para aplicar los
cambios de la base de datos antes de publicar:

```sh
pnpm install
pnpm wrangler d1 migrations apply crows --remote
pnpm wrangler deploy
```

## Desarrollo

Cree `.dev.vars` con:

```
PEPPER=cualquier-valor-local
CURSEFORGE_KEY=su-clave-opcional
SITE_ORIGIN=http://localhost:8787
```

```sh
pnpm wrangler d1 migrations apply crows --local
pnpm dev
pnpm exec node scripts/create-root.mjs --username su_nombre --email usted@ejemplo.com
pnpm test && pnpm typecheck
```
