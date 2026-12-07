/**
 * El reproductor y Shaka (~650 KB sin comprimir) se descargan aparte. Cuando es
 * probable que se vaya a reproducir (se abre una ficha o Directos), se piden y se
 * evalúan cuando el hilo principal queda libre.
 */
let started = false;

export const loadPlayerScreen = () => import('../../screens/Player.svelte');
export const loadShaka = () => import('shaka-player/dist/shaka-player.compiled-es2021.js').then((m) => m.default);

export function preloadPlayer() {
  if (started || typeof document === 'undefined') return;
  started = true;
  const run = () => void Promise.all([loadPlayerScreen(), loadShaka()]).catch(() => (started = false));
  if ('requestIdleCallback' in window) requestIdleCallback(run, { timeout: 2000 });
  else setTimeout(run, 500);
}
