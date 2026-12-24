# Crow's Modpack Manager

[Português](README.md) | English | [Español](README.es.md)

A Birb Labs program that runs as the pre-launch command of a
[Prism Launcher](https://prismlauncher.org) instance to create, manage and share modpacks. Minecraft
is never started: closing or killing the program aborts the launch.

**Status:** alpha releases. So far it has the foundation: automatic updates, channels, themes and
languages. Modpack creation, accounts and servers come in later phases.

## Requirements

- Linux or Windows
- Prism Launcher with a Microsoft account added
- Internet on the first start

## Installation

1. Download `Crows-Modpack-Manager.zip` from the [releases page](https://github.com/birb-labs/crows-modpack-manager/releases).
2. In Prism, click **Add Instance**, then **Import**, and pick the file.
3. In the **Name** field, type `Crow's Modpack Manager`. Prism suggests the file name.
4. Launch the instance. The first time, Prism downloads Java and the Minecraft files and the program downloads its latest version.

If Prism reports that the launch failed after you close the program, that is expected: it is how the
game is kept from starting.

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
The default channel is Stable: switch to Alpha to receive the next alphas.

## Where data is stored

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

With Prism installed through Flatpak on Linux, the folder is
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

The log is in `logs/crows.log`. The `CROWS_HOME` variable changes the folder.

## Building

Requires a JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

Distribution files are written to `build/dist`.

## License

[MIT](LICENSE)
