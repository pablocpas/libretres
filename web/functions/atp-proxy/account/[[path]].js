/**
 * Cloudflare Pages Function: autenticación contra `account.atresplayer.com`.
 *
 * Permite solo los tres endpoints necesarios de la cuenta:
 * - `POST /atp-proxy/account/auth/v1/login`
 * - `GET  /atp-proxy/account/auth/v1/logout`
 * - `GET  /atp-proxy/account/user/v1/me`
 *
 * La contraseña solo se reenvía en el POST y nunca se guarda. Las cookies de sesión
 * que devuelve atresplayer (`A3PSID`, `ATPSESSION`) se reescriben como cookies
 * `HttpOnly`, `SameSite=Lax`, `Path=/atp-proxy/` en el origen de la propia web para
 * que el navegador las envíe automáticamente en `/atp-proxy/account/` y `/atp-proxy/api/`.
 */

const UPSTREAM = 'https://account.atresplayer.com/';
const SESSION_COOKIES = new Set(['A3PSID', 'ATPSESSION']);

const ALLOWED_GET = new Set(['user/v1/me', 'auth/v1/logout']);
const ALLOWED_POST = new Set(['auth/v1/login']);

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

export function filterSessionCookies(cookieHeader) {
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

export function rewriteSetCookie(rawCookie, isHttps) {
  const parts = rawCookie.split(';').map((p) => p.trim()).filter(Boolean);
  if (!parts.length) return null;
  const eq = parts[0].indexOf('=');
  if (eq <= 0) return null;
  const name = parts[0].slice(0, eq).trim();
  if (!SESSION_COOKIES.has(name)) return null;

  const out = [parts[0], 'Path=/atp-proxy/', 'HttpOnly', 'SameSite=Lax'];
  for (const attr of parts.slice(1)) {
    const lower = attr.toLowerCase();
    if (lower.startsWith('expires=') || lower.startsWith('max-age=')) out.push(attr);
  }
  if (isHttps) out.push('Secure');
  return out.join('; ');
}

function getSetCookies(headers) {
  if (typeof headers.getSetCookie === 'function') return headers.getSetCookie();
  const single = headers.get('Set-Cookie');
  return single ? [single] : [];
}

function checkSameOrigin(request) {
  const site = request.headers.get('Sec-Fetch-Site');
  if (site && site !== 'same-origin' && site !== 'none') {
    return text(403, 'Solo para la propia app');
  }
  return null;
}

export async function onRequestGet({ request, params }) {
  const denied = checkSameOrigin(request);
  if (denied) return denied;

  const path = Array.isArray(params.path) ? params.path.join('/') : String(params.path ?? '');
  if (!ALLOWED_GET.has(path)) return text(403, 'Destino no permitido');

  const url = new URL(request.url);
  const isHttps = url.protocol === 'https:';
  const sessionCookie = filterSessionCookies(request.headers.get('Cookie'));

  const headers = {
    Origin: 'https://www.atresplayer.com',
    Referer: 'https://www.atresplayer.com/',
    ...browserHeaders(request),
  };
  if (sessionCookie) headers.Cookie = sessionCookie;

  let upstream;
  try {
    upstream = await fetch(`${UPSTREAM}${path}`, { headers });
  } catch {
    return text(504, 'atresplayer no responde');
  }

  const resHeaders = new Headers({
    'Content-Type': upstream.headers.get('Content-Type') ?? 'application/json',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
  });

  if (path === 'auth/v1/logout') {
    for (const name of SESSION_COOKIES) {
      resHeaders.append(
        'Set-Cookie',
        `${name}=; Path=/atp-proxy/; HttpOnly; SameSite=Lax; Max-Age=0${isHttps ? '; Secure' : ''}`,
      );
    }
  } else {
    for (const raw of getSetCookies(upstream.headers)) {
      const rewritten = rewriteSetCookie(raw, isHttps);
      if (rewritten) resHeaders.append('Set-Cookie', rewritten);
    }
  }

  return new Response(upstream.body, { status: upstream.status, headers: resHeaders });
}

export async function onRequestPost({ request, params }) {
  const denied = checkSameOrigin(request);
  if (denied) return denied;

  const path = Array.isArray(params.path) ? params.path.join('/') : String(params.path ?? '');
  if (!ALLOWED_POST.has(path)) return text(403, 'Destino no permitido');

  const url = new URL(request.url);
  const isHttps = url.protocol === 'https:';
  const body = await request.text();

  let upstream;
  try {
    upstream = await fetch(`${UPSTREAM}${path}`, {
      method: 'POST',
      headers: {
        Origin: 'https://www.atresplayer.com',
        Referer: 'https://www.atresplayer.com/',
        'Content-Type': 'application/x-www-form-urlencoded',
        ...browserHeaders(request),
      },
      body,
    });
  } catch {
    return text(504, 'atresplayer no responde');
  }

  const resHeaders = new Headers({
    'Content-Type': upstream.headers.get('Content-Type') ?? 'application/json',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
  });

  for (const raw of getSetCookies(upstream.headers)) {
    const rewritten = rewriteSetCookie(raw, isHttps);
    if (rewritten) resHeaders.append('Set-Cookie', rewritten);
  }

  return new Response(upstream.body, { status: upstream.status, headers: resHeaders });
}

function text(status, body) {
  return new Response(body, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' } });
}
