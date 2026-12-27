# Crow's Modpack Manager

Português | [English](README.en-US.md) | [Español](README.es.md)

Programa da Birb Labs que roda como comando de pré-inicialização de uma instância do
[Prism Launcher](https://prismlauncher.org) para criar, gerenciar e compartilhar modpacks. O
Minecraft nunca é aberto: fechar ou encerrar o programa interrompe a inicialização.

**Estado:** versões alfa. Já há a base (atualização automática, canais, temas e idiomas), as
contas (login, perfil, amigos e administração de usuários) e a montagem de modpacks com o Modrinth e o
CurseForge, com pastas, tags e coleções. Compartilhamento e servidores chegam nas próximas fases.

## Requisitos

- Linux ou Windows
- Prism Launcher com uma conta Microsoft adicionada
- Java 21 na instância do programa (o Prism baixa sozinho)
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

O **Perfil** mostra a sua página como os outros a veem, com a foto, o nome e o local no topo e os
cartões Sobre, Identidade e Contato. Clique na foto para trocá-la; o lápis abre a edição.

- **Bio:** aceita Markdown, HTML com estilo inline, emojis e imagens de endereços https, até 4000
  caracteres, com prévia ao lado. Scripts e outros conteúdos ativos são removidos. As imagens são
  baixadas do endereço de origem por quem abre o perfil.
- **Pronomes e gênero:** há sugestões, mostradas no idioma de quem vê, e dá para escrever o seu. O
  gênero inclui xenogêneros.
- **Local e telefone:** país com bandeira, estado em lista e telefone com o código e a máscara do país.

Na edição também dá para escolher quem vê cada informação (todos, amigos ou só você), trocar o nome de usuário, o e-mail e a senha,
ativar a verificação em duas etapas, cadastrar passkeys, encerrar sessões e apagar a conta. Para outras
pessoas, o nome de usuário e o cargo são sempre visíveis; o
e-mail só é visto pelos administradores.

Em **Usuários > Cadastro**, Root e Admin podem exigir a verificação em duas etapas de todas as
contas. Quem ainda não tem um código nem uma passkey fica só com o Início e as Configurações até
configurar.

Esqueceu a senha ou perdeu o aplicativo de códigos e os códigos de recuperação? Peça a um
administrador um link novo.

### Servidor próprio

Em **Configurações > Servidor** dá para apontar o programa para outro servidor. Veja como hospedar o
seu em [server/README.md](server/README.md).

## Modpacks

A aba **Modpacks** aparece para quem entrou com uma conta. Ela trabalha direto nas instâncias do seu
Prism: o que você fizer aqui aparece lá, e vice-versa. A instância do próprio programa não entra na
lista.

- **Instalados:** mods, texturas e shaders da instância, numa tabela que dá para ordenar, filtrar e
  com colunas que dá para mostrar ou esconder. Dá para ligar, desligar, remover, travar e trocar de
  versão. Ao remover um mod de que outro depende, o programa avisa antes. Os loaders aparecem pelo
  logo e os autores pela foto, com o nome ao passar o mouse; em **Configurações > Fotos dos autores**
  você escolhe qual site vale quando as fotos são diferentes. O painel lateral pode ser
  redimensionado.
- **Ações em lote:** marque as caixas dos itens e das pastas para atualizar, adicionar ou remover
  tag, mover, ligar, desligar ou excluir vários de uma vez.
- **Detalhes e avisos:** clicar num item mostra as dependências presentes e ausentes, quem depende
  dele e as incompatibilidades declaradas. Um ícone de aviso marca dependência ausente ou biblioteca
  que nenhum mod usa.
- **Buscar:** pesquisa no Modrinth e no CurseForge ao mesmo tempo. Os filtros começam com a versão
  do Minecraft e o loader da instância e podem ser mudados: até 4 versões, vários loaders, categorias
  e ambiente (cliente, servidor ou os dois). O painel pode ser recolhido; cada site tem o seu quadro,
  que dá para desligar, e uma categoria filtra só o site dela. Com várias versões ou loaders basta
  um; com várias categorias o mod precisa ter todas. O CurseForge não informa o ambiente, então com
  esse filtro ficam só os mods que o Modrinth confirma. A lista pode ser ordenada por relevância,
  downloads no Modrinth, no CurseForge ou somados, seguidores, atualização ou criação. Um mod que
  existe nos dois sites aparece uma vez, e a página dele permite trocar de site. O resultado vem em
  páginas de 20, 50 ou 100, com botões para a primeira, a anterior, a próxima e a última, um campo
  para digitar a página e as páginas vizinhas carregadas antes. O que já está instalado aparece
  apagado, mesmo que tenha vindo do outro site (reconhecido então pelo nome). Marque vários
  resultados para instalar todos juntos. Antes de baixar, o programa mostra tudo o que vai
  instalar, incluindo as
  dependências obrigatórias, cada uma buscada como mod, textura ou shader, conforme o caso. Dá para
  instalar um mod feito para outro loader, com um aviso; ele só funciona no jogo com uma camada de
  compatibilidade, como o Sinytra Connector.
- **Atualizações:** **Verificar atualizações** e depois **Atualizar**. Mods travados ficam de fora, no
  programa e no Prism.
- **Desfazer:** reverte a última alteração.
- **Histórico:** cada instância guarda as suas versões, registradas antes e depois de cada alteração,
  inclusive as feitas fora do programa. Veja o que mudou em cada uma, dê nome a uma versão, copie o
  changelog e volte a qualquer ponto, com uma prévia do que será instalado, removido ou substituído.
  Entram os mods, texturas e shaders, a pasta `config`, `options.txt`, `servers.dat` e as pastas da
  lista; mundos ficam de fora. Só são guardados por inteiro os arquivos que nenhum site tem, de até
  64 MB; o que não puder voltar fica como está. O histórico fica em `crows-history`, dentro da
  instância.
- **Configurações:** o botão ao lado do histórico abre os arquivos da pasta `config` e o
  `options.txt` num editor de texto. Cada salvamento entra no **Desfazer** e no histórico. O programa
  confere a sintaxe de JSON e TOML e avisa quando o arquivo mudou fora dele antes de substituir. O que
  ainda não foi salvo continua lá enquanto o programa estiver aberto.
- **Verificação:** o botão de pulso no topo da instância mostra, sem abrir o jogo, o que impediria ele
  de iniciar ou de rodar bem: mods faltando, desativados, incompatíveis, repetidos, quebrados ou feitos
  para outro loader, versão do Minecraft, do loader ou do Java, argumentos que o Java recusa, memória,
  arquivos alterados desde o download, configurações com erro de sintaxe, teclas com mais de uma ação e
  licenças reservadas. Os itens vêm separados em problemas, avisos e notas, com botões para mostrar,
  desativar, ativar, procurar o mod que falta ou abrir o arquivo. A análise se baseia no que os próprios
  arquivos declaram e não substitui um teste no jogo.
- **Última falha:** a mesma tela lê o relatório de crash, o erro do Java (`hs_err`) ou o `latest.log`
  mais recente e diz o que aconteceu: falta de memória, Java errado, dependência não atendida, mod que
  não carregou, falha de mixin, queda no driver de vídeo ou na biblioteca de um mod, e quais mods
  aparecem na pilha do erro. Quando não dá para apontar um culpado, mostra o erro sem acusar nenhum
  mod. Dá para copiar o trecho, abrir o arquivo, mostrar ou desativar o mod. Nada é enviado.
- **Notas:** na aba de detalhes de um item dá para anotar até 2000 caracteres, por exemplo o motivo de
  ele estar no modpack. A lista marca quem tem nota. A nota vale por instância e voltar no histórico
  não a altera.
- **Organização:** **Agrupar por** separa a lista por pasta, criador, categoria do site, tag ou nome
  (um mod e os seus complementos). Os grupos aparecem como uma árvore, com linhas ligando cada um ao
  que há dentro dele. As pastas aceitam subpastas, arrastar e soltar, e valem por
  instância; elas só organizam a lista, nenhum arquivo muda de lugar. O grupo inteiro pode ser ligado
  ou desligado de uma vez.
- **Pastas:** em **Configurações da pasta** dá para trocar o nome, o ícone e a cor, ou torná-la
  dinâmica, para reunir sozinha os mods de certas categorias ou etiquetas (qualquer uma ou todas). Uma
  pasta dinâmica não recebe itens arrastados, mas o menu de mover continua valendo. Os ícones são
  desenhos de linha, separados por categoria e com nome; uma imagem sua também serve e fica guardada
  para usar de novo.
- **Cores:** pastas e grupos usam um seletor com harmonias (monocromática, análoga, tríade, tétrade e
  livre), valores em HEX, RGB, HSL, HSV e CMYK, cores salvas e recentes.
- **Tags:** cada tag pertence a um grupo, e é o grupo que tem cor, ícone e prioridade: as tags dos
  grupos de cima aparecem primeiro. Os grupos são criados e ordenados na aba **Grupos**, e tags sem
  outro grupo ficam em **Geral**. A tag acompanha o mod em todas as instâncias e serve para filtrar
  e agrupar.
- **Coleções:** listas de mods, texturas e shaders que você monta a partir do que está instalado ou da
  busca, e instala em outra instância. O programa escolhe a versão certa para ela e mostra tudo antes
  de baixar. A aba fica ao lado de **Instâncias**.
- **Mods recomendados:** listas de conforto e desempenho, sem mods de conteúdo, para Forge 1.5.2,
  1.7.10, 1.12.1, 1.12.2 e 1.20.1, Fabric 1.20.1 em diante e NeoForge 1.20.4 em diante. Servem para
  uma instância nova ou que já existe. As listas antigas precisam do CurseForge.
- **Outra versão:** ao criar uma instância, **Começar com** copia os mods de outra para a versão e o
  loader escolhidos, junto com `options.txt` e `servers.dat`. A confirmação mostra o que não tem
  versão, o que não foi reconhecido e o que não pôde ser verificado. A pasta `config` não é copiada.
- **Nova instância:** escolha nome, ícone (do Prism ou uma imagem sua, que é copiada para o Prism),
  grupo ou subgrupo, versão do Minecraft (separada pelo nome da atualização) e loader (Fabric, Forge,
  NeoForge, Quilt ou nenhum). O Prism baixa o jogo na primeira abertura.
- **Lista de instâncias:** separada pelos grupos do Prism, com os ícones dele. Dá para criar grupos e
  subgrupos, escolher cor e ícone e mover instâncias. Subgrupos, cores e ícones valem só neste
  programa, e o Prism mostra mudanças de grupo depois de reiniciado.

Cada mod continua ligado ao site de onde veio, inclusive os instalados pelo Prism: as atualizações
são procuradas lá. Instâncias sem loader não recebem mods, e texturas ou shaders em pasta só podem ser
removidos. Feche o jogo antes de alterar uma instância. Sem internet continuam funcionando a lista,
ligar, desligar, remover e desfazer.

### CurseForge

- O CurseForge é consultado através do servidor do programa: é preciso ter entrado numa conta de um
  servidor que o ofereça. Os arquivos são baixados direto do CurseForge.
- Em **Configurações > Prioridade de download** você escolhe qual site vale quando um mod existe nos
  dois.
- Alguns autores só permitem baixar pelo site. Se o Modrinth tem o mesmo arquivo, o programa pega de
  lá. Senão, ele mostra a lista, abre a página de cada um e observa a sua pasta de Downloads. Também dá
  para apontar o arquivo à mão. A instância só muda quando todos chegarem.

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

[MIT](LICENSE). Ícones de linha do [Lucide](https://lucide.dev) (licença ISC); desenhos SVG com
[jsvg](https://github.com/weisJ/jsvg). Componentes de terceiros: [THIRD-PARTY.md](THIRD-PARTY.md).
