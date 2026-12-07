import { favorites } from '../data/favorites.svelte';
import { toLoadError } from '../data/http';
import { lastSegment } from '../data/parser';
import { repository } from '../data/repository';
import { watchHistory } from '../data/watchHistory.svelte';
import { parseDeepLink } from '../domain/deepLink';
import {
  contentKindFromPageType,
  isPlayableKind,
  isProgramKind,
  isUpcomingAt,
  itemKey,
  referenceItem,
  type CatalogItem,
  type ExploreEntry,
  type HomeRow,
} from '../domain/models';
import { messages } from './messages.svelte';
import { nav, rememberItem } from './nav.svelte';
import { blockedText, errorText, scheduleLabel } from './text';

/*
 * Acciones de la UI sobre el catálogo (CatalogActions.kt): abrir fichas, reproducir,
 * navegar a portadas/módulos/parrilla, gestionar historial y enlaces entrantes.
 */

export function play(item: CatalogItem, options: { restart?: boolean; startOver?: boolean } = {}) {
  if (item.live?.geoblocked) {
    messages.show(blockedText('GEO_RESTRICTED'));
    return;
  }
  if (item.live && isUpcomingAt(item.live, Date.now())) {
    const schedule = scheduleLabel(item.live, Date.now());
    messages.show(schedule ? `Empieza ${schedule}` : blockedText('NOT_STARTED_YET'));
    return;
  }
  const key = itemKey(item);
  if (item.kind !== 'LIVE' && item.kind !== 'RECORDING') {
    watchHistory.register(item);
  }
  rememberItem(`play:${key}`, item);
  nav.navigate({
    name: 'play',
    id: key,
    kind: item.kind,
    playerHref: item.playerHref ?? '',
    restart: options.restart ?? false,
    startOver: options.startOver ?? false,
    title: item.title,
  });
}

/** Abre la pantalla que corresponde al tipo del ítem. */
export function openItem(item: CatalogItem) {
  const key = itemKey(item);
  if (isProgramKind(item.kind)) {
    rememberItem(`program:${key}`, item);
    nav.navigate({ name: 'program', id: key, title: item.title });
    return;
  }
  if (item.kind === 'LIVE') {
    play(item);
    return;
  }
  if (isPlayableKind(item.kind)) {
    rememberItem(`video:${key}`, item);
    nav.navigate({ name: 'video', id: key, href: item.pageHref ?? '', title: item.title });
    return;
  }
  if (item.pageHref) {
    nav.navigate({ name: 'portada', url: item.pageHref, title: item.title });
  }
}

export function openRow(row: HomeRow, title: string) {
  if (!row.contentUrl) return;
  nav.navigate({
    name: 'module',
    url: row.contentUrl,
    layout: row.layout,
    size: row.size,
    rowType: row.type,
    title,
  });
}

export function openExploreEntry(entry: ExploreEntry) {
  if (!entry.contentUrl) return;
  if (isProgramKind(entry.kind)) {
    const id = lastSegment(entry.contentUrl) ?? entry.id;
    nav.navigate({ name: 'program', id, title: entry.title });
    return;
  }
  nav.navigate({ name: 'portada', url: entry.contentUrl, title: entry.title });
}

export function openProgram(formatId: string, title: string) {
  openItem(referenceItem(formatId, 'FORMAT', title));
}

export function openProgramming(channelId: string, title: string) {
  nav.navigate({ name: 'programming', channelId, title });
}

export function removeFromHistory(item: CatalogItem) {
  const removed = watchHistory.remove(itemKey(item));
  if (removed) {
    messages.show(`«${removed.item.title}» quitado de Seguir viendo`, {
      action: { label: 'Deshacer', run: () => watchHistory.restore(removed) },
    });
  }
}

export function removeFromMyList(item: CatalogItem) {
  const removed = favorites.remove(itemKey(item));
  if (removed) {
    messages.show(`«${removed.item.title}» quitado de Mi lista`, {
      action: { label: 'Deshacer', run: () => favorites.restore(removed) },
    });
  }
}

/** Enlace recibido (compartir, pegar en el buscador): resuelve vía `client/v1/url`. */
export async function openIncomingLink(rawUrl: string, { replace = false } = {}) {
  const link = parseDeepLink(rawUrl);
  if (!link) {
    messages.show('No se ha reconocido este enlace de atresplayer');
    if (replace) nav.navigate({ name: 'home' }, { replace: true });
    return;
  }
  const msgId = messages.show('Abriendo enlace…', { persistent: true });
  let resolved;
  try {
    resolved = await repository.resolveWebPath(link.path);
  } catch (error) {
    messages.show(errorText(toLoadError(error)));
    if (replace) nav.navigate({ name: 'home' }, { replace: true });
    return;
  }
  if (!resolved) {
    messages.show('No se ha podido abrir este enlace de atresplayer');
    if (replace) nav.navigate({ name: 'home' }, { replace: true });
    return;
  }
  messages.dismiss(msgId);
  if (replace) nav.navigate({ name: 'home' }, { replace: true });
  const kind = contentKindFromPageType(resolved.pageType);
  const id = lastSegment(resolved.href) ?? resolved.href;
  const item = referenceItem(id, kind, '', { pageHref: resolved.href });
  openItem(item);
}

/** Compartir: la hoja del sistema si existe; si no, al portapapeles. */
export async function share(title: string, url: string) {
  try {
    if (navigator.share) {
      await navigator.share({ title, url });
      return;
    }
    await navigator.clipboard.writeText(url);
    messages.show('Enlace copiado');
  } catch (error) {
    if ((error as DOMException)?.name !== 'AbortError') messages.show('No se pudo compartir');
  }
}
