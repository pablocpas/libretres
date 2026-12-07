/**
 * Cloudflare Pages Function: reenvío de la API pública de atresplayer.
 *
 * `api.atresplayer.com` rechaza cualquier cabecera `Origin` distinta de
 * `https://www.atresplayer.com` (HTTP 403), así que el navegador no puede pedirle el
 * catálogo ni la URL del manifiesto directamente. La app los pide aquí
 * (`/atp-proxy/api/client/v1/...` o `/atp-proxy/api/player/v1/...`) y esta función
 * los reenvía. Los vídeos e imágenes sí llevan CORS abierto y van directos al navegador.
 *
 * Esta función está acotada:
 * - únicamente rutas `client/v1/...` y `player/v1/...` de `api.atresplayer.com`, con GET;
 * - solo peticiones de la propia web (`Sec-Fetch-Site`);
 * - sin sesión, las respuestas de catálogo se guardan unos minutos en la caché de Cloudflare;
 * - con cookie de sesión (`A3PSID`/`ATPSESSION`), se reenvía a atresplayer y nunca se usa
 *   caché compartida (`private, no-store`);
 * - `player/v1/...`, búsquedas y resoluciones de enlaces nunca se cachean (`no-store`).
 */

const UPSTREAM = 'https://api.atresplayer.com/';
const MAX_QUERY_LENGTH = 512;
const SAFE_PATH = /^(client|player)\/v1\/[A-Za-z0-9/_-]+$/;
const SAFE_QUERY = /^[A-Za-z0-9\-._~%&=,/:+]*$/;
const SESSION_COOKIES = new Set(['A3PSID', 'ATPSESSION']);

/**
 * Las cabeceras con las que el navegador de quien usa la web se identifica, tal cual:
 * atresplayer ve el mismo navegador que si la petición saliera de su propia web, y
 * nada que nombre a LibreTres. Lo que el navegador no mande, no se inventa.
 */
const BROWSER_HEADERS = ['User-Agent', 'Accept-Language', 'Sec-CH-UA', 'Sec-CH-UA-Mobile', 'Sec-CH-UA-Platform'];

function browserHeaders(request) {
  // `fetch()` sin `Accept`, como lo hace la web oficial: el navegador pone `*/*`.
  const out = { Accept: '*/*' };
  for (const name of BROWSER_HEADERS) {
    const value = request.headers.get(name);
    if (value) out[name] = value;
  }
  // Un navegador que manda metadatos de petición los mandaría también desde
  // www.atresplayer.com a su API: otro subdominio del mismo sitio, en modo CORS.
  if (request.headers.get('Sec-Fetch-Mode')) {
    out['Sec-Fetch-Site'] = 'same-site';
    out['Sec-Fetch-Mode'] = 'cors';
    out['Sec-Fetch-Dest'] = 'empty';
  }
  return out;
}

function filterSessionCookies(cookieHeader) {
  if (!cookieHeader) return '';
  const kept = [];
  for (const part of cookieHeader.split(';')) {
    const eq = part.indexOf('=');
    if (eq <= 0) continue;
    const name = part.slice(0, eq).trim();
    if (SESSION_COOKIES.has(name)) kept.push(`${name}=${part.slice(eq + 1).trim()}`);
  }
  return kept.join('; ');
}

function cacheSecondsFor(path) {
  if (path.startsWith('player/')) return 0;
  if (path === 'client/v1/url' || path.startsWith('client/v1/row/search')) return 0;
  if (path.startsWith('client/v1/row/live') || path.startsWith('client/v1/row/programming')) return 60;
  if (path.startsWith('client/v1/page/channel/')) return 120;
  return 300;
}

export async function onRequestGet({ request, params, waitUntil }) {
  const site = request.headers.get('Sec-Fetch-Site');
  if (site && site !== 'same-origin' && site !== 'none') {
    return text(403, 'Solo para la propia app');
  }

  const path = Array.isArray(params.path) ? params.path.join('/') : String(params.path ?? '');
  const query = new URL(request.url).search.slice(1);
  if (!SAFE_PATH.test(path) || path.includes('..') || query.length > MAX_QUERY_LENGTH || !SAFE_QUERY.test(query)) {
    return text(403, 'Destino no permitido');
  }

  const sessionCookie = filterSessionCookies(request.headers.get('Cookie'));
  const target = `${UPSTREAM}${path}${query ? `?${query}` : ''}`;
  const ttl = sessionCookie ? 0 : cacheSecondsFor(path);
  const cache = ttl > 0 && typeof caches !== 'undefined' ? caches.default : null;
  const cacheKey = cache ? new Request(target) : null;
  if (cache && cacheKey) {
    const cached = await cache.match(cacheKey);
    if (cached) return cached;
  }

  const headers = {
    Origin: 'https://www.atresplayer.com',
    Referer: 'https://www.atresplayer.com/',
    ...browserHeaders(request),
  };
  if (sessionCookie) headers.Cookie = sessionCookie;

  let upstream;
  try {
    upstream = await fetch(target, { headers });
  } catch {
    return text(504, 'atresplayer no responde');
  }

  const cacheControl = sessionCookie
    ? 'private, no-store'
    : upstream.ok && ttl > 0
      ? `public, max-age=${ttl}`
      : 'no-store';

  const response = new Response(upstream.body, {
    status: upstream.status,
    headers: {
      'Content-Type': upstream.headers.get('Content-Type') ?? 'application/json',
      'Cache-Control': cacheControl,
      'X-Content-Type-Options': 'nosniff',
    },
  });
  if (cache && cacheKey && upstream.ok && ttl > 0) {
    waitUntil?.(cache.put(cacheKey, response.clone()));
  }
  return response;
}

function text(status, body) {
  return new Response(body, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });
}
