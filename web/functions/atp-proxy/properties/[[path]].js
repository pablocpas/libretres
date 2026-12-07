/**
 * Cloudflare Pages Function: reenvío de las propiedades remotas de atresplayer
 * (`properties.atresplayer.com`: canales, DRM, dispositivos…).
 *
 * El servicio lleva CORS abierto, pero pedirlas desde el navegador mandaba el `Origin`
 * de esta web. Aquí salen como desde www.atresplayer.com, con el navegador de quien
 * usa la web.
 *
 * Acotada: solo GET a `properties/v1/find/properties?key=…`, solo desde la propia web
 * (`Sec-Fetch-Site`), sin cookies, y con la caché de Cloudflare durante los diez
 * minutos que el propio servicio declara.
 */

const UPSTREAM = 'https://properties.atresplayer.com/';
const ALLOWED_PATH = 'properties/v1/find/properties';
const SAFE_QUERY = /^key=[A-Za-z0-9._-]{1,80}$/;
const TTL_SECONDS = 600;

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
  // Desde www.atresplayer.com, otro subdominio del mismo sitio, en modo CORS.
  if (request.headers.get('Sec-Fetch-Mode')) {
    out['Sec-Fetch-Site'] = 'same-site';
    out['Sec-Fetch-Mode'] = 'cors';
    out['Sec-Fetch-Dest'] = 'empty';
  }
  return out;
}

export async function onRequestGet({ request, params, waitUntil }) {
  const site = request.headers.get('Sec-Fetch-Site');
  if (site && site !== 'same-origin' && site !== 'none') {
    return text(403, 'Solo para la propia app');
  }

  const path = Array.isArray(params.path) ? params.path.join('/') : String(params.path ?? '');
  const query = new URL(request.url).search.slice(1);
  if (path !== ALLOWED_PATH || !SAFE_QUERY.test(query)) return text(403, 'Destino no permitido');

  const target = `${UPSTREAM}${path}?${query}`;
  const cache = typeof caches !== 'undefined' ? caches.default : null;
  const cacheKey = cache ? new Request(target) : null;
  if (cache && cacheKey) {
    const cached = await cache.match(cacheKey);
    if (cached) return cached;
  }

  let upstream;
  try {
    upstream = await fetch(target, {
      headers: {
        Origin: 'https://www.atresplayer.com',
        Referer: 'https://www.atresplayer.com/',
        ...browserHeaders(request),
      },
    });
  } catch {
    return text(504, 'atresplayer no responde');
  }

  const response = new Response(upstream.body, {
    status: upstream.status,
    headers: {
      'Content-Type': upstream.headers.get('Content-Type') ?? 'application/json',
      'Cache-Control': upstream.ok ? `public, max-age=${TTL_SECONDS}` : 'no-store',
      'X-Content-Type-Options': 'nosniff',
    },
  });
  if (cache && cacheKey && upstream.ok) waitUntil?.(cache.put(cacheKey, response.clone()));
  return response;
}

function text(status, body) {
  return new Response(body, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });
}
