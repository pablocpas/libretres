/**
 * Enlaces entrantes de atresplayer (DeepLink.kt): función pura sobre la URL, sin red.
 * Acepta URLs web de atresplayer.com y el esquema propio `atresplayer://`.
 */

export type DeepLink =
  | { type: 'webPath'; path: string }
  | { type: 'appScheme'; path: string };

const DOMAINS = new Set([
  'atresplayer.com',
  'www.atresplayer.com',
  'click.mail.atresplayer.com',
  'cloud.mail.atresplayer.com',
  'image.mail.atresplayer.com',
  'view.mail.atresplayer.com',
]);

export function parseDeepLink(raw: string): DeepLink | null {
  let parsed: URL;
  try {
    parsed = new URL(raw.trim());
  } catch {
    return null;
  }
  const scheme = parsed.protocol.toLowerCase();
  const host = parsed.hostname.toLowerCase();
  const isSelfScheme = scheme === 'atresplayer:';
  if (!isSelfScheme && scheme !== 'https:' && scheme !== 'http:') return null;
  if (!DOMAINS.has(host)) return null;

  const path = parsed.pathname || '/';
  // `content?uri=…` de los correos de campaña: se decodifica una sola vez.
  if (path === '/content' || path.endsWith('/content')) {
    const inner = parsed.searchParams.get('uri');
    return inner ? parseDeepLink(inner) : null;
  }

  const normalized = path.startsWith('/') ? path : `/${path}`;
  return isSelfScheme ? { type: 'appScheme', path: normalized } : { type: 'webPath', path: normalized };
}
