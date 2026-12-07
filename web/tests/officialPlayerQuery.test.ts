import { describe, expect, it } from 'vitest';
import { browserFlags, drmEnabled } from '../src/lib/data/officialPlayerQuery';

/** La propiedad `drm` tal como la servía atresplayer el 07-12-2026. */
const DRM = {
  web: { tizen: false, webos: false, chrome: false, firefox: false, msedge: false, safari: false, android: false, windows: false },
};

const CHROME_LINUX = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36';
const SAFARI_MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15';
const CHROME_ANDROID = 'Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';

describe('parámetros del reproductor como la web oficial', () => {
  it('reconoce el navegador con los nombres de la web oficial', () => {
    expect(browserFlags(CHROME_LINUX)).toEqual({ chrome: true, linux: true, desktop: true });
    expect(browserFlags(SAFARI_MAC)).toEqual({ safari: true, macos: true, desktop: true });
    expect(browserFlags(CHROME_ANDROID)).toEqual({ chrome: true, android: true, mobile: true });
  });

  it('con la propiedad actual, el DRM está desactivado en los navegadores listados', () => {
    expect(drmEnabled(DRM, browserFlags(CHROME_LINUX))).toBe(false);
    expect(drmEnabled(DRM, browserFlags(SAFARI_MAC))).toBe(false);
  });

  it('una clave compuesta gana a las simples, y sin ninguna se aplica la regla por defecto', () => {
    const drm = { web: { chrome: false, android_chrome: true } };
    expect(drmEnabled(drm, browserFlags(CHROME_ANDROID))).toBe(true);
    // Sin propiedad: activo salvo en Safari fuera de iOS.
    expect(drmEnabled(null, browserFlags(CHROME_LINUX))).toBe(true);
    expect(drmEnabled(null, browserFlags(SAFARI_MAC))).toBe(false);
  });
});
