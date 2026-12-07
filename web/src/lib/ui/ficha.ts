import { isInProgress, type WatchEntry } from '../data/watchHistory.svelte';
import { itemKey, type CatalogItem, type ExploreEntry, type FormatDetail } from '../domain/models';
import { ageRatingLabel } from './text';

export type FichaTab = 'EPISODES' | 'RELATED' | 'DETAILS';

export const FICHA_TAB_TITLES: Record<FichaTab, string> = {
  EPISODES: 'Capítulos',
  RELATED: 'Relacionado',
  DETAILS: 'Detalles',
};

export interface FactRow {
  label: string;
  value: string;
}

export interface Facts {
  rows: FactRow[];
  compactRowCount: number;
  tags: ExploreEntry[];
}

export function formatFacts(detail: FormatDetail, channelName: string | null = null): Facts {
  const rows: FactRow[] = [];
  const channel = channelName ?? detail.channelTitle;
  if (channel) rows.push({ label: 'Canal', value: channel });
  if (detail.category) rows.push({ label: 'Categoría', value: detail.category });
  if (detail.genre) rows.push({ label: 'Género', value: detail.genre });
  if (detail.productionYear) rows.push({ label: 'Año', value: detail.productionYear });
  const age = ageRatingLabel(detail.ageRating);
  if (age) rows.push({ label: 'Edad', value: age });
  if (detail.originalTitle) rows.push({ label: 'Título original', value: detail.originalTitle });
  return { rows, compactRowCount: Math.min(2, rows.length), tags: detail.tags };
}

export function videoFacts(item: CatalogItem, tags: ExploreEntry[] = [], channelName: string | null = null): Facts {
  const rows: FactRow[] = [];
  const channel = channelName ?? item.channelTitle;
  if (channel) rows.push({ label: 'Canal', value: channel });
  if (item.category) rows.push({ label: 'Categoría', value: item.category });
  if (item.genre) rows.push({ label: 'Género', value: item.genre });
  if (item.productionYear) rows.push({ label: 'Año', value: item.productionYear });
  const age = ageRatingLabel(item.ageRating);
  if (age) rows.push({ label: 'Edad', value: age });
  if (item.originalTitle) rows.push({ label: 'Título original', value: item.originalTitle });
  return { rows, compactRowCount: Math.min(2, rows.length), tags };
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
