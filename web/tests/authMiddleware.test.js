import { describe, expect, it, vi } from 'vitest';
import { onRequest } from '../functions/_middleware.js';

const ORIGIN = 'https://mi-copia.pages.dev';
const ENV = { AUTH_USER: 'pablo', AUTH_PASS: 'clave-secreta-123' };

function callMiddleware(request, env = ENV) {
  const next = vi.fn(async () => new Response('OK', { status: 200 }));
  return onRequest({ request, env, next }).then((response) => ({ response, next }));
}

describe('middleware de autenticación opcional', () => {
  it('deja pasar todo cuando AUTH_USER o AUTH_PASS no están configuradas', async () => {
    const { response, next } = await callMiddleware(new Request(`${ORIGIN}/`), {});
    expect(response.status).toBe(200);
    expect(next).toHaveBeenCalledTimes(1);
  });

  it('muestra el formulario de acceso en navegación sin sesión y bloquea el proxy con 401', async () => {
    const htmlRes = await callMiddleware(new Request(`${ORIGIN}/`, { headers: { Accept: 'text/html' } }));
    expect(htmlRes.response.status).toBe(401);
    expect(htmlRes.response.headers.get('Content-Type')).toContain('text/html');
    expect(await htmlRes.response.text()).toContain('Acceso privado');
    expect(htmlRes.next).not.toHaveBeenCalled();

    const apiRes = await callMiddleware(new Request(`${ORIGIN}/atp-proxy/api/client/v1/page/live`));
    expect(apiRes.response.status).toBe(401);
    expect(apiRes.next).not.toHaveBeenCalled();
  });

  it('emite cookie firmada válida tras login y permite acceder tanto a la app como al proxy', async () => {
    const login = await callMiddleware(
      new Request(`${ORIGIN}/_auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ username: 'pablo', password: 'clave-secreta-123', next: '/?foo=1' }).toString(),
      }),
    );
    expect(login.response.status).toBe(303);
    expect(login.response.headers.get('Location')).toBe('/?foo=1');
    const cookiePair = (login.response.headers.get('Set-Cookie') ?? '').split(';')[0];

    const authedProxy = await callMiddleware(
      new Request(`${ORIGIN}/atp-proxy/api/client/v1/row/live`, { headers: { Cookie: cookiePair } }),
    );
    expect(authedProxy.response.status).toBe(200);
    expect(authedProxy.next).toHaveBeenCalledTimes(1);

    const invalidated = await callMiddleware(
      new Request(`${ORIGIN}/`, { headers: { Cookie: cookiePair } }),
      { AUTH_USER: 'pablo', AUTH_PASS: 'otra-clave' },
    );
    expect(invalidated.response.status).toBe(401);
  });

  it('ignora redirecciones abiertas y rechaza cookies manipuladas', async () => {
    const login = await callMiddleware(
      new Request(`${ORIGIN}/_auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ username: 'pablo', password: 'clave-secreta-123', next: '//evil.example' }).toString(),
      }),
    );
    expect(login.response.headers.get('Location')).toBe('/');

    const forged = await callMiddleware(new Request(`${ORIGIN}/`, { headers: { Cookie: 'app_session=9999999999.invalida' } }));
    expect(forged.response.status).toBe(401);
  });
});
