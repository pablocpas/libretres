import { sanitizeUrl } from '../domain/hostPolicy';
import {
  IMAGE_CROP_SET,
  contentKindFromPageType,
  parseFlowState,
  parseRowSize,
  parseVisibility,
  type CatalogItem,
  type CatalogModule,
  type CatalogPage,
  type Channel,
  type ContentKind,
  type ExploreEntry,
  type ExploreSection,
  type FormatSeason,
  type HomeFeed,
  type HomeRow,
  type ImageCrop,
  type LiveInfo,
  type ProgrammingEntry,
  type RowLayout,
  type SearchEntity,
} from '../domain/models';
import type { PlaybackSource } from '../domain/playback';
import { AtresplayerUrls } from '../domain/urls';

/** Página de la API convertida a modelos (AtresplayerJsonParser.kt). */
export interface PageDetail {
  item: CatalogItem;
  rows: HomeRow[];
  seasons: FormatSeason[];
  /** En formatos de un solo capítulo (películas), enlace directo a la página del vídeo. */
  episodeHref: string | null;
  playerHref: string | null;
  startOverHref: string | null;
  nextHref: string | null;
  previousHref: string | null;
  tags: ExploreEntry[];
}

/** Respuesta de los endpoints de reproducción (`player/v1/...`). */
export interface PlayerPayload {
  id: string | null;
  title: string | null;
  durationMs: number | null;
  maxQuality: string | null;
  ageRating: string | null;
  posterUrl: string | null;
  isLive: boolean;
  sources: PlaybackSource[];
  liveSources: PlaybackSource[];
  startOverSources: PlaybackSource[];
  startOverOffsetMs: number | null;
  startsAtMillis: number | null;
  endsAtMillis: number | null;
  geoblocked: boolean | null;
}

type JsonObj = Record<string, unknown>;

const asObj = (v: unknown): JsonObj | null => (v && typeof v === 'object' && !Array.isArray(v) ? (v as JsonObj) : null);
const asArr = (v: unknown): unknown[] => (Array.isArray(v) ? v : []);
const str = (o: JsonObj, k: string): string | null => {
  const v = o[k];
  return typeof v === 'string' && v.trim() ? v : null;
};
const num = (o: JsonObj, k: string): number | null => {
  const v = o[k];
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (typeof v === 'string' && v.trim() && Number.isFinite(Number(v))) return Number(v);
  return null;
};
const intVal = (o: JsonObj, k: string): number | null => {
  const v = num(o, k);
  return v != null ? Math.trunc(v) : null;
};
const bool = (o: JsonObj, k: string): boolean | null => {
  const v = o[k];
  return typeof v === 'boolean' ? v : null;
};

const PLACEHOLDER_PREFIX = /^Row\s+[a-z][a-záéíóúüñ]*\s*-\s*/i;
const GENRE_PREFIX = /^G[eé]nero\s*-\s*/i;

export function extractQuery(href: string | null | undefined, name: string): string | null {
  if (!href) return null;
  const qIndex = href.indexOf('?');
  if (qIndex < 0) return null;
  const query = href.slice(qIndex + 1);
  for (const part of query.split('&')) {
    if (part.startsWith(`${name}=`)) {
      const value = part.slice(name.length + 1);
      if (value.trim()) return value;
    }
  }
  return null;
}

export function lastSegment(href: string | null | undefined): string | null {
  if (!href) return null;
  const beforeQuery = href.split('?')[0].replace(/\/+$/, '');
  const seg = beforeQuery.slice(beforeQuery.lastIndexOf('/') + 1);
  return seg.trim() ? seg : null;
}

export function compositeId(href: string | null | undefined): string {
  return extractQuery(href, 'categoryId') ?? lastSegment(href) ?? href ?? '';
}

function parseIsoDate(value: string): number | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(value.trim());
  if (!match) return null;
  const ms = Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
  return Number.isFinite(ms) ? ms : null;
}

export function layoutFor(type: string): RowLayout {
  switch (type.toUpperCase()) {
    case 'HIGHLIGHT':
    case 'HIGHLIGHT_PREMIUM':
      return 'HERO';
    case 'MOSAIC':
    case 'VERTICAL_MOSAIC':
    case 'MOSAIC_INFO':
    case 'IMAGE':
    case 'IMAGE_CLEAR':
    case 'VERTICAL_IMAGE':
    case 'VERTICAL_INFO':
      return 'MOSAIC';
    case 'TOP_10':
      return 'RANKED';
    case 'PROMOTION':
    case 'OFFERS':
      return 'PROMOTION';
    case 'CHANNELS':
      return 'CHANNEL';
    case 'TAGS':
    case 'CATEGORY':
    case 'GENRE':
    case 'KEYWORD':
      return 'CATEGORY';
    case 'SQUARE':
    case 'FACES':
    case 'VERTICAL_SECTION':
    case 'HORIZONTAL_SECTION':
      return 'SQUARE';
    case 'MESSAGE':
    case 'ADV':
    case 'LOADING':
      return 'NONE';
    case 'LIVE':
    case 'LIVE_CHANNEL':
    case 'PROGRAMMING':
    case 'U7D':
    case 'CONTINUEWATCHING':
    case 'WATCHING':
    case 'EPISODE':
    case 'VIDEO':
    case 'NEWS':
    case 'RECORDING':
    case 'RECORDED':
    case 'DOWNLOAD':
    case 'EPISODES_AND_CLIPS':
    case 'EPISODES_AND_CLIPS_AND_IMAGE':
    case 'EPISODES_AND_CLIPS_HEADER':
    case 'EPISODES_AND_CLIPS_FORMAT_HEADER':
    case 'EPISODES_AND_CLIPS_FORMAT':
    case 'HORIZONTAL_MIXED':
    case 'HORIZONTAL_INFO':
    case 'PREMIERE':
    case 'NEW_PREMIERE':
      return 'LANDSCAPE';
    default:
      return 'POSTER';
  }
}

function parseRows(root: JsonObj): HomeRow[] {
  const out: HomeRow[] = [];
  asArr(root.rows).forEach((el, index) => {
    const row = asObj(el);
    if (!row) return;
    const type = str(row, 'type') ?? '';
    const layout = layoutFor(type);
    if (layout === 'NONE') return;
    out.push({
      id: index,
      title: str(row, 'title') ?? '',
      type,
      layout,
      size: parseRowSize(str(row, 'rowSize')),
      contentUrl: sanitizeUrl(str(row, 'href')),
      hideTitle: bool(row, 'hideTitle') ?? false,
      subtitle: str(row, 'subtitle') ?? str(row, 'description'),
    });
  });
  return out;
}

function sameText(a: string | null, b: string | null): boolean {
  return a != null && b != null && a.trim().toLowerCase() === b.trim().toLowerCase();
}

function cleanTitle(title: string, kind: ContentKind): string {
  let cleaned = title.replace(PLACEHOLDER_PREFIX, '').trim();
  if (kind === 'GENRE') cleaned = cleaned.replace(GENRE_PREFIX, '').trim();
  // El CMS deja espacios dobles («El Hormiguero  - Hombres G»), que en pantalla se ven.
  return (cleaned || title).replace(/ {2,}/g, ' ');
}

function parseImages(o: JsonObj): Partial<Record<ImageCrop, string>> {
  const image = asObj(o.image);
  if (!image) return {};
  const result: Partial<Record<ImageCrop, string>> = {};
  const map = asObj(image.images);
  if (map) {
    for (const [key, value] of Object.entries(map)) {
      const upper = key.toUpperCase();
      if (!IMAGE_CROP_SET.has(upper)) continue;
      const path = asObj(value) ? sanitizeUrl(str(asObj(value)!, 'path')) : null;
      if (path) result[upper as ImageCrop] = path;
    }
  }
  const h = sanitizeUrl(str(image, 'pathHorizontal'));
  if (h && !result.HORIZONTAL) result.HORIZONTAL = h;
  const v = sanitizeUrl(str(image, 'pathVertical'));
  if (v && !result.VERTICAL) result.VERTICAL = v;
  const c = sanitizeUrl(str(image, 'pathCharacter'));
  if (c && !result.CHARACTER) result.CHARACTER = c;
  return result;
}

function parseItem(o: JsonObj): CatalogItem {
  const link = asObj(o.link);
  const linkFormat = asObj(o.linkFormat);
  const selfObj = asObj(o.self);
  const pageType = (link ? str(link, 'pageType') : null) ?? str(o, 'pageType');
  const rawType = str(o, 'type') ?? pageType;
  const fromPage = contentKindFromPageType(pageType);
  const kind = fromPage !== 'UNKNOWN' ? fromPage : contentKindFromPageType(rawType);
  const start = num(o, 'startTime');
  const end = num(o, 'endTime');
  const pageHref = sanitizeUrl((link ? str(link, 'href') : null) ?? (selfObj ? str(selfObj, 'href') : null));
  const id = str(o, 'contentId') ?? str(o, 'id') ?? '';
  const resourceId = lastSegment(pageHref) ?? '';
  const durationSec = num(o, 'duration');
  const pubNum = num(o, 'publicationDate');
  const pubStr = typeof o.publicationDate === 'string' ? parseIsoDate(o.publicationDate) : null;
  const categoryObj = asObj(o.category);
  const genresArr = asArr(o.genres)
    .filter((g): g is string => typeof g === 'string' && g.trim().length > 0);
  const channelObj = asObj(o.channel);
  const nextProgram = asObj(o.nextProgram);
  const progressRaw = num(o, 'progress');
  const geoblocked = bool(o, 'geoblocked');

  const live: LiveInfo | null =
    start != null || end != null || geoblocked != null
      ? {
          startsAtMillis: start,
          endsAtMillis: end,
          geoblocked,
          isRecording: rawType?.toUpperCase() === 'RECORDING',
          availableInU7d: bool(o, 'recording') ?? false,
          nextTitle: nextProgram ? str(nextProgram, 'title') : null,
        }
      : null;

  return {
    id,
    resourceId: resourceId || id,
    title: cleanTitle(str(o, 'title') ?? '', kind),
    // Hay destacados cuyo subtítulo repite el título: se pintaba dos veces.
    subtitle: sameText(str(o, 'subTitle'), str(o, 'title')) ? null : str(o, 'subTitle'),
    description: str(o, 'description'),
    kind,
    pageHref,
    webPath: (link ? str(link, 'url') : null) ?? (selfObj ? str(selfObj, 'url') : null),
    playerHref: null,
    images: parseImages(o),
    formatId: str(o, 'formatId') ?? str(o, 'formatID') ?? (linkFormat ? lastSegment(str(linkFormat, 'href')) : null),
    formatTitle:
      (linkFormat ? str(linkFormat, 'title') : null) ??
      (kind === 'EPISODE' || kind === 'VIDEO' ? str(o, 'subTitle') : null),
    seasonTitle: str(o, 'seasonTitle'),
    seasonNumber: intVal(o, 'seasonNumber'),
    episodeNumber: intVal(o, 'numberOfEpisode'),
    durationMs: durationSec != null ? Math.round(durationSec * 1000) : null,
    publicationDateMs: pubNum ?? pubStr,
    ageRating: str(o, 'ageRating'),
    category: str(o, 'category') ?? (categoryObj ? str(categoryObj, 'title') : null),
    genre: str(o, 'genre') ?? (genresArr.length > 0 ? genresArr.join(' · ') : null),
    channelId: str(o, 'mainChannel'),
    channelTitle: channelObj ? str(channelObj, 'title') : null,
    channelLogoUrl: sanitizeUrl(str(o, 'logoURL')),
    visibility: parseVisibility(str(o, 'visibility')),
    flowState: parseFlowState(str(o, 'nationalFlowState')) ?? parseFlowState(str(o, 'internationalFlowState')),
    drm: bool(o, 'drm'),
    open: bool(o, 'open'),
    claim: str(o, 'claim'),
    hideClaim: bool(o, 'hideClaimHighlight') ?? false,
    originalTitle: str(o, 'originalTitle'),
    monoChapter: bool(o, 'monoChapter') ?? false,
    episodeTitle: str(o, 'episodeTitle')?.replace(/ {2,}/g, ' ') ?? null,
    seasonEpNumber: str(o, 'seasonEpNumber'),
    productionYear: str(o, 'productionYear'),
    progress: progressRaw != null && progressRaw > 0 ? Math.min(1, progressRaw) : null,
    isAudio: bool(o, 'audio') === true || (bool(o, 'podcast') === true && bool(o, 'videoPodcast') !== true),
    isVertical: bool(o, 'vertical') === true,
    packageId: str(o, 'packageId'),
    tagType: str(o, 'tagType'),
    hideText: false,
    hideTextRow: bool(o, 'hideTextRow') === true,
    sticker: str(o, 'stickerU7D'),
    aggregatorType: str(o, 'aggregatorType'),
    live,
  };
}

function parseRowItems(root: JsonObj): CatalogItem[] {
  const hideTextInRow = bool(root, 'useHideTextRow') === true;
  const out: CatalogItem[] = [];
  for (const el of asArr(root.itemRows)) {
    const o = asObj(el);
    if (!o) continue;
    const base = parseItem(o);
    const it = hideTextInRow ? { ...base, hideText: base.hideTextRow } : base;
    if (it.pageHref == null && it.playerHref == null) continue;
    if (it.kind === 'CHANNEL' && it.id === AtresplayerUrls.HOME_CHANNEL_ID) continue;
    out.push(it);
  }
  return out;
}

function parseSeasons(root: JsonObj): FormatSeason[] {
  const out: FormatSeason[] = [];
  for (const el of asArr(root.seasons)) {
    const s = asObj(el);
    const link = s ? asObj(s.link) : null;
    if (!s || !link) continue;
    const href = sanitizeUrl(str(link, 'href')) ?? '';
    out.push({
      id: extractQuery(href, 'seasonId') ?? lastSegment(href) ?? '',
      title: str(s, 'title') ?? '',
      number: intVal(s, 'seasonNumber'),
      href,
    });
  }
  return out;
}

function parseSources(root: JsonObj, key: string): PlaybackSource[] {
  const out: PlaybackSource[] = [];
  for (const el of asArr(root[key])) {
    const s = asObj(el);
    if (!s) continue;
    const src = sanitizeUrl(str(s, 'src'));
    if (!src) continue;
    const drm = asObj(s.drm);
    out.push({
      type: str(s, 'type') ?? '',
      src,
      drmWidevine: drm ? str(drm, 'widevine') : null,
    });
  }
  return out;
}

export function parseFeed(raw: string): HomeFeed {
  const root = asObj(JSON.parse(raw)) ?? {};
  return {
    id: str(root, 'id'),
    title: str(root, 'title') ?? '',
    rows: parseRows(root),
  };
}

export function parseModule(raw: string, fallbackTitle = ''): CatalogModule {
  const root = asObj(JSON.parse(raw)) ?? {};
  const pageInfo = asObj(root.pageInfo);
  return {
    title: str(root, 'title')?.trim() || fallbackTitle,
    items: parseRowItems(root),
    totalPages: pageInfo ? intVal(pageInfo, 'totalPages') ?? 0 : 0,
  };
}

export function parseItemPage(raw: string): CatalogPage {
  const root = asObj(JSON.parse(raw)) ?? {};
  const pageInfo = asObj(root.pageInfo);
  return {
    items: parseRowItems(root),
    page: pageInfo ? intVal(pageInfo, 'pageNumber') ?? 0 : 0,
    totalPages: pageInfo ? intVal(pageInfo, 'totalPages') ?? 0 : 0,
  };
}

export function parseProgramming(raw: string): ProgrammingEntry[] {
  const root = asObj(JSON.parse(raw)) ?? {};
  const out: ProgrammingEntry[] = [];
  for (const el of asArr(root.itemRows)) {
    const entry = asObj(el);
    if (!entry) continue;
    const start = num(entry, 'startTime');
    const end = num(entry, 'endTime');
    if (start == null || end == null) continue;
    out.push({ item: parseItem(entry), startsAtMillis: start, endsAtMillis: end });
  }
  return out;
}

export function parsePageDetail(raw: string): PageDetail {
  const root = asObj(JSON.parse(raw)) ?? {};
  const format = asObj(root.format);
  const season = asObj(root.currentSeason);
  const genres = asArr(root.genres).filter((g): g is string => typeof g === 'string' && g.trim().length > 0);
  const base = parseItem(root);
  const playerHref = sanitizeUrl(str(root, 'urlVideo'));
  const episodeHref = sanitizeUrl(str(root, 'episode'));
  const monoChapter = base.monoChapter || (format ? bool(format, 'monoChapter') === true : false);
  const tags: ExploreEntry[] = [];
  for (const el of asArr(root.tags)) {
    const tag = asObj(el);
    const link = tag ? asObj(tag.link) : null;
    const href = link ? sanitizeUrl(str(link, 'href')) : null;
    if (!tag || !link || !href) continue;
    tags.push({
      id: lastSegment(href) ?? '',
      title: str(tag, 'title') ?? '',
      imageUrl: null,
      contentUrl: href,
      kind: contentKindFromPageType(str(link, 'pageType')),
    });
  }
  return {
    item: {
      ...base,
      playerHref: playerHref ?? base.playerHref,
      monoChapter,
      formatId: (format ? str(format, 'id') : null) ?? base.formatId,
      formatTitle: ((format ? str(format, 'title') : null) ?? str(root, 'format'))?.trim() || base.formatTitle,
      seasonTitle: (season ? str(season, 'title') : null)?.trim() || base.seasonTitle,
      genre: genres.length > 0 ? genres.join(' · ') : base.genre,
      description: base.description ?? str(root, 'shortDescription'),
    },
    rows: parseRows(root),
    seasons: parseSeasons(root),
    episodeHref,
    playerHref,
    startOverHref: sanitizeUrl(str(root, 'urlVideoStartOver')),
    nextHref: sanitizeUrl(str(root, 'urlNextVideo')),
    previousHref: sanitizeUrl(str(root, 'urlPreviousVideo')),
    tags,
  };
}

export function parseSearchEntities(raw: string): SearchEntity[] {
  const root = asObj(JSON.parse(raw)) ?? {};
  const out: SearchEntity[] = [];
  for (const row of parseRows(root)) {
    if (!row.contentUrl) continue;
    const entityType = extractQuery(row.contentUrl, 'entityType');
    if (!entityType) continue;
    out.push({ title: row.title, contentUrl: row.contentUrl, entityType });
  }
  return out;
}

export function parseChannels(raw: string): ExploreEntry[] {
  const out: ExploreEntry[] = [];
  for (const el of asArr(JSON.parse(raw))) {
    const ch = asObj(el);
    if (!ch) continue;
    const id = str(ch, 'id') ?? '';
    if (id === AtresplayerUrls.HOME_CHANNEL_ID) continue;
    const link = asObj(ch.link);
    const contentUrl = link ? sanitizeUrl(str(link, 'href')) ?? '' : '';
    if (!contentUrl) continue;
    out.push({
      id,
      title: str(ch, 'title') ?? '',
      imageUrl: null,
      contentUrl,
      kind: 'CHANNEL',
    });
  }
  return out;
}

export function parseCategories(raw: string): ExploreEntry[] {
  const out: ExploreEntry[] = [];
  for (const el of asArr(JSON.parse(raw))) {
    const cat = asObj(el);
    const link = cat ? asObj(cat.link) : null;
    const contentUrl = link ? sanitizeUrl(str(link, 'href')) : null;
    if (!cat || !contentUrl) continue;
    out.push({
      id: compositeId(contentUrl),
      title: str(cat, 'title') ?? '',
      imageUrl: null,
      contentUrl,
      kind: 'CATEGORY',
    });
  }
  return out;
}

export function parseU7d(raw: string): ExploreEntry[] {
  return parseCategories(raw);
}

export function parseChannelProperties(raw: string): Channel[] {
  const out: Channel[] = [];
  for (const el of asArr(JSON.parse(raw))) {
    const ch = asObj(el);
    const id = ch ? str(ch, 'id') : null;
    if (!ch || !id) continue;
    out.push({
      id,
      title: str(ch, 'title') ?? '',
      color: str(ch, 'color'),
      logoUrl: sanitizeUrl(str(ch, 'imageURL')),
      whiteLogoUrl: sanitizeUrl(str(ch, 'whiteImageURL')),
      liveBackgroundUrl: sanitizeUrl(str(ch, 'bgLive')),
      webPath: str(ch, 'hardcodedPath'),
    });
  }
  return out;
}

export function buildExploreSections(
  channels: ExploreEntry[],
  categories: ExploreEntry[],
  u7d: ExploreEntry[],
): ExploreSection[] {
  const sections: ExploreSection[] = [];
  if (channels.length) sections.push({ kind: 'CHANNELS', title: 'Canales', entries: channels });
  if (categories.length) sections.push({ kind: 'CATEGORIES', title: 'Categorías', entries: categories });
  if (u7d.length) sections.push({ kind: 'U7D', title: 'Últimos 7 días', entries: u7d });
  return sections;
}

export function parsePlayer(raw: string): PlayerPayload {
  const root = asObj(JSON.parse(raw)) ?? {};
  const durationSec = num(root, 'duration');
  const startOverSec = num(root, 'timeVideoStartOver');
  return {
    id: str(root, 'id'),
    title: str(root, 'titulo'),
    durationMs: durationSec != null ? Math.round(durationSec * 1000) : null,
    maxQuality: str(root, 'maxQuality'),
    ageRating: str(root, 'ageRating'),
    posterUrl: sanitizeUrl(str(root, 'imgPoster')),
    isLive: bool(root, 'live') ?? false,
    sources: parseSources(root, 'sources'),
    liveSources: parseSources(root, 'sourcesLive'),
    startOverSources: parseSources(root, 'sourcesStartOver'),
    startOverOffsetMs: startOverSec != null ? Math.round(startOverSec * 1000) : null,
    startsAtMillis: num(root, 'startTime'),
    endsAtMillis: num(root, 'endTime'),
    geoblocked: bool(root, 'geoblocked'),
  };
}
