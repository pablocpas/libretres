# LibreTres Web

Cliente web (PWA) de LibreTres, construido con Svelte 5, TypeScript, Vite y Shaka Player. Sigue el mismo diseño y lógica de catálogo que la app de Android y Android TV.

## Características

- **Portada, canales, categorías y últimos 7 días**: las mismas filas editoriales, diseños (hero, pósters, apaisadas, cuadradas, mosaicos, ranking, canales) y promoción automática a rejilla en páginas de una sola fila.
- **Directos y parrilla (EPG)**: emisiones en vivo con progreso y programa siguiente, más guía de programación por canal (ayer, hoy y mañana).
- **Buscador por entidad y enlaces**: pestañas dinámicas del servicio (`Formatos`, `Capítulos`, `Clips`, `Caras`, `Pódcast`) y apertura directa de enlaces pegados o compartidos a la PWA.
- **Reproductor adaptativo**: HLS y DASH en claro con Shaka Player (y respaldo HLS nativo), ventana DVR con botón «Ir al directo» y «Desde el inicio», calidad, velocidad, audio, subtítulos, atajos de teclado, gestos de doble toque, PiP y encadenado al siguiente capítulo.
- **Offline y ligero**: catálogo cacheado en IndexedDB, imágenes en el Service Worker, historial «Seguir viendo» y «Mi lista» locales en `localStorage` y presupuesto estricto de arranque (`<= 55 KB` JS y `<= 8 KB` CSS comprimidos).

## Desarrollo local

Requiere Node 22 (ver `.nvmrc`).

```bash
cd web
npm install
npm run dev
```

Vite incluye el proxy `/atp-proxy/api` para reenviar las peticiones a `api.atresplayer.com` en local (el servidor rechaza orígenes distintos de `www.atresplayer.com`). Las imágenes, las propiedades de canales y los flujos de vídeo se cargan directamente en el navegador.

## Comprobación y compilación

```bash
npm run check   # svelte-check + TypeScript
npm test        # Vitest
npm run build   # Compilación + verificación de presupuesto de arranque
```

## Despliegue en Cloudflare Pages

El directorio `functions/` contiene:

- `functions/atp-proxy/api/[[path]].js`: reenvío acotado a `client/v1/...` y `player/v1/...` de `api.atresplayer.com` (sin caché en `player/v1/` ni en peticiones autenticadas).
- `functions/atp-proxy/account/[[path]].js`: inicio/cierre de sesión opcional con cuenta de atresplayer (`A3PSID` / `ATPSESSION` en cookie `HttpOnly` del navegador, sin almacenar contraseñas).
- `functions/_middleware.js`: protección opcional por usuario y contraseña para copias privadas. Solo se activa si configuras las variables de entorno `AUTH_USER` y `AUTH_PASS` (y opcionalmente `AUTH_SECRET`) en Cloudflare Pages.

Los dos reenvíos piden a atresplayer con las cabeceras del navegador de quien usa la web (`User-Agent`, `Accept-Language` y las `Sec-CH-UA`), tal cual: no añaden nada que identifique a LibreTres.

```bash
npm run deploy
```
