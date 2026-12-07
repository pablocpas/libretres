# Contratos HTTP y modelo canónico

Qué pide la app, qué devuelve la API y en qué modelo del dominio se convierte.
Todo lo aquí descrito es el uso de la API pública tal como lo hace la aplicación
oficial (interoperabilidad, art. 100 LPI). La ingeniería inversa completa, con
los detalles del APK y las comprobaciones en vivo, está en
[API.md](API.md) y en el cliente de referencia
[`atresplayer_client.py`](atresplayer_client.py).

## Hosts y cabeceras

| Host | Uso |
|---|---|
| `api.atresplayer.com` | catálogo (`client/v1/*`), reproductor (`player/v1/*`) |
| `imagenes.atresplayer.com` | imágenes |
| `properties.atresplayer.com` | propiedades remotas (logos y colores de canal) |
| `nogeovod-fy` / `voddash-fy`.atresmedia.com | manifiestos VOD (HLS / DASH) |
| `atres-live.atresmedia.com` | manifiestos de directo |

Cabeceras `User-Agent` iguales a las de la app oficial (versión vigente, 5.33.1) en cada tipo de
petición (`OfficialClient`):

| Peticiones | User-Agent |
| --- | --- |
| API y cuentas | `atresplayer-native-android-5.33.1` |
| Manifiestos y segmentos de vídeo | `PlayerTransversalA3Media/5.33.1 (Linux;Android <versión>) AndroidXMedia3/1.8.0` |
| Imágenes | el `http.agent` del sistema (`Dalvik/2.1.0 (Linux; U; Android …)`) |

No hay `Authorization`: el catálogo gratuito no necesita sesión, y la sesión de
una cuenta va por la cookie `A3PSID`.

La API no recibe `Accept` (Retrofit no lo pone) y las imágenes van sin cookies.

La URL del reproductor lleva los parámetros de la oficial, calculados con sus
propiedades remotas (`OfficialPlayerQuery`):

| Cliente | Parámetros | Propiedades |
| --- | --- | --- |
| App | `?NODRM=true&usp=true&device=mobile` (`smarttv` en TV) | `drm.android`, `drm.excludedDRMAndroidDevices.model`, `uspDisable`, `dynamicPatternDevices.<aparato>` |
| Web | `?usp=true&device=desktop&NODRM=true` (`mobile` en móvil y tableta) | `drm` (`web.<navegador o sistema>`), `dynamicPatternDevices` |

La respuesta trae las mismas fuentes sin DRM que la URL sin parámetros.

## Endpoints que usa la app

### Portadas y filas

| Ruta | Modelo | Notas |
|---|---|---|
| `client/v1/page/channel/{id}` | `HomeFeed` + `HomeRow` | portada raíz (`5a6b32667ed1a834493ec03b`), de canal y de categoría (`?categoryId=`) |
| `client/v1/page/live/{canal}` | `HomeFeed` | página de un directo |
| `client/v1/page/u7d/{canal}` | `HomeFeed` | últimos 7 días |
| `client/v1/page/programming` | `HomeFeed` | menú de la parrilla |
| `client/v1/row/{id}` | `CatalogModule` | contenido de una fila; `pageInfo` da las páginas |
| `client/v1/row/live` | `CatalogModule` | qué se está emitiendo ahora |
| `client/v1/row/programming/{canal}?date=dd-MM-yyyy` | `List<ProgrammingEntry>` | EPG del día |
| `client/v1/row/search?entityType=…&text=…&page=&size=` | `CatalogPage` | búsqueda por tipo |

### Fichas

| Ruta | Modelo | Notas |
|---|---|---|
| `client/v1/page/format/{id}` (`?seasonId=`) | `PageDetail` → `FormatDetail` | temporadas y la fila de episodios |
| `client/v1/page/episode/{id}` | `PageDetail` | `urlVideo`, `urlNextVideo` |
| `client/v1/page/video/{id}` | `PageDetail` | clips y extras |
| `client/v1/page/recording/{id}` | `PageDetail` | grabaciones de los últimos 7 días |

### Menús

| Ruta | Modelo |
|---|---|
| `client/v1/page/search` | `List<SearchEntity>` (pestañas del buscador) |
| `client/v1/info/channels` | `List<ExploreEntry>` (canales) |
| `client/v1/info/categories/{canal}` | `List<ExploreEntry>` (categorías) |
| `client/v1/info/u7d` | `List<ExploreEntry>` (últimos 7 días por canal) |
| `properties/v1/find/properties?key=channels` | `List<Channel>` (color y logos) |

`channels` publica **dos** logos por canal: `imageURL` en color y `whiteImageURL` en
blanco. Las tarjetas pintan el fondo con el color de marca, así que usan el blanco:
el de color sobre su propio color es invisible.

### Cuenta

| Ruta | Uso |
|---|---|
| `account.atresplayer.com/auth/v1/login` | `POST` form `username=&password=`; la sesión llega en `Set-Cookie` |
| `account.atresplayer.com/auth/v1/logout` | `GET`; cierra la sesión en el servidor |
| `account.atresplayer.com/user/v1/me` | perfil (`email`, `name`, `avatar.url`) |

La sesión **no** es un token en la respuesta: es la cookie `A3PSID` que el
servidor deja en el `Set-Cookie` del login. La app la guarda con un `CookieJar`
persistente, de modo que viaja sola en todas las peticiones a `*.atresplayer.com`
(catálogo, imágenes y manifiestos).

Detalles que importan:

- **Solo https y solo `atresplayer.com`.** Cualquier otra cookie se descarta, así
  que la sesión no se envía a terceros ni por un canal en claro.
- El login responde desde `account.atresplayer.com` y el manifiesto se pide a
  `api.atresplayer.com`. Si el servidor marcara `A3PSID` como cookie de un solo
  host, no llegaría a la API: se ensancha a `.atresplayer.com` **solo** para las
  cookies de sesión conocidas (`A3PSID`, `ATPSESSION`).
- Errores del login, con el mismo campo `error` del resto de la API:

| HTTP | `error` | Significado |
|---|---|---|
| 401 | `invalid_grant` | usuario o contraseña incorrectos |
| 400 | `invalid_request` | faltan datos |
| 401 | `unauthorized` | `user/v1/me` sin sesión válida |

La contraseña se usa para el `POST` y se descarta: no se guarda ni se registra.

### Reproducción

| Ruta | Modelo |
|---|---|
| `player/v1/{episode\|video\|live\|recording}/{id}` | `PlayerPayload` |
| `client/v1/url?href=/ruta/web/` | `ResolvedLink` (resuelve enlaces entrantes) |

Se pide **sin caché**: los manifiestos van firmados (`pulse`) o llevan ventana
temporal y caducan en minutos.

## El modelo canónico

Toda respuesta se convierte a un puñado de tipos pequeños antes de llegar a la
UI; ninguno expone el JSON.

| Tipo | De dónde sale |
|---|---|
| `CatalogItem` | un `itemRows[]`, o la raíz de una ficha |
| `HomeRow` | un `rows[]`: `type` → `RowLayout`, `rowSize` → `RowSize` |
| `HomeFeed` | una página completa |
| `CatalogModule` | una fila con sus `itemRows` y `pageInfo` |
| `PageDetail` | una ficha: ítem, filas, temporadas y `urlVideo` |
| `FormatDetail` / `VideoDetail` | lo que pintan las pantallas de ficha |
| `LiveInfo` | `startTime`, `endTime`, `geoblocked`, `nextProgram` |
| `ProgrammingEntry` | un ítem de la EPG con su franja |
| `Channel` | color, logo y fondo de directo de un canal |
| `PlayerPayload` | fuentes normales, en vivo y start-over |
| `PlaybackDecision` | `Ready(uri, mime, …)` o `Blocked(reason)` |

### Tipos de fila → presentación

El mapa vive en `AtresplayerJsonParser.layoutFor` y sigue el de la app oficial
(`ItemRowRenderTypeResolver`):

| `type` | `RowLayout` |
|---|---|
| `HIGHLIGHT`, `HIGHLIGHT_PREMIUM` | `HERO` (carrusel a ancho completo) |
| `VERTICAL_*`, `FORMAT`, `PREMIERE`, `SHORT`, `EDITORIALAGGREGATOR*`, `RECORD*`, `DOWNLOAD` | `POSTER` |
| `EPISODE`, `VIDEO`, `NEWS`, `CONTINUEWATCHING`, `WATCHING`, `LIVE`, `LIVE_CHANNEL`, `PROGRAMMING`, `U7D`, `HORIZONTAL_*`, `EPISODES_AND_CLIPS*` | `LANDSCAPE` |
| `SQUARE`, `FACES`, `*_SECTION` | `SQUARE` |
| `MOSAIC*`, `IMAGE`, `IMAGE_CLEAR`, `VERTICAL_IMAGE`, `VERTICAL_INFO` | `MOSAIC` |
| `TOP_10` | `RANKED` (con su posición) |
| `CHANNELS` | `CHANNEL` (logo y color del canal) |
| `TAGS`, `CATEGORY`, `GENRE`, `KEYWORD` | `CATEGORY` (accesos con solo título) |
| `PROMOTION`, `OFFERS` | `PROMOTION` |
| `MESSAGE`, `ADV`, `LOADING` | `NONE` (no se pinta) |

`rowSize` (`S`/`M`/`L`/`XL`, por defecto `L`) decide el tamaño de las tarjetas.

### Campos del ítem

El DTO real de un ítem de fila es `RowItemDTO`. Además de los que ya se usaban, la
app representa estos, **comprobados contra la API en vivo** (496 ítems recorridos):

| Campo | Veces | Para qué se usa |
|---|---|---|
| `tagType` | 28 | pegatina editorial: `ORIGINAL`, `EXCLUSIVE`, `NOVELTY`, `PREVIEW` → "Original", "Exclusivo", "Novedad", "Preestreno" |
| `hideTextRow` | 16 | la API pide no escribir texto bajo la tarjeta: la imagen ya lleva el rótulo (pasa en el carrusel) |
| `stickerU7D` | 10 | pegatina de los últimos 7 días ("Emitido en TV") |
| `aggregatorType` | 20 | presentación que declara una colección (`ROW`/`GRID`); hoy solo llega `ROW` |
| `packageId` | 41 | qué paquete desbloquea el contenido |
| `audio`, `podcast`, `videoPodcast` | 22 | pódcast |
| `vertical` | 10 | vídeo vertical: la ventana flotante también lo es |

Y se leen aunque en estos endpoints **no aparezcan** (vienen de la ficha o de las
filas de la cuenta, que piden sesión): `progress` (el de "Seguir viendo"),
`seasonEpNumber` ("T1 E8" ya montado) y `productionYear`.

Se ignoran **a propósito**, con motivo: `notDownloadable` (no hay descargas),
`rightsBroadcast` (la app no emite), `leadIn` y `pretitle` (solo los publican las
noticias, que no se abren en la app) y los textos y enlaces de las cáscaras de la
app oficial (`buttonText`, `captionText`, `customTextSmartTV`, `lowercaseText`,
`linkSmartTV`, `fixedTextSmartTV` —que es literalmente el texto de un error suyo—,
`imageFormat`).

### Una película publica su vídeo como "episodio"

`row/search?entityType=ATPEpisode&formatId={id}` en una película devuelve **un solo
elemento**: su propio vídeo, con `monoChapter: true` y `linkFormat` apuntando al
mismo formato. La ficha lo listaba, así que una película parecía una carpeta con dos
niveles: "Pagafantas" y, debajo, otra vez "Pagafantas", con botón de reproducir en
los dos.

La lista sigue siendo la que decide qué reproduce el botón grande —una película sin
historial tiene que poder empezar—, pero cuando es un único vídeo del propio formato
no se pinta.

### El programa de un episodio: `format` y `subTitle`

La ficha de un episodio o un clip se encabeza con **el programa**, no con el título
del episodio. La app oficial lo hace así (`partial_episode_detail_view.xml` pone
`tv_title_format` a 24sp, el texto más grande, **antes** de `tv_title_episode`).

De dónde sale el programa:

- En un ítem de fila: `subTitle` ("El Hormiguero"). Sólo lo publican los ítems
  `EPISODE` y `VIDEO`, y en los dos es el programa.
- En la página: `format.title` (y `format.id`, que es el `formatId` de verdad).

`linkFormat.title`, que es de donde se leía, **no existe** en esos ítems: el título
salía siempre nulo y la ficha decía sólo "Julio Iglesias Jr.".

En la misma página de episodio vienen `currentSeason.title` ("Temporada 16") y
`genres` (**una lista**); el `genre` suelto sólo lo publican los formatos, así que
las fichas de episodio se quedaban **sin género**.

### Campos que la API publica con dos formas

El mismo campo llega como objeto en unas respuestas y como texto (o número) en
otras. Leerlo de una sola forma da un nulo silencioso:

| Campo | Objeto | Texto/número |
|---|---|---|
| `category` | `{title, link}` (episodios) | `"Programas"` (formatos) |
| `format` | `{id, title, link}` (episodios) | `"El Hormiguero"` |
| `channel` | `{id, title, link}` | el id del canal |
| `publicationDate` | — | ms (`1516974694183`) o ISO (`"2026-09-17"`) |
| `seasonNumber` | — | número (`17`) o `"Temporada 16"` |

### Ocultar el texto de una tarjeta son dos campos, no uno

`hideTextRow` (del ítem) **no decide solo**: `ItemRowMapperImpl` lo combina con el
`useHideTextRow` de la fila (`d(z4, flag)` es `z4 && flag`, y `z4` es el de la fila).
Mirando solo el ítem, "Capítulos destacados" se quedaba con dos tarjetas sin título
entre otras que sí lo llevaban, porque esa fila publica `useHideTextRow: false`.

Comprobado con dos respuestas reales que traen **el mismo ítem** ("Julio Iglesias
Jr.") con resultados opuestos: en `Destacado - Home Atresplayer` se ve su título y
en `Destacados` no.

`hideTitle`, en cambio, va en la fila y decide si esa fila lleva rótulo (10 de las
49 filas de la portada lo piden, con nombres internos como "Destacado - Home
Atresplayer" o "Disney Genérico").

### La página de una temporada no es la del formato

`page/format/{id}?seasonId={sid}` devuelve una página que **se titula como la
temporada** ("Temporada 16") y que sólo trae `title`, `image`, `rows` y `seasons`:
sin sinopsis, sin género, sin edad, sin canal. Por eso la ficha conserva lo que ya
sabía y sólo acepta el título de la página cuando es el del formato, no el de la
temporada. Comprobado sobre 17 formatos con varias temporadas.

### `contentId` no es el recurso

En una fila de mosaico las tarjetas pueden ser del **mismo** formato con imágenes
distintas: en la fila real "Cara al show" los cinco ítems tienen `contentId`
distinto y el mismo `link.href` (`page/format/699c…`). Por eso el id para navegar y
reproducir es el del `href` (`CatalogItem.resourceId`), y `contentId` sólo
identifica la tarjeta dentro de su fila (`CatalogItem.id`, clave de lista).

### Títulos

Algunos ítems llegan con el nombre que Atresmedia le puso a la **fila** en su CMS,
no al contenido: `Row mosaico - Cara al show - Marc Giró`, `Row mosaico - Género -
Comedia`. Se limpia el prefijo conocido antes de enseñarlo (`cleanTitle`).

Los ítems de tipo `PROMOTION` (los planes de suscripción con Disney+) no tienen
página ni vídeo: son publicidad y se descartan con el resto de enlaces externos.

### Imágenes

`image.images.<RECORTE>.path` es un **directorio**; se le añade el tamaño con la
extensión: `…/720x540.jpg`. Tamaños que usa la app (`ImageSizes`), tomados de
`com.a3.sgt.ui.util.Crops`: `170x170`, `265x466`, `360x640`, `480x270`,
`480x480`, `720x960`, `960x540`, `1920x960`.

Recortes que se leen: `HORIZONTAL`, `HORIZONTAL_CLEAN`, `VERTICAL`,
`VERTICAL_CLEAN`, `SQUARE`, `CHARACTER`. Cuando un ítem no publica el recorte que
pide su presentación, se cae al que tenga, siempre con la medida de la presentación
(`CatalogItem.imageFor`).

### Fuentes de reproducción

| `type` | Qué es | ¿Se usa? |
|---|---|---|
| `application/vnd.apple.mpegurl` | HLS (fMP4/TS) | **sí, la preferida** |
| `application/dash+xml` | MPEG-DASH | sí, si no hay HLS |
| `application/dashvo+xml` | DASH con audio original | solo como último recurso |
| `application/hls+legacy`, `+legacyv3` | HLS antiguo | solo como último recurso |
| `application/hls+ssai`, `dash+ssai` | con publicidad insertada | **no** |
| cualquiera con `drm.widevine` | protegida | **no** |

El orden lo decide `PlaybackSourcePolicy`. Si todas las fuentes llevan Widevine,
la app explica que el contenido está protegido y no lo reproduce.

**Cuidado con el MIME.** La API publica `application/vnd.apple.mpegurl`, que
Media3 **no** reconoce: `Util.inferContentTypeForUriAndMimeType` sólo mapea
`application/x-mpegURL` a HLS y `application/dash+xml` a DASH, y cualquier otro
valor cae en `CONTENT_TYPE_OTHER`, es decir, se intenta reproducir el manifiesto
como archivo progresivo y falla. Hay que traducir el tipo antes de construir el
`MediaItem` (`PlaybackSourcePolicy.media3MimeType`). Sin esa traducción el
catálogo se ve pero no se reproduce nada.

## Códigos de error

Un mismo **403** significa dos cosas distintas y sólo el campo `error` del
cuerpo las separa. Confundirlas da mensajes falsos: contenido gratuito
anunciado como premium.

| HTTP | `error` | Significado | Qué hace la app |
|---|---|---|---|
| 401 | — | sesión no válida | `Blocked(LOGIN_REQUIRED)` |
| 403 | `required_registered` | **gratuito, pero pide cuenta** | `Blocked(LOGIN_REQUIRED)` |
| 403 | `required_paid` | suscripción de pago | `Blocked(SUBSCRIPTION_REQUIRED)` |
| 403 | (sin `error`) | no queda nada en claro | `Blocked(NO_SOURCE)` |
| 403 en la CDN | — | geobloqueo (la firma lleva el país) | el reproductor lo explica |
| 404 | — | `resolveWebPath` devuelve `null`; en el resto, error de carga | error de carga |
| 5xx | — | error del servidor | error de carga con reintento |
| sin red | — | — | copia local marcada como antigua; si no hay, `LoadError.Offline` |

Medido el 19-09-2026 sobre los 105 ítems reproducibles distintos de la portada
principal: **69 en claro**, **26 piden cuenta gratuita** y **10 son premium**.

## Cómo se evita volver a equivocarse con el modelo

Los fallos más caros no han sido excepciones, sino valores que caían en un "por
defecto" silencioso: un tipo de fila que se pintaba como póster por casualidad, un
recorte de imagen que se ignoraba, un tipo de fuente que Media3 no entendía, un
campo con significado que nadie leía. Ninguno da error; todos se ven como algo peor
de lo que debería.

`ApiModelCoverageTest` recorre las respuestas reales y **falla si la API publica
algo que el modelo no representa**: un tipo de fila, un `type`/`pageType` de ítem,
un recorte de imagen, un tipo de fuente o un campo de ítem que nadie lee. Cuando eso
pasa hay que decidir: representarlo o añadirlo a la lista de ignorados **con su
motivo** (hoy: `notDownloadable`, `rightsBroadcast`, `hideTextRow`, `tagType`).

El test también se vigila a sí mismo: si no encuentra las fixtures, falla en vez de
pasar sin comprobar nada.

## Cómo se comprueba

`app/src/test/resources/api/` guarda respuestas reales de la API (22 documentos:
portadas, filas, fichas, menús, propiedades y respuestas de reproducción).
`AtresplayerApiFixturesTest` las pasa por el parser y por la política de fuentes,
así que un cambio de forma en la API se ve como un test roto en vez de como una
pantalla vacía en el móvil.

Para volver a capturarlas cuando la API cambie, con
[`atresplayer_client.py`](atresplayer_client.py) o cualquier cliente HTTP:

```bash
curl -H 'User-Agent: atresplayer-native-android-5.33.1' \
  'https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b' \
  -o app/src/test/resources/api/feed_home.json
```

## Qué se descarta

`itemRows` puede traer ítems que sólo publican una URL web (`url`), sin `link.href`:
son las noticias (`ATPNews`) y las promociones. Se descartan al parsear, porque
abrir un navegador desde una tarjeta del catálogo no es lo que espera nadie. La
regla es general: **sin página ni vídeo, el ítem no se muestra**. En la parrilla
(EPG) no se aplica: las emisiones en curso vienen a menudo sin enlace.

## Qué NO hace la app

- No implementa ni integra descifrado DRM: descarta las fuentes con Widevine.
- No se autentica: el contenido gratuito no lo necesita y el premium no se sirve
  sin suscripción de pago.
- No descarga contenido para consumo offline.
- No envía telemetría (Conviva, Comscore, Freewheel, Youbora…): esos bloques de
  la respuesta se ignoran.
