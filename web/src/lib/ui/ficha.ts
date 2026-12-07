import { isInProgress, type WatchEntry } from '../data/watchHistory.svelte';
import { itemKey, type CatalogItem, type ExploreEntry, type FormatDetail, type HomeRow } from '../domain/models';
import { AtresplayerUrls } from '../domain/urls';

export type FichaTab = 'EPISODES' | 'MORE_VIDEOS' | 'DETAILS';

export interface FactRow {
  label: string;
  value: string;
}

export interface ExtraDetails {
  /** Datos adicionales que NO se repiten en la línea `meta` de la cabecera ni en `tags`. */
  rows: FactRow[];
  /** Géneros y temáticas clicables que publica la ficha. */
  tags: ExploreEntry[];
}

const isRootChannel = (channelId: string | null | undefined, channelName: string | null | undefined) =>
  channelId === AtresplayerUrls.HOME_CHANNEL_ID || channelName?.trim().toLowerCase() === 'atresplayer';

/**
 * Ficha técnica adicional para la pestaña Detalles de un formato:
 * omite año, edad y género porque ya están en la línea `meta` de la cabecera
 * (y el género además aparece como etiqueta clicable en `tags`).
 */
export function formatExtraDetails(
  detail: FormatDetail,
  channelName: string | null = null,
  channelId: string | null = null,
): ExtraDetails {
  const rows: FactRow[] = [];
  const channel = channelName ?? detail.channelTitle;
  if (channel?.trim() && !isRootChannel(channelId, channel)) {
    rows.push({ label: 'Canal', value: channel.trim() });
  }
  const shownInMeta = (detail.genre ?? detail.category)?.trim().toLowerCase();
  if (detail.category?.trim() && detail.category.trim().toLowerCase() !== shownInMeta) {
    rows.push({ label: 'Categoría', value: detail.category.trim() });
  }
  if (detail.originalTitle?.trim() && detail.originalTitle.trim().toLowerCase() !== detail.title.trim().toLowerCase()) {
    rows.push({ label: 'Título original', value: detail.originalTitle.trim() });
  }
  return { rows, tags: detail.tags };
}

/**
 * Ficha técnica adicional para la pestaña Detalles de un episodio o vídeo:
 * solo incluye campos que no estén ya en `videoDetailMetaLine`.
 */
export function videoExtraDetails(
  item: CatalogItem,
  tags: ExploreEntry[] = [],
  channelName: string | null = null,
): ExtraDetails {
  const rows: FactRow[] = [];
  const channel = channelName ?? item.channelTitle;
  if (channel?.trim() && !isRootChannel(item.channelId, channel)) {
    rows.push({ label: 'Canal', value: channel.trim() });
  }
  if (item.category?.trim() && item.category.trim().toLowerCase() !== item.genre?.trim().toLowerCase()) {
    rows.push({ label: 'Categoría', value: item.category.trim() });
  }
  return { rows, tags };
}

/**
 * Título de la pestaña de vídeos adicionales según lo que contenga:
 * si solo hay recomendaciones externas, "Relacionado"; si incluye Clips, Shorts,
 * Secciones o U7D propios del formato, "Más vídeos".
 */
export function moreVideosTabTitle(rows: readonly HomeRow[]): string {
  const onlyRecommended =
    rows.length > 0 && rows.every((r) => r.contentUrl?.includes('/row/recommended'));
  return onlyRecommended ? 'Relacionado' : 'Más vídeos';
}

export type PlaySuggestion =
  | { type: 'play'; item: CatalogItem }
  | { type: 'continue'; item: CatalogItem; entry: WatchEntry }
  | { type: 'next'; item: CatalogItem };

/**
 * Sugerencia del botón grande en una ficha de formato:
 * - Sin historial: el primer episodio disponible.
 * - A medias: continuar donde se dejó.
 * - Terminado: el siguiente de la lista si existe.
 */
export function suggestPlay(entries: WatchEntry[], formatId: string, episodes: CatalogItem[]): PlaySuggestion | null {
  const last = entries
    .filter((e) => e.item.formatId === formatId && (isInProgress(e) || e.finished))
    .reduce<WatchEntry | null>((best, e) => (!best || e.updatedAt > best.updatedAt ? e : best), null);
  const start = episodes[0] ?? null;
  if (!last) return start ? { type: 'play', item: start } : null;
  if (isInProgress(last)) return { type: 'continue', item: last.item, entry: last };
  const lastKey = itemKey(last.item);
  const idx = episodes.findIndex((ep) => itemKey(ep) === lastKey);
  if (idx >= 0 && idx + 1 < episodes.length) return { type: 'next', item: episodes[idx + 1] };
  if (idx > 0) return { type: 'next', item: episodes[idx - 1] };
  return start ? { type: 'play', item: start } : null;
}

export function suggestionLabel(s: PlaySuggestion): string {
  const verb = s.type === 'continue' ? 'Continuar' : s.type === 'next' ? 'Siguiente' : 'Reproducir';
  return s.item.monoChapter ? verb : `${verb} · ${s.item.title}`;
}
