# Crow's Modpack Manager

[Português](README.md) | English | [Español](README.es.md)

A Birb Labs program that runs as the pre-launch command of a
[Prism Launcher](https://prismlauncher.org) instance to create, manage and share modpacks. Minecraft
is never started: closing or killing the program aborts the launch.

**Status:** alpha releases. It has the foundation (automatic updates, channels, themes and
languages), accounts (sign-in, profile, friends and user management) and modpack building with
Modrinth and CurseForge, with folders, tags and collections. Sharing and servers come in later phases.

## Requirements

- Linux or Windows
- Prism Launcher with a Microsoft account added
- Java 21 on the program's instance (Prism downloads it)
- Internet on the first start

## Installation

1. Download `Crows-Modpack-Manager.zip` from the [releases page](https://github.com/birb-labs/crows-modpack-manager/releases).
2. In Prism, click **Add Instance**, then **Import**, and pick the file.
3. In the **Name** field, type `Crow's Modpack Manager`. Prism suggests the file name.
4. Launch the instance. The first time, Prism downloads Java and the Minecraft files and the program downloads its latest version.

If Prism reports that the launch failed after you close the program, that is expected: it is how the
game is kept from starting.

## Accounts

On the first start you can **sign in** or **continue as a guest**. A guest uses Home and Settings;
profile, friends and users need an account.

Signing in happens in the browser: the password, the two-step code and the passkey never go through
the program. After the first sign-in the program keeps opening without internet.

On the Birb Labs server accounts are created by an administrator, who sends an invite link.
The password needs 8 to 128 characters and is transformed on your computer before it is sent.

| Role | Can |
| --- | --- |
| Root | everything; there is only one and it cannot be deleted |
| Admin | create and manage users |
| Editor | use their own account; in later phases, edit the modpacks they are granted |
| Member | use their own account and modpacks |

**Profile** shows your page as others see it, with picture, name and location on top and the About,
Identity and Contact cards. Click the picture to change it; the pencil opens the page for editing.

- **Bio:** takes Markdown, HTML with inline style, emoji and pictures from https addresses, up to
  4000 characters, with a preview next to it. Scripts and other active content are removed. Pictures
  are downloaded from their address by whoever opens the profile.
- **Pronouns and gender:** there are suggestions, shown in the viewer's language, and you can write
  your own. Gender includes xenogenders.
- **Location and phone:** country with its flag, a list of states and a phone number with the
  country's code and mask.

While editing you also choose who sees each piece of information (everyone, friends or only you), change your username, e-mail and
password, turn on two-step verification, register passkeys, end sessions and delete the account. To
other people your username and role are always visible; only
administrators see the e-mail.

In **Users > Sign-up**, Root and Admin can require two-step verification of every account. Whoever
has neither a code nor a passkey yet only gets Home and Settings until setting one up.

Forgot the password, or lost both the authenticator app and the recovery codes? Ask an administrator
for a new link.

### Your own server

In **Settings > Server** you can point the program at another server. To host your own, see
[server/README.en-US.md](server/README.en-US.md).

## Modpacks

The **Modpacks** tab is shown to signed-in users. It works directly on your Prism instances: what you
do here shows up there, and the other way around. The program's own instance is not listed.

- **Installed:** the instance's mods, resource packs and shaders, in a table you can sort and filter,
  with columns you can show or hide. Turn them on or off, remove, lock or change their version.
  Removing a mod another one needs asks first. Loaders show as their logo and creators as their
  photo, with the name on hover; **Settings > Creator photos** picks which site wins when the photos
  differ. The side panel can be resized.
- **Bulk actions:** tick the boxes of items and folders to update, add or remove a tag, move, turn
  on, turn off or delete many at once.
- **Details and warnings:** clicking an item shows the dependencies that are there and missing, what
  depends on it and the declared incompatibilities. A warning icon marks a missing dependency or a
  library no mod uses.
- **Search:** searches Modrinth and CurseForge at once. The filters start with the instance's
  Minecraft version and loader and can be changed: up to 4 versions, several loaders, categories and
  environment (client, server or both). The panel can be folded away; each site has its own box,
  which can be switched off, and a category only narrows its own site. With several versions or
  loaders one is enough; with several categories a mod needs all of them. CurseForge does not say
  where a mod runs, so with that filter only the mods Modrinth confirms are left. The list can be
  sorted by relevance, downloads on Modrinth, on CurseForge or added up, followers, last update or
  creation. A mod that is on both sites shows up once, and its page lets you switch sites. Results
  come in pages of 20, 50 or 100, with buttons for the first, previous, next and last page, a field
  to type the page and the neighbouring pages loaded ahead. What is already installed is dimmed, even
  when it came from the other site (it is then told by its name). Tick several results to install them
  together. Before downloading, the program lists everything it will install, required dependencies
  included, each one looked for as a mod, resource pack or shader, as it is. A mod made for another
  loader can be installed, with a warning; it only works in the game with a compatibility layer such
  as Sinytra Connector.
- **Updates:** **Check for updates**, then **Update**. Locked mods are left out, both here and in
  Prism.
- **Undo:** reverts the last change.
- **History:** each instance keeps its versions, recorded before and after every change, including
  those made outside the program. See what each one changed, name a version, copy the changelog and
  go back to any point, with a preview of what will be installed, removed or replaced. It covers mods,
  resource packs and shaders, the `config` folder, `options.txt`, `servers.dat` and the list folders;
  worlds are left out. Only files that no site has, up to 64 MB, are kept whole; what cannot be
  brought back stays as it is. The history lives in `crows-history`, inside the instance.
- **Settings:** the button next to the history opens the files of the `config` folder and
  `options.txt` in a text editor. Every save goes into **Undo** and the history. The program checks
  JSON and TOML syntax and, when a file changed outside it, tells you before replacing it. What is not
  saved yet stays there while the program is open.
- **Check:** the pulse button at the top of an instance shows, without launching the game, what would
  keep it from starting or running well: mods that are missing, turned off, incompatible, repeated,
  broken or made for another loader, the Minecraft, loader or Java version, arguments Java refuses,
  memory, files changed since the download, settings with syntax errors, keys bound to more than one
  action and reserved licenses. Findings are split into problems, warnings and notes, with buttons to
  show, turn off, turn on, search for the missing mod or open the file. It reads what the files declare
  themselves and does not replace trying the game.
- **Last failure:** the same screen reads the newest crash report, Java error file (`hs_err`) or
  `latest.log` and says what happened: not enough memory, the wrong Java, an unmet dependency, a mod
  that did not load, a mixin failure, a crash in the video driver or in a library of a mod, and which
  mods show up in the error stack. When no culprit can be named, it shows the error and accuses no
  mod. You can copy the excerpt, open the file, show the mod or turn it off. Nothing is sent.
- **Notes:** in the details tab of an item you can write up to 2000 characters, such as why it is in
  the pack. The list marks the items that have a note. A note belongs to one instance and going back in
  the history does not change it.
- **Organization:** **Group by** splits the list by folder, creator, site category, tag or name (a mod
  and its addons). Groups show as a tree, with lines tying each one to what is in it. Folders take
  subfolders and drag and drop, and belong to one instance; they only
  organize the list, no file moves. A whole group can be turned on or off at once.
- **Folders:** **Folder settings** changes the name, icon and color, or makes the folder dynamic, so
  that it gathers on its own the mods of certain categories or tags (any or all of them). Nothing can
  be dragged into a dynamic folder, but the move menu still works. Icons are line drawings, split by
  category and named; a picture of your own works too and is kept to be used again.
- **Colors:** folders and groups share a picker with harmonies (monochromatic, adjacent, triad,
  tetrad and free), values in HEX, RGB, HSL, HSV and CMYK, saved and recent colors.
- **Tags:** every tag belongs to a group, and the group is what has the color, the icon and the
  priority: tags of the groups on top come first. Groups are made and ordered in the **Groups** tab,
  and tags with no other group stay in **General**. A tag follows the mod into every instance and can
  be used to filter and group.
- **Collections:** lists of mods, resource packs and shaders that you build from what is installed or
  from the search, and install into another instance. The program picks the right version for it and
  shows everything before downloading. The tab is next to **Instances**.
- **Recommended mods:** comfort and performance lists, with no content mods, for Forge 1.5.2,
  1.7.10, 1.12.1, 1.12.2 and 1.20.1, Fabric 1.20.1 and later and NeoForge 1.20.4 and later. They work
  on a new instance or an existing one. The older lists need CurseForge.
- **Another version:** when creating an instance, **Start with** copies the mods of another one to the
  chosen version and loader, along with `options.txt` and `servers.dat`. The confirmation shows what
  has no version, what was not recognised and what could not be checked. The `config` folder is not
  copied.
- **New instance:** pick a name, an icon (Prism's or a picture of your own, which is copied into
  Prism), a group or subgroup, the Minecraft version (split by the name of the update) and a loader
  (Fabric, Forge, NeoForge, Quilt or none). Prism downloads the game on the first launch.
- **Instance list:** split by Prism's groups, with its icons. You can make groups and subgroups, pick
  a color and an icon and move instances around. Subgroups, colors and icons only apply in this
  program, and Prism shows group changes after it is restarted.

Each mod stays tied to the site it came from, including those installed by Prism: updates are looked
for there. Instances without a loader take no mods, and resource or shader packs kept as folders can
only be removed. Close the game before changing an instance. Without internet, listing, turning on or
off, removing and undoing still work.

### CurseForge

- CurseForge is read through the program's server: you need to be signed in to an account on a server
  that offers it. Files are downloaded straight from CurseForge.
- **Settings > Download priority** picks which site wins when a mod is on both.
- Some authors only allow downloads from the site. If Modrinth has the very same file, the program
  takes it from there. Otherwise it lists them, opens each page and watches your Downloads folder. You
  can also point to a file yourself. The instance changes only when all of them have arrived.

## Channels and updates

| Channel | Receives |
| --- | --- |
| Stable | stable versions only |
| Beta | betas and stable |
| Alpha | alphas, betas and stable |

In **Settings** you can change the channel, turn off automatic updates and turn off notifications. A
downloaded version applies on the next start, and if it fails to open the program goes back to the
previous one. Packages are signed and verified before they run.

While there is no stable version, the first installation uses the latest beta or alpha.
Until you choose one, the channel is that of the installed version: an alpha keeps receiving alphas.

## Where data is stored

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

With Prism installed through Flatpak on Linux, the folder is
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

The log is in `logs/crows.log`. The `CROWS_HOME` variable changes the folder.

The account is kept in `account.json` (with the access token, readable only by your user on Linux)
and `account.properties`. Signing out erases the token.

## Building

Requires a JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

The server is in `server`: `pnpm install && pnpm test`.

Distribution files are written to `build/dist`.

## License

[MIT](LICENSE). Line icons by [Lucide](https://lucide.dev) (ISC License); SVG drawings rendered by
[jsvg](https://github.com/weisJ/jsvg). Third-party components: [THIRD-PARTY.md](THIRD-PARTY.md).
