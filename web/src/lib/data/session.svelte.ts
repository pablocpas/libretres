import { documentCache } from './documentCache';

/** Datos de la cuenta que devuelve `user/v1/me` (AccountService.kt). */
export interface Account {
  email: string | null;
  firstName: string | null;
  avatarUrl: string | null;
}

export const accountDisplayName = (a: Account | null): string | null =>
  a?.firstName?.trim() || a?.email?.trim() || null;

export type SignInError = 'INVALID_CREDENTIALS' | 'INVALID_REQUEST' | 'OFFLINE' | 'UNKNOWN';

export function signInErrorText(reason: SignInError): string {
  switch (reason) {
    case 'INVALID_CREDENTIALS': return 'Usuario o contraseña incorrectos';
    case 'INVALID_REQUEST': return 'Introduce tu correo y tu contraseña';
    case 'OFFLINE': return 'Sin conexión a Internet';
    default: return 'No se pudo iniciar sesión';
  }
}

export type SignInResult = { ok: true } | { ok: false; reason: SignInError };

function accountUrl(path: string): string {
  const base = typeof document !== 'undefined' ? document.baseURI : 'https://localhost/';
  return new URL(`./atp-proxy/account/${path}`, base).href;
}

function parseAccount(raw: string): Account | null {
  try {
    const obj = JSON.parse(raw) as Record<string, unknown>;
    const str = (k: string) => (typeof obj[k] === 'string' && (obj[k] as string).trim() ? (obj[k] as string).trim() : null);
    const avatarObj = obj.avatar && typeof obj.avatar === 'object' ? (obj.avatar as Record<string, unknown>) : null;
    const avatarUrl =
      (avatarObj && typeof avatarObj.url === 'string' && avatarObj.url.trim() ? avatarObj.url.trim() : null) ??
      str('avatar');
    return {
      email: str('email'),
      firstName: str('name') ?? str('firstName'),
      avatarUrl,
    };
  } catch {
    return null;
  }
}

function classifyError(status: number, body: string): SignInError {
  let code = '';
  try {
    const parsed = JSON.parse(body) as { error?: unknown; code?: unknown };
    if (typeof parsed.error === 'string') code = parsed.error.toLowerCase();
    else if (typeof parsed.code === 'string') code = parsed.code.toLowerCase();
  } catch {
    // Cuerpo no JSON.
  }
  if (code === 'invalid_grant' || code === 'invalid_credentials') return 'INVALID_CREDENTIALS';
  if (code === 'invalid_request') return 'INVALID_REQUEST';
  if (status === 401 || status === 400) return 'INVALID_CREDENTIALS';
  return 'UNKNOWN';
}

/**
 * Sesión de cuenta de atresplayer (SessionRepository.kt).
 *
 * La sesión real vive en una cookie `HttpOnly` gestionada por el navegador bajo
 * `/atp-proxy/`; JavaScript nunca toca la cookie ni guarda la contraseña.
 */
class SessionStore {
  status = $state<'unknown' | 'signed_out' | 'signed_in'>('unknown');
  account = $state<Account | null>(null);
  busy = $state(false);

  isSignedIn = $derived(this.status === 'signed_in');

  #restorePromise: Promise<void> | null = null;

  /** Consulta `user/v1/me` una vez para saber si el navegador ya tiene cookie de sesión. */
  ensureLoaded(): Promise<void> {
    if (this.status !== 'unknown') return Promise.resolve();
    if (!this.#restorePromise) {
      this.#restorePromise = this.#fetchMe().finally(() => {
        this.#restorePromise = null;
      });
    }
    return this.#restorePromise;
  }

  async #fetchMe(): Promise<void> {
    try {
      const response = await fetch(accountUrl('user/v1/me'), {
        credentials: 'same-origin',
        referrerPolicy: 'no-referrer',
        cache: 'no-store',
      });
      if (response.ok) {
        const raw = await response.text();
        this.account = parseAccount(raw);
        this.status = 'signed_in';
      } else {
        this.account = null;
        this.status = 'signed_out';
      }
    } catch {
      // Sin red: no podemos confirmar sesión.
      if (this.status === 'unknown') this.status = 'signed_out';
    }
  }

  async signIn(username: string, password: string): Promise<SignInResult> {
    const user = username.trim();
    if (!user || !password) return { ok: false, reason: 'INVALID_REQUEST' };
    this.busy = true;
    try {
      let response: Response;
      try {
        response = await fetch(accountUrl('auth/v1/login'), {
          method: 'POST',
          credentials: 'same-origin',
          referrerPolicy: 'no-referrer',
          cache: 'no-store',
          headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({ username: user, password }).toString(),
        });
      } catch {
        return { ok: false, reason: 'OFFLINE' };
      }

      if (!response.ok) {
        const body = await response.text().catch(() => '');
        return { ok: false, reason: classifyError(response.status, body) };
      }

      // Login OK: limpiamos la caché del catálogo y consultamos el perfil.
      await documentCache.clear();
      await this.#fetchMe();
      if (this.status !== 'signed_in') {
        this.account = { email: user, firstName: null, avatarUrl: null };
        this.status = 'signed_in';
      }
      return { ok: true };
    } finally {
      this.busy = false;
    }
  }

  async signOut(): Promise<void> {
    this.busy = true;
    try {
      await fetch(accountUrl('auth/v1/logout'), {
        credentials: 'same-origin',
        referrerPolicy: 'no-referrer',
        cache: 'no-store',
      }).catch(() => {});
      await documentCache.clear();
      this.account = null;
      this.status = 'signed_out';
    } finally {
      this.busy = false;
    }
  }
}

export const session = new SessionStore();
