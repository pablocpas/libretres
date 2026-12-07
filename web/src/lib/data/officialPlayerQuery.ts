import { isAbort } from './http';
import { repository } from './repository';

/**
 * Los parámetros que la web oficial añade a la URL del reproductor, calculados igual
 * que ella con sus propiedades remotas. Sin ellos, cada reproducción nos distinguía
 * de la web oficial en los registros de la API.
 *
 * - `usp=true` y `device` = `dynamicPatternDevices.webMobile` o `.webDesktop`;
 * - después, `NODRM=true` si la propiedad `drm` desactiva el DRM en este navegador.
 */

/** Rasgos del navegador con los nombres que usa la web oficial (los de Bowser). */
export function browserFlags(
  userAgent: string,
  platform = '',
  maxTouchPoints = 0,
): Record<string, boolean> {
  const ua = userAgent;
  const flags: Record<string, boolean> = {};
  const browser = /Edg(e|A|iOS)?\//.test(ua)
    ? 'edge'
    : /OPR\/|Opera/.test(ua)
      ? 'opera'
      : /SamsungBrowser\//.test(ua)
        ? 'samsung_internet'
        : /Firefox\/|FxiOS\//.test(ua)
          ? 'firefox'
          : /Chrome\/|CriOS\//.test(ua)
            ? 'chrome'
            : /Safari\//.test(ua)
              ? 'safari'
              : null;
  if (browser) flags[browser] = true;
  const os = /Android/.test(ua)
    ? 'android'
    : /iPhone|iPad|iPod/.test(ua)
      ? 'ios'
      : /Windows/.test(ua)
        ? 'windows'
        : /Mac OS X|Macintosh/.test(ua)
          ? 'macos'
          : /Linux/.test(ua)
            ? 'linux'
            : null;
  if (os) flags[os] = true;
  const ipad = platform === 'MacIntel' && maxTouchPoints > 1;
  if (ipad) flags.ipad = true;
  const kind = /iPad|Tablet/.test(ua) || ipad || (/Android/.test(ua) && !/Mobile/.test(ua))
    ? 'tablet'
    : /Mobi|iPhone|iPod|Android/.test(ua)
      ? 'mobile'
      : 'desktop';
  flags[kind] = true;
  return flags;
}

/**
 * Si el DRM está activo, como lo decide la web oficial: una clave compuesta
 * (`ios_safari`) que case gana a todas; si no, la primera simple que case; sin
 * ninguna, activo salvo en Safari fuera de iOS.
 */
export function drmEnabled(drm: unknown, flags: Record<string, boolean>): boolean {
  const web = (drm as { web?: Record<string, unknown> } | null)?.web ?? {};
  const matches = (key: string) => flags[key] === true;
  let chosen: unknown = undefined;
  let found = false;
  const simple: unknown[] = [];
  for (const [key, value] of Object.entries(web)) {
    if (key.includes('_')) {
      if (key.split('_').every(matches)) {
        chosen = value;
        found = true;
      }
    } else if (matches(key)) {
      simple.push(value);
    }
  }
  if (!found && simple.length) {
    chosen = simple[0];
    found = true;
  }
  if (found) return chosen === true;
  return flags.ios === true || flags.safari !== true;
}

async function property(key: string, signal?: AbortSignal): Promise<unknown> {
  try {
    const raw = (await repository.loadProperty(key, signal)).trim();
    try {
      return JSON.parse(raw);
    } catch {
      return raw;
    }
  } catch (error) {
    if (isAbort(error)) throw error;
    return null;
  }
}

/** La URL del reproductor con los parámetros de la web oficial, en su orden. */
export async function officialPlayerHref(href: string, signal?: AbortSignal): Promise<string> {
  const nav = typeof navigator !== 'undefined' ? navigator : null;
  const flags = browserFlags(nav?.userAgent ?? '', nav?.platform ?? '', nav?.maxTouchPoints ?? 0);
  const [patterns, drm] = await Promise.all([property('dynamicPatternDevices', signal), property('drm', signal)]);
  const devices = (patterns && typeof patterns === 'object' ? patterns : {}) as Record<string, unknown>;
  const device = devices[flags.mobile || flags.tablet ? 'webMobile' : 'webDesktop'];
  const url = new URL(href);
  url.searchParams.append('usp', 'true');
  url.searchParams.append('device', typeof device === 'string' ? device : 'undefined');
  if (!drmEnabled(drm, flags)) url.searchParams.append('NODRM', 'true');
  return url.toString();
}
