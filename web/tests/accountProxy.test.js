import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  filterSessionCookies,
  onRequestGet,
  onRequestPost,
  rewriteSetCookie,
} from '../functions/atp-proxy/account/[[path]].js';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('proxy de cuenta de atresplayer', () => {
  it('filtra únicamente A3PSID y ATPSESSION sin filtrar cookies internas', () => {
    expect(filterSessionCookies('app_session=secreta; A3PSID=abc123; other=foo; ATPSESSION=xyz')).toBe(
      'A3PSID=abc123; ATPSESSION=xyz',
    );
    expect(filterSessionCookies('app_session=solo-interna')).toBe('');
  });

  it('reescribe Set-Cookie al ámbito /atp-proxy/ como HttpOnly SameSite=Lax', () => {
    const httpsCookie = rewriteSetCookie('A3PSID=tok123; Domain=.atresplayer.com; Path=/; Secure; HttpOnly; Max-Age=3600', true);
    expect(httpsCookie).toBe('A3PSID=tok123; Path=/atp-proxy/; HttpOnly; SameSite=Lax; Max-Age=3600; Secure');

    const httpCookie = rewriteSetCookie('A3PSID=tok123; Domain=.atresplayer.com; Path=/; Secure', false);
    expect(httpCookie).toBe('A3PSID=tok123; Path=/atp-proxy/; HttpOnly; SameSite=Lax');

    expect(rewriteSetCookie('OTRA=123; Path=/', true)).toBeNull();
  });

  it('rechaza rutas no permitidas y peticiones cross-site', async () => {
    const badPath = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/account/user/v1/other', {
        headers: { 'Sec-Fetch-Site': 'same-origin' },
      }),
      params: { path: ['user', 'v1', 'other'] },
    });
    expect(badPath.status).toBe(403);

    const crossSite = await onRequestPost({
      request: new Request('https://app.example/atp-proxy/account/auth/v1/login', {
        method: 'POST',
        headers: { 'Sec-Fetch-Site': 'cross-site' },
        body: 'username=a&password=b',
      }),
      params: { path: ['auth', 'v1', 'login'] },
    });
    expect(crossSite.status).toBe(403);
  });

  it('reenvía login y expira cookies al cerrar sesión', async () => {
    const fetchMock = vi.fn(async () => {
      return new Response('{}', {
        status: 200,
        headers: {
          'Content-Type': 'application/json',
          'Set-Cookie': 'A3PSID=sesion-ok; Domain=.atresplayer.com; Path=/; Secure; HttpOnly',
        },
      });
    });
    vi.stubGlobal('fetch', fetchMock);

    const loginRes = await onRequestPost({
      request: new Request('https://app.example/atp-proxy/account/auth/v1/login', {
        method: 'POST',
        headers: { 'Sec-Fetch-Site': 'same-origin', 'Content-Type': 'application/x-www-form-urlencoded' },
        body: 'username=u%40example.com&password=secret',
      }),
      params: { path: ['auth', 'v1', 'login'] },
    });
    expect(loginRes.status).toBe(200);
    expect(loginRes.headers.get('Set-Cookie')).toContain('A3PSID=sesion-ok; Path=/atp-proxy/; HttpOnly; SameSite=Lax');
    expect(fetchMock.mock.calls[0][0]).toBe('https://account.atresplayer.com/auth/v1/login');

    const logoutRes = await onRequestGet({
      request: new Request('https://app.example/atp-proxy/account/auth/v1/logout', {
        headers: { 'Sec-Fetch-Site': 'same-origin', Cookie: 'app_session=priv; A3PSID=sesion-ok' },
      }),
      params: { path: ['auth', 'v1', 'logout'] },
    });
    expect(logoutRes.status).toBe(200);
    expect(fetchMock.mock.calls[1][1].headers.Cookie).toBe('A3PSID=sesion-ok');
    expect(logoutRes.headers.get('Set-Cookie')).toContain('Max-Age=0');
  });

  it('el inicio de sesión sale con el navegador de quien usa la web', async () => {
    const fetchMock = vi.fn(async () => new Response('{}', { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    await onRequestPost({
      request: new Request('https://app.example/atp-proxy/account/auth/v1/login', {
        method: 'POST',
        headers: {
          'Sec-Fetch-Site': 'same-origin',
          'Content-Type': 'application/x-www-form-urlencoded',
          'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36',
        },
        body: 'username=u%40example.com&password=secret',
      }),
      params: { path: ['auth', 'v1', 'login'] },
    });
    await onRequestGet({
      request: new Request('https://app.example/atp-proxy/account/user/v1/me', {
        headers: { 'Sec-Fetch-Site': 'same-origin', 'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36' },
      }),
      params: { path: ['user', 'v1', 'me'] },
    });
    for (const [, init] of fetchMock.mock.calls) {
      expect(init.headers['User-Agent']).toBe('Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36');
      expect(JSON.stringify(init.headers)).not.toMatch(/libretres/i);
    }
  });
});
