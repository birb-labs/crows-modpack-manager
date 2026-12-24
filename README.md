# Crow's Modpack Manager

Português | [English](README.en-US.md) | [Español](README.es.md)

Programa da Birb Labs que roda como comando de pré-inicialização de uma instância do
[Prism Launcher](https://prismlauncher.org) para criar, gerenciar e compartilhar modpacks. O
Minecraft nunca é aberto: fechar ou encerrar o programa interrompe a inicialização.

**Estado:** versões alfa. Por enquanto há a base: atualização automática, canais, temas e idiomas.
Criação de modpacks, contas e servidores chegam nas próximas fases.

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
O canal padrão é o Estável: para receber as próximas alfas, troque o canal para Alfa.

## Onde ficam os dados

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

Com o Prism instalado por Flatpak no Linux, a pasta é
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

O registro fica em `logs/crows.log`. A variável `CROWS_HOME` troca a pasta.

## Como compilar

Precisa de um JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

Os arquivos de distribuição ficam em `build/dist`.

## Licença

[MIT](LICENSE)
