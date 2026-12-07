# Matriz de paridad

Qué ofrece la aplicación oficial de atresplayer y qué cubre LibreTres.
La columna *criterio de aceptación* es lo que se comprueba para dar una fila por
hecha; las que dicen "tests" tienen prueba automatizada.

## Catálogo y navegación

| Función oficial | Estado | Criterio de aceptación |
|---|---|---|
| Portada con filas editoriales | ✅ | Se pintan las filas que declara `page/channel`, cada una con su presentación y tamaño; las vacías se ocultan |
| Destacado a ancho completo | ✅ | `HIGHLIGHT` → carrusel con indicador de página |
| Póster vertical / apaisado / cuadrado / mosaico | ✅ | `imageFor(RowLayout)` pide recorte y **medida** correctos; la proporción pedida es la de la tarjeta y hay test de ese invariante |
| Filas de categorías y géneros (`TAGS`) | ✅ | Pastillas, no tarjetas con el hueco vacío |
| Filas de canales (`CHANNELS`) | ✅ | Fondo del color de marca y logo **en blanco** (el de color es invisible sobre su propio color) |
| Portada inmersiva | ✅ | El destacado va a sangre por debajo de la barra de estado, con el nombre de la app superpuesto |
| Filas que dependen de la cuenta sin sesión | ✅ | La API responde 401 y la fila desaparece en vez de pintar un error con reintento |
| Top 10 con su posición | ✅ | `TOP_10` → `RANKED` con el número sobre la imagen |
| Canales con logo y color | ✅ | `CHANNELS` usa `properties?key=channels`; sin logos, la tarjeta sigue |
| Menú de categorías y canales | ✅ | En el móvil, dentro de Buscar mientras no se escribe (como el Buscador oficial); en TV, entrada Explorar. Mosaico de dos columnas: canales con su color y logo, categorías en tarjetas del tema; los últimos 7 días, en pastillas |
| Página de una categoría o género | ✅ | Se pinta como rejilla con scroll infinito, no como un carrusel de un único elemento |
| Orden de una categoría («Filtrar») | ✅ | Las mismas opciones que la app oficial sobre la rejilla: Más vistos, Últimos, A-Z y Z-A (`sortType` de la fila `sectionCategory`) y, con sesión, Recomendados (`hrefRecommended`, otra lista; sin sesión la API la da vacía) |
| Portada de un canal desde Explorar | ✅ | Como el Buscador oficial (`ChannelV2Activity`): destacados, «En directo», últimos capítulos… En Directos y en las filas de canales, tocar uno sigue reproduciendo su directo |
| Nada que abra un navegador | ✅ | Los ítems sin página interna (noticias, promociones) se filtran en el parser |
| Subtítulos | ✅ | Apagados por defecto; se activan en ajustes (las pistas del manifiesto venían marcadas como preferentes) |
| Cambio de altura de una fila | ✅ | `animateItem()`: cuando una tarjeta pasa de una a dos líneas, la fila recoloca suavemente lo de abajo |
| "Ver todo" de una fila | ✅ | Lista completa en rejilla, con paginación por `pageInfo` |
| Ficha de formato con temporadas | ✅ | `page/format` + `?seasonId=`; test de cambio de temporada |
| Contenido del propio formato, aunque la ficha no lo publique | ✅ | Se identifica la fila por su consulta (`entityType` + `formatId`) y, si no está, se pide al formato: las películas no traían su fila y se quedaban sin botón de reproducir |
| Canal raíz fuera de las listas | ✅ | "atresplayer" sale en las listas de canales pero no emite; se filtra |
| Episodios paginados | ✅ | La fila `EPISODE` de la ficha, acumulando sin repetir |
| Ficha de vídeo/clip/grabación | ✅ | Cabecera, sinopsis desplegable y filas relacionadas |
| Contenido relacionado en la ficha | ✅ | Hasta 4 filas de la propia página, cargadas en paralelo |
| Últimos 7 días (U7D) | ✅ | `page/u7d/{canal}` como portada de grabaciones |
| Buscador por tipos | ✅ | Pestañas de `page/search` (`ATPFormat`, `ATPEpisode`, `ATPVideo`, `ATPCharacter`) con espera de 400 ms y mínimo 3 letras; tests |
| Materias premium marcadas | ✅ | `visibility`/`open`/`drm` → distintivo "Premium" en la tarjeta |

## Directos

| Función oficial | Estado | Criterio de aceptación |
|---|---|---|
| Rejilla de directos con programa en emisión | ✅ | `row/live` con título, canal y logo |
| Progreso de la emisión | ✅ | Se recalcula con el reloj cada 30 s, sin red |
| Emisión programada con su horario | ✅ | Antes de empezar se muestra "Hoy · 16:10" y no se reproduce |
| Parrilla (EPG) por canal y día | ✅ | `row/programming/{canal}?date=dd-MM-yyyy` con navegación por días |
| Reproducir en directo | ✅ | `player/v1/live/{canal}` → `sourcesLive`, sin DRM |
| Empezar desde el principio | ✅ | `sourcesStartOver` con el desfase `timeVideoStartOver` |
| Volver al borde en vivo | ✅ | `ERROR_CODE_BEHIND_LIVE_WINDOW` → `seekToDefaultPosition` |

## Reproducción

| Función oficial | Estado | Criterio de aceptación |
|---|---|---|
| HLS y DASH | ✅ | Media3 con los dos extractores; el orden lo decide `PlaybackSourcePolicy`; tests |
| Fuentes con DRM descartadas | ✅ | Nunca se elige una fuente con `drm.widevine`; tests |
| El MIME se traduce al de Media3 | ✅ | `application/vnd.apple.mpegurl` → `application/x-mpegURL`; tests con respuestas reales |
| Contenido gratuito que pide cuenta | ✅ | Con la sesión iniciada en Ajustes se reproduce; sin ella se explica que hace falta cuenta |
| Contenido de pago | ❌ | `required_paid`: no hay manifiesto sin suscripción |
| Anuncios insertados fuera | ✅ | Las variantes `+ssai` no se eligen; tests |
| Panel de ajustes (calidad, velocidad, audio, subtítulos) | ✅ | Construido de las pistas reales del stream, con un solo engranaje |
| Ajuste de imagen (encajar/recortar) | ✅ | Botón que alterna `RESIZE_MODE_FIT` / `ZOOM` |
| Imagen en imagen | ✅ | Al salir del reproductor, según ajuste; relación tomada del vídeo |
| Bloqueo de controles | ✅ | Toque con los controles bloqueados muestra el botón de desbloquear |
| Gestos: doble toque y deslizar | ✅ | Doble toque retrocede/avanza/pausa; deslizar ajusta brillo y volumen |
| Siguiente episodio | ✅ | `page/episode/next` con cuenta atrás y encadenado si el ajuste está activo |
| Reanudar donde se dejó | ✅ | `WatchHistory` guarda cada 10 s y al salir; tests |
| Subtítulos | ✅ | Pistas del manifiesto, activables por defecto en ajustes |
| Calidad máxima en ajustes | ✅ | `setMaxVideoSize`; 720p es el tope gratuito |
| Audio en segundo plano | ❌ | La app no tiene radio ni pódcast de audio: todo su catálogo con audio es vídeo |
| Descargas offline | ❌ | Fuera de alcance: el manifiesto caduca y no se cachea |
| Chromecast | ❌ | Fuera de alcance |

## Navegación, enlaces y sistema

| Función oficial | Estado | Criterio de aceptación |
|---|---|---|
| Enlaces web `www.atresplayer.com/...` | ✅ | Los resuelve la propia API; test de `parseDeepLink` |
| Esquema `atresplayer://` | ✅ | Mismo tratamiento que las rutas web; test |
| "Compartir" desde otra app | ✅ | Filtro `SEND`; no depende de verificar el dominio |
| Compartir una ficha | ✅ | Título y URL web del ítem |
| Android TV | ✅ | `NavigationDrawer`, overscan 48/27 dp, foco escalado, mando |
| Detección de TV y reenvío del intent | ✅ | `MainActivity` → `TvActivity` con el enlace intacto |
| Ajustes | ✅ | Engranaje en la portada: cuenta, imagen en imagen, subtítulos, calidad máxima, reproducción automática y borrado de caché |
| Ajustes como pantalla global | ✅ | No pertenece a ninguna pestaña: se cierra al cambiar de pestaña o con Atrás |
| Atrás en las pestañas | ✅ | Desde otra pestaña vuelve a Inicio en vez de salir; repetir la pestaña activa vuelve a su raíz |
| Nombres internos del CMS | ✅ | "Row mosaico - Género - Comedia" se enseña como "Comedia" |
| Identidad del contenido | ✅ | Se navega y se reproduce por el recurso del `href`, no por el `contentId` del ítem: en las filas de mosaico no coinciden y daba 404 |
| Cualquier recurso de la API se abre | ✅ | Un tipo que la app no reconozca pero que traiga página se abre como página, en vez de descartarse |
| Modelo completo frente a la API | ✅ | Guardián que falla si aparece un tipo de fila, de ítem, un recorte, una fuente o un campo que el modelo no represente |
| Recortes de imagen con su propósito | ✅ | El carrusel usa el arte destacado (`HORIZONTAL_HIGHLIGHTED`) y las cabeceras de ficha el que deja hueco al texto (`HORIZONTAL_CLEAN_LEFT_MARGIN`) |
| Programa y episodio separados | ✅ | En los directos, la API da `episodeTitle` aparte del título concatenado |
| Película de un solo capítulo | ✅ | `monoChapter`: no se ofrece elegir temporada |
| Título original | ✅ | Se muestra cuando la API lo publica |
| Ficha sin capítulos | ✅ | Se explica en pantalla ("Todavía no hay capítulos disponibles"), visible sin desplazar, con reintento |
| Cabecera siempre completa | ✅ | Título, sinopsis e imágenes salen de la tarjeta hasta que la API los mejora |
| Pegatinas editoriales | ✅ | `tagType` → "Original", "Exclusivo", "Novedad", "Preestreno"; `stickerU7D` → "Emitido en TV" |
| Fila que pide ocultar el texto | ✅ | `hideTextRow`: la tarjeta y la diapositiva del carrusel no escriben nada |
| "Seguir viendo" con cuenta | ✅ | Se usa el `progress` de la API; sin sesión, el historial local |
| Pódcast | ✅ | `audio`/`podcast`: suena en segundo plano con su notificación, sin ventana flotante |
| Vídeo vertical | ✅ | `vertical`: la ventana flotante también es vertical si se abre uno por enlace; en las listas no se ofrece (ver «Desviaciones conscientes») |
| Ficha por pestañas | ✅ | Móvil: Capítulos · Más vídeos · Detalles, **también en cada capítulo**; fijas y pegadas bajo la barra al desplazar, sólo si hay más de una. Detalles sólo si cuenta algo más que la cabecera (ficha técnica, etiquetas o reparto). TV: las mismas secciones en un scroll |
| Clip, extras y contenido relacionado | ✅ | Las filas de la API en "Más vídeos", cada una con su título |
| Detalles del formato | ✅ | Canal (con logo), año de estreno, género, categoría, edad, descriptores de contenido (`codConduct`: «Violencia, Lenguaje»), idiomas (`languages`, en palabras: «Versión española · Subtítulos») y título original |
| Tráiler y primeros minutos | ✅ | `linkTrailer` y `linkFirstMinutes`: pastillas bajo el botón principal en el móvil, botones junto a él en TV |
| Capítulo completo desde un clip | ✅ | `linkEpisode`: «Ver capítulo completo» en la ficha del clip |
| Calendario de adviento | ✅ | `HORIZONTAL_ADVENT` (la app oficial 5.32.2 aún no lo conoce): casillas apaisadas tal como vienen, sin rótulo si la fila lo pide (`hideTitle`); las cerradas (`isBlocked`), apagadas y con candado, y al tocarlas dicen qué día (`numberDay`) se abren |
| Colecciones | ✅ | `EDITORIALAGGREGATOR` se abre como página, también desde un enlace web a `/coleccion/` |
| Etiquetas navegables | ✅ | Categorías (`GENRE`) y colecciones (`KEYWORD`) como `AssistChip`: **todas** llevan a su listado |
| Aviso de cuenta | ✅ | "Necesita una cuenta de atresplayer. Puedes iniciar sesión en Ajustes": dice qué hacer, no que no se pueda |
| Espaciado | ✅ | Retícula de 4dp y margen de 16dp, con test que revisa las fuentes |
| Sinopsis | ✅ | En la cabecera, plegada a tres líneas con "más"; no se repite en Detalles |
| Logo del canal | ✅ | Se resuelve el canal por su id: nunca se enseña la grafía del formato |
| Reparto | ✅ | Carrusel de retratos circulares dentro de Detalles, con "ver todos" al final |
| Película | ✅ | Su ficha no lista su propio vídeo: cabecera con "Reproducir" y ya |
| Ficha de un episodio encabezada por el programa | ✅ | "El Hormiguero" en el encabezado y en el título, con el episodio debajo, como el layout oficial |
| Géneros del episodio | ✅ | La página los publica como lista (`genres`): se ven todos |
| "T1 E8" y año de producción | ✅ | `seasonEpNumber` cuando la API lo da, si no se compone; `productionYear` en la ficha |
| Marca de la app en la portada | ✅ | La cabecera dice LibreTres; en una categoría o un canal se titula con el nombre que se tocó («Series», no «atresplayer Series») |
| Clasificación por edades legible | ✅ | `PLUS_12` → `+12`, `TP` y `X` se respetan; un código nuevo se enseña tal cual |

## Rendimiento y calidad

| Aspecto | Estado | Criterio de aceptación |
|---|---|---|
| Portada instantánea desde caché | ✅ | Primero `cachedOnly`, después revalidación con ETag |
| Copia antigua sin red | ✅ | Se marca como antigua en vez de mostrar error; tests |
| Refresco de directos en pantalla | ✅ | Cada minuto mientras la pantalla está visible |
| Baseline Profile | ✅ | Módulo `baselineprofile` + tarea `:app:generateBaselineProfile` |
| Tests JVM | ✅ | 185 pruebas: parser, repositorio, caché, red, historial, resolución, ViewModels, navegación y conformidad con respuestas reales de la API |
| Tests de Compose | ✅ | Portada, ficha de formato y buscador contra estados fijos |
| Conformidad con la API real | ✅ | 22 respuestas reales en `app/src/test/resources/api` que el parser debe seguir entendiendo |
| Lint y APK en CI | ✅ | `testDebugUnitTest lintDebug assembleDebug` en cada push y PR |
| Reproducible con Docker | ✅ | `docker build --output type=local,dest=build/docker .` |

## Desviaciones conscientes

- **Sin cuenta ni premium.** El contenido premium no devuelve manifiesto sin
  suscripción de pago, y el gratuito no la necesita. Añadir login no
  desbloquearía nada reproducible por esta app.
- **Sin DRM.** No se implementa ni se integra ningún módulo de descifrado; las
  fuentes protegidas se descartan y se explica al usuario.
- **Sin telemetría.** Conviva, Comscore, Freewheel, Youbora y compañía se
  ignoran: no aportan nada a un cliente sin cuentas ni ingresos.
- **Sin shorts ni contenido en vertical.** Las filas `SHORTS`, los ítems con
  `isShort` o `vertical` (microseries e historias para el móvil) y la categoría
  «Vertical» se descartan: son formatos de redes sociales, no televisión. Las
  filas mixtas conservan su contenido normal; una que se queda vacía desaparece.
- **Sin recomendaciones en las fichas.** `recommendedFormats` devuelve la lista
  vacía sin sesión.
- **Miniaturas al arrastrar.** atresplayer publica un sprite sin geometría de
  tramos, así que no se pueden recortar las miniaturas como hace RTVE Play. Por
  eso LibreTres no las muestra y OpenRTVE sí.
