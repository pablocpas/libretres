<script lang="ts">
  import { onDestroy } from 'svelte';
  import Panels from '../components/Panels.svelte';
  import SettingsButton from '../components/SettingsButton.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import type { Channel, ExploreSection } from '../lib/domain/models';
  import { openExploreEntry } from '../lib/ui/actions';
  import { nav } from '../lib/ui/nav.svelte';
  import { errorText } from '../lib/ui/text';

  /** Explorar (ExploreViewModel.kt + ExploreScreen.kt): Canales, Categorías y Últimos 7 días. */
  let { active, scroller }: { active: boolean; scroller: HTMLElement | undefined } = $props();

  let sections = $state<ExploreSection[]>([]);
  let channels = $state<Record<string, Channel>>({});
  let isLoading = $state(true);
  let error = $state<LoadError | null>(null);
  let controller: AbortController | null = null;

  async function load(forceRefresh = false) {
    controller?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    isLoading = sections.length === 0;
    error = null;
    try {
      const [exploreRes, channelsRes] = await Promise.all([
        repository.loadExplore({ forceRefresh, signal: ctrl.signal }),
        repository.loadChannels({ forceRefresh, signal: ctrl.signal }).catch(() => ({ value: {} as Record<string, Channel>, isStale: false })),
      ]);
      if (ctrl.signal.aborted) return;
      sections = exploreRes.value;
      channels = channelsRes.value;
      isLoading = false;
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      isLoading = false;
      error = toLoadError(e);
    }
  }

  load();
  onDestroy(() => controller?.abort());

  let handledReselect = nav.reselect.explore;
  $effect(() => {
    void active;
    const request = nav.reselect.explore;
    if (request !== handledReselect) {
      handledReselect = request;
      scroller?.scrollTo({ top: 0, behavior: 'smooth' });
    }
  });

  function safeHex(color: string | null | undefined): string | null {
    if (!color) return null;
    const clean = color.trim();
    return /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.test(clean) ? clean : null;
  }
</script>

<div class="title-row">
  <h1 class="screen-title">Explorar</h1>
  <SettingsButton />
</div>

<div class="screen-body">
  {#if isLoading}
    <Panels kind="loading" />
  {:else if sections.length === 0 && error}
    <Panels kind="message" message={errorText(error)} onretry={() => load(true)} />
  {:else}
    {#each sections as section (section.kind)}
      <section class="explore-section">
        <h2 class="section-title">{section.title}</h2>
        {#if section.kind === 'CHANNELS'}
          <div class="channels-grid">
            {#each section.entries as entry (entry.id + ':' + entry.contentUrl)}
              {@const ch = channels[entry.id]}
              {@const bg = safeHex(ch?.color)}
              {@const logo = ch?.whiteLogoUrl ?? ch?.logoUrl}
              <button
                class="channel-tile"
                style:--ch-bg={bg ?? 'var(--surface-2)'}
                onclick={() => openExploreEntry(entry)}
                aria-label={entry.title}
              >
                {#if logo}
                  <img src={logo} alt={entry.title} loading="lazy" decoding="async" />
                {:else}
                  <span class="channel-name">{entry.title}</span>
                {/if}
              </button>
            {/each}
          </div>
        {:else if section.kind === 'CATEGORIES'}
          <div class="categories-grid">
            {#each section.entries as entry (entry.id + ':' + entry.contentUrl)}
              <button class="category-tile" onclick={() => openExploreEntry(entry)}>
                <span>{entry.title}</span>
              </button>
            {/each}
          </div>
        {:else}
          <div class="u7d-chips">
            {#each section.entries as entry (entry.id + ':' + entry.contentUrl)}
              <button class="chip" onclick={() => openExploreEntry(entry)}>{entry.title}</button>
            {/each}
          </div>
        {/if}
      </section>
    {/each}
  {/if}
</div>

<style>
  .title-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-right: calc(var(--gutter) - 4px);
  }

  .title-row :global(.settings-btn) {
    margin-top: 12px;
  }

  .explore-section {
    padding-top: 12px;
  }

  .explore-section h2 {
    padding: 8px var(--gutter) 12px;
  }

  .channels-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
    gap: 12px;
    padding: 0 var(--gutter) 12px;
  }

  @media (min-width: 900px) {
    .channels-grid {
      grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
    }
  }

  .channel-tile {
    display: grid;
    place-items: center;
    aspect-ratio: 16 / 9;
    padding: 16px;
    border-radius: var(--radius);
    background: linear-gradient(135deg, var(--ch-bg), rgb(9 10 15 / 0.85));
    border: 1px solid rgb(255 255 255 / 0.08);
    transition: transform 0.2s ease, box-shadow 0.2s ease;
  }

  @media (hover: hover) {
    .channel-tile:hover {
      transform: translateY(-2px);
      box-shadow: 0 0 0 2px rgb(255 255 255 / 0.85), 0 10px 24px rgb(0 0 0 / 0.45);
    }
  }

  .channel-tile img {
    max-width: 78%;
    max-height: 46px;
    object-fit: contain;
    filter: drop-shadow(0 2px 6px rgb(0 0 0 / 0.35));
  }

  .channel-name {
    font-weight: 700;
    font-size: 0.95rem;
    text-align: center;
    color: white;
  }

  .categories-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 10px;
    padding: 0 var(--gutter) 12px;
  }

  @media (min-width: 900px) {
    .categories-grid {
      grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
    }
  }

  .category-tile {
    display: flex;
    align-items: center;
    justify-content: flex-start;
    min-height: 56px;
    padding: 12px 16px;
    border-radius: var(--radius);
    background: var(--surface-2);
    border: 1px solid var(--outline);
    font-weight: 600;
    font-size: 0.94rem;
    text-align: left;
    transition: background-color 0.15s, border-color 0.15s;
  }

  .category-tile:hover {
    background: var(--surface-3);
    border-color: var(--accent);
  }

  .u7d-chips {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    padding: 0 var(--gutter) 16px;
  }
</style>
