import { afterEach, describe, expect, it, vi } from 'vitest';
import { onRequestGet } from '../functions/atp-proxy/api/[[path]].js';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('proxy de la API de atresplayer', () => {
  it('rechaza peticiones cross-site y rutas fuera de client/v1 y player/v1', async () => {
    const crossSite = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/client/v1/row/live', {
        headers: { 'Sec-Fetch-Site': 'cross-site' },
      }),
      params: { path: ['client', 'v1', 'row', 'live'] },
    });
    expect(crossSite.status).toBe(403);

    const invalid = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/account/v1/login', {
        headers: { 'Sec-Fetch-Site': 'same-origin' },
      }),
      params: { path: ['account', 'v1', 'login'] },
    });
    expect(invalid.status).toBe(403);
  });

  it('reenvía `client/v1/...` con caché y `player/v1/...` siempre sin caché', async () => {
    const fetchMock = vi.fn(async () => new Response('{"ok":true}', { status: 200, headers: { 'Content-Type': 'application/json' } }));
    vi.stubGlobal('fetch', fetchMock);

    const catalogRes = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/client/v1/row/live', {
        headers: { 'Sec-Fetch-Site': 'same-origin' },
      }),
      params: { path: ['client', 'v1', 'row', 'live'] },
    });
    expect(catalogRes.status).toBe(200);
    expect(catalogRes.headers.get('Cache-Control')).toContain('max-age=60');
    expect(fetchMock.mock.calls[0][0]).toBe('https://api.atresplayer.com/client/v1/row/live');

    const playerRes = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/player/v1/episode/abc', {
        headers: { 'Sec-Fetch-Site': 'same-origin' },
      }),
      params: { path: ['player', 'v1', 'episode', 'abc'] },
    });
    expect(playerRes.status).toBe(200);
    expect(playerRes.headers.get('Cache-Control')).toBe('no-store');

    // Con cookie de sesión: reenvía solo A3PSID (nunca app_session) y desactiva caché pública.
    const authedRes = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/client/v1/row/live', {
        headers: { 'Sec-Fetch-Site': 'same-origin', Cookie: 'app_session=priv; A3PSID=tok99' },
      }),
      params: { path: ['client', 'v1', 'row', 'live'] },
    });
    expect(authedRes.status).toBe(200);
    expect(authedRes.headers.get('Cache-Control')).toBe('private, no-store');
    expect(fetchMock.mock.calls[2][1].headers.Cookie).toBe('A3PSID=tok99');
  });

  it('se identifica con el navegador de quien usa la web, no como LibreTres', async () => {
    const fetchMock = vi.fn(async () => new Response('{}', { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/player/v1/episode/abc', {
        headers: {
          'Sec-Fetch-Site': 'same-origin',
          'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36',
          'Accept-Language': 'es-ES,es;q=0.9',
          'Sec-CH-UA-Platform': '"Linux"',
        },
      }),
      params: { path: ['player', 'v1', 'episode', 'abc'] },
    });
    const sent = fetchMock.mock.calls[0][1].headers;
    expect(sent['User-Agent']).toBe('Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36');
    expect(sent['Accept-Language']).toBe('es-ES,es;q=0.9');
    expect(sent['Sec-CH-UA-Platform']).toBe('"Linux"');
    expect(JSON.stringify(sent)).not.toMatch(/libretres/i);

    // Sin cabecera del navegador no se inventa ninguna.
    await onRequestGet({
      request: new Request('https://app.example/atp-proxy/api/player/v1/episode/abc', {
        headers: { 'Sec-Fetch-Site': 'same-origin' },
      }),
      params: { path: ['player', 'v1', 'episode', 'abc'] },
    });
    expect(fetchMock.mock.calls[1][1].headers['User-Agent']).toBeUndefined();
  });
});
