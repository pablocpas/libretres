<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="LibreTres">
</p>

# LibreTres

Cliente libre de **atresplayer** para Android, Android TV y Web (PWA). Consulta y reproduce
su catálogo público (series, programas, cine, directos y los últimos 7 días) a
través de sus interfaces HTTP, con una interfaz propia en Jetpack Compose + Material 3
en Android y en Svelte 5 + Shaka Player en la web ([`web/`](web/README.md)).

LibreTres es un cliente independiente y no está afiliado ni respaldado por el
servicio. El nombre y el icono de la app son propios; el paquete es
`es.libretres`. Donde el código dice "atresplayer" se refiere al **servicio**
con el que habla, no al producto.

## Qué hace

- **Inicio, Directos, Buscar y Mi lista**: barra inferior Material 3 en el móvil
  y panel de navegación lateral en la TV (que además tiene Explorar). Como en la
  app oficial, Buscar en el móvil enseña canales y categorías mientras no se
  escribe y cambia a resultados al escribir.
- **Portadas** con la presentación que dicta cada fila: carrusel destacado,
  pósters verticales, tarjetas apaisadas, cuadradas, mosaicos, canales con su
  logo y color, y "Top 10" con su posición.
- **Fichas** de formato (temporadas y episodios paginados) y de vídeo, clip o
  grabación (fondo, sinopsis desplegable y contenido relacionado).
- **Buscador** con las pestañas de tipos que publica la API (Formatos,
  Capítulos, Clips, Caras).
- **Directos** con logo del canal, "● Directo" y progreso de la emisión; los
  programados muestran su horario. **Parrilla** (EPG) por canal y día.
- **Seguir viendo** local, sin cuenta, con progreso y "visto": tocar continúa;
  su menú ofrece empezar de cero, ver la ficha o quitarlo (con deshacer).
- **Mi lista** local, sin cuenta: formatos, episodios y vídeos guardados con
  "+" en su ficha o, en la TV, manteniendo pulsado OK sobre cualquier tarjeta.
- **Reproductor** Media3 con panel de ajustes (calidad, velocidad, audio,
  subtítulos), ajuste de imagen, imagen en imagen, bloqueo, gestos (doble toque
  para saltar, deslizar para brillo y volumen), indicador de directo con ventana
  DVR, MediaSession y reproducción automática del siguiente episodio.
- **HLS y DASH**, solo con las fuentes en claro.
- **Enlaces de atresplayer**: las URLs de `www.atresplayer.com/…` y el esquema
  `atresplayer://` abren la ficha o el directo; también desde
  "Compartir → LibreTres" en cualquier app.
- **Ajustes** en el engranaje de la portada: cuenta, reproducción, calidad y caché.
- **Cuenta**: inicio de sesión con tu cuenta de atresplayer (la gratuita vale)
  para el contenido que la API marca como gratuito pero exige sesión. La
  contraseña solo se usa para entrar y no se guarda; lo que se guarda es la cookie
  de sesión, en el almacenamiento privado de la app.
- **Ajustes**: imagen en imagen, calidad máxima, reproducción automática,
  subtítulos por defecto, borrado de caché y actualizaciones.
- **Se actualiza sola**: al abrirla, avisa si hay una versión nueva en
  *Releases* y, con "Actualizar", la descarga, comprueba su SHA-256 y la instala
  encima (Android pide confirmación). Ver [Actualizaciones](#actualizaciones).
- Caché con revalidación por ETag, una sola conexión HTTP/2 para catálogo e
  imágenes y allowlist estricta de hosts.

Todo se deduce de las respuestas públicas de la API: no hay listas compiladas de
canales, categorías ni filas.

## Lo que no hace

- **Nada de DRM.** El contenido gratuito se sirve en claro y el premium no
  devuelve manifiesto sin suscripción de pago. La app descarta las fuentes con
  Widevine y lo explica; no implementa ni integra ningún módulo de descifrado.
- **El contenido de pago no se ve.** atresplayer tiene tres niveles: abierto,
  **gratuito con cuenta** y de pago. Medido sobre la portada principal, de cada
  105 ítems reproducibles 69 van en claro, 26 piden una cuenta gratuita
  (`required_registered`) y 10 son premium. Los 26 se ven en cuanto inicias
  sesión en Ajustes; los 10 de pago no, y la app lo dice con esas palabras en vez
  de echarle la culpa a la suscripción cuando no toca.
- **Sin descargas offline ni Chromecast.**
- **Sin telemetría.** Los bloques de métricas de la respuesta se ignoran.

## Instalar

Descarga el APK de la sección *Releases* e instálalo en el móvil o en la TV
(en Android TV, por ejemplo con *Downloader* o `adb install`). La app detecta si
está en una TV y abre la interfaz de TV aunque el launcher lance la de móvil.

### Actualizaciones

Desde la 0.2.0, la app consulta la última versión publicada en GitHub al abrirla
(como mucho cada 6 horas) y, si hay una nueva, ofrece actualizar: descarga el APK
de *Releases*, comprueba su tamaño y su SHA-256 y lo instala con el instalador del
sistema, que pide confirmación (la primera vez, también permiso para instalar apps
de LibreTres). Los datos se conservan. Si se elige "Más tarde", esa versión no se
vuelve a ofrecer en tres días.

Es la única conexión que no tiene que ver con atresplayer: una petición a
`api.github.com` y, al actualizar, la descarga desde GitHub, con un cliente aparte
que solo admite esos hosts y no lleva la sesión de atresplayer. Se puede apagar en
*Ajustes → Avisar de versiones nuevas*, y *Ajustes → Buscar actualizaciones*
comprueba al momento.

Enlaces: en Android 12 o superior, abrir un enlace de `atresplayer.com`
directamente en LibreTres requiere activarlo en *Ajustes → Aplicaciones →
LibreTres → Abrir por defecto* (el servicio no publica la verificación de
dominio para terceros). La vía "Compartir → LibreTres" funciona siempre.

## Compilar

Con el SDK de Android instalado:

```bash
./gradlew assembleDebug          # APK de depuración
./gradlew testDebugUnitTest lintDebug
```

### Tests

- `./gradlew testDebugUnitTest`: tests JVM (parser de la API, repositorio y
  caché, cliente HTTPS, resolución de reproducción y de enlaces, historial y
  ViewModels). Corren sin emulador y son los que ejecuta la CI. Incluyen
  `AtresplayerApiFixturesTest`, que valida el parser y la elección de fuente
  contra respuestas **reales** de la API guardadas en
  `app/src/test/resources/api` (ver [docs/api-contracts.md](docs/api-contracts.md)).
- `./gradlew connectedDebugAndroidTest`: tests de Compose de las pantallas de
  portada, ficha de formato y buscador contra un estado fijo, sin red. Necesitan
  un emulador o dispositivo conectado (`ANDROID_SERIAL=emulator-5554` si hay
  varios).

Los fakes compartidos por ambas capas están en `app/src/sharedTest`.

Sin SDK en el host, con Docker:

```bash
docker build --output type=local,dest=build/docker .
```

El APK queda en `build/docker/libretres-debug.apk`. La imagen fija Android
Command-line Tools por versión y SHA-256, instala API 37 y Build Tools 36, y
ejecuta tests, lint y `assembleDebug`.

### Release

```bash
./gradlew assembleRelease
```

Si existe `keystore.properties` en la raíz (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`) el APK se firma con esa clave; si no, Gradle genera
un APK release sin firmar (nunca sustituye silenciosamente la firma por la clave
de depuración). Keystore y propiedades están en `.gitignore` y `.dockerignore`:
guarda una copia, sin esa clave no se pueden publicar actualizaciones sobre la
app instalada.

### Baseline Profile

El release incluye un Baseline Profile
(`app/src/release/generated/baselineProfiles/`), generado con la propia app: el
arranque en frío, los primeros scrolls y las pantallas principales van
precompilados desde la instalación. Se regenera con un móvil o emulador
conectado (Android 13 o posterior, sin root):

```bash
./gradlew :app:generateBaselineProfile
```

El generador recorre arranque, portada, directos, Buscar con sus categorías, una categoría,
una búsqueda, una ficha con sus pestañas y el reproductor. Si la app ya está
instalada, `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` evita
que Gradle la desinstale al acabar (y con ella sus datos).

## Web (PWA)

El directorio [`web/`](web/README.md) contiene el cliente web instalable en Svelte 5,
TypeScript, Vite y Shaka Player, con funciones de Cloudflare Pages para reenviar la API
pública (`functions/atp-proxy/api/`) y protección opcional con usuario y contraseña
(`functions/_middleware.js`):

```bash
cd web
npm install
npm run dev      # Desarrollo local con proxy integrado
npm run check    # Comprobación de tipos (svelte-check)
npm test         # Tests unitarios (Vitest)
npm run build    # Compilación y presupuesto de arranque
```

## Diseño del código

Un único módulo `app`; los paquetes separan responsabilidades que ya tienen
comportamiento:

- `data`: cliente HTTPS sobre OkHttp, parser JSON tolerante, caché con ETag y
  repositorios de catálogo y reproducción;
- `domain`: modelos, allowlist de hosts, política de fuentes y enlaces;
- `ui`: navegación (una pila por pestaña), un ViewModel por pantalla y textos;
- `ui/mobile` y `ui/tv`: los dos árboles de interfaz, que comparten todo lo demás;
- `playback`: ExoPlayer, `MediaSessionService`, controles y gestos.

No se añadirán módulos Gradle, base de datos ni framework de inyección hasta que
una función real los justifique. Las decisiones se amplían en
[docs/architecture.md](docs/architecture.md).

## Documentación de interoperabilidad

- [Contratos HTTP y modelo canónico](docs/api-contracts.md)
- [Matriz de paridad y criterios de aceptación](docs/feature-parity.md)
- [Ingeniería inversa de la API de atresplayer](docs/API.md) y cliente de
  referencia [`atresplayer_client.py`](docs/atresplayer_client.py)

Estos documentos describen contratos HTTP públicos y comportamiento observado.
El repositorio no incorpora código decompilado, material gráfico de la
aplicación original, credenciales, claves de firma ni licencias DRM.

## Agradecimientos

El diseño de la portada, las fichas y el reproductor se inspira en
[Findroid](https://github.com/jarnedemeulemeester/findroid); el código es
propio. La arquitectura y las convenciones de este proyecto siguen las de
su cliente hermano OpenRTVE, para RTVE Play.

## Licencia

[GPL-3.0](LICENSE).
