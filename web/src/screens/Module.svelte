<script lang="ts">
  import { onDestroy } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import ItemGrid from '../components/ItemGrid.svelte';
  import Panels from '../components/Panels.svelte';
  import TopBar from '../components/TopBar.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import { isLiveRow, type CatalogItem, type Channel, type HomeRow, type RowLayout, type RowSize } from '../lib/domain/models';
  import { openItem } from '../lib/ui/actions';
  import { messages } from '../lib/ui/messages.svelte';
  import { errorText } from '../lib/ui/text';

  /** Rejilla paginada completa de una fila ("Ver todo"). */
  let {
    url,
    layout,
    size,
    rowType,
    title: initialTitle,
    active,
  }: { url: string; layout: RowLayout; size: RowSize; rowType: string; title: string; active: boolean } = $props();

  let title = $state('');
  $effect.pre(() => {
    if (!title && initialTitle) title = initialTitle;
  });
  let items = $state<CatalogItem[]>([]);
  let channels = $state<Record<string, Channel>>({});
  let page = $state(0);
  let totalPages = $state(1);
  let isLoading = $state(true);
  let isLoadingMore = $state(false);
  let isStale = $state(false);
  let failure = $state<LoadError | null>(null);
  let controller: AbortController | null = null;

  const hasMore = $derived(page + 1 < totalPages);
  const liveRow = $derived(isLiveRow({ type: rowType } as HomeRow));

  async function loadFirst(forceRefresh: boolean) {
    controller?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    const hasItems = items.length > 0;
    isLoading = !hasItems;
    failure = null;
    try {
      const result = await repository.loadModulePage(url, 0, { forceRefresh, signal: ctrl.signal });
      if (ctrl.signal.aborted) return;
      items = result.value.items;
      page = result.value.page;
      totalPages = Math.max(1, result.value.totalPages);
      isStale = result.isStale;
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      if (hasItems) messages.show(errorText(toLoadError(e)));
      else failure = toLoadError(e);
    } finally {
      if (!ctrl.signal.aborted) isLoading = false;
    }
    repository.loadChannels({ signal: ctrl.signal }).then((r) => {
      if (!ctrl.signal.aborted) channels = r.value;
    }, () => {});
  }

  async function loadMore() {
    if (!hasMore || isLoadingMore || isLoading) return;
    const ctrl = new AbortController();
    controller = ctrl;
    isLoadingMore = true;
    try {
      const result = await repository.loadModulePage(url, page + 1, { signal: ctrl.signal });
      if (ctrl.signal.aborted) return;
      const seen = new Set(items.map((it) => it.id));
      items = [...items, ...result.value.items.filter((it) => !seen.has(it.id))];
      page = result.value.page;
      totalPages = Math.max(totalPages, result.value.totalPages);
      isStale = isStale || result.isStale;
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      messages.show(errorText(toLoadError(e)));
    } finally {
      if (!ctrl.signal.aborted) isLoadingMore = false;
    }
  }

  let sentinel = $state<HTMLElement>();
  $effect(() => {
    if (!sentinel || !hasMore || isLoadingMore || isLoading) return;
    const observer = new IntersectionObserver((e) => e.some((x) => x.isIntersecting) && loadMore(), {
      root: sentinel.closest('.screen'),
      rootMargin: '600px 0px',
    });
    observer.observe(sentinel);
    return () => observer.disconnect();
  });

  loadFirst(false);
  onDestroy(() => controller?.abort());

  $effect(() => {
    if (!active || !liveRow) return;
    const timer = setInterval(() => document.visibilityState === 'visible' && loadFirst(true), 60_000);
    return () => clearInterval(timer);
  });
</script>

<TopBar title={title || 'Catálogo'}>
  {#snippet actions()}
    <button class="icon-btn" onclick={() => loadFirst(true)} aria-label="Actualizar"><Icon name="replay" /></button>
  {/snippet}
</TopBar>

<div class="screen-body">
  {#if isStale}<p class="stale-banner">Mostrando la última copia disponible</p>{/if}
  {#if isLoading}
    <Panels kind="loading" />
  {:else if items.length === 0}
    <Panels kind="message" message={failure ? errorText(failure) : 'Este módulo no tiene contenidos ahora mismo'} onretry={() => loadFirst(true)} />
  {:else}
    <ItemGrid {items} {layout} {size} {channels} onopen={openItem} />
    {#if isLoadingMore}
      <Panels kind="loading" compact />
    {:else if hasMore}
      <div class="more" bind:this={sentinel}><button class="btn btn-text" onclick={loadMore}>Cargar más</button></div>
    {/if}
  {/if}
</div>

<style>
  .more {
    display: flex;
    justify-content: center;
    padding: 12px;
  }
</style>
