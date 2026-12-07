import { afterEach, describe, expect, it, vi } from 'vitest';
import { getText, HttpStatusError, toLoadError } from '../src/lib/data/http';
import { httpErrorToBlockReason } from '../src/lib/data/playbackRepository';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('http y clasificación de errores', () => {
  it('rechaza hosts fuera de la allowlist sin tocar la red', async () => {
    const spy = vi.fn();
    vi.stubGlobal('fetch', spy);
    await expect(getText('https://otro-dominio.example/data.json')).rejects.toThrow();
    expect(spy).not.toHaveBeenCalled();
  });

  it('extrae el campo `error` del JSON en respuestas 403 para distinguir registro vs pago', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(JSON.stringify({ error: 'required_registered' }), { status: 403 })),
    );
    let caught: unknown;
    try {
      await getText('https://api.atresplayer.com/player/v1/episode/abc');
    } catch (err) {
      caught = err;
    }
    expect(caught).toBeInstanceOf(HttpStatusError);
    expect(httpErrorToBlockReason(caught as HttpStatusError)).toBe('LOGIN_REQUIRED');
    expect(httpErrorToBlockReason(new HttpStatusError(403, 'required_paid'))).toBe('SUBSCRIPTION_REQUIRED');
    expect(toLoadError(caught)).toEqual({ type: 'http', status: 403 });
  });
});
