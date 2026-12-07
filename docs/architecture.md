# Arquitectura

## Principios

LibreTres empieza como una aplicación de un solo módulo. La separación es
por paquetes y por dirección de dependencias, no por una colección de módulos
Gradle vacíos:

```text
UI móvil ─┐  NavigationViewModel (pestaña + pila de Destination)
          ├──> PortadaViewModel ──┐
UI TV ────┘    ModuleViewModel     │
               ProgramViewModel    ├─> CatalogRepository ─> HTTPS + caché
               VideoViewModel      │
               SearchViewModel     │
               LiveViewModel       │
               ProgrammingViewModel┘

UI ─> PlaybackRepository ─> PlayerActivity ─> MediaController
                                          └───> MediaSessionService + ExoPlayer
```

- Estado inmutable mediante `StateFlow`; un ViewModel por pantalla. El pegamento
  de cada pantalla (crear el ViewModel, observar su estado, cruzarlo con el
  historial y entregar los errores una vez) está en `ui/ScreenStates.kt`, lo
  comparten móvil y TV, y las pantallas solo pintan. Las acciones comunes (abrir
  fichas, reproducir o explicar por qué no, mensajes) están en `CatalogActions`.
- Navegación propia: pestañas (cuatro en el móvil, con Explorar dentro de
  Buscar; cinco entradas en el menú de la TV) y una pila de destinos por pestaña en
  `NavigationViewModel`. Una librería de navegación no aporta nada con siete
  tipos de destino. Cada entrada de la pila (clave `pestaña/posición`) tiene su
  propio `ViewModelStore`, que se libera al salir de ella; `DestinationHost` la
  envuelve en un `SaveableStateHolder`, así al volver atrás se recuperan scroll y
  foco y los ViewModels de las fichas no se acumulan durante la sesión.
- **Atrás y pestañas**, según la guía de navegación de Android: cada pestaña
  conserva su pila (volver a ella te devuelve donde estabas), repetir la pestaña
  activa vuelve a su raíz y Atrás, desde una pestaña que no es Inicio, va a Inicio
  en vez de salir de la app. Ajustes es un `GlobalDestination` (`NavigationState.global`):
  se pinta encima, se cierra con Atrás revelando exactamente el destino que había
  debajo, y desaparece al elegir cualquier pestaña (sin borrar su pila). Los
  enlaces externos crean una pila sintética `Inicio -> destino` (`openDeepLink`).
  El estado de rutas (pestaña, pilas y destino global) se guarda en
  `SavedStateHandle` (`NavigationSavedState.kt`) para sobrevivir a la muerte del
  proceso.
- **Orientación y pantallas grandes**: `MainActivity` y `PlayerActivity` dejan la
  orientación libre y la app usa `NavigationSuiteScaffold` (barra inferior en
  compacto, rail lateral en ancho medio) y rejillas adaptativas (`GridCells.Adaptive`).
  Solo `TvActivity` declara `landscape` y envuelve la UI en `LibreTresTvTheme`
  (`tv-material` + `Surface` raíz con texto claro).
- La presentación de cada fila (`RowLayout`) se deduce del `type` editorial que
  publica la API, siguiendo el mapa de la app oficial
  (`ItemRowRenderTypeResolver`); la UI solo decide tamaños. Cada sección de la
  portada va en un `item` con `animateItem()`: cuando una tarjeta pasa de una a dos
  líneas de título, la fila cambia de alto y la animación evita el salto de todo lo
  que hay debajo.
- La imagen de cada tarjeta se pide con **la medida de su presentación**, y la
  proporción de esa medida es la del hueco donde se pinta. Son dos invariantes con
  test (`ImageSizesTest`) porque romperlos no da un error: da tarjetas vacías (el
  servidor responde 503 a una medida que no sirve) o pósters con el título cortado
  (dos recortes encadenados).
- La portada carga cada fila por separado (máximo seis en paralelo) para que una
  sección lenta o rota no bloquee las demás; las vacías se ocultan. El patrón de
  secciones + carrusel + tarjeta con imagen procede de Findroid.
- Toda captura de excepciones en corrutinas relanza `CancellationException`: un
  `runCatching` alrededor de una suspensión convertiría una cancelación en un
  error visible. Las llamadas bloqueantes de OkHttp van bajo
  `runInterruptible(Dispatchers.IO)` y `SafeHttpsClient` cancela la llamada si
  interrumpen el hilo.
- **El modelo se revisa contra la API real en tres niveles.** `ApiModelCoverageTest` recorre las
  respuestas guardadas y falla si aparece un tipo de fila, de ítem, un recorte de
  imagen, un tipo de fuente y **cualquier campo sin leer en los tres niveles de la
  respuesta: ítem, fila y página**. Cada nivel se añadió tarde y cada uno dejó pasar
  lo suyo: el de fila, `useHideTextRow` y `hideTitle`; el de página, `format`
  (el programa de un episodio), `currentSeason` y `genres`. Es la
  red que evita la clase de fallo más frecuente: el valor que cae en un "por
  defecto" silencioso y degrada la app sin dar ningún error.
- **La cabecera nunca dice menos que la tarjeta.** La ficha arranca con el título,
  la sinopsis y las imágenes de la tarjeta desde la que se abrió, y la respuesta de
  la API sólo los mejora. Así, si la página del formato llega vacía o a medias, la
  ficha no se queda con un botón de reproducir flotando entre dos huecos. Y si
  finalmente no hay imagen, tampoco se reserva el 16:9 en negro.
- **El aspecto también se prueba.** `ProgramScreenLayoutTest` dibuja la ficha en el
  JVM con Robolectric y deja las capturas en `app/build/screenshots/`: hay fallos
  (un botón aplastado en cuatro líneas, una cabecera vacía) que no se ven leyendo el
  código.
- **La identidad la da el `href`, no el `contentId`.** La API es hipermedia: un
  ítem es su enlace. En las filas de mosaico las tarjetas son del *mismo* formato
  con imágenes distintas, así que `contentId` (el del ítem, único por tarjeta) y el
  id del recurso (el del `href`) no coinciden. `CatalogItem` guarda los dos: [id]
  es la clave de lista y [key] —el recurso— se usa para navegar, reproducir y
  guardar progreso. Navegar con el `contentId` daba 404.
- Un repositorio como única entrada al catálogo.
- JSON dinámico convertido inmediatamente a modelos pequeños del dominio. El
  parser es tolerante a propósito: la API cambia nombres y omite campos.
- Inyección manual en `Application`; no hay un grafo que justifique Hilt.
- La caché es una mejora de disponibilidad, nunca la fuente de URLs temporales.

## La API no es la de RTVE

RTVE Play y atresplayer comparten la idea de hipermedia (todo son páginas y
filas con `href`), pero no la forma. Diferencias que condicionan el diseño:

| | RTVE Play | atresplayer |
|---|---|---|
| Entrada | documentos estáticos `index_apps.json` | `client/v1/page/channel/{id}` con `rows[]` |
| Filas | `modulo` con `presentacion` | `type` + `rowSize` (S/M/L/XL) |
| Ítems | campos planos | `link.href` + `pageType` por ítem |
| Imágenes | `img`, `imgCol`, `imgSquare` | `image.images.<RECORTE>.path` + tamaño |
| Reproducción | URLs ztNR deterministas | manifiesto firmado que hay que pedir cada vez |
| Web | `play.rtve.es/pr\|v\|d/{id}` | la propia API resuelve la ruta (`client/v1/url`) |

Por eso el resolver de reproducción es `suspend`: en RTVE la URL se componía a
partir del id, y aquí hay que preguntar al servidor y no se puede cachear.

## Reproducción

```text
CatalogItem ─> PlaybackRepository.resolve()
   │              1. player/v1/{episode|video|live|recording}/{id}   (sin caché)
   │              2. PlaybackSourcePolicy.choose(): primera fuente sin DRM,
   │                 HLS antes que DASH, descartando las `+ssai`
   └──────────────> PlaybackDecision.Ready | Blocked
```

- Las fuentes con `drm.widevine` se descartan. La app **no** implementa ni
  integra descifrado: el contenido gratuito se sirve en claro y el premium exige
  suscripción, así que la respuesta honesta es explicarlo, no intentar sortearlo.
- Las variantes `hls+ssai` / `dash+ssai` llevan publicidad insertada en el
  manifiesto; además rompen el salto dentro de la ventana DVR.
- El tipo de fuente que publica la API (`application/vnd.apple.mpegurl`) no es el
  que entiende Media3 (`application/x-mpegURL`), así que se traduce al construir
  el `MediaItem`. Es la diferencia entre que se vea todo o que no se vea nada.
- Un 403 de la API puede ser "gratuito pero pide cuenta" o "de pago": lo dice el
  campo `error` del cuerpo, no el código HTTP.
- En directos se prefieren `sourcesLive` y se ofrece `sourcesStartOver` ("desde
  el principio"). `sourcesStartOver` va firmado con la ventana temporal de la
  emisión, así que tampoco se cachea.
- El reproductor vive en un único `MediaSessionService`, controlado por una
  actividad efímera. La actividad solo carga un item si su `mediaId` difiere del
  que ya tiene la sesión: rotar, entrar en PiP o volver desde la notificación
  reanuda en vez de reiniciar. PiP y pantalla inmersiva solo para vídeo.
- **Las peticiones salen como las de la app oficial** (`OfficialClient`). Cada tipo
  lleva su User-Agent: la API el de `UserAgentInterceptor`, el vídeo el del
  reproductor oficial (ExoMedia, `DefaultHttpDataSource` de Media3, por eso no se
  usa el OkHttp de la app) y las imágenes el del sistema, sin cookies, como Glide.
  La URL del reproductor lleva los mismos `NODRM`, `usp` y `device`, calculados
  con las mismas propiedades remotas (`OfficialPlayerQuery`). La API no recibe
  `Accept`, como con Retrofit.

## Móvil y TV

Datos, estado y política son comunes. Las superficies no lo son:

- móvil usa Material 3, ventana edge-to-edge, barra inferior que se convierte en
  rail a partir de 600 dp y rejillas adaptativas;
- TV sigue las guías de Compose for TV: `NavigationDrawer` en el borde izquierdo,
  filas con foco restaurado, tarjetas que escalan al enfocar y márgenes de
  overscan de 48/27 dp. Todo está pensado para el mando: no hay botones de
  "Atrás" en pantalla y la búsqueda usa el teclado del sistema.

Dentro de cada superficie, las dos fichas (programa y vídeo) comparten piezas en
vez de repetirlas: en TV, `TvDetails.kt` da el fondo con su degradado, la página
con scroll, la cabecera, las filas secundarias y el panel de detalles, y las dos
pantallas solo ponen sus botones y su fila principal. Las filas secundarias
(clips, relacionado, reparto) las cargan los dos ViewModels con `FichaRows`, y los
detalles son los mismos `FichaFacts` en móvil y en TV.

La actividad que elige el launcher decide la superficie: `MainActivity` reenvía
el intent a `TvActivity` si detecta una TV, incluso si el launcher de la TV abrió
la actividad de móvil.

## Arranque

La portada raíz se pinta primero desde la copia local (`cachedOnly`), sin esperar
a la red, y después se revalida: las filas que ya estaban conservan su contenido
y solo cambian si la respuesta difiere. Sin red, esa copia se marca como antigua
en vez de mostrar un error. El Baseline Profile del módulo `baselineprofile`
recorre arranque, portada, directos, Buscar con sus categorías, una categoría, una búsqueda, una ficha
con sus pestañas y el reproductor; el plugin lo incrusta en el release como
`assets/dexopt/baseline.prof`, y el de arranque ordena el DEX.

## Qué se muestra y qué no

El catálogo de la API trae cosas que no llevan a ninguna parte dentro de la app:
las noticias y las promociones sólo publican una URL web. En lugar de abrir un
navegador desde una tarjeta, el parser **descarta los ítems que no tienen ni
página ni vídeo** (`AtresplayerJsonParser.items`), y una fila que se queda sin
ítems desaparece. La parrilla (EPG) es la excepción: sus emisiones en curso suelen
venir sin enlace y aun así hay que listarlas, así que allí no se aplica el filtro.

Una página con **una sola fila de contenido** (una categoría, un género) se pinta
como rejilla con scroll infinito en lugar de como carrusel: un carrusel de un solo
elemento obliga a arrastrar en horizontal para descubrir lo que hay.

Los nombres internos del CMS sí se limpian: hay ítems que se llaman literalmente
"Row mosaico - Cara al show - Marc Giró", porque así se llamaba la fila en
del CMS del servicio. Enseñarlo parece un fallo de la app, así que `cleanTitle` quita ese
prefijo (y el "Género - " redundante en los géneros) y deja el nombre real.

## Directos, parrilla y "Seguir viendo"

La fila `row/live` trae el programa en emisión, su franja (`startTime`/`endTime`)
y el logo del canal; el parser lo convierte en `LiveInfo` y la UI calcula el
progreso con el reloj (un `LocalNowMillis` compartido que avanza cada 30 s), así
la barra se mueve sin red. La parrilla (`row/programming/{canal}?date=dd-MM-yyyy`)
es la EPG del día: lo que está en el aire se reproduce, lo pasado abre su ficha.

"Seguir viendo" es local (`WatchHistory`, un JSON en `filesDir` escrito con
`AtomicFile` fuera del hilo principal): el reproductor guarda la posición cada
10 s y al salir; por debajo de 30 s no cuenta y al 95 % el episodio pasa a
"visto" (sale de la fila, pero la ficha del formato lo usa para proponer el
siguiente: `suggestPlay`, con Reproducir / Continuar / Siguiente). La portada
raíz pinta la fila tras el destacado.

## Enlaces

`parseDeepLink` es una función pura sobre la URL: acepta las rutas web de
`www.atresplayer.com` y el esquema propio `atresplayer://www.atresplayer.com/…`,
que comparten estructura. El trabajo de adivinar qué recurso hay detrás no lo
hace la app: se lo pregunta a la propia API (`client/v1/url?href=`), que responde
con el `href` y el `pageType`. `MainActivity` (`singleTask`) recibe `VIEW` y
`SEND`; el segundo es el que no depende de la verificación de dominio. Los
enlaces llegan a la UI por un `LinkInbox` (canal conflated, se consumen una vez);
en TV, `MainActivity` reenvía el intent a `TvActivity` y esta lo trata igual.

## Sesión

La autenticación no devuelve un token: deja una cookie (`A3PSID`) que el
`CookieJar` persistente del cliente recoge y reparte. Eso hace que la sesión no
haya que pasarla por ningún sitio: catálogo, imágenes y manifiestos la llevan sin
que nadie más se entere, y el contenido `required_registered` deja de bloquearse.

El jar vive en `data/SessionCookieJar.kt` y aplica dos reglas: solo https y solo
`atresplayer.com`. La contraseña no se guarda en ningún momento.

## Red y datos

`AtresplayerHostPolicy` (dominio) es la única allowlist: solo HTTPS, puerto
estándar, sin credenciales embebidas y host de `atresplayer.com`,
de la lista blanca (`DEFAULT_ROOTS` en `AtresplayerHostPolicy`). La aplican el cliente HTTPS en cada salto de
redirección (también al elevar `http://` a HTTPS) y las URLs de imagen.
`SafeHttpsClient` corre sobre un único `OkHttpClient` compartido con Coil (una
conexión HTTP/2 multiplexada para catálogo e imágenes, gzip, pool), limita el
tamaño de respuesta y usa los certificados del sistema. La Network Security
Config impide cualquier salto en claro. El pipeline de Media3 descarga los
segmentos por su cuenta desde el mismo host del manifiesto.

Los manifiestos de portada se cachean dos minutos y las filas cinco. Con copia
local, la petición lleva `If-None-Match`: la API responde 304 si no ha cambiado y
la copia vuelve a contar como fresca sin descargar nada. Si falla la red se admite
una copia de hasta 24 horas y la UI la marca como antigua.

## Cuándo extraer módulos

Solo extraeremos un módulo Gradle cuando exista al menos una de estas razones:

1. frontera de seguridad o API que deba ser imposible atravesar;
2. tiempo de compilación que mejore de forma medible;
3. reutilización real por otro artefacto;
4. equipo o ciclo de entrega independiente.

Los candidatos naturales, cuando se implementen, son reproducción/descargas y
cuenta. No se crean por anticipado.

## La ficha: pestañas, detalles y reparto

La ficha de un formato y la de **cada capítulo** comparten estructura: cabecera con el
programa, tres pestañas desplazables (Capítulos · Más vídeos · Detalles) y un solo
scroll por pestaña. Desde la ficha de un capítulo se salta a otro de la misma serie,
con el que se está viendo marcado, sin volver atrás. En TV no hay pestañas: los
mismos bloques van en secciones, con el mando en la mano.

- **Detalles** es una sola pestaña con todo lo de consulta: sinopsis plegable, filas
  etiqueta/valor (canal con su logo, año, género, categoría, edad, título original),
  las etiquetas navegables y el **reparto en carrusel con "ver todos" al final**, que
  lo despliega en una rejilla centrada. La sinopsis vive sólo aquí: en la cabecera
  salía dos veces.
- **El reparto no se pierde por el límite de filas.** Las fichas publican muchas filas
  y la de "Caras" podía quedar fuera del `take`: el reparto desaparecía sin decir
  nada. Ahora se conserva siempre, respetando el orden de la ficha.
- **El logo del canal sale del canal**, resuelto por su id: el `logoURL` de un ítem es
  la grafía del formato, y usarlo ponía el nombre del programa donde va el del canal.
- **Etiquetas**: las categorías (`GENRE`) y las colecciones (`KEYWORD`) navegan a su
  listado; las que la API publica sin enlace no se enseñan, que un chip muerto es una
  promesa incumplida.
- **Ocultar el texto de una tarjeta son dos campos**: el del ítem **y** el de su fila
  (`useHideTextRow`), con un AND, como la app oficial.
- **El destacado no lleva etiqueta de directo**: la lleva en las filas, donde informa
  de la tarjeta; sobre el arte editorial competía con el título.

### Espaciado y tipografía

Retícula de Material 3: **16dp** de margen lateral en pantallas compactas y la escala
de **4dp** (4/8/12/16/24) para huecos y separaciones. Un rótulo de fila y sus tarjetas
van separados: sin hueco, un título de dos líneas se veía pegado. La columna de
etiquetas lleva su hueco antes del valor.

Dos guardas lo sostienen: `SpacingScaleTest` revisa las fuentes y falla si un
`padding`, un `spacedBy` o un `Spacer` no es múltiplo de 4 (diciendo archivo y línea),
y `FichaSpacingTest` mide posiciones reales sobre la pantalla dibujada.

## Buenas prácticas: qué se cumple y con qué evidencia

Repaso de las prácticas de Kotlin/Android (corrutinas, Flow, Compose, nulos, fugas,
arquitectura, clases selladas). Lo que ya se cumple no se toca; lo que se cumple por
otra vía queda escrito para que no se "arregle" dos veces.

- **Corrutinas**: nada de `GlobalScope` ni de `Job()` suelto; `CancellationException`
  se vuelve a lanzar en cada `catch`; los planificadores son los que tocan (IO para red
  y disco). El ámbito de las filas de una pantalla (`SectionsScope`) es **hijo** del
  ViewModel, se cancela al recargar y en `onCleared`, y `SupervisorJob` evita que una
  fila caída se lleve las demás: antes cada ViewModel lo construía a mano y no lo
  apagaba.
- **Flow**: el estado es `StateFlow` expuesto como `StateFlow` y se recoge con
  `collectAsStateWithLifecycle`. No hay `flow { }` a mano, así que las trampas de flujo
  frío/caliente y de `flowOn` no aplican: la carga es `suspend` + `withContext(IO)`.
- **Compose**: `@Immutable` y memorizar lambdas **no hacen falta aquí**, y está medido
  en `ComposeStabilityTest`. Con strong skipping (por defecto con el compilador de
  Compose de Kotlin 2.x) los parámetros inestables se comparan por instancia y los
  lambdas se memorizan solos: el test pasa con un modelo sin anotar, con lista dentro y
  con un lambda nuevo en cada recomposición del padre. Si alguien desactiva strong
  skipping, ese test falla y entonces sí habrá que anotar; hacerlo ahora sería meter
  `androidx.compose.runtime` en la capa de dominio sin ganar nada. (Un lambda que
  captura estado mutable sí obliga a recomponer, y es correcto: ese lambda cambia.)
- **Nulos y fugas**: sin `!!` ni `lateinit` en producción; `CatalogActions` guarda el
  **contexto de la aplicación** y lanza el reproductor con `FLAG_ACTIVITY_NEW_TASK`,
  porque corre dentro de corrutinas; `AppContainer` recibe `applicationContext`; el
  reproductor quita su listener del controlador.
- **Arquitectura y estado**: los ViewModels no exponen estado mutable; la carga se
  modela con sellados (`ProgramBody`, `LoadError`, `PlaybackDecision`, `SectionState`,
  `Destination`) y los `when` son exhaustivos. Qué fila es "el contenido de un formato"
  es una regla del catálogo y vive en `AtresplayerUrls.formatContentUrl`, con tests.
- **No aplica (y por qué)**: `ensureActive`/`yield` (no hay bucles de cálculo) y
  `NonCancellable` (no hay limpieza con IO en `finally`). Las peticiones de OkHttp sí
  usan `runInterruptible(Dispatchers.IO)` con cancelación de `Call` en
  `SafeHttpsClient`, y `loadExplore` paraleliza sus tres fuentes con `async`.
