# Atresplayer — API interna (ingeniería inversa de la app Android 5.32.2)

Documento de referencia para construir un cliente libre de Atresplayer.
Obtenido descompilando `atresplayer-5-32-2.xapk` (paquete `com.a3.sgt`) con jadx 1.5.1
y contrastando cada endpoint contra la API real el 19-09-2026.

> **Alcance.** Todo lo aquí descrito es uso de la API pública tal como la usa la app
> oficial (interoperabilidad, art. 100 LPI). No se documenta ni se elude ningún DRM:
> el cliente libre debe **ignorar** las fuentes que traigan `drm.widevine` y reproducir
> solo las que vienen en claro, que son todas las gratuitas comprobadas (VOD y directos).

---

## 1. Cómo se ha obtenido

```bash
# Desempaquetar el XAPK (es un zip con varios APK split)
unzip atresplayer-5-32-2.xapk com.a3.sgt.apk -d xapk/

# Descompilar (jadx 1.5.1 → tools/jadx)
tools/jadx/bin/jadx -d decompiled -j 8 --no-imports --show-bad-code xapk/com.a3.sgt.apk
```

Código propio de Atresmedia (el resto son librerías):

| Paquete | Contenido |
|---|---|
| `com.atresmedia.atresplayercore.data` | Capa de red: interfaces Retrofit (`repository/*Service.java`), DTOs (`entity/`), interceptores (`comm/`), `BuildConfig` con las URLs base |
| `com.atresmedia.atresplayercore.usecase` | Lógica de negocio (`usecase/`), enums (`util/DeviceType`) |
| `com.a3.sgt.data.api` | API legacy (`A3PApiInterface`, `A3PApi`, `ApiStaticUrl`) |
| `com.a3.sgt.data.DataManager` | Orquestación: aquí se ve cómo se encadenan las llamadas |
| `com.a3.sgt.ui` | UI Android (no interesa para el cliente) |

Ficheros clave:

- `decompiled/sources/com/atresmedia/atresplayercore/data/BuildConfig.java` — URLs base
- `.../data/repository/AtresplayerService.java` — catálogo, filas, páginas
- `.../data/repository/PlayerService.java` — obtención del vídeo
- `.../data/repository/LoginService.java` — autenticación (base `account.atresplayer.com`)
- `.../data/repository/UserService.java`, `MyAtresplayerService.java` — seguir, progreso
- `.../data/repository/PropertiesService.java` — feature flags remotos
- `.../data/comm/UserAgentInterceptor.java`, `RequestInterceptor.java`, `MyPersistentCookieJar.java`
- `.../data/entity/PlayerVideoDTO.java`, `SourceDTO.java`, `PageEpisodeDTO.java`, `RowDTO.java`

Reproductor: Bitmovin (con ExoPlayer debajo), Broadpeak para SSAI, Conviva/Comscore/Freewheel para métricas y publicidad.

---

## 2. Hosts y convenciones HTTP

| Host | Uso |
|---|---|
| `https://api.atresplayer.com/` | Catálogo (`client/v1/*`), reproductor (`player/v1/*`), usuario (`atpuser/v1/*`), control de concurrencia (`pc/v1/*`), pagos (`purchases/v1/*`) |
| `https://account.atresplayer.com/` | Login/registro/cuenta (`auth/v1/*`, `user/v1/*`) |
| `https://properties.atresplayer.com/properties/v1/find/properties?key=…` | Feature flags remotos |
| `https://programming.atresplayer.com/` | Caché de parrilla (`programmingCacheUrl.liveTVChannel`) |
| `https://imagenes.atresplayer.com/` | Imágenes |
| `https://statics.atresmedia.com/` | Estáticos (logos, legales) |
| `https://nogeovod-fy.atresmedia.com/`, `voddash-fy.atresmedia.com` | CDN VOD (HLS / DASH) |
| `https://atres-live.atresmedia.com/`, `atres-live-ssai.atresmedia.com` | CDN directos (con y sin anuncios insertados) |
| `https://atres-live.atresmedia.com/my-ip` | Comprobación de IP/geo |

### Cabeceras

- **`User-Agent: atresplayer-native-android-<versión>`** — p. ej.
  `atresplayer-native-android-<versión>` (hoy 5.33.1, la de `checkVersion`). Lo pone `UserAgentInterceptor` en todas las
  peticiones: el recurso `user_agent_constant` («atresplayer-native-android-») más
  el `versionName`. «atresplayer-native-» es solo el respaldo si falta el recurso.
  El vídeo lo pide ExoMedia con `PlayerTransversalA3Media/<versión> (Linux;Android
  <versión de Android>) AndroidXMedia3/1.8.0`, y las imágenes Glide con el
  `http.agent` del sistema. Los endpoints públicos
  responden también con otros UA, pero conviene imitarlo.
- No hay `Authorization`. **La sesión va por cookie**:
  - `A3PSID` — cookie de sesión actual (`MyPersistentCookieJar.APPLICATION_COOKIE_SESSION_KEY`)
  - `ATPSESSION` — nombre antiguo, aún reconocido
- Sin certificate pinning real (`CertificatePinner.Builder().a("", "")`): se puede
  interceptar tráfico con mitmproxy sin parchear la app.
- Todas las respuestas son JSON. Errores con forma `{"error": "<código>", "error_description": "…"}`.

### Códigos de error que trata `RequestInterceptor`

| HTTP | `error` | `error_description` | Significado |
|---|---|---|---|
| 400 (account) | `invalid_credentials` | `Invalid password` | Contraseña incorrecta |
| 401 | `unauthorized` | `User not authorized` | Necesita login / premium |
| 401 | `invalid_grant` | `Bad credentials` | Credenciales malas |
| 401 | `invalid_grant` | `Access token is invalid or expired` | Token caducado |
| 401 | `invalid_session` | `Session is invalid or has expired` | Sesión caducada → relogin |
| 401 (login/pin) | `invalid_pin` | `PIN is not found or it has expired` | PIN de TV caducado |
| 403 (player) | `required_paid` | `Required paid` | Contenido premium sin suscripción |
| 500 | `internal_error` | `Unexpected error` | P. ej. `row/search` sin `entityType` |

---

## 3. Modelo de navegación: páginas y filas

La API es **hipermedia**: casi todo devuelve `link.href` absolutos que hay que seguir.
Hay dos tipos de recurso:

- **Página** (`client/v1/page/...`): tiene `rows[]`, cada una con `type`, `title`, `href`.
- **Fila** (`client/v1/row/...`): tiene `itemRows[]` y opcionalmente `pageInfo` para paginar.

### 3.1 IDs fijos útiles

| Cosa | ID |
|---|---|
| Home (canal "atresplayer") | `5a6b32667ed1a834493ec03b` |
| Categoría Premium | `605b306f7ed1a86f42397281` |
| Antena 3 | `5a6a165a7ed1a834493ebf6a` |
| laSexta | `5a6a172c7ed1a834493ebf6b` |
| Neox | `5a6a17da7ed1a834493ebf6d` |
| Nova | `5a6a180b7ed1a834493ebf6e` |
| Mega | `5a6a18357ed1a834493ebf6f` |
| Atreseries | `5a6a189a7ed1a834493ebf70` |

La lista completa de canales con color y logos: `properties?key=channels`.

### 3.2 Endpoints de catálogo (`AtresplayerService`, `ApiStaticUrl`)

Base `https://api.atresplayer.com/`. Todos `GET`, sin login salvo donde se indica.

| Ruta | Descripción |
|---|---|
| `client/v1/page/channel/{channelId}` | Home de un canal. Home general = `channel/5a6b32667ed1a834493ec03b`. Admite `?categoryId=…&customPage=true` |
| `client/v1/page/format/{formatId}` | Ficha de programa/serie. `?seasonId=…` para una temporada |
| `client/v1/page/episode/{episodeId}` | Ficha de episodio → contiene `urlVideo` |
| `client/v1/page/clip/{clipId}` | Ficha de clip |
| `client/v1/page/live/{channelId}` | Página del directo de un canal → `urlVideo`, `urlVideoStartOver` |
| `client/v1/page/live` | Página "Directos" |
| `client/v1/page/programming` | Página "Programación" (lista filas `PROGRAMMING` por canal) |
| `client/v1/page/u7d` | Últimos 7 días |
| `client/v1/page/search` | Página de búsqueda: devuelve las filas de búsqueda por tipo |
| `client/v1/page/genre/{genreId}` · `page/keyword/{id}` · `page/tag/{id}` | Listados por género/keyword/tag |
| `client/v1/page/vertical` | Contenido vertical (shorts) |
| `client/v1/url?href=/ruta/web/` | **Resolver**: convierte una URL de la web en su `href` de API. También `?formatId=&seasonNumber=&episodeNumber=` |
| `client/v1/row/{rowId}` | Una fila. Paginación: `?page=N&size=M&sortType=…` |
| `client/v1/row/live` | Fila con todos los directos ahora mismo |
| `client/v1/row/live/{channelId}` | Directos de un canal (incluye FAST channels) |
| `client/v1/row/programming/{channelId}?date=dd-MM-yyyy` | **EPG** del canal para un día |
| `client/v1/row/search?entityType=…&text=…&page=&size=&sortType=` | Búsqueda (ver 3.4) |
| `client/v1/row/recommended?context=home&contentType=ATPFormat&vb=v2` | Recomendados |
| `client/v1/row/androidPreview` | Fila destacada Android |
| `client/v1/row/continueWatching` | Seguir viendo (**login**) |
| `client/v1/row/following` | Programas seguidos (**login**) |
| `client/v1/row/recording` | Grabaciones (**login**) |
| `client/v1/info/channel-grouper-container` | Agrupadores de canales para la parrilla (TV / radio) |
| `client/v1/jsonld/format/{id}` | Metadatos schema.org |
| `client/v1/time` | Hora del servidor |

### 3.3 Estructura de una página / fila

Página (`PageDTO` / `PageEpisodeDTO` / `PageLiveDTO`):

```jsonc
{
  "id": "…", "title": "…", "description": "…", "pageType": "EPISODE|FORMAT|LIVE|CHANNEL|…",
  "image": { "pathHorizontal": "…", "pathVertical": "…", "images": { "HORIZONTAL": {"path": "…"}, … } },
  "rows": [ { "type": "EPISODE", "title": "Capítulos", "href": "https://api…/row/…" }, … ],
  "self": { "url": "/antena3/…/", "href": "https://api…/page/episode/…", "pageType": "EPISODE" },
  "mainChannel": "5a6a165a…",
  // Episodio:
  "urlVideo": "https://api.atresplayer.com/player/v1/episode/{id}",
  "urlNextVideo": "…", "urlPreviousVideo": "…",
  "seasons": [ { "title": "Temporada 16", "link": { "href": "…?seasonId=…" } } ],
  "numberOfEpisode": 3, "duration": 4200, "ageRating": "+12", "maxQuality": "HD 720",
  "drm": true|false|null,           // avisa si el contenido va con DRM
  "open": true|false|null,          // gratuito sin login
  "packages": [ … ],                // paquetes premium requeridos, si aplica
  "notDownloadable": false,
  "nationalFlowState" / "internationalFlowState": "…",  // disponibilidad geográfica
  // Directo:
  "urlVideoStartOver": "…", "startOver": true, "linkU7D": {…}
}
```

Fila (`RowDTO`):

```jsonc
{
  "type": "EPISODE|FORMAT|VIDEO|LIVE|PROGRAMMING|HIGHLIGHT|VERTICAL_MIXED|CONTINUEWATCHING|…",
  "title": "…", "href": "…",
  "itemRows": [ {
      "title": "…", "subTitle": "…", "description": "…",
      "type": "EPISODE|FORMAT|CLIP|LIVE|…",
      "contentId": "…", "mainChannel": "…",
      "image": { … },
      "link": { "url": "/web/…/", "href": "https://api…/page/…", "pageType": "…" },
      "linkFormat": { … },
      // en filas de programación/directos:
      "startTime": 1789800000000, "endTime": 1789803600000,   // epoch ms
      "geoblocked": false, "rightsBroadcast": "…", "formatId": "…"
  } ],
  "pageInfo": { "pageNumber": 0, "totalPages": 5, "totalElements": 47, "hasNext": true, "hasPrevious": false, "first": true, "last": false },
  "rowSize": "…", "defaultSortType": "THE_LAST"
}
```

### 3.4 Búsqueda

`GET client/v1/page/search` devuelve las filas disponibles; cada una es
`client/v1/row/search?entityType=<tipo>` a la que se añade `&text=…&page=0&size=20`.

| `entityType` | Qué devuelve |
|---|---|
| `ATPFormat` | Programas / series (añadir `&categoryId=…` para pódcast) |
| `ATPEpisode` | Episodios |
| `ATPVideo` / `ATPClip` / `ATPExtra` | Clips |
| `ATPCharacter` | Caras / personajes |
| `ATPSection` | Secciones de un formato |

Dentro de una ficha de formato, las filas de episodios son también `row/search`
con `&formatId=…` (y `&seasonId=…` si se pide una temporada). Sin `entityType` el
servidor devuelve **500**.

`sortType` observados: `THE_LAST`, y los que devuelva `defaultSortType` de la fila.

### 3.5 Imágenes

`image.images.<TIPO>.path` es un directorio; se le añade el tamaño:

```
https://imagenes.atresplayer.com/atp/clipping/cmsimages01/2026/09/17/<uuid>/720x540.jpg
```

Tipos: `HORIZONTAL`, `HORIZONTAL_CLEAN`, `HORIZONTAL_HIGHLIGHTED`, `VERTICAL`, `VERTICAL_CLEAN`,
`VERTICAL_HIGHLIGHTED`, `SQUARE`, `CHARACTER` (y variantes `_ALTERNATE`, `_LEFT_MARGIN`).

Tamaños usados por la app (`com.a3.sgt.ui.util.Crops`):
`170x170` `265x466` `360x640` `386x217` `480x270` `480x360` `480x480` `600x100`
`720x225` `720x540` `720x960` `720x1280` `1280x720` `1366x300` `1660x364` `1750x750` `1920x960`.

---

## 4. Reproducción

### 4.1 Flujo

```
page/episode/{id}  ──urlVideo──▶  player/v1/episode/{id}[?NODRM=true&device=mobile]  ──sources[]──▶  manifiesto HLS/DASH
page/live/{chId}   ──urlVideo──▶  player/v1/live/{chId}                             ──sourcesLive[]──▶ manifiesto HLS/DASH
```

`PlayerService.getPlayerVideo(@Url urlVideo, @Query("NODRM") Boolean, @Query("usp") Boolean, @Query("device") String)`

Parámetros (todos opcionales; sin ellos la respuesta es idéntica para contenido gratuito):

| Param | Origen en la app | Valor |
|---|---|---|
| `NODRM` | `!drm.android.mobile` (propiedad remota, **actualmente `false`** → la app manda `NODRM=true`) | `true` |
| `device` | `properties?key=dynamicPatternDevices.<androidPhone\|androidTablet\|androidTv\|androidTvAmazon>` | `mobile` (para `androidPhone`) |
| `usp` | `GetUspDisabledUseCase` (según versión de app y propiedad `uspDisable`) | `true`/`false` |
| `download=true` | `getDownloadPlayerVideo` para descargas offline | — |

### 4.2 Respuesta `PlayerVideoDTO`

```jsonc
{
  "id": "…", "titulo": "…", "descripcion": "…", "tipo": "…", "videoType": "…",
  "live": false, "fastChannel": false, "isShort": false, "vertical": false,
  "duration": 4187.0, "progress": 0.0, "ageRating": "+12",
  "maxQuality": "HD 720", "playMaxQuality": 720,
  "imgPoster": "…", "thumbnailUrl": "…", "channel": "…",
  "geoblocked": null,
  "sourcesType": null | "USP",
  "sources": [ { "type": "<mime>", "src": "<url manifiesto>", "drm": null | {"widevine": "<license url>"}, "token": null } ],
  "sourcesLive":      [ … ],   // solo directos: señal en vivo
  "sourcesStartOver": [ … ],   // solo directos: desde el inicio del programa
  "timeVideoStartOver": 123, "startTime": …, "endTime": …,
  "metadataUrl": "…",          // directos: metadatos del programa actual
  "urlHits": "…",              // beacon de métricas (ignorar)
  "concurrent": { … },         // control de reproducciones simultáneas (premium)
  "comscore": {…}, "conviva": {…}, "freewheel": {…}, "heartbeat": {…}, "omniture": {…}, "youbora": {…}  // telemetría (ignorar)
}
```

### 4.3 Tipos de fuente (`sources[].type`)

| `type` | Formato | Notas |
|---|---|---|
| `application/vnd.apple.mpegurl` | HLS (fMP4/TS) | **Preferida.** Master playlist con variantes |
| `application/hls+legacy` · `application/hls+legacyv3` | HLS TS antiguo | Para dispositivos viejos |
| `application/dash+xml` | MPEG-DASH | `manifest_mvtime.mpd` |
| `application/dashvo+xml` | DASH V.O. | Pista de audio original |
| `application/hls+ssai` · `application/dash+ssai` | Con anuncios insertados servidor (Broadpeak) | Host `atres-live-ssai` |

Regla para el cliente libre: elegir la primera fuente cuyo `drm` sea `null`/ausente,
priorizando `vnd.apple.mpegurl`. Si **todas** llevan `drm.widevine`, el contenido no
es reproducible por el cliente (mostrar aviso).

### 4.4 URLs de manifiesto

VOD:
```
https://nogeovod-fy.atresmedia.com/vsg/_definst_/assets17/2026/09/10/<UUID>/hls.smil/playlist.m3u8?pulse=<path>|<expira epoch>|<hash>
https://voddash-fy.atresmedia.com/vsgdash/_definst_/assets17/2026/09/10/<UUID>/es.smil/manifest_mvtime.mpd
```
El parámetro `pulse` es una firma con caducidad: hay que volver a pedir `player/v1/...`
cuando caduque, no cachear la URL del manifiesto.

Directo:
```
https://atres-live.atresmedia.com/<hash>_ES_<inicio>_<fin>/hlsts/live/antena3_u/…m3u8
https://atres-live.atresmedia.com/<hash>_ES_<inicio>_<fin>/hlsts/startover_7/…m3u8
```
Firma con país (`ES`) y ventana temporal en el path. Desde fuera de España la API
devuelve `geoblocked` / la CDN rechaza.

Comprobado el 19-09-2026: episodio gratuito de *El Hormiguero* y directo de Antena 3
→ **4 y 12 fuentes respectivamente, ninguna con DRM, sin necesidad de login**.

Comparativa gratuito vs premium (mismo día):

| | Gratuito | Premium |
|---|---|---|
| `page/episode.drm` | `null` | `true` |
| `page/episode.nationalFlowState` | `null` | `PREMIUM` |
| `page/episode.packages` | `null` | lista de planes |
| `player/v1/episode` sin sesión | 200 + fuentes en claro | **403** `required_paid` |

En la práctica DRM y suscripción van de la mano: el contenido gratuito se sirve en claro
y el premium no devuelve manifiesto sin cuenta de pago.
Calidad máxima gratuita: 720p (`properties?key=quality.androidPhone` → `{"free":720,"premium":4320}`).

### 4.5 Progreso de visionado (login)

- `POST atpuser/v1/watching` — body `{"contentId": "...", "percent": "..."}`
  (`UserService.sendWatchedPercent(HashMap<String,String>)`)
- `DELETE atpuser/v1/watching/{contentId}` · `DELETE atpuser/v1/watching/format/{formatId}`
- `GET client/v1/row/continueWatching`

### 4.6 Control de concurrencia (premium)

`GET pc/v1/play/?force=<bool>` → `{"action": "…", "max": N, "nextPing": s, "window": s}`.
Solo aplica a cuentas premium; para contenido gratuito no hace falta.

---

## 5. Autenticación (`LoginService`, base `https://account.atresplayer.com/`)

La sesión se materializa en la cookie `A3PSID` (dominio `.atresplayer.com`) que
devuelve el login en `Set-Cookie`. Hay que enviarla en todas las llamadas a
`api.atresplayer.com` y `account.atresplayer.com`.

| Método | Ruta | Body | Descripción |
|---|---|---|---|
| POST | `auth/v1/login` | form `username=&password=` | Login usuario/contraseña. 200 vacío + cookie |
| POST | `auth/v1/login/google` · `/facebook` · `/amazon` | form `access_token=` | Login social |
| POST | `auth/v1/login/pin` | multipart `key=` | Crear PIN para login en TV → `{"id","key","expiration"}` |
| GET  | `auth/v1/login/pin/{id}/{key}` | — | Sondear si el PIN ya fue activado |
| PUT  | `auth/v1/login/pin` | form `id=` | Activar PIN desde un dispositivo ya logueado |
| POST | `auth/v1/login/sid` | — | Obtener token de sesión `{"sid": "…"}` |
| POST | `auth/v1/login/auto` | form `token=` | Autologin con token |
| POST | `auth/v1/login/auto/uc` | JSON `AutologinDTO` | Crear URL de autologin |
| POST | `auth/v1/login/upgrade` | — | Renovar cookie |
| GET  | `auth/v1/logout` | — | Cerrar sesión |
| POST | `auth/v1/recover` | form `email=` | Recuperar contraseña |
| POST | `auth/v1/reset-password` | JSON | Cambiar contraseña con token |
| GET  | `user/v1/me` | — | Datos del usuario (`UserDataDTO`: id, email, firstName, avatar, statusInfo, marketing…) |
| POST | `user/v1/personaldata` | JSON | Editar datos |
| POST | `user/v1/password` | JSON | Cambiar contraseña |
| GET/POST/PUT/DELETE | `user/v1/profiles[/{id}]` · `POST user/v1/profiles/{id}/select` | | Perfiles |
| GET  | `purchases/v1/payment/history?page=N` (en `api.`) | | Historial de pagos |
| GET/POST/DELETE | `atpuser/v1/following/{formatId}` (en `api.`) | | Seguir programa |

Secuencia mínima:

```
POST account.atresplayer.com/auth/v1/login   (username, password)   → Set-Cookie: A3PSID=…
GET  account.atresplayer.com/user/v1/me      (Cookie: A3PSID=…)     → perfil
GET  api.atresplayer.com/client/v1/row/continueWatching  (Cookie)   → seguir viendo
```

---

## 6. Servicio de propiedades (feature flags)

`GET https://properties.atresplayer.com/properties/v1/find/properties?key=<clave>`
Devuelve JSON con el valor directamente. Clave inexistente → `{"MESSAGE": "Cannot find…"}` (HTTP 200).

Claves verificadas:

| Clave | Valor (19-09-2026) |
|---|---|
| `channels` | Lista de canales `{id,title,color,imageURL,whiteImageURL,…}` |
| `drm.android.mobile` | `false` |
| `drm.android.tv`, `drmOffline.android.mobile`, `drm.excludedDRMAndroidDevices.model` | flags DRM |
| `dynamicPatternDevices.androidPhone` | `"mobile"` |
| `quality.androidPhone` / `quality.androidTablet` | `{"free":720,"premium":4320}` |
| `programmingCacheUrl` | `{"liveTVChannel":"https://programming.atresplayer.com/"}` |
| `checkVersion.*` | Versión mínima de app |
| `excludedDeeplinks`, `registerAutoConfirm`, `newHelpForm`, `appValorationSurveyUrl` | varios |

Otras claves usadas por `PropertiesService` (no verificadas): `uspDisable`, `bitmovin*`,
`ssai*Disable`, `freewheel*`, `liveMidrollDisable`, `chromecastId`, `changePrices*`, `firstAccess`,
`verticalForced`, `deactivateShort`, `profileBackgroundLimit`, `googleVendors`, `cmp*`.

---

## 7. Cliente mínimo (Python, sin dependencias)

Ver `docs/atresplayer_client.py`. Uso:

```bash
python3 docs/atresplayer_client.py search "hormiguero"
python3 docs/atresplayer_client.py format 5a7875d5986b28066d9cdd9e
python3 docs/atresplayer_client.py episode 6aa28ffc1037b0e41d9d8e4a     # imprime la URL HLS
python3 docs/atresplayer_client.py live                                  # canales en directo
python3 docs/atresplayer_client.py epg 5a6a165a7ed1a834493ebf6a 19-09-2026
python3 docs/atresplayer_client.py play 6aa28ffc1037b0e41d9d8e4a        # abre mpv
```

---

## 8. Notas para el diseño del cliente

- **No hardcodear rutas** más allá de las de entrada (home, search, live, programming):
  la API es hipermedia y los `href` cambian de forma. Seguir siempre `link.href`.
- **Cachear páginas y filas** unos minutos es seguro; **no cachear** las URLs de manifiesto (firma `pulse` / ventana temporal).
- **Geo**: la CDN firma con país. Fuera de España espera `geoblocked` o 403 en el manifiesto.
- **Publicidad**: las fuentes normales (`vnd.apple.mpegurl`, `dash+xml`) no llevan
  anuncios insertados; las `+ssai` sí. `freewheel` en la respuesta es solo configuración client-side.
- **Premium**: las fichas traen `packages`/`open`; si `player/v1/...` responde 401
  `unauthorized` es que requiere suscripción. No hay nada que hacer ahí desde un cliente libre.
- **DRM**: si aparece `sources[].drm.widevine`, descartar la fuente. No implementar
  ni integrar módulos de descifrado.
- Referencia externa útil: el extractor `atresplayer` de yt-dlp usa este mismo flujo
  (`page/episode` → `player/v1/episode` → HLS).
