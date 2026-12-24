# Crow's Modpack Manager

[Português](README.md) | [English](README.en-US.md) | Español

Programa de Birb Labs que se ejecuta como comando de pre-lanzamiento de una instancia de
[Prism Launcher](https://prismlauncher.org) para crear, gestionar y compartir modpacks. Minecraft
nunca se abre: cerrar o finalizar el programa interrumpe el lanzamiento.

**Estado:** versiones alfa. Por ahora está la base: actualización automática, canales, temas e
idiomas. La creación de modpacks, las cuentas y los servidores llegan en las próximas fases.

## Requisitos

- Linux o Windows
- Prism Launcher con una cuenta de Microsoft añadida
- Internet en el primer inicio

## Instalación

1. Descargue `Crows-Modpack-Manager.zip` desde la [página de releases](https://github.com/birb-labs/crows-modpack-manager/releases).
2. En Prism, haga clic en **Add Instance** (Añadir instancia), luego en **Import** (Importar) y elija el archivo.
3. En el campo **Name** (Nombre), escriba `Crow's Modpack Manager`. Prism sugiere el nombre del archivo.
4. Inicie la instancia. La primera vez, Prism descarga Java y los archivos de Minecraft y el programa descarga su versión más reciente.

Si Prism avisa que el lanzamiento falló después de cerrar el programa, es lo esperado: así se impide
que el juego se abra.

## Canales y actualizaciones

| Canal | Recibe |
| --- | --- |
| Estable | solo versiones estables |
| Beta | betas y estables |
| Alfa | alfas, betas y estables |

En **Configuración** puede cambiar el canal, desactivar la actualización automática y desactivar las
notificaciones. Una versión descargada se aplica en el próximo inicio y, si no se abre, el programa
vuelve a la anterior. Los paquetes están firmados y se verifican antes de ejecutarse.

Mientras no haya una versión estable, la primera instalación usa la beta o la alfa más reciente.
El canal predeterminado es Estable: para recibir las próximas alfas, cambie el canal a Alfa.

## Dónde se guardan los datos

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

Con Prism instalado por Flatpak en Linux, la carpeta es
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

El registro está en `logs/crows.log`. La variable `CROWS_HOME` cambia la carpeta.

## Cómo compilar

Necesita un JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

Los archivos de distribución quedan en `build/dist`.

## Licencia

[MIT](LICENSE)
