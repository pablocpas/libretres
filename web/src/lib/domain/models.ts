/**
 * Modelos del catálogo de atresplayer (CatalogModels.kt).
 * Reglas puras de recortes, proporciones, layouts editoriales y emisiones en directo.
 */

export type ImageCrop =
  | 'HORIZONTAL'
  | 'HORIZONTAL_CLEAN'
  | 'HORIZONTAL_CLEAN_ALTERNATE'
  | 'HORIZONTAL_CLEAN_LEFT_MARGIN'
  | 'HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE'
  | 'HORIZONTAL_HIGHLIGHTED'
  | 'VERTICAL'
  | 'VERTICAL_CLEAN'
  | 'VERTICAL_CLEAN_ALTERNATE'
  | 'VERTICAL_HIGHLIGHTED'
  | 'SQUARE'
  | 'CHARACTER';

export const IMAGE_CROPS: readonly ImageCrop[] = [
  'HORIZONTAL',
  'HORIZONTAL_CLEAN',
  'HORIZONTAL_CLEAN_ALTERNATE',
  'HORIZONTAL_CLEAN_LEFT_MARGIN',
  'HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE',
  'HORIZONTAL_HIGHLIGHTED',
  'VERTICAL',
  'VERTICAL_CLEAN',
  'VERTICAL_CLEAN_ALTERNATE',
  'VERTICAL_HIGHLIGHTED',
  'SQUARE',
  'CHARACTER',
] as const;

export const IMAGE_CROP_SET = new Set<string>(IMAGE_CROPS);

/**
 * Tamaños exactos que sirve `imagenes.atresplayer.com`.
 * Cualquier otra medida responde 503.
 */
export const ImageSizes = {
  HERO: '1280x720',
  LANDSCAPE: '480x270',
  LANDSCAPE_LARGE: '1280x720',
  POSTER: '360x640',
  POSTER_LARGE: '720x1280',
  SQUARE: '480x480',
  CHARACTER: '170x170',
  SERVED: new Set([
    '170x170', '265x466', '360x640', '386x217', '480x270', '480x360', '480x480',
    '600x100', '720x225', '720x540', '720x960', '720x1280', '1280x720',
    '1366x300', '1660x364', '1750x750', '1920x960',
  ]),
} as const;

export type RowLayout =
  | 'HERO'
  | 'POSTER'
  | 'LANDSCAPE'
  | 'SQUARE'
  | 'MOSAIC'
  | 'CHANNEL'
  | 'CATEGORY'
  | 'RANKED'
  | 'PROMOTION'
  | 'NONE';

export type RowSize = 'S' | 'M' | 'L' | 'XL';

export function parseRowSize(value: string | null | undefined): RowSize {
  switch (value?.toUpperCase()) {
    case 'S': return 'S';
    case 'M': return 'M';
    case 'XL': return 'XL';
    default: return 'L';
  }
}

export function layoutAspectRatio(layout: RowLayout): number {
  switch (layout) {
    case 'POSTER': return 9 / 16;
    case 'SQUARE': return 1;
    case 'NONE': return 0;
    default: return 16 / 9;
  }
}

export const gridLayout = (layout: RowLayout): RowLayout => (layout === 'HERO' ? 'LANDSCAPE' : layout);

export type ContentKind =
  | 'FORMAT'
  | 'SEASON'
  | 'EPISODE'
  | 'VIDEO'
  | 'LIVE'
  | 'CHANNEL'
  | 'CATEGORY'
  | 'GENRE'
  | 'NEWS'
  | 'FACE'
  | 'RECORDING'
  | 'PROMOTION'
  | 'UNKNOWN';

export function contentKindFromPageType(value: string | null | undefined): ContentKind {
  switch (value?.toUpperCase()) {
    case 'FORMAT': return 'FORMAT';
    case 'SEASON': return 'SEASON';
    case 'EPISODE': return 'EPISODE';
    case 'VIDEO':
    case 'CLIP': return 'VIDEO';
    case 'LIVE':
    case 'LIVE_CHANNEL': return 'LIVE';
    case 'CHANNEL': return 'CHANNEL';
    case 'CATEGORY': return 'CATEGORY';
    case 'GENRE':
    case 'KEYWORD': return 'GENRE';
    case 'NEWS': return 'NEWS';
    case 'FACE': return 'FACE';
    case 'RECORDING': return 'RECORDING';
    case 'PROMOTION':
    case 'OFFERS': return 'PROMOTION';
    default: return 'UNKNOWN';
  }
}

export const isPlayableKind = (kind: ContentKind) =>
  kind === 'EPISODE' || kind === 'VIDEO' || kind === 'LIVE' || kind === 'RECORDING';

export const isProgramKind = (kind: ContentKind) => kind === 'FORMAT' || kind === 'SEASON';

export type Visibility = 'FREE' | 'REGISTERED' | 'PREMIUM' | 'UNKNOWN';

export function parseVisibility(value: string | null | undefined): Visibility | null {
  switch (value?.toUpperCase()) {
    case 'FREE': return 'FREE';
    case 'REGISTERED':
    case 'LOGIN': return 'REGISTERED';
    case 'PREMIUM':
    case 'PAID':
    case 'PAY': return 'PREMIUM';
    case 'UNKNOWN': return 'UNKNOWN';
    default: return null;
  }
}

export type FlowState = 'FREE' | 'REGISTER' | 'PREMIUM' | 'GEO' | 'UNKNOWN';

export function parseFlowState(value: string | null | undefined): FlowState | null {
  switch (value?.toUpperCase()) {
    case 'FREE': return 'FREE';
    case 'REGISTER':
    case 'REGISTERED': return 'REGISTER';
    case 'PREMIUM':
    case 'PAID':
    case 'PAY': return 'PREMIUM';
    case 'FAIL':
    case 'GEOBLOCKED':
    case 'NOT_AVAILABLE': return 'GEO';
    case 'UNKNOWN': return 'UNKNOWN';
    default: return null;
  }
}

export interface LiveInfo {
  startsAtMillis: number | null;
  endsAtMillis: number | null;
  geoblocked: boolean | null;
  isRecording: boolean;
  availableInU7d: boolean;
  nextTitle: string | null;
}

export function isOnAirAt(live: LiveInfo, nowMillis: number): boolean {
  return live.startsAtMillis != null && live.endsAtMillis != null && nowMillis >= live.startsAtMillis && nowMillis < live.endsAtMillis;
}

export function isUpcomingAt(live: LiveInfo, nowMillis: number): boolean {
  return live.startsAtMillis != null && live.startsAtMillis > nowMillis;
}

export function liveProgressAt(live: LiveInfo, nowMillis: number): number | null {
  if (live.startsAtMillis == null || live.endsAtMillis == null) return null;
  const duration = live.endsAtMillis - live.startsAtMillis;
  if (duration <= 0) return null;
  return Math.min(1, Math.max(0, (nowMillis - live.startsAtMillis) / duration));
}

export interface CatalogItem {
  id: string;
  resourceId: string;
  title: string;
  subtitle: string | null;
  description: string | null;
  kind: ContentKind;
  pageHref: string | null;
  webPath: string | null;
  playerHref: string | null;
  images: Partial<Record<ImageCrop, string>>;
  formatId: string | null;
  formatTitle: string | null;
  seasonTitle: string | null;
  seasonNumber: number | null;
  episodeNumber: number | null;
  durationMs: number | null;
  publicationDateMs: number | null;
  ageRating: string | null;
  category: string | null;
  genre: string | null;
  channelId: string | null;
  channelTitle: string | null;
  channelLogoUrl: string | null;
  visibility: Visibility | null;
  flowState: FlowState | null;
  drm: boolean | null;
  open: boolean | null;
  claim: string | null;
  hideClaim: boolean;
  originalTitle: string | null;
  monoChapter: boolean;
  episodeTitle: string | null;
  seasonEpNumber: string | null;
  productionYear: string | null;
  progress: number | null;
  isAudio: boolean;
  isVertical: boolean;
  packageId: string | null;
  tagType: string | null;
  hideText: boolean;
  hideTextRow: boolean;
  sticker: string | null;
  aggregatorType: string | null;
  live: LiveInfo | null;
}

export const itemKey = (item: Pick<CatalogItem, 'id' | 'resourceId'>) => item.resourceId || item.id;

export function liveFormatTitle(item: CatalogItem): string | null {
  if (!item.episodeTitle?.trim()) return null;
  const suffix = ` - ${item.episodeTitle}`;
  if (!item.title.endsWith(suffix)) return null;
  return item.title.slice(0, -suffix.length).trim() || item.title;
}

export function requiresSubscription(item: CatalogItem): boolean {
  return item.flowState === 'PREMIUM' || item.visibility === 'PREMIUM' || item.open === false || item.drm === true;
}

export function requiresAccount(item: CatalogItem): boolean {
  return !requiresSubscription(item) && item.flowState === 'REGISTER';
}

export function itemImageUrl(images: Partial<Record<ImageCrop, string>>, crop: ImageCrop, size: string): string | null {
  const base = images[crop];
  if (!base) return null;
  const full = base.endsWith('/') ? `${base}${size}.jpg` : base;
  return full.startsWith('https://') ? full : null;
}

const BACKDROP_CROPS: readonly ImageCrop[] = [
  'HORIZONTAL_CLEAN_LEFT_MARGIN',
  'HORIZONTAL_CLEAN',
  'HORIZONTAL_CLEAN_ALTERNATE',
  'HORIZONTAL_CLEAN_LEFT_MARGIN_ALTERNATE',
  'HORIZONTAL_HIGHLIGHTED',
  'HORIZONTAL',
  'VERTICAL_CLEAN',
  'VERTICAL_CLEAN_ALTERNATE',
  'VERTICAL',
  'VERTICAL_HIGHLIGHTED',
  'SQUARE',
];

export function backdropUrlOf(images: Partial<Record<ImageCrop, string>>, size: string = ImageSizes.HERO): string | null {
  for (const crop of BACKDROP_CROPS) {
    const url = itemImageUrl(images, crop, size);
    if (url) return url;
  }
  return null;
}

const CHARACTER_CROPS: readonly ImageCrop[] = ['CHARACTER', 'SQUARE', 'VERTICAL', 'VERTICAL_CLEAN', 'HORIZONTAL'];

export function characterUrlOf(images: Partial<Record<ImageCrop, string>>): string | null {
  for (const crop of CHARACTER_CROPS) {
    const url = itemImageUrl(images, crop, ImageSizes.CHARACTER);
    if (url) return url;
  }
  return null;
}

export function imageSizeFor(layout: RowLayout, size: RowSize = 'L'): string | null {
  switch (layout) {
    case 'HERO': return ImageSizes.HERO;
    case 'MOSAIC':
    case 'PROMOTION': return ImageSizes.LANDSCAPE_LARGE;
    case 'LANDSCAPE':
    case 'RANKED':
    case 'CHANNEL':
    case 'CATEGORY': return ImageSizes.LANDSCAPE;
    case 'POSTER': return size === 'S' || size === 'M' ? ImageSizes.POSTER : ImageSizes.POSTER_LARGE;
    case 'SQUARE': return ImageSizes.SQUARE;
    case 'NONE': return null;
  }
}

export function imageFor(item: Pick<CatalogItem, 'images'>, layout: RowLayout, size: RowSize = 'L'): string | null {
  const requested = imageSizeFor(layout, size);
  if (!requested) return null;
  let crops: readonly ImageCrop[];
  if (layout === 'POSTER') {
    crops = ['VERTICAL', 'VERTICAL_CLEAN', 'VERTICAL_CLEAN_ALTERNATE', 'HORIZONTAL', 'HORIZONTAL_CLEAN', 'SQUARE'];
  } else if (layout === 'SQUARE') {
    crops = ['SQUARE', 'HORIZONTAL', 'VERTICAL'];
  } else if (layout === 'CHANNEL') {
    crops = ['HORIZONTAL', 'HORIZONTAL_CLEAN', 'HORIZONTAL_HIGHLIGHTED', 'SQUARE'];
  } else if (layout === 'HERO') {
    crops = ['HORIZONTAL_HIGHLIGHTED', 'HORIZONTAL_CLEAN', 'HORIZONTAL', 'VERTICAL_HIGHLIGHTED', 'VERTICAL'];
  } else {
    crops = ['HORIZONTAL', 'HORIZONTAL_CLEAN', 'HORIZONTAL_HIGHLIGHTED', 'VERTICAL', 'VERTICAL_CLEAN', 'SQUARE', 'CHARACTER'];
  }
  for (const crop of crops) {
    const url = itemImageUrl(item.images, crop, requested);
    if (url) return url;
  }
  return null;
}

export function referenceItem(
  id: string,
  kind: ContentKind,
  title: string,
  extra: Partial<CatalogItem> = {},
): CatalogItem {
  return {
    id,
    resourceId: id,
    title,
    subtitle: null,
    description: null,
    kind,
    pageHref: null,
    webPath: null,
    playerHref: null,
    images: {},
    formatId: null,
    formatTitle: null,
    seasonTitle: null,
    seasonNumber: null,
    episodeNumber: null,
    durationMs: null,
    publicationDateMs: null,
    ageRating: null,
    category: null,
    genre: null,
    channelId: null,
    channelTitle: null,
    channelLogoUrl: null,
    visibility: null,
    flowState: null,
    drm: null,
    open: null,
    claim: null,
    hideClaim: false,
    originalTitle: null,
    monoChapter: false,
    episodeTitle: null,
    seasonEpNumber: null,
    productionYear: null,
    progress: null,
    isAudio: false,
    isVertical: false,
    packageId: null,
    tagType: null,
    hideText: false,
    hideTextRow: false,
    sticker: null,
    aggregatorType: null,
    live: null,
    ...extra,
  };
}

export function programEntryOf(item: CatalogItem): CatalogItem | null {
  if (!item.formatId?.trim()) return null;
  return referenceItem(item.formatId, 'FORMAT', item.formatTitle ?? '');
}

export interface HomeRow {
  id: number;
  title: string;
  type: string;
  layout: RowLayout;
  size: RowSize;
  contentUrl: string | null;
  hideTitle: boolean;
  subtitle: string | null;
}

export interface HomeFeed {
  id: string | null;
  title: string;
  rows: HomeRow[];
}

const LIVE_ROW_TYPES = new Set(['LIVE', 'LIVE_CHANNEL', 'PROGRAMMING', 'U7D', 'VERTICAL_U7D', 'WATCHING']);

const FLAT_CONTENT_TYPES = new Set([
  'EPISODE', 'VIDEO', 'FORMAT', 'FACES', 'SQUARE', 'MOSAIC', 'MOSAIC_INFO', 'VERTICAL_MOSAIC',
  'IMAGE', 'IMAGE_CLEAR', 'VERTICAL_IMAGE', 'VERTICAL_INFO', 'TOP_10', 'VERTICALS',
  'VERTICAL_FORMAT', 'VERTICAL_FORMAT_EDITORIALAGGREGATOR', 'VERTICAL_SECTION', 'HORIZONTAL_SECTION',
  'PREMIERE', 'NEW_PREMIERE', 'VERTICAL_PREMIERE', 'EDITORIALAGGREGATOR',
  'EDITORIALAGGREGATOR_VERTICAL', 'EPISODES_AND_CLIPS', 'EPISODES_AND_CLIPS_AND_IMAGE',
  'EPISODES_AND_CLIPS_FORMAT', 'RECORDING', 'RECORDED', 'SHORTS', 'VERTICAL_VIDEO',
  'HORIZONTAL_MIXED', 'HORIZONTAL_INFO',
]);

export const isRenderableRow = (row: HomeRow) => row.contentUrl != null;
export const isCastRow = (row: HomeRow) => row.type.toUpperCase() === 'FACES';
export const isLiveRow = (row: HomeRow) => LIVE_ROW_TYPES.has(row.type.toUpperCase());
export const isFlatCandidate = (row: HomeRow) => FLAT_CONTENT_TYPES.has(row.type.toUpperCase());

/** Mínimo de piezas para ofrecer "Ver todo" en una fila de portada. */
export const SEE_ALL_MIN_ITEMS = 4;

export interface CatalogModule {
  title: string;
  items: CatalogItem[];
  totalPages: number;
}

export interface CatalogPage {
  items: CatalogItem[];
  page: number;
  totalPages: number;
}

export interface CatalogLoad<T> {
  value: T;
  isStale: boolean;
}

export interface FormatSeason {
  id: string;
  title: string;
  number: number | null;
  href: string;
}

export interface FormatDetail {
  id: string;
  title: string;
  description: string | null;
  images: Partial<Record<ImageCrop, string>>;
  seasons: FormatSeason[];
  ageRating: string | null;
  category: string | null;
  genre: string | null;
  channelTitle: string | null;
  channelLogoUrl: string | null;
  productionYear: string | null;
  claim: string | null;
  originalTitle: string | null;
  monoChapter: boolean;
  webPath: string | null;
  playerHref: string | null;
  tags: ExploreEntry[];
}

export interface SearchEntity {
  title: string;
  contentUrl: string;
  entityType: string;
}

export interface ExploreEntry {
  id: string;
  title: string;
  imageUrl: string | null;
  contentUrl: string;
  kind: ContentKind;
  color?: string | null;
}

export type ExploreSectionKind = 'CHANNELS' | 'CATEGORIES' | 'U7D';

export interface ExploreSection {
  kind: ExploreSectionKind;
  title: string;
  entries: ExploreEntry[];
}

export interface Channel {
  id: string;
  title: string;
  color: string | null;
  logoUrl: string | null;
  whiteLogoUrl: string | null;
  liveBackgroundUrl: string | null;
  webPath: string | null;
}

export interface ProgrammingEntry {
  item: CatalogItem;
  startsAtMillis: number;
  endsAtMillis: number;
}
