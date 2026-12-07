<script lang="ts">
  import { onDestroy } from 'svelte';
  import Carousel from '../components/Carousel.svelte';
  import ContinueWatching from '../components/ContinueWatching.svelte';
  import HeroCarousel from '../components/HeroCarousel.svelte';
  import Icon from '../components/Icon.svelte';
  import ItemCard from '../components/ItemCard.svelte';
  import ItemGrid from '../components/ItemGrid.svelte';
  import Panels from '../components/Panels.svelte';
  import SettingsButton from '../components/SettingsButton.svelte';
  import TopBar from '../components/TopBar.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import { watchHistory } from '../lib/data/watchHistory.svelte';
  import {
    SEE_ALL_MIN_ITEMS,
    isFlatCandidate,
    isLiveRow,
    isRenderableRow,
    type CatalogItem,
    type Channel,
    type HomeRow,
    type RowLayout,
  } from '../lib/domain/models';
  import { openItem, openRow, play, removeFromHistory } from '../lib/ui/actions';
  import { whenIdle } from '../lib/ui/idle';
  import { nav } from '../lib/ui/nav.svelte';
  import { nearViewport } from '../lib/ui/nearViewport';
  import { errorText } from '../lib/ui/text';

  /**
   * Portada principal o temática (canal, categoría, género, últimos 7 días).
   * Primero copia local de IndexedDB para pintar al instante; las filas se cargan
   * por separado según se acercan a la pantalla y el resto en segundo plano.
   * Si una página temática trae una sola fila de contenido, se promueve a rejilla.
   */
  let {
    url,
    title = '',
    isRoot = false,
    active,
    scroller,
  }: { url: string; title?: string; isRoot?: boolean; active: boolean; scroller: HTMLElement | undefined } = $props();

  type SectionState =
    | { type: 'loading' }
    | { type: 'loaded'; items: CatalogItem[]; isStale: boolean }
    | { type: 'failed'; error: LoadError };

  interface Section {
    row: HomeRow;
    state: SectionState;
    title: string;
  }

  let feedTitle = $state('');
  let sections = $state<Section[]>([]);
  let channels = $state<Record<string, Channel>>({});
  let isLoading = $state(true);
  let isFeedStale = $state(false);
  let error = $state<LoadError | null>(null);
  let lastLoadedAt = 0;

  const isStale = $derived(isFeedStale || sections.some((s) => s.state.type === 'loaded' && s.state.isStale));
  const heroFirst = $derived(sections[0]?.row.layout === 'HERO' && sections[0]?.state.type !== 'failed');
  const resumable = $derived(isRoot ? watchHistory.resumable : []);
  /** Una página secundaria con una sola fila de contenido se pinta directamente en rejilla. */
  const flatSingle = $derived(!isRoot && sections.length === 1 && isFlatCandidate(sections[0].row));

  let controller: AbortController | null = null;
  const MAX_PARALLEL = 6;
  let running = 0;
  const queue: (() => void)[] = [];

  function withPermit<T>(task: () => Promise<T>): Promise<T> {
    return new Promise((resolve, reject) => {
      const start = () => {
        running++;
        task().then(resolve, reject).finally(() => {
          running--;
          queue.shift()?.();
        });
      };
      if (running < MAX_PARALLEL) start();
      else queue.push(start);
    });
  }

  const activated = new Set<string>();

  function activate(row: HomeRow) {
    if (!row.contentUrl || activated.has(row.contentUrl)) return;
    activated.add(row.contentUrl);
    if (controller && !controller.signal.aborted) void loadSection(row, false, controller.signal);
  }

  let backgroundRun = 0;
  let lastScrollAt = 0;
  function loadRestInBackground(signal: AbortSignal, first: Promise<unknown>[]) {
    const run = ++backgroundRun;
    const next = () => {
      if (signal.aborted || run !== backgroundRun) return;
      if (performance.now() - lastScrollAt < 400) {
        setTimeout(() => whenIdle(next), 400);
        return;
      }
      const row = sections.map((s) => s.row).find((r) => r.contentUrl && !activated.has(r.contentUrl));
      if (!row?.contentUrl) return;
      activated.add(row.contentUrl);
      void loadSection(row, false, signal).finally(() => whenIdle(next));
    };
    const pageLoaded = new Promise<void>((resolve) =>
      document.readyState === 'complete' ? resolve() : window.addEventListener('load', () => resolve(), { once: true }),
    );
    void Promise.allSettled([...first, pageLoaded]).then(() => setTimeout(() => whenIdle(next, 4000), 1000));
  }

  const isActivated = (row: HomeRow) => !!row.contentUrl && activated.has(row.contentUrl);
  const initialSection = (row: HomeRow): Section => ({ row, state: { type: 'loading' }, title: row.title });

  function updateSection(rowId: number, state: SectionState, moduleTitle?: string) {
    sections = sections.map((s) => (s.row.id === rowId ? { ...s, state, title: moduleTitle?.trim() || s.title } : s));
  }

  async function loadSection(row: HomeRow, forceRefresh: boolean, signal: AbortSignal) {
    if (!row.contentUrl) return;
    let state: SectionState;
    let moduleTitle: string | undefined;
    if (!forceRefresh && sections.find((s) => s.row.id === row.id)?.state.type === 'loading') {
      try {
        const cached = await repository.loadModule(row.contentUrl, row.title, { cachedOnly: true, signal });
        if (signal.aborted) return;
        sections = sections.map((s) =>
          s.row.id === row.id && s.state.type === 'loading'
            ? { ...s, state: { type: 'loaded', items: cached.value.items, isStale: false }, title: cached.value.title.trim() || s.title }
            : s,
        );
      } catch {
        // Sin copia local: la red la traerá.
      }
    }
    try {
      const module = await withPermit(() => repository.loadModule(row.contentUrl!, row.title, { forceRefresh, signal }));
      moduleTitle = module.value.title;
      state = { type: 'loaded', items: module.value.items, isStale: module.isStale };
    } catch (e) {
      if (isAbort(e) || signal.aborted) return;
      state = { type: 'failed', error: toLoadError(e) };
    }
    if (signal.aborted) return;
    if (state.type === 'loaded' && state.items.length === 0) sections = sections.filter((s) => s.row.id !== row.id);
    else updateSection(row.id, state, moduleTitle);
  }

  async function load(forceRefresh: boolean) {
    controller?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    const signal = ctrl.signal;
    const network = repository.loadPortada(url, { forceRefresh, signal });
    network.catch(() => {});

    repository.loadChannels({ signal }).then((r) => {
      if (!signal.aborted) channels = r.value;
    }, () => {});

    if (sections.length === 0) {
      try {
        const cached = await repository.loadPortada(url, { cachedOnly: true, signal });
        feedTitle = cached.value.title.trim();
        sections = cached.value.rows.filter(isRenderableRow).map(initialSection);
        isLoading = false;
      } catch {
        // Sin copia local.
      }
    }
    if (signal.aborted) return;

    const hadSections = sections.length > 0;
    isLoading = !hadSections;
    error = null;
    let feed;
    try {
      feed = await network;
    } catch (e) {
      if (isAbort(e) || signal.aborted) return;
      isLoading = false;
      isFeedStale = hadSections;
      error = hadSections ? null : toLoadError(e);
      const first = sections.filter((s) => s.state.type === 'loading' && isActivated(s.row)).map((s) => loadSection(s.row, false, signal));
      loadRestInBackground(signal, first);
      return;
    }
    if (signal.aborted) return;
    const rows = feed.value.rows.filter(isRenderableRow);
    lastLoadedAt = Date.now();
    const previous = new Map(sections.map((s) => [s.row.contentUrl, s]));
    feedTitle = feed.value.title.trim();
    sections = rows.map((row) => {
      const old = previous.get(row.contentUrl);
      return old ? { ...old, row } : initialSection(row);
    });
    isLoading = false;
    isFeedStale = feed.isStale;
    // Si es una página plana de una sola fila, se activa de inmediato.
    if (!isRoot && rows.length === 1 && rows[0].contentUrl) activated.add(rows[0].contentUrl);
    const first = rows.filter(isActivated).map((row) => loadSection(row, forceRefresh, signal));
    loadRestInBackground(signal, first);
  }

  function retrySection(row: HomeRow) {
    if (!controller) return;
    updateSection(row.id, { type: 'loading' });
    void loadSection(row, true, controller.signal);
  }

  function refreshLiveSections() {
    if (!controller) return;
    for (const s of sections) if (isLiveRow(s.row) && s.state.type !== 'loading') void loadSection(s.row, true, controller.signal);
  }

  load(false);
  onDestroy(() => controller?.abort());

  $effect(() => {
    if (!active) return;
    if (lastLoadedAt && Date.now() - lastLoadedAt > 120_000 && !isLoading) load(false);
    const onVisible = () => {
      if (document.visibilityState === 'visible' && Date.now() - lastLoadedAt > 120_000 && !isLoading) load(false);
    };
    document.addEventListener('visibilitychange', onVisible);
    const timer = setInterval(() => document.visibilityState === 'visible' && refreshLiveSections(), 60_000);
    return () => {
      document.removeEventListener('visibilitychange', onVisible);
      clearInterval(timer);
    };
  });

  let handledReselect = nav.reselect.home;
  $effect(() => {
    const request = nav.reselect.home;
    if (isRoot && request !== handledReselect) {
      handledReselect = request;
      scroller?.scrollTo({ top: 0, behavior: 'smooth' });
    }
  });

  let scrolled = $state(false);
  $effect(() => {
    if (!scroller) return;
    const el = scroller;
    const onScroll = () => {
      lastScrollAt = performance.now();
      if (isRoot) scrolled = el.scrollTop > 120;
    };
    el.addEventListener('scroll', onScroll, { passive: true });
    return () => el.removeEventListener('scroll', onScroll);
  });

  const cardClass = (layout: RowLayout) =>
    layout === 'POSTER' ? 'poster' : layout === 'SQUARE' ? 'square' : layout === 'MOSAIC' ? 'mosaic' : 'landscape';
  const shownTitle = $derived(title.trim() || feedTitle || 'LibreTres');
  const resumeItem = (item: CatalogItem) => play(item);
</script>

{#if !isRoot}
  <TopBar title={shownTitle}>
    {#snippet actions()}
      <button class="icon-btn" onclick={() => load(true)} aria-label="Actualizar"><Icon name="replay" /></button>
    {/snippet}
  </TopBar>
{:else}
  <header class="brandbar" class:hidden={scrolled && sections.length > 0}>
    <span class="brand">LibreTres</span>
    <SettingsButton veil />
  </header>
{/if}

<div class="screen-body portada" class:root={isRoot} class:no-hero={!heroFirst}>
  {#if isLoading}
    <div class="loading-hero skeleton" class:full={isRoot}></div>
    {#each [0, 1] as i (i)}
      <div class="placeholder-row">
        <div class="skeleton bar"></div>
        <div class="cards">{#each [0, 1, 2, 3, 4] as j (j)}<div class="skeleton card"></div>{/each}</div>
      </div>
    {/each}
  {:else if sections.length === 0}
    <Panels kind="message" message={error ? errorText(error) : 'Esta página no tiene contenidos públicos ahora mismo'} onretry={() => load(true)} />
  {:else if flatSingle}
    {@const section = sections[0]}
    {#if isStale}<p class="stale-banner">Mostrando la última copia disponible</p>{/if}
    {#if section.state.type === 'loading'}
      <Panels kind="loading" />
    {:else if section.state.type === 'failed'}
      <Panels kind="message" message={errorText(section.state.error)} onretry={() => retrySection(section.row)} />
    {:else}
      <ItemGrid items={section.state.items} layout={section.row.layout} size={section.row.size} {channels} onopen={openItem} />
    {/if}
  {:else}
    {#if isStale}<p class="stale-banner">Mostrando la última copia disponible</p>{/if}
    {#if resumable.length && !heroFirst}
      <ContinueWatching entries={resumable} onresume={resumeItem} ondetails={openItem} onremove={removeFromHistory} />
    {/if}
    {#each sections as section, index (section.row.id)}
      {@const layout = section.row.layout}
      {@const state = section.state}
      <section
        class="section"
        class:hero-section={layout === 'HERO'}
        use:nearViewport={{ root: scroller, key: section.row.contentUrl, onnear: () => activate(section.row) }}
      >
        {#if layout !== 'HERO' && !section.row.hideTitle && section.title.trim()}
          <div class="section-head">
            {#if state.type === 'loaded' && state.items.length >= SEE_ALL_MIN_ITEMS}
              <button class="head-link" onclick={() => openRow(section.row, section.title)}>
                <h2 class="section-title">{section.title}</h2>
                <Icon name="chevronRight" />
              </button>
            {:else}
              <h2 class="section-title">{section.title}</h2>
            {/if}
          </div>
          {#if section.row.subtitle?.trim()}
            <p class="section-subtitle">{section.row.subtitle}</p>
          {/if}
        {/if}

        {#if state.type === 'loading'}
          {#if layout === 'HERO'}
            <div class="loading-hero skeleton" class:full={isRoot && index === 0}></div>
          {:else}
            <div class="cards {cardClass(layout)}">{#each [0, 1, 2, 3, 4, 5] as j (j)}<div class="skeleton card"></div>{/each}</div>
          {/if}
        {:else if state.type === 'failed'}
          <div class="failed">
            <span>{errorText(state.error)}</span>
            <button class="btn btn-text" onclick={() => retrySection(section.row)}>Reintentar</button>
          </div>
        {:else if layout === 'HERO'}
          <HeroCarousel items={state.items} onopen={openItem} fullBleed={isRoot && index === 0} />
        {:else}
          <Carousel label={section.title}>
            {#each state.items as item, i (item.id + ':' + i)}
              <div class="w-{cardClass(layout)}">
                <ItemCard
                  {item}
                  {layout}
                  size={section.row.size}
                  rank={layout === 'RANKED' ? i + 1 : null}
                  channel={item.channelId ? channels[item.channelId] ?? null : null}
                  onclick={() => openItem(item)}
                />
              </div>
            {/each}
          </Carousel>
        {/if}
      </section>
      {#if index === 0 && heroFirst && resumable.length}
        <ContinueWatching entries={resumable} onresume={resumeItem} ondetails={openItem} onremove={removeFromHistory} />
      {/if}
    {/each}
  {/if}
</div>

<style>
  .portada {
    display: flex;
    flex-direction: column;
    gap: var(--section-gap);
    padding-top: 8px;
  }

  .portada.root {
    padding-top: 0;
  }

  .portada.root.no-hero {
    padding-top: 64px;
  }

  .section-head {
    padding: 0 var(--gutter) 8px;
    display: flex;
    align-items: center;
  }

  .section-subtitle {
    padding: 0 var(--gutter) 8px;
    margin-top: -6px;
    color: var(--muted);
    font-size: 0.88rem;
  }

  .head-link {
    min-height: 40px;
    display: inline-flex;
    align-items: center;
    gap: 2px;
    border-radius: 6px;
  }

  .head-link :global(svg) {
    transition: transform 0.15s;
    color: var(--muted);
  }

  .head-link:hover :global(svg) {
    transform: translateX(3px);
    color: var(--text);
  }

  .w-landscape {
    width: var(--landscape-w);
  }

  .w-mosaic {
    width: var(--mosaic-w);
  }

  .w-poster {
    width: var(--poster-w);
  }

  .w-square {
    width: var(--square-w);
  }

  .failed {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 0 var(--gutter);
    color: var(--muted);
    font-size: 0.92rem;
  }

  .loading-hero {
    margin: 0 var(--gutter);
    height: min(56.25vw, 74vh);
    border-radius: var(--radius-lg);
  }

  .loading-hero.full {
    margin: 0;
    border-radius: 0;
  }

  .placeholder-row .bar {
    width: 180px;
    height: 20px;
    border-radius: 6px;
    margin: 0 var(--gutter) 12px;
  }

  .cards {
    display: flex;
    gap: var(--row-gap);
    padding: 4px var(--gutter);
    overflow: hidden;
  }

  .cards .card {
    flex: none;
    width: var(--landscape-w);
    aspect-ratio: 16 / 9;
    border-radius: var(--radius);
  }

  .cards.mosaic .card {
    width: var(--mosaic-w);
  }

  .cards.poster .card {
    width: var(--poster-w);
    aspect-ratio: 9 / 16;
  }

  .cards.square .card {
    width: var(--square-w);
    aspect-ratio: 1;
  }

  .brandbar {
    position: sticky;
    top: 0;
    margin-bottom: -64px;
    z-index: 10;
    display: flex;
    align-items: center;
    justify-content: space-between;
    height: 64px;
    padding: 0 calc(var(--gutter) - 4px) 0 var(--gutter);
    background: linear-gradient(to bottom, rgb(0 0 0 / 0.65), transparent);
    pointer-events: none;
    transition: opacity 0.25s;
  }

  .brandbar :global(.settings-btn) {
    pointer-events: auto;
  }

  .brandbar.hidden {
    opacity: 0;
  }

  .brandbar.hidden :global(.settings-btn) {
    pointer-events: none;
  }

  .brand {
    font-size: 1.35rem;
    font-weight: 800;
    color: white;
    letter-spacing: -0.01em;
  }

  @media (min-width: 840px) {
    .brandbar {
      display: none;
    }

    .portada.root.no-hero {
      padding-top: 24px;
    }
  }
</style>
