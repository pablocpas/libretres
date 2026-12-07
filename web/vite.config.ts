/// <reference types="vitest/config" />
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { gzipSync } from 'node:zlib';
import { defineConfig, type Plugin, type ProxyOptions } from 'vite';
import { svelte } from '@sveltejs/vite-plugin-svelte';
import pkg from './package.json' with { type: 'json' };

/**
 * Escribe en `dist/sw.js` la lista de archivos de la app y una versión ligada a su
 * contenido: el service worker los guarda todos al instalarse (la PWA arranca sin
 * red desde la primera visita) y cada compilación distinta estrena caché. Los trozos
 * que la página no carga al arrancar (pantallas diferidas, reproductor, Shaka) van
 * en una lista aparte que se descarga con prioridad baja, para no competir con la portada.
 */
function serviceWorkerPrecache(): Plugin {
  let outDir = 'dist';
  return {
    name: 'libretres-sw-precache',
    apply: 'build',
    configResolved(config) {
      outDir = config.build.outDir;
    },
    closeBundle() {
      const files: string[] = [];
      const walk = (dir: string) => {
        for (const name of readdirSync(dir)) {
          const path = join(dir, name);
          if (statSync(path).isDirectory()) walk(path);
          else files.push(relative(outDir, path).split('\\').join('/'));
        }
      };
      walk(outDir);
      const precache = files.filter((f) => f !== 'sw.js' && !f.startsWith('_') && f !== 'index.html' && !f.endsWith('.map')).sort();
      const html = readFileSync(join(outDir, 'index.html'), 'utf8');
      const isLater = (f: string) => f.startsWith('assets/') && /\.(js|css)$/.test(f) && !html.includes(f);
      const version = precache.filter((f) => f.startsWith('assets/')).join('|');
      let hash = 0;
      for (const char of version) hash = (Math.imul(hash, 31) + char.charCodeAt(0)) | 0;
      checkStartupBudget(outDir, precache.filter((f) => f.startsWith('assets/') && !isLater(f)));
      const swPath = join(outDir, 'sw.js');
      const sw = readFileSync(swPath, 'utf8')
        .replace("'__BUILD_VERSION__'", JSON.stringify(`${pkg.version}-${(hash >>> 0).toString(36)}`))
        .replace("['__PRECACHE_LIST__']", JSON.stringify(precache.filter((f) => !isLater(f)).map((f) => `./${f}`)))
        .replace("['__PRECACHE_LATER__']", JSON.stringify(precache.filter(isLater).map((f) => `./${f}`)));
      writeFileSync(swPath, sw);
    },
  };
}

/**
 * Lo que se descarga para arrancar, comprimido, no puede crecer sin darse cuenta: la
 * compilación falla si se pasa. Si hace falta más, que sea en un trozo aparte.
 */
const STARTUP_BUDGET_KB = { js: 55, css: 8 };

function checkStartupBudget(outDir: string, startup: string[]) {
  const gzipKb = (ext: string) =>
    startup.filter((f) => f.endsWith(ext)).reduce((sum, f) => sum + gzipSync(readFileSync(join(outDir, f)), { level: 9 }).length, 0) / 1024;
  const js = gzipKb('.js');
  const css = gzipKb('.css');
  console.log(`Arranque: ${js.toFixed(1)} KB de JS y ${css.toFixed(1)} KB de CSS (gzip)`);
  if (js > STARTUP_BUDGET_KB.js || css > STARTUP_BUDGET_KB.css) {
    throw new Error(`El arranque supera el presupuesto (${STARTUP_BUDGET_KB.js} KB de JS, ${STARTUP_BUDGET_KB.css} KB de CSS)`);
  }
}

const SESSION_COOKIES = new Set(['A3PSID', 'ATPSESSION']);

function filterSessionCookieHeader(raw: string | undefined): string {
  if (!raw) return '';
  return raw
    .split(';')
    .map((p) => p.trim())
    .filter((p) => {
      const eq = p.indexOf('=');
      return eq > 0 && SESSION_COOKIES.has(p.slice(0, eq).trim());
    })
    .join('; ');
}

function rewriteDevSetCookie(raw: string): string | null {
  const parts = raw.split(';').map((p) => p.trim()).filter(Boolean);
  if (!parts.length) return null;
  const eq = parts[0].indexOf('=');
  if (eq <= 0 || !SESSION_COOKIES.has(parts[0].slice(0, eq).trim())) return null;
  const out = [parts[0], 'Path=/atp-proxy/', 'HttpOnly', 'SameSite=Lax'];
  for (const attr of parts.slice(1)) {
    const lower = attr.toLowerCase();
    if (lower.startsWith('expires=') || lower.startsWith('max-age=')) out.push(attr);
  }
  return out.join('; ');
}

/** Lo mismo que hacen las funciones de Cloudflare (`functions/atp-proxy/`), para desarrollo. */
const atpProxy: Record<string, ProxyOptions> = {
  '/atp-proxy/api': {
    target: 'https://api.atresplayer.com',
    changeOrigin: true,
    rewrite: (path: string) => path.replace(/^\/atp-proxy\/api/, ''),
    headers: { Origin: 'https://www.atresplayer.com', Referer: 'https://www.atresplayer.com/' },
    configure: (proxy) => {
      proxy.on('proxyReq', (proxyReq, req) => {
        const filtered = filterSessionCookieHeader(req.headers.cookie);
        if (filtered) proxyReq.setHeader('cookie', filtered);
        else proxyReq.removeHeader('cookie');
      });
    },
  },
  '/atp-proxy/properties': {
    target: 'https://properties.atresplayer.com',
    changeOrigin: true,
    rewrite: (path: string) => path.replace(/^\/atp-proxy\/properties/, ''),
    headers: { Origin: 'https://www.atresplayer.com', Referer: 'https://www.atresplayer.com/' },
    configure: (proxy) => {
      proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('cookie'));
    },
  },
  '/atp-proxy/account': {
    target: 'https://account.atresplayer.com',
    changeOrigin: true,
    rewrite: (path: string) => path.replace(/^\/atp-proxy\/account/, ''),
    headers: { Origin: 'https://www.atresplayer.com', Referer: 'https://www.atresplayer.com/' },
    configure: (proxy) => {
      proxy.on('proxyReq', (proxyReq, req) => {
        const filtered = filterSessionCookieHeader(req.headers.cookie);
        if (filtered) proxyReq.setHeader('cookie', filtered);
        else proxyReq.removeHeader('cookie');
      });
      proxy.on('proxyRes', (proxyRes, req) => {
        if (req.url?.includes('/auth/v1/logout')) {
          proxyRes.headers['set-cookie'] = [...SESSION_COOKIES].map(
            (name) => `${name}=; Path=/atp-proxy/; HttpOnly; SameSite=Lax; Max-Age=0`,
          );
          return;
        }
        const raw = proxyRes.headers['set-cookie'];
        if (!raw) return;
        const list = Array.isArray(raw) ? raw : [raw];
        const rewritten = list.map(rewriteDevSetCookie).filter((c): c is string => Boolean(c));
        if (rewritten.length) proxyRes.headers['set-cookie'] = rewritten;
        else delete proxyRes.headers['set-cookie'];
      });
    },
  },
};

// Rutas relativas: la app funciona servida desde la raíz o desde una subcarpeta
// (Cloudflare Pages, un NAS...) sin tocar nada.
export default defineConfig({
  base: './',
  define: {
    __APP_VERSION__: JSON.stringify(pkg.version),
  },
  plugins: [svelte(), serviceWorkerPrecache()],
  server: { proxy: atpProxy },
  preview: { proxy: atpProxy },
  build: {
    target: 'es2022',
    cssCodeSplit: true,
    // Shaka va en su propio trozo y solo se descarga al abrir el reproductor.
    chunkSizeWarningLimit: 700,
  },
  test: {
    include: ['tests/**/*.test.{ts,js}'],
  },
});
