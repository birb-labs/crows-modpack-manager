# Crow's Modpack Manager

[Português](README.md) | [English](README.en-US.md) | Español

Programa de Birb Labs que se ejecuta como comando de pre-lanzamiento de una instancia de
[Prism Launcher](https://prismlauncher.org) para crear, gestionar y compartir modpacks. Minecraft
nunca se abre: cerrar o finalizar el programa interrumpe el lanzamiento.

**Estado:** versiones alfa. Ya están la base (actualización automática, canales, temas e idiomas),
las cuentas (inicio de sesión, perfil, amigos y administración de usuarios) y la creación de modpacks
con Modrinth y CurseForge, con carpetas, etiquetas y colecciones. El uso compartido y los servidores
llegan en las próximas fases.

## Requisitos

- Linux o Windows
- Prism Launcher con una cuenta de Microsoft añadida
- Java 21 en la instancia del programa (Prism lo descarga)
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

**Perfil** muestra su página como la ven los demás, con la foto, el nombre y la ubicación arriba y
las tarjetas Sobre mí, Identidad y Contacto. Pulse la foto para cambiarla; el lápiz abre la edición.

- **Biografía:** acepta Markdown, HTML con estilo en línea, emojis e imágenes de direcciones https,
  hasta 4000 caracteres, con vista previa al lado. Los scripts y otros contenidos activos se eliminan.
  Las imágenes las descarga desde su dirección de origen quien abre el perfil.
- **Pronombres y género:** hay sugerencias, mostradas en el idioma de quien mira, y se puede escribir
  el propio. El género incluye xenogéneros.
- **Ubicación y teléfono:** país con bandera, lista de estados o provincias y teléfono con el prefijo y
  la máscara del país.

En la edición también se elige quién ve cada dato (todos, amigos o solo usted), se cambia el nombre de usuario, el correo y la contraseña,
se activa la verificación en dos pasos, se registran passkeys, se cierran sesiones y se elimina la
cuenta. Para las demás personas el nombre de usuario y el rol son
siempre visibles; el correo solo lo ven los administradores.

En **Usuarios > Registro**, Root y Admin pueden exigir la verificación en dos pasos a todas las
cuentas. Quien todavía no tiene un código ni una passkey solo dispone de Inicio y Configuración hasta
configurarlo.

¿Olvidó la contraseña, o perdió la aplicación de códigos y los códigos de recuperación? Pida un
enlace nuevo a un administrador.

### Servidor propio

En **Configuración > Servidor** se puede apuntar el programa a otro servidor. Para alojar el suyo, vea
[server/README.es.md](server/README.es.md).

## Modpacks

La pestaña **Modpacks** aparece para quien inició sesión. Trabaja directamente en las instancias de su
Prism: lo que haga aquí aparece allí, y al revés. La instancia del propio programa no se muestra.

- **Instalados:** mods, texturas y shaders de la instancia, en una tabla que se puede ordenar y
  filtrar, con columnas que se pueden mostrar u ocultar. Se pueden activar, desactivar, quitar,
  bloquear y cambiar de versión. Al quitar un mod del que depende otro, el programa avisa antes. Los
  loaders aparecen con su logo y los autores con su foto, con el nombre al pasar el ratón; en
  **Configuración > Fotos de los autores** se elige qué sitio vale cuando las fotos son distintas. El
  panel lateral se puede redimensionar.
- **Acciones en lote:** marque las casillas de elementos y carpetas para actualizar, añadir o quitar
  una etiqueta, mover, activar, desactivar o eliminar varios a la vez.
- **Detalles y avisos:** al pulsar un elemento se ven las dependencias presentes y ausentes, quién
  depende de él y las incompatibilidades declaradas. Un icono de aviso marca una dependencia ausente
  o una biblioteca que ningún mod usa.
- **Buscar:** busca en Modrinth y CurseForge a la vez. Los filtros empiezan con la versión de
  Minecraft y el loader de la instancia y se pueden cambiar: hasta 4 versiones, varios loaders,
  categorías y entorno (cliente, servidor o ambos). El panel se puede plegar; cada sitio tiene su
  cuadro, que se puede apagar, y una categoría solo filtra su propio sitio. Con varias versiones o
  loaders basta uno; con varias categorías el mod necesita tenerlas todas. CurseForge no indica el
  entorno, así que con ese filtro solo quedan los mods que Modrinth confirma. La lista se puede
  ordenar por relevancia, descargas en Modrinth, en CurseForge o sumadas, seguidores, actualización o
  creación. Un mod que está en los dos sitios aparece una vez, y su página permite cambiar de sitio.
  Los resultados vienen en páginas de 20, 50 o 100, con botones para la primera, la anterior, la
  siguiente y la última, un campo para escribir la página y las páginas vecinas cargadas de antemano.
  Lo que ya está instalado aparece atenuado, aunque haya venido del otro sitio (entonces se
  reconoce por el nombre). Marque varios resultados para instalarlos juntos. Antes de descargar, el
  programa muestra todo lo
  que va a instalar, incluidas las dependencias obligatorias, cada una buscada como mod, textura o
  shader, según corresponda. Se puede instalar un mod hecho para otro loader, con un aviso; solo
  funciona en el juego con una capa de compatibilidad, como Sinytra Connector.
- **Actualizaciones:** **Buscar actualizaciones** y luego **Actualizar**. Los mods bloqueados quedan
  fuera, aquí y en Prism.
- **Deshacer:** revierte el último cambio.
- **Historial:** cada instancia guarda sus versiones, registradas antes y después de cada cambio,
  incluidos los hechos fuera del programa. Vea qué cambió cada una, ponga nombre a una versión, copie
  el changelog y vuelva a cualquier punto, con una vista previa de lo que se instalará, eliminará o
  reemplazará. Entran los mods, texturas y shaders, la carpeta `config`, `options.txt`,
  `servers.dat` y las carpetas de la lista; los mundos quedan fuera. Solo se guardan completos los
  archivos que ningún sitio tiene, de hasta 64 MB; lo que no pueda volver se queda como está. El
  historial está en `crows-history`, dentro de la instancia.
- **Configuración:** el botón junto al historial abre los archivos de la carpeta `config` y
  `options.txt` en un editor de texto. Cada guardado entra en **Deshacer** y en el historial. El
  programa revisa la sintaxis de JSON y TOML y avisa cuando el archivo cambió fuera de él antes de
  reemplazarlo. Lo que aún no se guardó sigue ahí mientras el programa esté abierto.
- **Comprobación:** el botón de pulso en la parte superior de la instancia muestra, sin abrir el juego,
  lo que impediría que inicie o funcione bien: mods ausentes, desactivados, incompatibles, repetidos,
  dañados o hechos para otro loader, la versión de Minecraft, del loader o de Java, argumentos que Java
  rechaza, la memoria, archivos modificados desde la descarga, configuraciones con errores de sintaxis,
  teclas con más de una acción y licencias reservadas. Los resultados se separan en problemas, avisos y
  notas, con botones para mostrar, desactivar, activar, buscar el mod que falta o abrir el archivo. El
  análisis se basa en lo que declaran los propios archivos y no sustituye probar el juego.
- **Último fallo:** la misma pantalla lee el informe de crash, el error de Java (`hs_err`) o el
  `latest.log` más reciente y dice qué pasó: falta de memoria, Java incorrecto, una dependencia sin
  cumplir, un mod que no cargó, un fallo de mixin, un cierre en el controlador de vídeo o en la
  biblioteca de un mod, y qué mods aparecen en la pila del error. Cuando no se puede señalar un
  culpable, muestra el error sin acusar a ningún mod. Se puede copiar el fragmento, abrir el archivo,
  mostrar o desactivar el mod. No se envía nada.
- **Notas:** en la pestaña de detalles de un elemento se pueden anotar hasta 2000 caracteres, por
  ejemplo por qué está en el modpack. La lista marca los elementos con nota. La nota es de cada
  instancia y volver en el historial no la cambia.
- **Organización:** **Agrupar por** separa la lista por carpeta, creador, categoría del sitio,
  etiqueta o nombre (un mod y sus complementos). Los grupos se ven como un árbol, con líneas que unen cada uno con su contenido. Las carpetas
  admiten subcarpetas y arrastrar y soltar, y son de cada instancia; solo organizan la lista, ningún archivo cambia de lugar. Un grupo
  entero se puede activar o desactivar de una vez.
- **Carpetas:** en **Ajustes de la carpeta** se cambian el nombre, el icono y el color, o se la hace
  dinámica, para que reúna sola los mods de ciertas categorías o etiquetas (cualquiera o todas). A una
  carpeta dinámica no se le puede arrastrar nada, pero el menú de mover sigue funcionando. Los iconos
  son dibujos de línea, separados por categoría y con nombre; también sirve una imagen suya, que queda
  guardada para volver a usarla.
- **Colores:** carpetas y grupos comparten un selector con armonías (monocromática, análoga, tríada,
  tétrada y libre), valores en HEX, RGB, HSL, HSV y CMYK, colores guardados y recientes.
- **Etiquetas:** cada etiqueta pertenece a un grupo, y el grupo es el que tiene color, icono y
  prioridad: las etiquetas de los grupos de arriba aparecen primero. Los grupos se crean y ordenan en
  la pestaña **Grupos**, y las etiquetas sin otro grupo quedan en **General**. La etiqueta acompaña al
  mod en todas las instancias y sirve para filtrar y agrupar.
- **Colecciones:** listas de mods, texturas y shaders que se arman con lo instalado o con la búsqueda,
  y se instalan en otra instancia. El programa elige la versión adecuada y muestra todo antes de
  descargar. La pestaña está al lado de **Instancias**.
- **Mods recomendados:** listas de comodidad y rendimiento, sin mods de contenido, para Forge 1.5.2,
  1.7.10, 1.12.1, 1.12.2 y 1.20.1, Fabric 1.20.1 en adelante y NeoForge 1.20.4 en adelante. Sirven
  para una instancia nueva o ya existente. Las listas antiguas necesitan CurseForge.
- **Otra versión:** al crear una instancia, **Empezar con** copia los mods de otra a la versión y el
  loader elegidos, junto con `options.txt` y `servers.dat`. La confirmación muestra lo que no tiene
  versión, lo que no se reconoció y lo que no se pudo comprobar. La carpeta `config` no se copia.
- **Nueva instancia:** elija nombre, icono (de Prism o una imagen suya, que se copia a Prism), grupo
  o subgrupo, versión de Minecraft (separada por el nombre de la actualización) y loader (Fabric,
  Forge, NeoForge, Quilt o ninguno). Prism descarga el juego en el primer inicio.
- **Lista de instancias:** separada por los grupos de Prism, con sus iconos. Se pueden crear grupos y
  subgrupos, elegir color e icono y mover instancias. Subgrupos, colores e iconos solo valen en este
  programa, y Prism muestra los cambios de grupo después de reiniciarse.

Cada mod sigue ligado al sitio del que vino, incluidos los instalados con Prism: las actualizaciones
se buscan allí. Las instancias sin loader no reciben mods, y las texturas o shaders en carpeta solo se
pueden quitar. Cierre el juego antes de modificar una instancia. Sin internet siguen funcionando la
lista, activar, desactivar, quitar y deshacer.

### CurseForge

- CurseForge se consulta a través del servidor del programa: hace falta haber iniciado sesión en una
  cuenta de un servidor que lo ofrezca. Los archivos se descargan directamente de CurseForge.
- En **Configuración > Prioridad de descarga** se elige qué sitio vale cuando un mod está en los dos.
- Algunos autores solo permiten descargar desde el sitio. Si Modrinth tiene el mismo archivo, el
  programa lo toma de allí. Si no, muestra la lista, abre la página de cada uno y observa su carpeta de
  Descargas. También se puede indicar el archivo a mano. La instancia solo cambia cuando llegan todos.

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

[MIT](LICENSE). Iconos de línea de [Lucide](https://lucide.dev) (licencia ISC); dibujos SVG con
[jsvg](https://github.com/weisJ/jsvg). Componentes de terceros: [THIRD-PARTY.md](THIRD-PARTY.md).
