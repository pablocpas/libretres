<script lang="ts">
  import { onDestroy, untrack } from 'svelte';
  import Artwork from '../components/Artwork.svelte';
  import Carousel from '../components/Carousel.svelte';
  import EpisodeRow from '../components/EpisodeRow.svelte';
  import FavoriteButton from '../components/FavoriteButton.svelte';
  import FichaFrame from '../components/FichaFrame.svelte';
  import FichaHeader from '../components/FichaHeader.svelte';
  import Icon from '../components/Icon.svelte';
  import ItemCard from '../components/ItemCard.svelte';
  import Panels from '../components/Panels.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import type { PageDetail } from '../lib/data/parser';
  import { repository } from '../lib/data/repository';
  import { entryProgress, watchHistory } from '../lib/data/watchHistory.svelte';
  import {
    backdropUrlOf,
    characterUrlOf,
    isCastRow,
    itemKey,
    referenceItem,
    type CatalogItem,
    type Channel,
    type FormatDetail,
    type HomeRow,
    type RowLayout,
  } from '../lib/domain/models';
  import { programBody } from '../lib/domain/programBody';
  import { AtresplayerUrls } from '../lib/domain/urls';
  import { openExploreEntry, openItem, openRow, play } from '../lib/ui/actions';
  import {
    formatExtraDetails,
    moreVideosTabTitle,
    suggestPlay,
    suggestionLabel,
    type FichaTab,
  } from '../lib/ui/ficha';
  import { recallItem } from '../lib/ui/nav.svelte';
  import { preloadPlayer } from '../lib/ui/playerPreload';
  import { errorText, formatMetaLine, htmlToParagraphs } from '../lib/ui/text';

  /**
   * Ficha de formato (ProgramViewModel.kt + ProgramScreen.kt): cabecera con arte limpio,
   * temporadas, episodios paginados, detección de película de un solo capítulo, filas
   * relacionadas y pestaña de detalles con reparto y etiquetas.
   */
  let { id, title: initialTitle, scroller }: { id: string; title: string; scroller: HTMLElement | undefined } = $props();

  preloadPlayer();

  const known = untrack(() => recallItem(`program:${id}`));

  function formatDetailFromItem(item: CatalogItem): FormatDetail {
    return {
      id: itemKey(item),
      title: item.title,
      description: item.description,
      images: item.images,
      seasons: [],
      ageRating: item.ageRating,
      category: item.category,
      genre: item.genre,
      channelTitle: item.channelTitle,
      channelLogoUrl: item.channelLogoUrl,
      productionYear: item.productionYear,
      claim: item.claim,
      originalTitle: item.originalTitle,
      monoChapter: item.monoChapter,
      webPath: item.webPath,
      playerHref: item.playerHref,
      tags: [],
    };
  }

  function mergeFormatDetail(prev: FormatDetail | null, page: PageDetail): FormatDetail {
    const it = page.item;
    const own = page.seasons.length > 0 || page.rows.length > 0;
    return {
      id: it.id || prev?.id || id,
      title: (prev?.title && own ? prev.title : null) || it.title || prev?.title || initialTitle,
      description: it.description ?? prev?.description ?? null,
      images: Object.keys(it.images).length ? it.images : prev?.images ?? {},
      seasons: page.seasons.length ? page.seasons : prev?.seasons ?? [],
      ageRating: it.ageRating ?? prev?.ageRating ?? null,
      category: it.category ?? prev?.category ?? null,
      genre: it.genre ?? prev?.genre ?? null,
      channelTitle: it.channelTitle ?? prev?.channelTitle ?? null,
      channelLogoUrl: it.channelLogoUrl ?? prev?.channelLogoUrl ?? null,
      productionYear: it.productionYear ?? prev?.productionYear ?? null,
      claim: it.claim ?? prev?.claim ?? null,
      originalTitle: it.originalTitle ?? prev?.originalTitle ?? null,
      monoChapter: it.monoChapter || prev?.monoChapter === true,
      webPath: it.webPath ?? prev?.webPath ?? null,
      playerHref: page.playerHref ?? prev?.playerHref ?? null,
      tags: page.tags.length ? page.tags : prev?.tags ?? [],
    };
  }

  interface RelatedSection {
    row: HomeRow;
    title: string;
    items: CatalogItem[];
    loading: boolean;
  }

  let detail = $state<FormatDetail | null>(untrack(() => (known ? formatDetailFromItem(known) : null)));
  let title = $state(untrack(() => initialTitle || known?.title || ''));
  let channelId = $state<string | null>(untrack(() => known?.channelId ?? null));
  let channel = $state<Channel | null>(null);
  let selectedSeasonId = $state<string | null>(null);
  let episodes = $state<CatalogItem[]>([]);
  let headerEpisodes = $state<CatalogItem[]>([]);
  let page = $state(0);
  let totalPages = $state(1);
  let isLoading = $state(true);
  let isLoadingMore = $state(false);
  let error = $state<LoadError | null>(null);
  let related = $state<RelatedSection[]>([]);
  let episodesUrl = '';
  let controller: AbortController | null = null;
  let moreController: AbortController | null = null;

  const hasMore = $derived(page + 1 < totalPages);
  const body = $derived(programBody({ formatId: id, detail, episodes, isLoading, error }));
  const castItems = $derived(related.filter((r) => isCastRow(r.row)).flatMap((r) => r.items));
  /** Solo filas cargadas con elementos: las pestañas aparecen cuando hay contenido real, nunca parpadean. */
  const videoSections = $derived(related.filter((r) => !isCastRow(r.row) && !r.loading && r.items.length > 0));
  const extraDetails = $derived(detail ? formatExtraDetails(detail, channel?.title ?? null, channelId) : null);
  const hasDetails = $derived(
    Boolean(extraDetails && (extraDetails.rows.length > 0 || extraDetails.tags.length > 0)) || castItems.length > 0,
  );

  const tabs = $derived.by((): FichaTab[] => {
    if (body.type === 'loading') return [];
    const out: FichaTab[] = [];
    if (body.type === 'episodes' || body.type === 'noEpisodes') out.push('EPISODES');
    if (videoSections.length > 0) out.push('MORE_VIDEOS');
    if (hasDetails) out.push('DETAILS');
    return out;
  });

  const tabLabels = $derived<Partial<Record<FichaTab, string>>>({
    MORE_VIDEOS: moreVideosTabTitle(videoSections.map((s) => s.row)),
    DETAILS:
      tabs.length === 1 && !(extraDetails?.rows.length)
        ? castItems.length && !(extraDetails?.tags.length)
          ? 'Reparto'
          : !(castItems.length) && extraDetails?.tags.length
            ? 'Etiquetas'
            : 'Detalles'
        : 'Detalles',
  });

  let selectedTab = $state<FichaTab | null>(null);
  const current = $derived(selectedTab && tabs.includes(selectedTab) ? selectedTab : tabs[0] ?? null);

  const suggestion = $derived(suggestPlay(watchHistory.entries, id, headerEpisodes.length ? headerEpisodes : episodes));

  async function load(forceRefresh = false) {
    controller?.abort();
    moreController?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    const signal = ctrl.signal;
    isLoading = episodes.length === 0;
    error = null;

    let pageDetail: PageDetail;
    try {
      pageDetail = (await repository.loadFormatPage(id, selectedSeasonId, { forceRefresh, signal })).value;
    } catch (e) {
      if (isAbort(e) || signal.aborted) return;
      isLoading = false;
      error = toLoadError(e);
      return;
    }
    if (signal.aborted) return;

    const merged = mergeFormatDetail(detail, pageDetail);
    detail = merged;
    title = merged.title || title;

    if (pageDetail.item.channelId) {
      channelId = pageDetail.item.channelId;
      if (pageDetail.item.channelId !== AtresplayerUrls.HOME_CHANNEL_ID) {
        repository.loadChannels({ signal }).then((r) => {
          if (!signal.aborted) channel = r.value[pageDetail.item.channelId!] ?? null;
        }, () => {});
      }
    }

    episodesUrl = AtresplayerUrls.formatContentUrl(id, selectedSeasonId, pageDetail.rows);

    // Filas relacionadas y reparto (conservando reparto aunque haya muchas filas).
    const candidateRows = pageDetail.rows.filter((r) => r.contentUrl && r.contentUrl !== episodesUrl);
    const nonCast = candidateRows.filter((r) => !isCastRow(r)).slice(0, 6);
    const kept = candidateRows.filter((r) => nonCast.includes(r) || isCastRow(r));
    related = kept.map((row) => ({ row, title: row.title, items: [], loading: true }));
    for (const row of kept) {
      repository.loadModule(row.contentUrl!, row.title, { signal }).then(
        (mod) => {
          if (signal.aborted) return;
          if (mod.value.items.length === 0) {
            related = related.filter((s) => s.row.id !== row.id);
          } else {
            related = related.map((s) =>
              s.row.id === row.id ? { ...s, title: mod.value.title || s.title, items: mod.value.items, loading: false } : s,
            );
          }
        },
        () => {
          if (!signal.aborted) related = related.filter((s) => s.row.id !== row.id);
        },
      );
    }

    // Las películas (`monoChapter: true`) publican el enlace directo a su vídeo en `episode`.
    if (pageDetail.episodeHref && selectedSeasonId == null) {
      try {
        const epPage = (await repository.loadPage(pageDetail.episodeHref, { forceRefresh, signal })).value;
        if (signal.aborted) return;
        const single: CatalogItem = {
          ...epPage.item,
          kind: epPage.item.kind === 'UNKNOWN' ? 'EPISODE' : epPage.item.kind,
          formatId: epPage.item.formatId ?? id,
          monoChapter: true,
        };
        episodes = [single];
        headerEpisodes = [single];
        page = 0;
        totalPages = 1;
        isLoading = false;
        return;
      } catch (e) {
        if (isAbort(e) || signal.aborted) return;
        // Si fallara el enlace directo, se intenta la búsqueda de episodios.
      }
    }

    if (!episodesUrl) {
      episodes = [];
      page = 0;
      totalPages = 1;
      isLoading = false;
      return;
    }

    try {
      const mod = (await repository.loadModulePage(episodesUrl, 0, { forceRefresh, signal })).value;
      if (signal.aborted) return;
      episodes = mod.items;
      if (selectedSeasonId == null) headerEpisodes = mod.items;
      page = mod.page;
      totalPages = Math.max(1, mod.totalPages);
      isLoading = false;
    } catch (e) {
      if (isAbort(e) || signal.aborted) return;
      isLoading = false;
      error = toLoadError(e);
    }
  }

  async function loadMore() {
    if (!hasMore || isLoadingMore || isLoading || !episodesUrl) return;
    moreController?.abort();
    const ctrl = new AbortController();
    moreController = ctrl;
    isLoadingMore = true;
    try {
      const mod = (await repository.loadModulePage(episodesUrl, page + 1, { signal: ctrl.signal })).value;
      if (ctrl.signal.aborted) return;
      const seen = new Set(episodes.map((e) => e.id));
      episodes = [...episodes, ...mod.items.filter((e) => !seen.has(e.id))];
      if (selectedSeasonId == null) headerEpisodes = episodes;
      page = mod.page;
      totalPages = Math.max(totalPages, mod.totalPages);
    } catch {
      // El pie vuelve a ofrecer "Cargar más".
    } finally {
      if (!ctrl.signal.aborted) isLoadingMore = false;
    }
  }

  function selectSeason(seasonId: string | null) {
    if (seasonId === selectedSeasonId) return;
    selectedSeasonId = seasonId;
    episodes = [];
    page = 0;
    totalPages = 1;
    load(true);
  }

  let sentinel = $state<HTMLElement>();
  $effect(() => {
    if (!sentinel || !hasMore || isLoadingMore || isLoading || current !== 'EPISODES') return;
    const observer = new IntersectionObserver((e) => e.some((x) => x.isIntersecting) && loadMore(), {
      root: sentinel.closest('.screen'),
      rootMargin: '600px 0px',
    });
    observer.observe(sentinel);
    return () => observer.disconnect();
  });

  load();
  onDestroy(() => {
    controller?.abort();
    moreController?.abort();
  });

  const singleVideoDuration = $derived(body.type === 'singleVideo' ? episodes[0]?.durationMs ?? null : null);
  const synopsis = $derived(htmlToParagraphs(detail?.description));
  const backdrop = $derived(detail ? backdropUrlOf(detail.images) : known ? backdropUrlOf(known.images) : null);
  const channelLogo = $derived(
    channelId === AtresplayerUrls.HOME_CHANNEL_ID ? null : (channel?.whiteLogoUrl ?? channel?.logoUrl ?? detail?.channelLogoUrl ?? null),
  );
  const shareUrl = $derived(AtresplayerUrls.webUrl(detail?.webPath));

  const favoriteItem = $derived.by((): CatalogItem => {
    const base = known ?? referenceItem(id, 'FORMAT', title);
    return {
      ...base,
      id,
      resourceId: id,
      title: title || base.title,
      images: detail && Object.keys(detail.images).length ? detail.images : base.images,
      kind: 'FORMAT',
    };
  });

  const cardClass = (layout: RowLayout) => (layout === 'POSTER' ? 'poster' : layout === 'SQUARE' ? 'square' : 'landscape');
</script>

<FichaFrame {title} {shareUrl} {tabs} {tabLabels} {current} onselect={(tab) => (selectedTab = tab)} {scroller}>
  {#snippet header()}
    <FichaHeader
      backdropUrl={backdrop}
      channelLogoUrl={channelLogo}
      {title}
      meta={detail ? formatMetaLine(detail, singleVideoDuration) : null}
      claim={detail?.claim}
      {synopsis}
      progress={suggestion?.type === 'continue' ? entryProgress(suggestion.entry) : null}
    >
      {#snippet actions()}
        {#if suggestion}
          <div class="play-actions">
            <button class="btn btn-primary big" onclick={() => play(suggestion.item)}>
              <Icon name="play" />
              <span>{suggestionLabel(suggestion)}</span>
            </button>
            {#if suggestion.type === 'continue'}
              <button class="icon-btn tonal" onclick={() => play(suggestion.item, { restart: true })} aria-label="Desde el inicio" title="Desde el inicio">
                <Icon name="replay" />
              </button>
            {/if}
            <FavoriteButton item={favoriteItem} />
          </div>
        {:else if detail}
          <FavoriteButton item={favoriteItem} labeled />
        {/if}
      {/snippet}
    </FichaHeader>
  {/snippet}

  {#if body.type === 'failed'}
    <Panels kind="message" message={errorText(body.error)} onretry={() => load(true)} />
  {:else if body.type === 'loading'}
    <Panels kind="loading" compact />
  {:else if current === 'EPISODES'}
    {#if detail && detail.seasons.length > 1 && !detail.monoChapter}
      <div class="chips seasons" role="group" aria-label="Temporadas">
        <button class="chip" aria-pressed={selectedSeasonId == null} onclick={() => selectSeason(null)}>Todas</button>
        {#each detail.seasons as season (season.id)}
          <button class="chip" aria-pressed={selectedSeasonId === season.id} onclick={() => selectSeason(season.id)}>{season.title}</button>
        {/each}
      </div>
    {/if}

    {#if body.type === 'noEpisodes'}
      <Panels
        kind="message"
        compact
        message={body.error ? errorText(body.error) : 'Este formato no tiene capítulos disponibles ahora mismo'}
        onretry={() => load(true)}
      />
    {:else if body.type === 'episodes'}
      <div class="episodes">
        {#each episodes as ep (ep.id)}
          {@const entry = watchHistory.byKey.get(itemKey(ep))}
          {@const prog = entry && !entry.finished ? entryProgress(entry) : ep.progress}
          {@const badge = entry?.finished ? 'Visto' : suggestion?.type === 'next' && itemKey(suggestion.item) === itemKey(ep) ? 'Siguiente' : null}
          <EpisodeRow item={ep} progress={prog} {badge} onclick={() => play(ep)} />
        {/each}
      </div>
      {#if isLoadingMore}
        <Panels kind="loading" compact />
      {:else if hasMore}
        <div class="more" bind:this={sentinel}><button class="btn btn-text" onclick={loadMore}>Cargar más</button></div>
      {/if}
    {/if}
  {:else if current === 'MORE_VIDEOS'}
    <div class="related-list">
      {#each videoSections as section (section.row.id)}
        <section class="rel-section">
          <div class="rel-head">
            {#if section.items.length >= 4 && section.row.contentUrl}
              <button class="head-link" onclick={() => openRow(section.row, section.title)}>
                <h3 class="section-title">{section.title}</h3>
                <Icon name="chevronRight" />
              </button>
            {:else if section.title}
              <h3 class="section-title">{section.title}</h3>
            {/if}
          </div>
          <Carousel label={section.title}>
            {#each section.items as rel (rel.id)}
              <div class="w-{cardClass(section.row.layout)}">
                <ItemCard item={rel} layout={section.row.layout} size={section.row.size} onclick={() => openItem(rel)} />
              </div>
            {/each}
          </Carousel>
        </section>
      {/each}
    </div>
  {:else if current === 'DETAILS'}
    <div class="details">
      {#if extraDetails?.rows.length}
        <dl class="facts-grid">
          {#each extraDetails.rows as row (row.label)}
            <div class="fact-item">
              <dt>{row.label}</dt>
              <dd>{row.value}</dd>
            </div>
          {/each}
        </dl>
      {/if}

      {#if extraDetails?.tags.length}
        <div class="tags-block">
          {#if tabs.length > 1 || extraDetails.rows.length > 0 || castItems.length > 0}
            <h3 class="sub-heading">Etiquetas</h3>
          {/if}
          <div class="tags">
            {#each extraDetails.tags as tag (tag.contentUrl)}
              <button class="chip" onclick={() => openExploreEntry(tag)}>{tag.title}</button>
            {/each}
          </div>
        </div>
      {/if}

      {#if castItems.length}
        <div class="cast-block">
          {#if tabs.length > 1 || extraDetails?.rows.length || extraDetails?.tags.length}
            <h3 class="sub-heading">Reparto</h3>
          {/if}
          <div class="cast-grid">
            {#each castItems as person (person.id)}
              <button class="cast-card" onclick={() => openItem(person)}>
                <span class="avatar">
                  <Artwork url={characterUrlOf(person.images)} ratio={1} />
                </span>
                <span class="cast-name">{person.title}</span>
                {#if person.subtitle}<span class="cast-role">{person.subtitle}</span>{/if}
              </button>
            {/each}
          </div>
        </div>
      {/if}
    </div>
  {/if}
</FichaFrame>

<style>
  .play-actions {
    display: flex;
    gap: 8px;
    align-items: center;
    width: 100%;
    max-width: 560px;
  }

  .big {
    flex: 1;
    min-width: 0;
    min-height: 48px;
    font-size: 1rem;
  }

  .big span {
    overflow: hidden;
    text-overflow: ellipsis;
  }

  @media (min-width: 900px) {
    .big {
      flex: 0 1 auto;
      padding: 0 28px 0 22px;
    }
  }

  .icon-btn.tonal {
    width: 48px;
    height: 48px;
  }

  .seasons {
    padding-top: 8px;
    padding-bottom: 12px;
  }

  .episodes {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 460px), 1fr));
    gap: 4px 16px;
    padding: 0 calc(var(--gutter) - 8px);
  }

  .more {
    display: flex;
    justify-content: center;
    padding: 12px;
  }

  .related-list {
    display: flex;
    flex-direction: column;
    gap: 24px;
    padding-top: 8px;
  }

  .rel-head {
    padding: 0 var(--gutter) 8px;
  }

  .head-link {
    min-height: 40px;
    display: inline-flex;
    align-items: center;
    gap: 2px;
  }

  .w-landscape {
    width: var(--landscape-w);
  }

  .w-poster {
    width: var(--poster-w);
  }

  .w-square {
    width: var(--square-w);
  }

  .details {
    display: flex;
    flex-direction: column;
    gap: 24px;
    padding: 12px var(--gutter) 24px;
    max-width: 920px;
  }

  .facts-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
    gap: 14px 24px;
    margin: 0;
  }

  .fact-item dt {
    font-size: 0.78rem;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    color: var(--faint);
    margin-bottom: 2px;
  }

  .fact-item dd {
    margin: 0;
    font-size: 0.96rem;
    color: var(--text);
  }

  .sub-heading {
    font-size: 1rem;
    font-weight: 600;
    margin-bottom: 10px;
  }

  .tags {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }

  .cast-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(110px, 1fr));
    gap: 16px;
  }

  .cast-card {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    text-align: center;
  }

  .avatar {
    width: 84px;
    height: 84px;
    border-radius: 50%;
    overflow: hidden;
  }

  .cast-name {
    font-size: 0.85rem;
    font-weight: 500;
    line-height: 1.25;
  }

  .cast-role {
    font-size: 0.76rem;
    color: var(--muted);
  }
</style>
