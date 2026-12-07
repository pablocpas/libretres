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
  import { session } from '../lib/data/session.svelte';
  import { entryProgress, isInProgress, watchHistory } from '../lib/data/watchHistory.svelte';
  import {
    backdropUrlOf,
    characterUrlOf,
    isCastRow,
    itemKey,
    referenceItem,
    requiresAccount,
    type CatalogItem,
    type Channel,
    type ExploreEntry,
    type HomeRow,
    type RowLayout,
  } from '../lib/domain/models';
  import { AtresplayerUrls } from '../lib/domain/urls';
  import { openExploreEntry, openItem, openProgram, openRow, play } from '../lib/ui/actions';
  import { moreVideosTabTitle, videoExtraDetails, type FichaTab } from '../lib/ui/ficha';
  import { recallItem } from '../lib/ui/nav.svelte';
  import { preloadPlayer } from '../lib/ui/playerPreload';
  import { errorText, fichaTitleOf, htmlToParagraphs, programTitleOf, videoDetailMetaLine } from '../lib/ui/text';

  /**
   * Ficha de episodio, clip o grabación (VideoViewModel.kt + VideoScreen.kt):
   * encabeza con el programa si se conoce, capítulos de la temporada paginados,
   * contenido relacionado y detalles con reparto y etiquetas.
   */
  let { id, href, title: initialTitle, scroller }: { id: string; href: string; title: string; scroller: HTMLElement | undefined } = $props();

  preloadPlayer();

  interface RelatedSection {
    row: HomeRow;
    title: string;
    items: CatalogItem[];
    loading: boolean;
  }

  let item = $state<CatalogItem>(
    untrack(() => recallItem(`video:${id}`) ?? referenceItem(id, 'EPISODE', initialTitle, { pageHref: href || null })),
  );
  let tags = $state<ExploreEntry[]>([]);
  let startOverHref = $state<string | null>(null);
  let channel = $state<Channel | null>(null);
  let isLoading = $state(true);
  let error = $state<LoadError | null>(null);

  let chapters = $state<CatalogItem[]>([]);
  let chaptersPage = $state(0);
  let chaptersTotalPages = $state(1);
  let isLoadingMoreChapters = $state(false);
  let chaptersError = $state<LoadError | null>(null);
  let chaptersUrl = '';

  let related = $state<RelatedSection[]>([]);
  let controller: AbortController | null = null;
  let moreController: AbortController | null = null;

  const chaptersHasMore = $derived(chaptersPage + 1 < chaptersTotalPages);
  const castItems = $derived(related.filter((r) => isCastRow(r.row)).flatMap((r) => r.items));
  const videoSections = $derived(related.filter((r) => !isCastRow(r.row) && !r.loading && r.items.length > 0));
  const extraDetails = $derived(videoExtraDetails(item, tags, channel?.title ?? null));
  const hasDetails = $derived(extraDetails.rows.length > 0 || extraDetails.tags.length > 0 || castItems.length > 0);

  const tabs = $derived.by((): FichaTab[] => {
    const out: FichaTab[] = [];
    if (chapters.length > 0 || chaptersError) out.push('EPISODES');
    if (videoSections.length > 0) out.push('MORE_VIDEOS');
    if (hasDetails) out.push('DETAILS');
    return out;
  });

  const tabLabels = $derived<Partial<Record<FichaTab, string>>>({
    MORE_VIDEOS: moreVideosTabTitle(videoSections.map((s) => s.row)),
    DETAILS:
      tabs.length === 1 && extraDetails.rows.length === 0
        ? castItems.length && extraDetails.tags.length === 0
          ? 'Reparto'
          : !castItems.length && extraDetails.tags.length
            ? 'Etiquetas'
            : 'Detalles'
        : 'Detalles',
  });

  let selectedTab = $state<FichaTab | null>(null);
  const current = $derived(selectedTab && tabs.includes(selectedTab) ? selectedTab : tabs[0] ?? null);

  async function load() {
    controller?.abort();
    moreController?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    const signal = ctrl.signal;
    isLoading = true;
    error = null;

    const targetHref = item.pageHref || href || `${AtresplayerUrls.API}client/v1/page/episode/${encodeURIComponent(id)}`;
    let page: PageDetail;
    try {
      page = (await repository.loadPage(targetHref, { signal })).value;
    } catch (e) {
      if (isAbort(e) || signal.aborted) return;
      isLoading = false;
      error = toLoadError(e);
      return;
    }
    if (signal.aborted) return;

    item = page.item.kind === 'UNKNOWN' ? { ...item, ...page.item, kind: item.kind } : page.item;
    tags = page.tags;
    startOverHref = page.startOverHref;
    isLoading = false;

    if (item.channelId && item.channelId !== AtresplayerUrls.HOME_CHANNEL_ID) {
      repository.loadChannels({ signal }).then((r) => {
        if (!signal.aborted) channel = r.value[item.channelId!] ?? null;
      }, () => {});
    }

    const chaptersRow = page.rows.find((r) => r.type.toUpperCase() === 'EPISODE' && r.contentUrl);
    chaptersUrl = chaptersRow?.contentUrl ?? '';
    const candidateRows = page.rows.filter((r) => r.contentUrl && r.contentUrl !== chaptersUrl);
    const nonCast = candidateRows.filter((r) => !isCastRow(r)).slice(0, 4);
    const kept = candidateRows.filter((r) => nonCast.includes(r) || isCastRow(r));
    related = kept.map((row) => ({ row, title: row.title, items: [], loading: true }));

    for (const row of kept) {
      repository.loadModule(row.contentUrl!, row.title, { signal }).then(
        (mod) => {
          if (signal.aborted) return;
          if (mod.value.items.length === 0) related = related.filter((s) => s.row.id !== row.id);
          else related = related.map((s) => (s.row.id === row.id ? { ...s, title: mod.value.title || s.title, items: mod.value.items, loading: false } : s));
        },
        () => {
          if (!signal.aborted) related = related.filter((s) => s.row.id !== row.id);
        },
      );
    }

    if (chaptersUrl) void loadChapters(0, signal);
  }

  async function loadChapters(nextPage: number, signal?: AbortSignal) {
    if (nextPage > 0) isLoadingMoreChapters = true;
    chaptersError = null;
    try {
      const res = (await repository.loadModulePage(chaptersUrl, nextPage, { signal })).value;
      if (signal?.aborted) return;
      if (nextPage === 0) {
        chapters = res.items;
      } else {
        const seen = new Set(chapters.map((c) => c.id));
        chapters = [...chapters, ...res.items.filter((c) => !seen.has(c.id))];
      }
      chaptersPage = res.page;
      chaptersTotalPages = Math.max(1, res.totalPages);
    } catch (e) {
      if (isAbort(e) || signal?.aborted) return;
      chaptersError = toLoadError(e);
    } finally {
      if (!signal?.aborted) isLoadingMoreChapters = false;
    }
  }

  function loadMoreChapters() {
    if (!chaptersHasMore || isLoadingMoreChapters || !chaptersUrl) return;
    moreController?.abort();
    const ctrl = new AbortController();
    moreController = ctrl;
    void loadChapters(chaptersPage + 1, ctrl.signal);
  }

  let sentinel = $state<HTMLElement>();
  $effect(() => {
    if (!sentinel || !chaptersHasMore || isLoadingMoreChapters || current !== 'EPISODES') return;
    const observer = new IntersectionObserver((e) => e.some((x) => x.isIntersecting) && loadMoreChapters(), {
      root: sentinel.closest('.screen'),
      rootMargin: '600px 0px',
    });
    observer.observe(sentinel);
    return () => observer.disconnect();
  });

  void session.ensureLoaded();
  load();
  onDestroy(() => {
    controller?.abort();
    moreController?.abort();
  });

  const resume = $derived.by(() => {
    const entry = watchHistory.byKey.get(itemKey(item));
    return entry && isInProgress(entry) ? entry : null;
  });

  const needsAccountHint = $derived(requiresAccount(item) && session.status === 'signed_out');
  const headerTitle = $derived(fichaTitleOf(item));
  const programName = $derived(programTitleOf(item));
  const episodeSubtitle = $derived(programName ? item.title : item.subtitle);
  const synopsis = $derived(htmlToParagraphs(item.description));
  const backdrop = $derived(backdropUrlOf(item.images));
  const channelLogo = $derived(
    item.channelId === AtresplayerUrls.HOME_CHANNEL_ID ? null : (channel?.whiteLogoUrl ?? channel?.logoUrl ?? item.channelLogoUrl ?? null),
  );
  const shareUrl = $derived(AtresplayerUrls.webUrl(item.webPath));
  const cardClass = (layout: RowLayout) => (layout === 'POSTER' ? 'poster' : layout === 'SQUARE' ? 'square' : 'landscape');
</script>

<FichaFrame title={headerTitle} {shareUrl} {tabs} {tabLabels} {current} onselect={(tab) => (selectedTab = tab)} {scroller}>
  {#snippet header()}
    <FichaHeader
      backdropUrl={backdrop}
      channelLogoUrl={channelLogo}
      title={headerTitle}
      subtitle={episodeSubtitle}
      onsubtitle={item.formatId ? () => openProgram(item.formatId!, programName ?? headerTitle) : undefined}
      meta={videoDetailMetaLine(item)}
      claim={needsAccountHint ? 'Requiere cuenta gratuita de atresplayer (Ajustes)' : (item.claim && !item.hideClaim ? item.claim : null)}
      {synopsis}
      progress={resume ? entryProgress(resume) : null}
    >
      {#snippet actions()}
        <div class="play-actions">
          <button class="btn btn-primary big" onclick={() => play(item)}>
            <Icon name="play" />
            <span>{resume ? 'Continuar' : 'Reproducir'}</span>
          </button>
          {#if resume}
            <button class="icon-btn tonal" onclick={() => play(item, { restart: true })} aria-label="Desde el inicio" title="Desde el inicio">
              <Icon name="replay" />
            </button>
          {:else if startOverHref}
            <button class="btn btn-tonal" onclick={() => play(item, { startOver: true })}>
              <Icon name="replay" size={20} />
              <span>Desde el inicio</span>
            </button>
          {/if}
          <FavoriteButton {item} />
        </div>
      {/snippet}
    </FichaHeader>
  {/snippet}

  {#if isLoading && !item.description && tabs.length === 0}
    <Panels kind="loading" compact />
  {:else if error && tabs.length === 0}
    <Panels kind="message" message={errorText(error)} onretry={load} />
  {:else if current === 'EPISODES'}
    {#if chaptersError && chapters.length === 0}
      <Panels kind="message" compact message={errorText(chaptersError)} onretry={() => loadChapters(0)} />
    {:else}
      <div class="episodes">
        {#each chapters as ep (ep.id)}
          {@const key = itemKey(ep)}
          {@const entry = watchHistory.byKey.get(key)}
          {@const isCurrent = key === itemKey(item)}
          {@const badge = isCurrent ? 'Este capítulo' : entry?.finished ? 'Visto' : null}
          <EpisodeRow
            item={ep}
            highlighted={isCurrent}
            progress={entry && !entry.finished ? entryProgress(entry) : ep.progress}
            {badge}
            onclick={() => (isCurrent ? play(item) : play(ep))}
          />
        {/each}
      </div>
      {#if isLoadingMoreChapters}
        <Panels kind="loading" compact />
      {:else if chaptersHasMore}
        <div class="more" bind:this={sentinel}><button class="btn btn-text" onclick={loadMoreChapters}>Cargar más</button></div>
      {/if}
    {/if}
  {:else if current === 'MORE_VIDEOS'}
    <div class="related-list">
      {#each videoSections as section (section.row.id)}
        <section>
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
      {#if extraDetails.rows.length}
        <dl class="facts-grid">
          {#each extraDetails.rows as row (row.label)}
            <div class="fact-item">
              <dt>{row.label}</dt>
              <dd>{row.value}</dd>
            </div>
          {/each}
        </dl>
      {/if}

      {#if extraDetails.tags.length}
        <div>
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
        <div>
          {#if tabs.length > 1 || extraDetails.rows.length > 0 || extraDetails.tags.length > 0}
            <h3 class="sub-heading">Reparto</h3>
          {/if}
          <div class="cast-grid">
            {#each castItems as person (person.id)}
              <button class="cast-card" onclick={() => openItem(person)}>
                <span class="avatar"><Artwork url={characterUrlOf(person.images)} ratio={1} /></span>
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
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
    width: 100%;
    max-width: 560px;
  }

  .big {
    flex: 1;
    min-height: 48px;
    font-size: 1rem;
  }

  @media (min-width: 900px) {
    .big {
      flex: 0 1 auto;
      min-width: 200px;
      padding: 0 28px 0 22px;
    }
  }

  .icon-btn.tonal {
    width: 48px;
    height: 48px;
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
