/**
 * Única definición de qué hosts remotos acepta la app (AtresplayerHostPolicy.kt).
 * La usan el cliente HTTP, el parser (imágenes) y el resolver de reproducción.
 */
const DEFAULT_ROOTS = ['atresplayer.com', 'atresmedia.com', 'antena3.com'] as const;

export function requireAllowed(url: string, roots: readonly string[] = DEFAULT_ROOTS): URL {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    throw new Error('URL inválida');
  }
  if (parsed.protocol !== 'https:') throw new Error('Solo se permite HTTPS');
  if (parsed.username || parsed.password) throw new Error('La URL no puede contener credenciales');
  if (parsed.port && parsed.port !== '443') throw new Error('Puerto no permitido');
  const host = parsed.hostname.toLowerCase();
  const ok = roots.some((root) => host === root || host.endsWith(`.${root}`));
  if (!ok) throw new Error('Host no permitido');
  return parsed;
}

export function isAllowed(url: string, roots: readonly string[] = DEFAULT_ROOTS): boolean {
  try {
    requireAllowed(url, roots);
    return true;
  } catch {
    return false;
  }
}

/** Eleva `http://` a `https://` y valida contra los dominios permitidos. */
export function sanitizeUrl(value: string | null | undefined, roots: readonly string[] = DEFAULT_ROOTS): string | null {
  if (!value?.trim()) return null;
  const upgraded = value.trim().replace(/^http:\/\//i, 'https://');
  return isAllowed(upgraded, roots) ? upgraded : null;
}
