# Crow's Modpack Manager

Português | [English](README.en-US.md) | [Español](README.es.md)

Programa da Birb Labs que roda como comando de pré-inicialização de uma instância do
[Prism Launcher](https://prismlauncher.org) para criar, gerenciar e compartilhar modpacks. O
Minecraft nunca é aberto: fechar ou encerrar o programa interrompe a inicialização.

**Estado:** versões alfa. Já há a base (atualização automática, canais, temas e idiomas) e as
contas (login, perfil, amigos e administração de usuários). Criação de modpacks e servidores chegam
nas próximas fases.

## Requisitos

- Linux ou Windows
- Prism Launcher com uma conta Microsoft adicionada
- Internet na primeira abertura

## Instalação

1. Baixe `Crows-Modpack-Manager.zip` na [página de releases](https://github.com/birb-labs/crows-modpack-manager/releases).
2. No Prism, clique em **Add Instance** (Adicionar instância), depois em **Import** (Importar) e escolha o arquivo.
3. No campo **Name** (Nome), escreva `Crow's Modpack Manager`. O Prism sugere o nome do arquivo.
4. Inicie a instância. Na primeira vez, o Prism baixa o Java e os arquivos do Minecraft e o programa baixa a versão mais recente.

Se o Prism avisar que a inicialização falhou depois que você fechar o programa, é o esperado:
é assim que o jogo é impedido de abrir.

## Contas

Na primeira abertura dá para **entrar** ou **continuar como convidado**. O convidado usa o Início e
as Configurações; perfil, amigos e usuários exigem uma conta.

O login acontece no navegador: a senha, o código de duas etapas e a passkey nunca passam pelo
programa. Depois do primeiro login o programa continua abrindo sem internet.

No servidor da Birb Labs as contas são criadas por um administrador, que manda um link de convite.
A senha precisa ter de 8 a 128 caracteres e é transformada no seu computador antes de ser enviada.

| Cargo | Pode |
| --- | --- |
| Root | tudo; é único e não pode ser apagado |
| Admin | criar e administrar usuários |
| Editor | usar a própria conta; nas próximas fases, editar modpacks liberados |
| Membro | usar a própria conta e os próprios modpacks |

No **Perfil** dá para escolher quem vê cada informação (todos, amigos ou só você), trocar o nome de
usuário, o e-mail e a senha, ativar a verificação em duas etapas, cadastrar passkeys, encerrar
sessões e apagar a conta. Para outras pessoas, o nome de usuário e o cargo são sempre visíveis; o
e-mail só é visto pelos administradores.

Esqueceu a senha ou perdeu o aplicativo de códigos e os códigos de recuperação? Peça a um
administrador um link novo.

### Servidor próprio

Em **Configurações > Servidor** dá para apontar o programa para outro servidor. Veja como hospedar o
seu em [server/README.md](server/README.md).

## Canais e atualização

| Canal | Recebe |
| --- | --- |
| Estável | só versões estáveis |
| Beta | betas e estáveis |
| Alfa | alfas, betas e estáveis |

Em **Configurações** dá para trocar o canal, desligar a atualização automática e desligar as
notificações. Uma versão baixada vale na próxima abertura, e se ela não abrir o programa volta para a
anterior. Os pacotes são assinados e conferidos antes de rodar.

Enquanto não houver versão estável, a primeira instalação usa a beta ou a alfa mais recente.
Sem uma escolha sua, o canal é o da versão instalada: quem está numa alfa continua recebendo alfas.

## Onde ficam os dados

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

Com o Prism instalado por Flatpak no Linux, a pasta é
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

O registro fica em `logs/crows.log`. A variável `CROWS_HOME` troca a pasta.

A conta fica em `account.json` (com o token de acesso, legível só pelo seu usuário no Linux) e
`account.properties`. Sair da conta apaga o token.

## Como compilar

Precisa de um JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

O servidor fica em `server`: `pnpm install && pnpm test`.

Os arquivos de distribuição ficam em `build/dist`.

## Licença

[MIT](LICENSE)
