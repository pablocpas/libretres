import {
  type CatalogItem,
  type CatalogLoad,
  type CatalogModule,
  type CatalogPage,
  type Channel,
  type ExploreSection,
  type HomeFeed,
  type ProgrammingEntry,
  type SearchEntity,
} from '../domain/models';
import { AtresplayerUrls } from '../domain/urls';
import { documentCache } from './documentCache';
import { HttpStatusError, getText, isAbort } from './http';
import {
  buildExploreSections,
  parseCategories,
  parseChannelProperties,
  parseChannels,
  parseFeed,
  parseItemPage,
  parseModule,
  parsePageDetail,
  parseProgramming,
  parseSearchEntities,
  parseU7d,
  type PageDetail,
} from './parser';

/** Ausencia de copia local cuando se pidió solo caché. */
export class NotCachedError extends Error {
  constructor() {
    super('Sin copia local');
  }
}

export interface LoadOptions {
  forceRefresh?: boolean;
  cachedOnly?: boolean;
  signal?: AbortSignal;
}

export interface ResolvedLink {
  href: string;
  pageType: string | null;
}

const HOME_FRESH_MS = 2 * 60_000;
const HOME_STALE_MS = 24 * 60 * 60_000;
const MODULE_FRESH_MS = 5 * 60_000;
const MODULE_STALE_MS = 24 * 60 * 60_000;
const PAGE_FRESH_MS = 15 * 60_000;
const PAGE_STALE_MS = 7 * 24 * 60 * 60_000;
const CONFIG_FRESH_MS = 60 * 60_000;
const PROPERTY_FRESH_MS = 10 * 60 * 1000;
const CONFIG_STALE_MS = 7 * 24 * 60 * 60_000;
const LIVE_FRESH_MS = 60_000;
const LIVE_STALE_MS = 60 * 60_000;

const requiresSession = (status: number) => status === 401 || status === 403;

export function withPage(url: string, page: number): string {
  if (url.includes('page=')) return url.replace(/page=\d+/, `page=${page}`);
  return url.includes('?') ? `${url}&page=${page}` : `${url}?page=${page}`;
}

async function loadDocument<T>(
  url: string,
  freshMs: number,
  staleMs: number,
  parse: (raw: string) => T,
  options: LoadOptions = {},
): Promise<CatalogLoad<T>> {
  const { forceRefresh = false, cachedOnly = false, signal } = options;
  const now = Date.now();
  const cached = await documentCache.read(url);
  if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
  const age = cached ? now - cached.savedAt : Infinity;

  const parseCached = (): T | null => {
    if (!cached) return null;
    try {
      return parse(cached.raw);
    } catch {
      return null;
    }
  };

  if (cachedOnly) {
    const val = parseCached();
    if (val == null) throw new NotCachedError();
    return { value: val, isStale: age > freshMs };
  }

  if (!forceRefresh && age <= freshMs) {
    const val = parseCached();
    if (val != null) return { value: val, isStale: false };
  }

  try {
    const raw = await getText(url, { signal, revalidate: Boolean(cached) });
    const value = parse(raw);
    void documentCache.write(url, raw, Date.now());
    return { value, isStale: false };
  } catch (error) {
    if (isAbort(error) || signal?.aborted) throw error;
    if (age <= staleMs) {
      const val = parseCached();
      if (val != null) return { value: val, isStale: true };
    }
    throw error;
  }
}

export const repository = {
  loadPortada(url: string, options: LoadOptions = {}): Promise<CatalogLoad<HomeFeed>> {
    return loadDocument(url, HOME_FRESH_MS, HOME_STALE_MS, parseFeed, options);
  },

  async loadModule(url: string, title = '', options: LoadOptions = {}): Promise<CatalogLoad<CatalogModule>> {
    try {
      return await loadDocument(url, MODULE_FRESH_MS, MODULE_STALE_MS, (raw) => parseModule(raw, title), options);
    } catch (error) {
      // Sin sesión, "Seguir viendo", "Mi lista" y las grabaciones responden 401/403: se ocultan limpiamente.
      if (error instanceof HttpStatusError && requiresSession(error.status)) {
        return { value: { title, items: [], totalPages: 0 }, isStale: false };
      }
      throw error;
    }
  },

  loadModulePage(url: string, page: number, options: LoadOptions = {}): Promise<CatalogLoad<CatalogPage>> {
    return loadDocument(withPage(url, page), MODULE_FRESH_MS, MODULE_STALE_MS, parseItemPage, options);
  },

  loadPage(href: string, options: LoadOptions = {}): Promise<CatalogLoad<PageDetail>> {
    return loadDocument(href, PAGE_FRESH_MS, PAGE_STALE_MS, parsePageDetail, options);
  },

  loadFormatPage(formatId: string, seasonId: string | null = null, options: LoadOptions = {}): Promise<CatalogLoad<PageDetail>> {
    return loadDocument(AtresplayerUrls.formatPage(formatId, seasonId), PAGE_FRESH_MS, PAGE_STALE_MS, parsePageDetail, options);
  },

  async loadNextEpisode(episodeId: string, signal?: AbortSignal): Promise<CatalogItem | null> {
    try {
      const page = (await this.loadPage(AtresplayerUrls.nextEpisode(episodeId), { signal })).value;
      if (!page.playerHref) return null;
      return { ...page.item, playerHref: page.playerHref };
    } catch (error) {
      if (isAbort(error)) throw error;
      return null;
    }
  },

  loadSearchEntities(options: LoadOptions = {}): Promise<CatalogLoad<SearchEntity[]>> {
    return loadDocument(AtresplayerUrls.SEARCH_PAGE, CONFIG_FRESH_MS, CONFIG_STALE_MS, parseSearchEntities, options);
  },

  async search(contentUrl: string, text: string, page = 0, size = 20, signal?: AbortSignal): Promise<CatalogLoad<CatalogPage>> {
    const url = `${withPage(contentUrl, page)}&text=${encodeURIComponent(text)}&size=${size}`;
    const raw = await getText(url, { signal, noStore: true });
    return { value: parseItemPage(raw), isStale: false };
  },

  async loadExplore(options: LoadOptions = {}): Promise<CatalogLoad<ExploreSection[]>> {
    const [channels, categories, u7d] = await Promise.all([
      loadDocument(AtresplayerUrls.CHANNELS, CONFIG_FRESH_MS, CONFIG_STALE_MS, parseChannels, options),
      loadDocument(AtresplayerUrls.CATEGORIES, CONFIG_FRESH_MS, CONFIG_STALE_MS, parseCategories, options),
      loadDocument(AtresplayerUrls.U7D, CONFIG_FRESH_MS, CONFIG_STALE_MS, parseU7d, options),
    ]);
    return {
      value: buildExploreSections(channels.value, categories.value, u7d.value),
      isStale: channels.isStale || categories.isStale || u7d.isStale,
    };
  },

  async loadChannels(options: LoadOptions = {}): Promise<CatalogLoad<Record<string, Channel>>> {
    const loaded = await loadDocument(AtresplayerUrls.CHANNEL_PROPERTIES, CONFIG_FRESH_MS, CONFIG_STALE_MS, parseChannelProperties, options);
    const map: Record<string, Channel> = {};
    for (const ch of loaded.value) map[ch.id] = ch;
    return { value: map, isStale: loaded.isStale };
  },

  loadProgramming(channelId: string, date: string | null, options: LoadOptions = {}): Promise<CatalogLoad<ProgrammingEntry[]>> {
    return loadDocument(AtresplayerUrls.programmingRow(channelId, date), LIVE_FRESH_MS, LIVE_STALE_MS, parseProgramming, options);
  },

  loadLiveRow(options: LoadOptions = {}): Promise<CatalogLoad<CatalogModule>> {
    return loadDocument(AtresplayerUrls.LIVE_ROW, LIVE_FRESH_MS, LIVE_STALE_MS, (raw) => parseModule(raw, 'En directo'), options);
  },

  async resolveWebPath(path: string, signal?: AbortSignal): Promise<ResolvedLink | null> {
    const url = `${AtresplayerUrls.URL_RESOLVER}?href=${encodeURIComponent(path)}`;
    try {
      const raw = await getText(url, { signal, noStore: true });
      const parsed = JSON.parse(raw) as { href?: unknown; pageType?: unknown };
      if (typeof parsed.href !== 'string' || !parsed.href.trim()) return null;
      return {
        href: parsed.href,
        pageType: typeof parsed.pageType === 'string' ? parsed.pageType : null,
      };
    } catch (error) {
      if (isAbort(error)) throw error;
      if (error instanceof HttpStatusError && error.status === 404) return null;
      throw error;
    }
  },

  /** Respuesta del reproductor: nunca se cachea porque las firmas caducan en minutos. */
  /** Una propiedad remota en bruto; se sirven con diez minutos de validez. */
  async loadProperty(key: string, signal?: AbortSignal): Promise<string> {
    const loaded = await loadDocument(AtresplayerUrls.property(key), PROPERTY_FRESH_MS, CONFIG_STALE_MS, (raw) => raw, { signal });
    return loaded.value;
  },

  loadPlayback(playerHref: string, signal?: AbortSignal): Promise<string> {
    return getText(playerHref, { signal, noStore: true });
  },
};
