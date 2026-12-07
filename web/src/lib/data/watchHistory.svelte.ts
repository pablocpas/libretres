import { itemKey, referenceItem, type CatalogItem, type ContentKind } from '../domain/models';

/*
 * "Seguir viendo" local, sin cuenta (WatchHistory.kt): las últimas reproducciones y
 * su posición, en `localStorage`. El estado es reactivo; el guardado se agrupa para
 * que la escritura cada pocos segundos durante la reproducción no cueste nada.
 */

export interface WatchEntry {
  item: CatalogItem;
  positionMs: number;
  durationMs: number;
  updatedAt: number;
  /** Visto hasta el final: fuera de "Seguir viendo", pero sirve para saber cuál es el siguiente. */
  finished: boolean;
}

const KEY = 'libretres.history.v1';
const MAX_ENTRIES = 60;
const MAX_AGE_MS = 60 * 24 * 60 * 60 * 1000;
export const MIN_POSITION_MS = 30_000;
const FINISHED_FRACTION = 0.95;

export const entryProgress = (e: WatchEntry) => (e.durationMs > 0 ? Math.min(1, Math.max(0, e.positionMs / e.durationMs)) : 0);
export const isInProgress = (e: WatchEntry) => !e.finished && e.positionMs >= MIN_POSITION_MS;

const VALID_KINDS = new Set<ContentKind>([
  'FORMAT', 'SEASON', 'EPISODE', 'VIDEO', 'LIVE', 'CHANNEL', 'CATEGORY', 'GENRE', 'NEWS', 'FACE', 'RECORDING', 'PROMOTION', 'UNKNOWN',
]);

/** Solo lo que hace falta para volver a abrir y reproducir el ítem (también en "Mi lista"). */
export function slim(item: CatalogItem): CatalogItem {
  const kind: ContentKind = VALID_KINDS.has(item.kind) ? item.kind : 'VIDEO';
  return referenceItem(item.id, kind, item.title, {
    resourceId: item.resourceId || item.id,
    subtitle: item.subtitle,
    pageHref: item.pageHref,
    webPath: item.webPath,
    playerHref: item.playerHref,
    images: item.images,
    formatId: item.formatId,
    formatTitle: item.formatTitle,
    seasonTitle: item.seasonTitle,
    seasonNumber: item.seasonNumber,
    episodeNumber: item.episodeNumber,
    seasonEpNumber: item.seasonEpNumber,
    durationMs: item.durationMs,
    publicationDateMs: item.publicationDateMs,
    ageRating: item.ageRating,
    genre: item.genre,
    channelId: item.channelId,
    channelTitle: item.channelTitle,
    isAudio: item.isAudio,
    isVertical: item.isVertical,
    monoChapter: item.monoChapter,
  });
}

function load(): WatchEntry[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(KEY) ?? '[]');
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((e) => e && typeof e.item?.id === 'string' && typeof e.item?.title === 'string')
      .map((e) => ({
        item: slim(e.item as CatalogItem),
        positionMs: Number(e.positionMs) || 0,
        durationMs: Number(e.durationMs) || 0,
        updatedAt: Number(e.updatedAt) || 0,
        finished: e.finished === true,
      }));
  } catch {
    return [];
  }
}

class WatchHistory {
  entries = $state<WatchEntry[]>(load());

  /** Solo lo empezado y no terminado, lo más reciente primero. */
  resumable = $derived(this.entries.filter(isInProgress).sort((a, b) => b.updatedAt - a.updatedAt));

  byKey = $derived(new Map(this.entries.map((e) => [itemKey(e.item), e])));

  #saveTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    if (typeof window !== 'undefined') {
      window.addEventListener('storage', (e) => {
        if (e.key === KEY) this.entries = load();
      });
      window.addEventListener('pagehide', () => this.flush());
    }
  }

  entryFor(key: string): WatchEntry | undefined {
    return this.byKey.get(key);
  }

  /** Registra el ítem antes de reproducirlo para que el progreso tenga a qué asociarse. */
  register(item: CatalogItem) {
    if (item.kind === 'LIVE' || item.kind === 'RECORDING') return;
    const key = itemKey(item);
    const existing = this.entryFor(key);
    this.#save([
      ...this.entries.filter((e) => itemKey(e.item) !== key),
      {
        item: slim(item),
        positionMs: existing?.positionMs ?? 0,
        durationMs: existing?.durationMs ?? item.durationMs ?? 0,
        updatedAt: Date.now(),
        finished: existing?.finished ?? false,
      },
    ]);
  }

  updateProgress(key: string, positionMs: number, durationMs: number) {
    const entry = this.entryFor(key);
    if (!entry || !(durationMs > 0)) return;
    const finished = positionMs >= durationMs * FINISHED_FRACTION;
    if (!finished && positionMs < MIN_POSITION_MS) return;
    this.#save([
      ...this.entries.filter((e) => itemKey(e.item) !== key),
      {
        ...entry,
        positionMs: finished ? Math.round(durationMs) : Math.round(positionMs),
        durationMs: Math.round(durationMs),
        updatedAt: Date.now(),
        finished,
      },
    ]);
  }

  remove(key: string): WatchEntry | undefined {
    const removed = this.entryFor(key);
    if (removed) this.#save(this.entries.filter((e) => itemKey(e.item) !== key));
    return removed;
  }

  restore(entry: WatchEntry) {
    const key = itemKey(entry.item);
    this.#save([...this.entries.filter((e) => itemKey(e.item) !== key), entry]);
  }

  flush() {
    if (this.#saveTimer) {
      clearTimeout(this.#saveTimer);
      this.#saveTimer = null;
    }
    try {
      localStorage.setItem(KEY, JSON.stringify(this.entries));
    } catch {
      // Sin espacio o sin almacenamiento: el historial vive mientras dure la sesión.
    }
  }

  #save(entries: WatchEntry[]) {
    const now = Date.now();
    this.entries = entries
      .filter((e) => now - e.updatedAt < MAX_AGE_MS)
      .sort((a, b) => b.updatedAt - a.updatedAt)
      .slice(0, MAX_ENTRIES);
    if (!this.#saveTimer) this.#saveTimer = setTimeout(() => this.flush(), 500);
  }
}

export const watchHistory = new WatchHistory();
