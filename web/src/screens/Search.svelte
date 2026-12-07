<script lang="ts">
  import { onDestroy, tick, untrack } from 'svelte';
  import EpisodeRow from '../components/EpisodeRow.svelte';
  import Icon from '../components/Icon.svelte';
  import ItemGrid from '../components/ItemGrid.svelte';
  import Panels from '../components/Panels.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import { parseDeepLink } from '../lib/domain/deepLink';
  import type { CatalogItem, RowLayout, SearchEntity } from '../lib/domain/models';
  import { openIncomingLink, openItem } from '../lib/ui/actions';
  import { nav } from '../lib/ui/nav.svelte';
  import { errorText } from '../lib/ui/text';

  /**
   * Buscador (SearchViewModel.kt + SearchScreen.kt): pestañas dinámicas de entidad
   * (`page/search`), resultados paginados y detección automática de enlaces pegados.
   */
  let { initialQuery = '', active }: { initialQuery?: string; active: boolean } = $props();

  const MIN_QUERY_LENGTH = 2;
  const DEBOUNCE_MS = 350;

  let query = $state(untrack(() => initialQuery));
  let entities = $state<SearchEntity[]>([]);
  let selectedEntity = $state<SearchEntity | null>(null);
  let entitiesError = $state<LoadError | null>(null);

  let items = $state<CatalogItem[]>([]);
  let page = $state(0);
  let totalPages = $state(0);
  let isSearching = $state(false);
  let isLoadingMore = $state(false);
  let searchError = $state<LoadError | null>(null);
  let attempt = $state(0);
  let input = $state<HTMLInputElement>();

  const trimmed = $derived(query.trim());
  const link = $derived(parseDeepLink(trimmed) ? trimmed : null);
  const isTextSearch = $derived(!link && trimmed.length >= MIN_QUERY_LENGTH);
  const hasMore = $derived(page + 1 < totalPages);

  let entitiesController: AbortController | null = null;
  let moreController: AbortController | null = null;

  async function loadEntities() {
    entitiesController?.abort();
    const ctrl = new AbortController();
    entitiesController = ctrl;
    entitiesError = null;
    try {
      const list = (await repository.loadSearchEntities({ signal: ctrl.signal })).value;
      if (ctrl.signal.aborted) return;
      entities = list;
      if (!selectedEntity && list[0]) selectedEntity = list[0];
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      entitiesError = toLoadError(e);
    }
  }

  function layoutForEntity(entity: SearchEntity | null): RowLayout {
    const type = entity?.entityType.toUpperCase() ?? '';
    if (type.includes('FORMAT')) return 'POSTER';
    if (type.includes('FACE') || type.includes('PODCAST')) return 'SQUARE';
    return 'LANDSCAPE';
  }

  const showAsRows = $derived.by(() => {
    const type = selectedEntity?.entityType.toUpperCase() ?? '';
    return type.includes('EPISODE') || type.includes('VIDEO');
  });

  // Búsqueda con espera, cancelando la anterior cuando cambia la consulta o la pestaña.
  $effect(() => {
    const q = trimmed;
    const entity = selectedEntity;
    void attempt;
    if (link || q.length < MIN_QUERY_LENGTH || !entity) {
      items = [];
      page = 0;
      totalPages = 0;
      isSearching = false;
      isLoadingMore = false;
      searchError = null;
      return;
    }
    const ctrl = new AbortController();
    items = [];
    page = 0;
    totalPages = 0;
    isSearching = true;
    isLoadingMore = false;
    searchError = null;
    const timer = setTimeout(async () => {
      try {
        const res = (await repository.search(entity.contentUrl, q, 0, 20, ctrl.signal)).value;
        if (!ctrl.signal.aborted) {
          items = res.items;
          page = res.page;
          totalPages = res.totalPages;
        }
      } catch (e) {
        if (isAbort(e) || ctrl.signal.aborted) return;
        searchError = toLoadError(e);
      } finally {
        if (!ctrl.signal.aborted) isSearching = false;
      }
    }, DEBOUNCE_MS);
    return () => {
      clearTimeout(timer);
      ctrl.abort();
    };
  });

  async function loadMore() {
    const entity = selectedEntity;
    if (!entity || !isTextSearch || !hasMore || isLoadingMore || isSearching) return;
    moreController?.abort();
    const ctrl = new AbortController();
    moreController = ctrl;
    isLoadingMore = true;
    const q = trimmed;
    try {
      const res = (await repository.search(entity.contentUrl, q, page + 1, 20, ctrl.signal)).value;
      if (ctrl.signal.aborted || trimmed !== q || selectedEntity !== entity) return;
      const seen = new Set(items.map((it) => it.id));
      items = [...items, ...res.items.filter((it) => !seen.has(it.id))];
      page = res.page;
      totalPages = res.totalPages;
    } catch {
      // El pie vuelve a ofrecer "Cargar más".
    } finally {
      if (!ctrl.signal.aborted) isLoadingMore = false;
    }
  }

  let sentinel = $state<HTMLElement>();
  $effect(() => {
    if (!sentinel || !hasMore || isLoadingMore || isSearching) return;
    const observer = new IntersectionObserver((e) => e.some((x) => x.isIntersecting) && loadMore(), {
      root: sentinel.closest('.screen'),
      rootMargin: '600px 0px',
    });
    observer.observe(sentinel);
    return () => observer.disconnect();
  });

  $effect(() => {
    const q = trimmed;
    if (!active) return;
    const timer = setTimeout(() => {
      const target = `#/buscar${q ? `?q=${encodeURIComponent(q)}` : ''}`;
      if (location.hash !== target) history.replaceState(history.state, '', target);
    }, 600);
    return () => clearTimeout(timer);
  });

  let handledReselect = nav.reselect.search;
  $effect(() => {
    const request = nav.reselect.search;
    if (request !== handledReselect) {
      handledReselect = request;
      input?.focus();
      input?.select();
    }
  });

  loadEntities();
  tick().then(() => {
    if (window.matchMedia('(pointer: fine)').matches) input?.focus();
  });
  onDestroy(() => {
    entitiesController?.abort();
    moreController?.abort();
  });
</script>

<div class="search-head">
  <h1 class="screen-title">Buscar</h1>
  <form class="field" role="search" onsubmit={(e) => { e.preventDefault(); input?.blur(); }}>
    <Icon name="search" />
    <input
      bind:this={input}
      bind:value={query}
      type="search"
      placeholder="Series, programas, capítulos o enlaces…"
      aria-label="Buscar en atresplayer"
      autocomplete="off"
      spellcheck="false"
      enterkeyhint="search"
    />
    {#if query}
      <button type="button" class="icon-btn" onclick={() => { query = ''; input?.focus(); }} aria-label="Borrar"><Icon name="close" /></button>
    {/if}
  </form>
  {#if entities.length > 1 && !link}
    <div class="chips entities" role="tablist" aria-label="Tipo de contenido">
      {#each entities as entity (entity.contentUrl)}
        <button
          class="chip"
          role="tab"
          aria-selected={selectedEntity?.contentUrl === entity.contentUrl}
          onclick={() => (selectedEntity = entity)}>{entity.title}</button
        >
      {/each}
    </div>
  {/if}
  {#if isSearching}<div class="bar-loading" role="progressbar" aria-label="Buscando"></div>{/if}
</div>

<div class="screen-body">
  {#if link}
    <div class="link-offer">
      <Icon name="link" />
      <span>Es un enlace de atresplayer.</span>
      <button class="btn btn-primary" onclick={() => openIncomingLink(link)}>Abrir enlace</button>
    </div>
  {:else if entitiesError && entities.length === 0}
    <Panels kind="message" message={errorText(entitiesError)} onretry={loadEntities} />
  {:else if !isTextSearch}
    <Panels kind="message" message="Escribe al menos dos letras para buscar en el catálogo, o pega un enlace de atresplayer." />
  {:else if searchError}
    <Panels kind="message" message={errorText(searchError)} onretry={() => attempt++} />
  {:else if !isSearching && items.length === 0}
    <Panels kind="message" message="No hay resultados" />
  {:else if items.length > 0}
    {#if showAsRows}
      <div class="videos">
        {#each items as item (item.id)}
          <EpisodeRow {item} onclick={() => openItem(item)} badge={item.formatTitle} />
        {/each}
      </div>
    {:else}
      <ItemGrid {items} layout={layoutForEntity(selectedEntity)} onopen={openItem} />
    {/if}
    {#if isLoadingMore}
      <Panels kind="loading" compact />
    {:else if hasMore}
      <div class="more" bind:this={sentinel}><button class="btn btn-text" onclick={loadMore}>Cargar más</button></div>
    {/if}
  {/if}
</div>

<style>
  .search-head {
    position: sticky;
    top: 0;
    z-index: 10;
    background: rgb(9 10 15 / 0.97);
    padding-bottom: 10px;
  }

  .field {
    display: flex;
    align-items: center;
    gap: 10px;
    margin: 4px var(--gutter) 0;
    max-width: 760px;
    height: 54px;
    padding: 0 6px 0 16px;
    border-radius: 28px;
    background: var(--surface-2);
    color: var(--muted);
    border: 1px solid transparent;
    transition: border-color 0.15s;
  }

  .field:focus-within {
    border-color: var(--accent);
  }

  input {
    flex: 1;
    min-width: 0;
    height: 100%;
    border: 0;
    outline: none;
    background: none;
    color: var(--text);
    font: inherit;
    font-size: 1.05rem;
  }

  input::-webkit-search-cancel-button {
    display: none;
  }

  .entities {
    margin-top: 10px;
  }

  .bar-loading {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    height: 3px;
    background: linear-gradient(90deg, transparent, var(--accent), transparent);
    background-size: 40% 100%;
    background-repeat: no-repeat;
    animation: slide 1.1s ease-in-out infinite;
  }

  @keyframes slide {
    from {
      background-position: -40% 0;
    }
    to {
      background-position: 140% 0;
    }
  }

  .videos {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 460px), 1fr));
    gap: 4px 16px;
    padding: 8px calc(var(--gutter) - 8px) 16px;
  }

  .more {
    display: flex;
    justify-content: center;
    padding: 12px;
  }

  .link-offer {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 12px;
    margin: 16px var(--gutter);
    padding: 16px;
    border-radius: var(--radius-lg);
    background: var(--surface-2);
    color: var(--muted);
  }

  .link-offer span {
    flex: 1;
  }
</style>
