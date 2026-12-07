import type { CatalogItem, FormatDetail } from './models';
import type { LoadError } from '../data/http';

/**
 * Decisión pura de qué enseña el cuerpo de una ficha de formato (ProgramBody.kt).
 */
export type ProgramBody =
  | { type: 'loading' }
  | { type: 'episodes' }
  | { type: 'singleVideo' }
  | { type: 'noEpisodes'; error: LoadError | null }
  | { type: 'failed'; error: LoadError };

export function isSingleVideoOf(episodes: readonly CatalogItem[], formatId: string): boolean {
  return episodes.length === 1 && episodes[0].monoChapter && episodes[0].formatId === formatId;
}

export function programBody(input: {
  formatId: string;
  detail: FormatDetail | null;
  episodes: readonly CatalogItem[];
  isLoading: boolean;
  error: LoadError | null;
}): ProgramBody {
  if (input.isLoading && input.episodes.length === 0) return { type: 'loading' };
  if (input.episodes.length > 0) {
    return isSingleVideoOf(input.episodes, input.formatId) ? { type: 'singleVideo' } : { type: 'episodes' };
  }
  if (input.detail == null && input.error != null) return { type: 'failed', error: input.error };
  return { type: 'noEpisodes', error: input.error };
}
