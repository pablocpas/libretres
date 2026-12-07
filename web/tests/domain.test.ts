import { describe, expect, it } from 'vitest';
import { parseDeepLink } from '../src/lib/domain/deepLink';
import { isAllowed, requireAllowed, sanitizeUrl } from '../src/lib/domain/hostPolicy';
import {
  backdropUrlOf,
  imageFor,
  isFlatCandidate,
  isOnAirAt,
  liveFormatTitle,
  liveProgressAt,
  referenceItem,
  type HomeRow,
} from '../src/lib/domain/models';
import { choosePlaybackSource, hasOnlyProtected, normalizeMimeType, SHAKA_DASH, SHAKA_HLS } from '../src/lib/domain/playback';
import { isSingleVideoOf, programBody } from '../src/lib/domain/programBody';
import { AtresplayerUrls } from '../src/lib/domain/urls';
import { formatExtraDetails, moreVideosTabTitle } from '../src/lib/ui/ficha';

describe('hostPolicy', () => {
  it('acepta solo HTTPS en los dominios permitidos', () => {
    expect(isAllowed('https://api.atresplayer.com/client/v1/page/live')).toBe(true);
    expect(isAllowed('https://imagenes.atresplayer.com/atp/test.jpg')).toBe(true);
    expect(isAllowed('https://properties.atresplayer.com/properties/v1/find/properties?key=channels')).toBe(true);
    expect(isAllowed('http://api.atresplayer.com/client/v1/page/live')).toBe(false);
    expect(isAllowed('https://evil.example/atresplayer.com')).toBe(false);
    expect(isAllowed('https://user:pass@api.atresplayer.com/client/v1/page/live')).toBe(false);
    expect(() => requireAllowed('https://api.atresplayer.com:8443/client/v1/page/live')).toThrow();
  });

  it('eleva http:// a https:// en sanitizeUrl y descarta hosts ajenos', () => {
    expect(sanitizeUrl('http://imagenes.atresplayer.com/atp/x/')).toBe('https://imagenes.atresplayer.com/atp/x/');
    expect(sanitizeUrl('http://evil.example/x.jpg')).toBeNull();
  });
});

describe('parseDeepLink', () => {
  it('reconoce enlaces web, esquema propio y correos de campaña', () => {
    expect(parseDeepLink('https://www.atresplayer.com/series/ejemplo/')).toEqual({
      type: 'webPath',
      path: '/series/ejemplo/',
    });
    expect(parseDeepLink('atresplayer://www.atresplayer.com/directos/canal/')).toEqual({
      type: 'appScheme',
      path: '/directos/canal/',
    });
    const inner = encodeURIComponent('https://www.atresplayer.com/programas/show/');
    expect(parseDeepLink(`https://click.mail.atresplayer.com/content?uri=${inner}`)).toEqual({
      type: 'webPath',
      path: '/programas/show/',
    });
    expect(parseDeepLink('https://otro-sitio.example/programas/show/')).toBeNull();
  });
});

describe('PlaybackSourcePolicy', () => {
  it('prefiere HLS en claro sobre DASH, rechaza +ssai y Widevine', () => {
    const chosen = choosePlaybackSource([
      { type: 'application/hls+ssai', src: 'https://cdn.atresplayer.com/ssai.m3u8', drmWidevine: null },
      { type: 'application/dash+xml', src: 'https://cdn.atresplayer.com/drm.mpd', drmWidevine: 'https://lic.atresplayer.com/wv' },
      { type: 'application/dash+xml', src: 'https://cdn.atresplayer.com/clean.mpd', drmWidevine: null },
      { type: 'application/vnd.apple.mpegurl', src: 'https://cdn.atresplayer.com/clean.m3u8', drmWidevine: null },
    ]);
    expect(chosen?.src).toBe('https://cdn.atresplayer.com/clean.m3u8');
    expect(normalizeMimeType('application/vnd.apple.mpegurl')).toBe(SHAKA_HLS);
    expect(normalizeMimeType('application/dash+xml')).toBe(SHAKA_DASH);
  });

  it('detecta cuando solo quedan fuentes protegidas o con anuncios', () => {
    const protectedOnly = [
      { type: 'application/dash+xml', src: 'https://cdn.atresplayer.com/drm.mpd', drmWidevine: 'https://lic.atresplayer.com/wv' },
      { type: 'application/hls+ssai', src: 'https://cdn.atresplayer.com/ssai.m3u8', drmWidevine: null },
    ];
    expect(choosePlaybackSource(protectedOnly)).toBeNull();
    expect(hasOnlyProtected(protectedOnly)).toBe(true);
  });
});

describe('CatalogModels y ProgramBody', () => {
  it('resuelve recortes de imagen y proporciones servidas', () => {
    const item = referenceItem('1', 'FORMAT', 'Serie', {
      images: {
        HORIZONTAL: 'https://imagenes.atresplayer.com/atp/h/',
        HORIZONTAL_CLEAN_LEFT_MARGIN: 'https://imagenes.atresplayer.com/atp/hclm/',
        VERTICAL: 'https://imagenes.atresplayer.com/atp/v/',
      },
    });
    expect(imageFor(item, 'POSTER', 'M')).toBe('https://imagenes.atresplayer.com/atp/v/360x640.jpg');
    expect(imageFor(item, 'POSTER', 'L')).toBe('https://imagenes.atresplayer.com/atp/v/720x1280.jpg');
    expect(imageFor(item, 'LANDSCAPE')).toBe('https://imagenes.atresplayer.com/atp/h/480x270.jpg');
    expect(backdropUrlOf(item.images)).toBe('https://imagenes.atresplayer.com/atp/hclm/1280x720.jpg');
  });

  it('separa programa y episodio en liveFormatTitle y calcula progreso en directo', () => {
    const item = referenceItem('l1', 'LIVE', 'Programa - Invitado', {
      episodeTitle: 'Invitado',
      live: { startsAtMillis: 1000, endsAtMillis: 2000, geoblocked: false, isRecording: false, availableInU7d: false, nextTitle: null },
    });
    expect(liveFormatTitle(item)).toBe('Programa');
    expect(isOnAirAt(item.live!, 1500)).toBe(true);
    expect(liveProgressAt(item.live!, 1500)).toBeCloseTo(0.5);
  });

  it('detecta películas monoChapter como SingleVideo', () => {
    const movie = referenceItem('ep1', 'EPISODE', 'Película', { formatId: 'fmt1', monoChapter: true });
    expect(isSingleVideoOf([movie], 'fmt1')).toBe(true);
    expect(programBody({ formatId: 'fmt1', detail: null, episodes: [movie], isLoading: false, error: null })).toEqual({
      type: 'singleVideo',
    });
  });

  it('localiza la fila propia del formato sin confundirse con clips (ATPVideo) ni filas relacionadas', () => {
    const rows: HomeRow[] = [
      { id: 0, title: 'Clips', type: 'VIDEO', layout: 'LANDSCAPE', size: 'L', contentUrl: 'https://api.atresplayer.com/client/v1/row/search?entityType=ATPVideo&formatId=fmt1', hideTitle: false, subtitle: null },
      { id: 1, title: 'Relacionado', type: 'EPISODE', layout: 'LANDSCAPE', size: 'L', contentUrl: 'https://api.atresplayer.com/client/v1/row/recommended?contentType=ATPEpisode&formatId=fmt1', hideTitle: false, subtitle: null },
    ];
    const url = AtresplayerUrls.formatContentUrl('fmt1', null, rows);
    expect(url).toContain('entityType=ATPEpisode');
    expect(url).toContain('formatId=fmt1');
    expect(isFlatCandidate(rows[0])).toBe(true);
    expect(moreVideosTabTitle([rows[0], rows[1]])).toBe('Más vídeos');
    expect(moreVideosTabTitle([rows[1]])).toBe('Relacionado');
  });

  it('evita duplicar año, edad, género y canal raíz en Detalles respecto a la cabecera', () => {
    const extra = formatExtraDetails(
      {
        id: 'fmt1',
        title: 'Blade Trinity',
        description: 'Sinopsis',
        images: {},
        seasons: [],
        ageRating: 'PLUS_18',
        category: 'Cine',
        genre: 'Acción',
        channelTitle: 'atresplayer',
        channelLogoUrl: null,
        productionYear: '2004',
        claim: null,
        originalTitle: 'Blade: Trinity',
        monoChapter: true,
        webPath: '/cine/blade-trinity/',
        playerHref: null,
        tags: [],
      },
      'atresplayer',
      AtresplayerUrls.HOME_CHANNEL_ID,
    );
    expect(extra.rows.map((r) => r.label)).toEqual(['Categoría', 'Título original']);
  });
});
