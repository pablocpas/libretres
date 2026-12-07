<script lang="ts">
  import { onDestroy } from 'svelte';
  import Artwork from '../components/Artwork.svelte';
  import CardParts from '../components/CardParts.svelte';
  import Icon from '../components/Icon.svelte';
  import Panels from '../components/Panels.svelte';
  import SettingsButton from '../components/SettingsButton.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import {
    imageFor,
    isOnAirAt,
    liveFormatTitle,
    liveProgressAt,
    type CatalogItem,
    type Channel,
  } from '../lib/domain/models';
  import { openProgramming, play } from '../lib/ui/actions';
  import { clock, messages } from '../lib/ui/messages.svelte';
  import { nav } from '../lib/ui/nav.svelte';
  import { preloadPlayer } from '../lib/ui/playerPreload';
  import { errorText, timeRangeLabel } from '../lib/ui/text';

  /** Directos (LiveViewModel.kt + LiveScreen.kt): emisiones en curso con acceso a su parrilla. */
  let { active, scroller }: { active: boolean; scroller: HTMLElement | undefined } = $props();

  preloadPlayer();

  let items = $state<CatalogItem[]>([]);
  let channels = $state<Record<string, Channel>>({});
  let isLoading = $state(true);
  let isStale = $state(false);
  let error = $state<LoadError | null>(null);
  let lastLoadedAt = 0;
  let controller: AbortController | null = null;

  async function load(forceRefresh: boolean) {
    controller?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    const hasItems = items.length > 0;
    isLoading = !hasItems;
    error = null;
    try {
      const module = await repository.loadLiveRow({ forceRefresh, signal: ctrl.signal });
      if (ctrl.signal.aborted) return;
      const seen = new Set<string>();
      items = module.value.items.filter((it) => !seen.has(it.id) && Boolean(seen.add(it.id)));
      isStale = module.isStale;
      lastLoadedAt = Date.now();
      isLoading = false;
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      isLoading = false;
      if (hasItems) messages.show(errorText(toLoadError(e)));
      else error = toLoadError(e);
      return;
    }
    repository.loadChannels({ signal: ctrl.signal }).then((r) => {
      if (!ctrl.signal.aborted) channels = r.value;
    }, () => {});
  }

  load(false);
  onDestroy(() => controller?.abort());

  $effect(() => {
    if (!active) return;
    if (lastLoadedAt && Date.now() - lastLoadedAt > 60_000 && !isLoading) load(true);
    const timer = setInterval(() => document.visibilityState === 'visible' && load(true), 60_000);
    return () => clearInterval(timer);
  });

  let handledReselect = nav.reselect.live;
  $effect(() => {
    const request = nav.reselect.live;
    if (request !== handledReselect) {
      handledReselect = request;
      scroller?.scrollTo({ top: 0, behavior: 'smooth' });
    }
  });
</script>

<div class="title-row">
  <h1 class="screen-title">Directos</h1>
  <div class="title-actions">
    <button class="icon-btn" onclick={() => load(true)} aria-label="Actualizar"><Icon name="replay" /></button>
    <SettingsButton />
  </div>
</div>

<div class="screen-body">
  {#if isStale}<p class="stale-banner">Mostrando la última copia disponible</p>{/if}
  {#if isLoading}
    <Panels kind="loading" />
  {:else if items.length === 0}
    <Panels kind="message" message={error ? errorText(error) : 'No hay emisiones en directo ahora mismo'} onretry={() => load(true)} />
  {:else}
    <div class="grid landscape">
      {#each items as item (item.id)}
        {@const ch = item.channelId ? channels[item.channelId] ?? null : null}
        {@const logo = ch?.whiteLogoUrl ?? ch?.logoUrl ?? item.channelLogoUrl}
        {@const prog = item.live && isOnAirAt(item.live, clock.now) ? liveProgressAt(item.live, clock.now) : null}
        {@const mainTitle = liveFormatTitle(item) ?? item.title}
        {@const epSub = item.episodeTitle ?? item.subtitle}
        {@const channelId = item.channelId ?? item.resourceId}
        {@const channelName = ch?.title ?? item.channelTitle ?? mainTitle}
        <article class="live-card">
          <button class="media" onclick={() => play(item)} aria-label="Ver en directo: {mainTitle}">
            <Artwork url={imageFor(item, 'LANDSCAPE')} ratio={16 / 9}>
              {#if logo}
                <CardParts part="logo" src={logo} />
              {:else}
                <CardParts part="liveBadge" />
              {/if}
              {#if prog != null}<CardParts part="progress" value={prog} />{/if}
              <span class="play-overlay"><Icon name="play" size={34} /></span>
            </Artwork>
          </button>
          <div class="meta-row">
            <button class="info" onclick={() => play(item)} tabindex="-1">
              <span class="status">
                <CardParts part="liveDot" />
                {#if item.live?.startsAtMillis && item.live?.endsAtMillis}
                  <span class="hours">{timeRangeLabel(item.live.startsAtMillis, item.live.endsAtMillis)}</span>
                {/if}
              </span>
              <span class="title">{mainTitle}</span>
              {#if epSub}<span class="sub">{epSub}</span>{/if}
              {#if item.live?.nextTitle}<span class="next">A continuación: {item.live.nextTitle}</span>{/if}
            </button>
            {#if channelId}
              <button
                class="icon-btn epg-btn"
                onclick={() => openProgramming(channelId, channelName)}
                aria-label="Parrilla de {channelName}"
                title="Parrilla"
              >
                <Icon name="calendar" size={20} />
              </button>
            {/if}
          </div>
        </article>
      {/each}
    </div>
  {/if}
</div>

<style>
  .title-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-right: calc(var(--gutter) - 4px);
  }

  .title-actions {
    display: flex;
    align-items: center;
    gap: 2px;
    margin-top: 12px;
  }

  .live-card {
    display: flex;
    flex-direction: column;
  }

  .media {
    display: block;
    width: 100%;
    border-radius: var(--radius);
  }

  .media :global(.artwork) {
    transition: transform 0.2s ease, box-shadow 0.2s ease;
  }

  @media (hover: hover) {
    .media:hover :global(.artwork) {
      transform: translateY(-2px);
      box-shadow: 0 0 0 2px rgb(255 255 255 / 0.85), 0 10px 24px rgb(0 0 0 / 0.45);
    }
  }

  .play-overlay {
    position: absolute;
    inset: 0;
    display: grid;
    place-items: center;
    color: white;
    background: rgb(0 0 0 / 0.3);
    opacity: 0;
    transition: opacity 0.15s;
  }

  .media:hover .play-overlay,
  .media:focus-visible .play-overlay {
    opacity: 1;
  }

  .meta-row {
    display: flex;
    align-items: flex-start;
    gap: 4px;
    padding-top: 8px;
  }

  .info {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
    text-align: left;
  }

  .status {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  .hours {
    font-size: 0.78rem;
    color: var(--muted);
    font-variant-numeric: tabular-nums;
  }

  .title {
    font-size: 0.95rem;
    font-weight: 600;
    line-height: 1.3;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  .sub,
  .next {
    font-size: 0.8rem;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .next {
    color: var(--faint);
  }

  .epg-btn {
    width: 38px;
    height: 38px;
    color: var(--muted);
  }

  .epg-btn:hover {
    color: var(--text);
  }
</style>
