import { afterEach, describe, expect, it, vi } from 'vitest';
import { onRequestGet } from '../functions/atp-proxy/properties/[[path]].js';

afterEach(() => {
  vi.unstubAllGlobals();
});

const CHROME = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36';
const path = ['properties', 'v1', 'find', 'properties'];

describe('proxy de las propiedades', () => {
  it('solo deja pedir una propiedad por su clave, desde la propia web', async () => {
    const fetchMock = vi.fn(async () => new Response('{}', { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    const ask = (url, headers = { 'Sec-Fetch-Site': 'same-origin' }, p = path) =>
      onRequestGet({ request: new Request(url, { headers }), params: { path: p } });

    expect((await ask('https://app.example/atp-proxy/properties/properties/v1/find/properties?key=drm', { 'Sec-Fetch-Site': 'cross-site' })).status).toBe(403);
    expect((await ask('https://app.example/atp-proxy/properties/properties/v1/find/properties?key=drm&x=1')).status).toBe(403);
    expect((await ask('https://app.example/atp-proxy/properties/otra/ruta?key=drm', undefined, ['otra', 'ruta'])).status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('pide como la web oficial, con el navegador de quien la usa y sin cookies', async () => {
    const fetchMock = vi.fn(async () => new Response('mobile', { status: 200, headers: { 'Content-Type': 'text/plain' } }));
    vi.stubGlobal('fetch', fetchMock);

    const res = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/properties/properties/v1/find/properties?key=dynamicPatternDevices.webMobile', {
        headers: { 'Sec-Fetch-Site': 'same-origin', 'Sec-Fetch-Mode': 'cors', 'User-Agent': CHROME, Cookie: 'A3PSID=x' },
      }),
      params: { path },
    });
    expect(res.status).toBe(200);
    expect(await res.text()).toBe('mobile');
    expect(res.headers.get('Cache-Control')).toBe('public, max-age=600');
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('https://properties.atresplayer.com/properties/v1/find/properties?key=dynamicPatternDevices.webMobile');
    expect(init.headers.Origin).toBe('https://www.atresplayer.com');
    expect(init.headers['User-Agent']).toBe(CHROME);
    expect(init.headers['Sec-Fetch-Site']).toBe('same-site');
    expect(init.headers.Cookie).toBeUndefined();
    expect(JSON.stringify(init.headers)).not.toMatch(/libretres/i);
  });
});
