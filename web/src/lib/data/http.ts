import { requireAllowed } from '../domain/hostPolicy';

/** Por qué no llegó el contenido; la UI lo explica en el sitio, con su reintento. */
export type LoadError =
  | { type: 'offline' }
  | { type: 'timeout' }
  | { type: 'http'; status: number }
  | { type: 'unknown' };

export class HttpStatusError extends Error {
  constructor(
    readonly status: number,
    readonly apiError: string | null = null,
  ) {
    super(`HTTP ${status}`);
  }
}

export class TimeoutError extends Error {}

export function toLoadError(error: unknown): LoadError {
  if (error instanceof HttpStatusError) return { type: 'http', status: error.status };
  if (error instanceof TimeoutError) return { type: 'timeout' };
  if (error instanceof DOMException && error.name === 'TimeoutError') return { type: 'timeout' };
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return { type: 'offline' };
  // `fetch` falla con TypeError cuando no hay red o se corta la conexión.
  if (error instanceof TypeError) return { type: 'offline' };
  return { type: 'unknown' };
}

export const isAbort = (error: unknown) => error instanceof DOMException && error.name === 'AbortError';

const TIMEOUT_MS = 15_000;

/**
 * `api.atresplayer.com` rechaza orígenes distintos de `www.atresplayer.com` (HTTP 403),
 * así que sus peticiones van por la propia web (`/atp-proxy/api/...`): en Cloudflare
 * Pages las reenvía `functions/atp-proxy/api/[[path]].js`; en desarrollo, Vite.
 * `properties.atresplayer.com` lleva CORS abierto, pero también va por la propia web
 * (`functions/atp-proxy/properties/`): desde el navegador mandaba el `Origin` de esta web.
 */
const PROXIED_HOSTS: Record<string, string> = {
  'api.atresplayer.com': 'atp-proxy/api',
  'properties.atresplayer.com': 'atp-proxy/properties',
};

export function proxyHrefFor(url: string): string | null {
  if (typeof document === 'undefined') return null;
  const parsed = new URL(url);
  const prefix = PROXIED_HOSTS[parsed.hostname];
  if (!prefix) return null;
  return new URL(`./${prefix}${parsed.pathname}${parsed.search}`, document.baseURI).href;
}

export interface FetchOptions {
  signal?: AbortSignal;
  /** Revalida con el servidor (`no-cache`) sin añadir cabeceras que disparen preflight CORS. */
  revalidate?: boolean;
  /** Para el reproductor y enlaces: ni se guarda ni se reutiliza. */
  noStore?: boolean;
}

function extractApiError(body: string): string | null {
  try {
    const parsed = JSON.parse(body) as { error?: unknown; code?: unknown };
    if (typeof parsed.error === 'string' && parsed.error.trim()) return parsed.error.trim().toLowerCase();
    if (typeof parsed.code === 'string' && parsed.code.trim()) return parsed.code.trim().toLowerCase();
  } catch {
    // Cuerpo no JSON.
  }
  return null;
}

/**
 * GET de texto a un host permitido de atresplayer.
 * Solo HTTPS a hosts admitidos por `hostPolicy`, con tiempo máximo y soporte de proxy.
 */
export async function getText(url: string, options: FetchOptions = {}): Promise<string> {
  requireAllowed(url);
  const proxiedHref = proxyHrefFor(url);
  const href = proxiedHref ?? url;
  const proxied = proxiedHref != null;
  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  const signal = options.signal ? AbortSignal.any([options.signal, timeout]) : timeout;
  let response: Response;
  try {
    response = await fetch(href, {
      signal,
      credentials: proxied ? 'same-origin' : 'omit',
      referrerPolicy: 'no-referrer',
      cache: options.noStore ? 'no-store' : options.revalidate ? 'no-cache' : 'default',
    });
  } catch (error) {
    if (timeout.aborted && !options.signal?.aborted) throw new TimeoutError('Tiempo agotado');
    throw error;
  }
  if (!response.ok) {
    const body = await response.text().catch(() => '');
    throw new HttpStatusError(response.status, extractApiError(body));
  }
  // Las redirecciones directas también deben quedarse dentro de la política de hosts.
  if (response.url && !proxied) requireAllowed(response.url);
  return response.text();
}
