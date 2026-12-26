# Servidor de contas

Português | [English](README.en-US.md) | [Español](README.es.md)

Cloudflare Worker com um banco D1 que guarda as contas do Crow's Modpack Manager. O plano gratuito
basta: a senha é derivada no computador de quem entra, então o servidor gasta pouca CPU.

## O que você precisa

- Uma conta na Cloudflare
- Node 22 e pnpm
- Um endereço https para o servidor (domínio próprio ou `workers.dev`)

## Instalação

Tudo dentro da pasta `server`.

1. Instale as dependências e entre na Cloudflare:

   ```sh
   pnpm install
   pnpm wrangler login
   ```

2. Crie o banco e copie o `database_id` impresso para o `wrangler.jsonc`:

   ```sh
   pnpm wrangler d1 create crows
   ```

3. No `wrangler.jsonc`, ajuste:

   - `SITE_ORIGIN`: o endereço exato do servidor, por exemplo `https://contas.exemplo.com`
   - `SERVER_NAME`: o nome que o servidor informa em `/api/info`
   - `routes`: o seu domínio, ou apague a linha para usar o endereço `workers.dev`

4. Crie as tabelas e publique:

   ```sh
   pnpm wrangler d1 migrations apply crows --remote
   pnpm wrangler deploy
   ```

5. Grave o `PEPPER`, um segredo que protege as senhas guardadas. Gere com `openssl rand -base64 32`,
   cole quando o comando pedir e **guarde uma cópia**: sem ele nenhuma senha volta a funcionar.

   ```sh
   pnpm wrangler secret put PEPPER
   ```

6. Crie o usuário Root. O comando imprime um link, válido por 24 horas, para definir a senha:

   ```sh
   pnpm exec node scripts/create-root.mjs --remote --origin https://contas.exemplo.com \
     --username seu_nome --email voce@exemplo.com
   ```

7. No programa, abra **Configurações > Servidor** (ou **Alterar** na tela de entrada) e informe o
   endereço.

## CurseForge (opcional)

Para o programa mostrar mods do CurseForge, peça uma chave em https://console.curseforge.com,
grave como segredo e publique de novo:

```sh
pnpm wrangler secret put CURSEFORGE_KEY
pnpm wrangler deploy
```

O servidor só repassa os pedidos de quem entrou com conta, com limite de 300 a cada 15 minutos,
e não guarda as respostas. Sem a chave, o programa usa só o Modrinth.

Os demais usuários são criados na página **Usuários** do programa, onde também dá para abrir o
cadastro a qualquer pessoa.

Se o Root perder a senha ou a verificação em duas etapas, rode o passo 6 de novo: ele remove a
verificação em duas etapas e as passkeys, encerra as sessões e gera um link novo.

## Atualização

Depois de baixar a versão nova do código, rode de novo, nesta ordem, para aplicar as mudanças no
banco antes de publicar:

```sh
pnpm install
pnpm wrangler d1 migrations apply crows --remote
pnpm wrangler deploy
```

## Desenvolvimento

Crie `.dev.vars` com:

```
PEPPER=qualquer-valor-local
CURSEFORGE_KEY=sua-chave-opcional
SITE_ORIGIN=http://localhost:8787
```

```sh
pnpm wrangler d1 migrations apply crows --local
pnpm dev
pnpm exec node scripts/create-root.mjs --username seu_nome --email voce@exemplo.com
pnpm test && pnpm typecheck
```
