/**
 * Cloudflare Pages Middleware: protección opcional con usuario y contraseña.
 *
 * Solo se activa si existen las variables de entorno `AUTH_USER` y `AUTH_PASS` en el
 * proyecto de Cloudflare Pages; sin ellas, deja pasar todas las peticiones sin coste.
 * Usa una cookie firmada con HMAC-SHA256 (30 días, HttpOnly, SameSite=Lax) para que
 * funcione bien también en PWAs instaladas (iOS/Android) y gestores de contraseñas.
 */

const COOKIE_NAME = 'app_session';
const SESSION_SECONDS = 30 * 24 * 60 * 60;
const LOGIN_PATH = '/_auth/login';
const LOGOUT_PATH = '/_auth/logout';
const encoder = new TextEncoder();

export async function onRequest({ request, env, next }) {
  const expectedUser = typeof env?.AUTH_USER === 'string' ? env.AUTH_USER : '';
  const expectedPass = typeof env?.AUTH_PASS === 'string' ? env.AUTH_PASS : '';
  if (!expectedUser || !expectedPass) return next();

  const url = new URL(request.url);
  const secret = (typeof env?.AUTH_SECRET === 'string' && env.AUTH_SECRET) || `${expectedUser}\0${expectedPass}`;

  if (url.pathname === LOGOUT_PATH && request.method === 'POST') {
    return new Response(null, {
      status: 303,
      headers: {
        Location: '/',
        'Set-Cookie': buildCookie('', url, 0),
        'Cache-Control': 'no-store',
      },
    });
  }

  if (url.pathname === LOGIN_PATH) {
    if (request.method !== 'POST') {
      return new Response(null, { status: 303, headers: { Location: '/', 'Cache-Control': 'no-store' } });
    }
    const params = new URLSearchParams(await request.text());
    const submittedUser = params.get('username') ?? '';
    const submittedPass = params.get('password') ?? '';
    const target = safeRedirect(params.get('next'));

    const [userOk, passOk] = await Promise.all([
      safeEqual(submittedUser, expectedUser),
      safeEqual(submittedPass, expectedPass),
    ]);
    if (!userOk || !passOk) {
      return loginResponse(target, 'Usuario o contraseña incorrectos.');
    }

    const token = await signSession(secret, Math.floor(Date.now() / 1000) + SESSION_SECONDS);
    return new Response(null, {
      status: 303,
      headers: {
        Location: target,
        'Set-Cookie': buildCookie(token, url, SESSION_SECONDS),
        'Cache-Control': 'no-store',
      },
    });
  }

  const token = readCookie(request.headers.get('Cookie'), COOKIE_NAME);
  if (token && (await verifySession(secret, token))) {
    return next();
  }

  if (wantsHtml(request, url)) {
    const target = safeRedirect(`${url.pathname}${url.search}`);
    return loginResponse(target);
  }

  return new Response('No autorizado', {
    status: 401,
    headers: {
      'Content-Type': 'text/plain; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Robots-Tag': 'noindex, nofollow',
    },
  });
}

function wantsHtml(request, url) {
  if (request.method !== 'GET' && request.method !== 'HEAD') return false;
  if (request.headers.get('Sec-Fetch-Mode') === 'navigate') return true;
  if (url.pathname === '/' || url.pathname === '/index.html') return true;
  return (request.headers.get('Accept') ?? '').includes('text/html');
}

function safeRedirect(value) {
  if (typeof value !== 'string') return '/';
  if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/_auth/')) return '/';
  return value;
}

function readCookie(header, name) {
  if (!header) return null;
  for (const part of header.split(';')) {
    const eq = part.indexOf('=');
    if (eq === -1) continue;
    if (part.slice(0, eq).trim() === name) return part.slice(eq + 1).trim();
  }
  return null;
}

function buildCookie(value, url, maxAge) {
  const parts = [`${COOKIE_NAME}=${value}`, 'Path=/', 'HttpOnly', 'SameSite=Lax', `Max-Age=${maxAge}`];
  if (url.protocol === 'https:') parts.push('Secure');
  return parts.join('; ');
}

async function importHmacKey(secret) {
  return crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign', 'verify']);
}

async function signSession(secret, exp) {
  const key = await importHmacKey(secret);
  const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(String(exp)));
  return `${exp}.${toBase64Url(new Uint8Array(sig))}`;
}

async function verifySession(secret, token) {
  const dot = token.indexOf('.');
  if (dot <= 0 || token.indexOf('.', dot + 1) !== -1) return false;
  const expText = token.slice(0, dot);
  const sigText = token.slice(dot + 1);
  if (!/^\d+$/.test(expText)) return false;
  const exp = Number(expText);
  if (!Number.isSafeInteger(exp) || exp <= Math.floor(Date.now() / 1000)) return false;
  const sigBytes = fromBase64Url(sigText);
  if (!sigBytes) return false;
  const key = await importHmacKey(secret);
  return crypto.subtle.verify('HMAC', key, sigBytes, encoder.encode(expText));
}

async function safeEqual(a, b) {
  const [ha, hb] = await Promise.all([
    crypto.subtle.digest('SHA-256', encoder.encode(a)),
    crypto.subtle.digest('SHA-256', encoder.encode(b)),
  ]);
  const ba = new Uint8Array(ha);
  const bb = new Uint8Array(hb);
  let diff = 0;
  for (let i = 0; i < ba.length; i++) diff |= ba[i] ^ bb[i];
  return diff === 0;
}

function toBase64Url(bytes) {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64Url(text) {
  if (!/^[A-Za-z0-9_-]+$/.test(text)) return null;
  const padded = text.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (text.length % 4)) % 4);
  try {
    const binary = atob(padded);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
    return bytes;
  } catch {
    return null;
  }
}

function escapeHtml(text) {
  return text.replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function loginResponse(nextPath, errorMessage = '') {
  const errorHtml = errorMessage ? `<p class="error" role="alert">${escapeHtml(errorMessage)}</p>` : '';
  const html = `<!doctype html>
<html lang="es">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
    <meta name="theme-color" content="#090a0f" />
    <meta name="color-scheme" content="dark" />
    <meta name="robots" content="noindex, nofollow" />
    <meta name="referrer" content="no-referrer" />
    <title>Acceso privado</title>
    <style>
      :root { color-scheme: dark; --bg: #090a0f; --surface: #141620; --input: #1c1f2c; --text: #f2f2f5; --muted: rgb(242 242 245 / 0.72); --outline: rgb(242 242 245 / 0.16); --accent: #ff8a3d; --on-accent: #241206; --error: #ff8a80; }
      * { box-sizing: border-box; }
      html, body { margin: 0; min-height: 100%; background: var(--bg); color: var(--text); font-family: system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif; }
      body { display: grid; place-items: center; min-height: 100dvh; padding: 20px 16px; }
      main { width: 100%; max-width: 380px; padding: 28px 24px; border: 1px solid var(--outline); border-radius: 14px; background: var(--surface); box-shadow: 0 24px 80px rgb(0 0 0 / 0.45); }
      h1 { margin: 0 0 20px; font-size: 1.35rem; font-weight: 700; }
      form { display: grid; gap: 14px; }
      label { display: grid; gap: 6px; font-size: 0.9rem; color: var(--muted); }
      input { width: 100%; min-height: 44px; padding: 10px 12px; border: 1px solid var(--outline); border-radius: 10px; background: var(--input); color: var(--text); font: inherit; font-size: 16px; }
      input:focus-visible { outline: 2px solid var(--accent); outline-offset: 1px; border-color: transparent; }
      button { margin-top: 6px; min-height: 46px; border: 0; border-radius: 999px; background: var(--accent); color: var(--on-accent); font: inherit; font-weight: 600; cursor: pointer; }
      button:hover { filter: brightness(1.08); }
      .error { margin: 0; color: var(--error); font-size: 0.9rem; }
    </style>
  </head>
  <body>
    <main>
      <h1>Acceso privado</h1>
      <form method="post" action="${LOGIN_PATH}">
        <input type="hidden" name="next" value="${escapeHtml(nextPath)}" />
        <label>
          Usuario
          <input name="username" autocomplete="username" autocapitalize="none" spellcheck="false" required autofocus />
        </label>
        <label>
          Contraseña
          <input name="password" type="password" autocomplete="current-password" required />
        </label>
        ${errorHtml}
        <button type="submit">Entrar</button>
      </form>
    </main>
  </body>
</html>`;

  return new Response(html, {
    status: 401,
    headers: {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Robots-Tag': 'noindex, nofollow',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
    },
  });
}
