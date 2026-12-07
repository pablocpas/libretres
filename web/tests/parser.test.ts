import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  parseCategories,
  parseChannelProperties,
  parseChannels,
  parseFeed,
  parseItemPage,
  parseModule,
  parsePageDetail,
  parsePlayer,
  parseProgramming,
  parseSearchEntities,
  parseU7d,
} from '../src/lib/data/parser';
import { choosePlaybackSource } from '../src/lib/domain/playback';

const FIXTURES = join(process.cwd(), '../app/src/test/resources/api');
const readFixture = (name: string) => readFileSync(join(FIXTURES, name), 'utf8');

describe('parser contra respuestas reales de la API', () => {
  it('parsea la portada principal (`feed_home.json`)', () => {
    const feed = parseFeed(readFixture('feed_home.json'));
    expect(feed.rows.length).toBeGreaterThan(5);
    expect(feed.rows.some((r) => r.layout === 'HERO')).toBe(true);
    expect(feed.rows.every((r) => r.layout !== 'NONE')).toBe(true);
  });

  it('respeta `useHideTextRow` combinado con `hideTextRow`', () => {
    const hiddenRow = parseModule(readFixture('row_hide_text_row.json'));
    expect(hiddenRow.items.some((it) => it.hideText)).toBe(true);

    const visibleRow = parseModule(readFixture('row_highlight_hide_row_false.json'));
    expect(visibleRow.items.every((it) => !it.hideText)).toBe(true);
  });

  it('usa el recurso del `link.href` como `resourceId` en mosaicos del mismo formato', () => {
    const mosaic = parseModule(readFixture('row_mosaic_same_format.json'));
    expect(mosaic.items.length).toBeGreaterThan(0);
    for (const item of mosaic.items) {
      expect(item.resourceId).toBeTruthy();
      expect(item.pageHref).toContain(item.resourceId);
    }
  });

  it('parsea la fila de directos (`row_live.json`) y la parrilla (`row_programming.json`)', () => {
    const live = parseModule(readFixture('row_live.json'));
    expect(live.items.length).toBeGreaterThan(0);
    expect(live.items.every((it) => it.kind === 'LIVE')).toBe(true);

    const epg = parseProgramming(readFixture('row_programming.json'));
    expect(epg.length).toBeGreaterThan(0);
    expect(epg.every((e) => e.endsAtMillis > e.startsAtMillis)).toBe(true);
  });

  it('parsea fichas de formato y episodio (`page_format.json`, `page_episode.json`)', () => {
    const format = parsePageDetail(readFixture('page_format.json'));
    expect(format.item.title.length).toBeGreaterThan(0);
    expect(format.rows.length).toBeGreaterThan(0);

    const episode = parsePageDetail(readFixture('page_episode.json'));
    expect(episode.item.title.length).toBeGreaterThan(0);
    expect(episode.playerHref).toBeTruthy();
  });

  it('parsea Explorar (canales, categorías, u7d, propiedades) y pestañas del buscador', () => {
    expect(parseChannels(readFixture('info_channels.json')).length).toBeGreaterThan(0);
    expect(parseCategories(readFixture('info_categories.json')).length).toBeGreaterThan(0);
    expect(parseU7d(readFixture('info_u7d.json')).length).toBeGreaterThan(0);
    expect(parseChannelProperties(readFixture('props_channels.json')).length).toBeGreaterThan(0);
    const entities = parseSearchEntities(readFixture('page_search.json'));
    expect(entities.length).toBeGreaterThan(0);
    expect(entities.every((e) => e.entityType.length > 0)).toBe(true);
    const searchPage = parseItemPage(readFixture('row_search_format.json'));
    expect(searchPage.items.length).toBeGreaterThan(0);
  });

  it('parsea payloads de reproductor y elige fuente en claro (`player_live.json`, `player_episode.json`)', () => {
    const live = parsePlayer(readFixture('player_live.json'));
    expect(live.isLive).toBe(true);
    expect(choosePlaybackSource(live.liveSources)?.src).toContain('https://');

    const ep = parsePlayer(readFixture('player_episode.json'));
    expect(choosePlaybackSource(ep.sources)?.src).toContain('https://');
  });

  it('detecta `format.monoChapter` y `episode` directo en fichas de película', () => {
    const raw = JSON.stringify({
      id: 'fmt-movie',
      title: 'Película de ejemplo',
      pageType: 'FORMAT',
      category: 'Cine',
      episode: 'https://api.atresplayer.com/client/v1/page/episode/ep-movie',
      format: { id: 'fmt-movie', title: 'Película de ejemplo', monoChapter: true },
      rows: [
        { type: 'VIDEO', title: 'Clips', href: 'https://api.atresplayer.com/client/v1/row/search?entityType=ATPVideo&formatId=fmt-movie' },
      ],
    });
    const detail = parsePageDetail(raw);
    expect(detail.item.monoChapter).toBe(true);
    expect(detail.episodeHref).toBe('https://api.atresplayer.com/client/v1/page/episode/ep-movie');
  });
});

describe('textos tal como se pintan', () => {
  it('un subtítulo que repite el título se descarta y los espacios dobles se juntan', () => {
    const link = (id: string, pageType: string) =>
      ({ url: '/x/', href: `https://api.atresplayer.com/client/v1/page/episode/${id}`, pageType });
    const { items } = parseModule(
      JSON.stringify({
        itemRows: [
          { title: 'Sidosa', subTitle: 'Sidosa', claim: 'Ya disponible', type: 'EPISODE', contentId: 'e1', link: link('e1', 'EPISODE') },
          { title: 'El Hormiguero  - Hombres G', episodeTitle: 'Hombres G', type: 'LIVE', contentId: 'l1', link: link('l1', 'LIVE') },
        ],
      }),
    );
    expect(items[0].subtitle).toBeNull();
    expect(items[1].title).toBe('El Hormiguero - Hombres G');
  });
});

describe('edad', () => {
  it('sin calificar e infantil, como en la app oficial', async () => {
    const { ageRatingLabel } = await import('../src/lib/ui/text');
    expect(ageRatingLabel('SIN')).toBe('SC');
    expect(ageRatingLabel('ERI')).toBe('TP');
    expect(ageRatingLabel('PLUS_12')).toBe('+12');
  });
});
