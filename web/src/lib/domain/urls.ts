import type { HomeRow } from './models';

/**
 * Puntos de entrada de la API pública de atresplayer (AtresplayerUrls.kt).
 * Todo lo demás es hipermedia: los `link.href` que devuelven estas respuestas se
 * siguen tal cual, sin componer rutas a mano.
 */
const API = 'https://api.atresplayer.com/';
const HOME_CHANNEL_ID = '5a6b32667ed1a834493ec03b';

export const AtresplayerUrls = {
  API,
  HOME_CHANNEL_ID,
  HOME: `${API}client/v1/page/channel/${HOME_CHANNEL_ID}`,
  SEARCH_PAGE: `${API}client/v1/page/search`,
  LIVE_PAGE: `${API}client/v1/page/live`,
  LIVE_ROW: `${API}client/v1/row/live`,
  PROGRAMMING_PAGE: `${API}client/v1/page/programming`,
  CHANNELS: `${API}client/v1/info/channels`,
  CATEGORIES: `${API}client/v1/info/categories/${HOME_CHANNEL_ID}`,
  U7D: `${API}client/v1/info/u7d`,
  URL_RESOLVER: `${API}client/v1/url`,
  CHANNEL_PROPERTIES: 'https://properties.atresplayer.com/properties/v1/find/properties?key=channels',
  /** Una propiedad remota por su clave (`drm`, `dynamicPatternDevices`…). */
  property: (key: string) => `https://properties.atresplayer.com/properties/v1/find/properties?key=${encodeURIComponent(key)}`,
  WEB_BASE: 'https://www.atresplayer.com',

  searchRow: (entityType: string) => `${API}client/v1/row/search?entityType=${encodeURIComponent(entityType)}`,

  formatPage: (formatId: string, seasonId?: string | null) =>
    `${API}client/v1/page/format/${encodeURIComponent(formatId)}${seasonId ? `?seasonId=${encodeURIComponent(seasonId)}` : ''}`,

  nextEpisode: (episodeId: string) => `${API}client/v1/page/episode/next/${encodeURIComponent(episodeId)}`,

  programmingRow: (channelId: string, date?: string | null) =>
    `${API}client/v1/row/programming/${encodeURIComponent(channelId)}${date ? `?date=${encodeURIComponent(date)}` : ''}`,

  /**
   * Fila con el contenido propio de un formato, para pedir sus capítulos.
   * No vale buscar la fila por su tipo: las películas publican filas `EPISODE` de
   * otros formatos ("Contenido Relacionado") y filas `VIDEO` con `entityType=ATPVideo`
   * que son Clips. Lo único que identifica la fila propia de episodios es
   * `entityType=ATPEpisode` junto con `formatId`; si falta, se pide la búsqueda.
   */
  formatContentUrl(formatId: string, seasonId: string | null = null, rows: HomeRow[] = []): string {
    const hrefs = rows.map((r) => r.contentUrl).filter((u): u is string => Boolean(u));
    const own = hrefs.find((h) => h.includes(`formatId=${formatId}`) && h.includes('entityType=ATPEpisode'));
    return (
      own ??
      `${API}client/v1/row/search?entityType=ATPEpisode&formatId=${encodeURIComponent(formatId)}${seasonId ? `&seasonId=${encodeURIComponent(seasonId)}` : ''}`
    );
  },

  webUrl(webPath: string | null | undefined): string | null {
    if (!webPath?.trim()) return null;
    if (webPath.startsWith('https://')) return webPath;
    return `${AtresplayerUrls.WEB_BASE}${webPath.startsWith('/') ? webPath : `/${webPath}`}`;
  },
} as const;
