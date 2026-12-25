# Crow's Modpack Manager

[Português](README.md) | [English](README.en-US.md) | Español

Programa de Birb Labs que se ejecuta como comando de pre-lanzamiento de una instancia de
[Prism Launcher](https://prismlauncher.org) para crear, gestionar y compartir modpacks. Minecraft
nunca se abre: cerrar o finalizar el programa interrumpe el lanzamiento.

**Estado:** versiones alfa. Ya está la base (actualización automática, canales, temas e idiomas) y
las cuentas (inicio de sesión, perfil, amigos y administración de usuarios). La creación de modpacks
y los servidores llegan en las próximas fases.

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

## Cuentas

En el primer arranque puede **iniciar sesión** o **continuar como invitado**. El invitado usa Inicio
y Configuración; perfil, amigos y usuarios requieren una cuenta.

El inicio de sesión ocurre en el navegador: la contraseña, el código de dos pasos y la passkey nunca
pasan por el programa. Después del primer inicio de sesión el programa sigue abriendo sin internet.

En el servidor de Birb Labs las cuentas las crea un administrador, que envía un enlace de invitación.
La contraseña necesita de 8 a 128 caracteres y se transforma en su equipo antes de enviarse.

| Rol | Puede |
| --- | --- |
| Root | todo; es único y no se puede eliminar |
| Admin | crear y administrar usuarios |
| Editor | usar su propia cuenta; en las próximas fases, editar los modpacks autorizados |
| Miembro | usar su propia cuenta y sus propios modpacks |

En **Perfil** se elige quién ve cada dato (todos, amigos o solo usted), se cambia el nombre de
usuario, el correo y la contraseña, se activa la verificación en dos pasos, se registran passkeys, se
cierran sesiones y se elimina la cuenta. Para las demás personas el nombre de usuario y el rol son
siempre visibles; el correo solo lo ven los administradores.

¿Olvidó la contraseña, o perdió la aplicación de códigos y los códigos de recuperación? Pida un
enlace nuevo a un administrador.

### Servidor propio

En **Configuración > Servidor** se puede apuntar el programa a otro servidor. Para alojar el suyo, vea
[server/README.es.md](server/README.es.md).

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
Mientras no elija uno, el canal es el de la versión instalada: una alfa sigue recibiendo alfas.

## Dónde se guardan los datos

- Linux: `~/.local/share/crows-modpack-manager`
- Windows: `%APPDATA%\crows-modpack-manager`

Con Prism instalado por Flatpak en Linux, la carpeta es
`~/.var/app/org.prismlauncher.PrismLauncher/data/crows-modpack-manager`.

El registro está en `logs/crows.log`. La variable `CROWS_HOME` cambia la carpeta.

La cuenta se guarda en `account.json` (con el token de acceso, legible solo por su usuario en Linux)
y `account.properties`. Cerrar la sesión borra el token.

## Cómo compilar

Necesita un JDK 21.

```sh
./gradlew build
./gradlew releaseAssets instanceZip
CROWS_HOME=/tmp/crows-dev ./gradlew :app:run
```

El servidor está en `server`: `pnpm install && pnpm test`.

Los archivos de distribución quedan en `build/dist`.

## Licencia

[MIT](LICENSE)
