<script lang="ts">
  import { onDestroy } from 'svelte';
  import Artwork from '../components/Artwork.svelte';
  import CardParts from '../components/CardParts.svelte';
  import Panels from '../components/Panels.svelte';
  import TopBar from '../components/TopBar.svelte';
  import { isAbort, toLoadError, type LoadError } from '../lib/data/http';
  import { repository } from '../lib/data/repository';
  import { imageFor, type ProgrammingEntry } from '../lib/domain/models';
  import { openItem } from '../lib/ui/actions';
  import { clock } from '../lib/ui/messages.svelte';
  import { apiDateForOffset, dayLabel, errorText, timeRangeLabel } from '../lib/ui/text';

  /** Parrilla (EPG) de un canal, con navegación por días (ayer, hoy, mañana). */
  let { channelId, title }: { channelId: string; title: string } = $props();

  const OFFSETS = [-1, 0, 1];

  let dayOffset = $state(0);
  let entries = $state<ProgrammingEntry[]>([]);
  let isLoading = $state(true);
  let error = $state<LoadError | null>(null);
  let controller: AbortController | null = null;

  async function load(offset: number, forceRefresh = false) {
    controller?.abort();
    const ctrl = new AbortController();
    controller = ctrl;
    isLoading = true;
    error = null;
    try {
      const result = await repository.loadProgramming(channelId, apiDateForOffset(offset), { forceRefresh, signal: ctrl.signal });
      if (ctrl.signal.aborted) return;
      entries = result.value;
      isLoading = false;
    } catch (e) {
      if (isAbort(e) || ctrl.signal.aborted) return;
      isLoading = false;
      error = toLoadError(e);
    }
  }

  function selectDay(offset: number) {
    if (offset === dayOffset) return;
    dayOffset = offset;
    load(offset);
  }

  load(0);
  onDestroy(() => controller?.abort());
</script>

<TopBar title={title ? `Parrilla · ${title}` : 'Parrilla'} />

<div class="chips days" role="group" aria-label="Día">
  {#each OFFSETS as offset (offset)}
    <button class="chip" aria-pressed={dayOffset === offset} onclick={() => selectDay(offset)}>
      {dayLabel(clock.now, offset)}
    </button>
  {/each}
</div>

<div class="screen-body">
  {#if isLoading}
    <Panels kind="loading" />
  {:else if error}
    <Panels kind="message" message={errorText(error)} onretry={() => load(dayOffset, true)} />
  {:else if entries.length === 0}
    <Panels kind="message" message="No hay programación publicada para este día" onretry={() => load(dayOffset, true)} />
  {:else}
    <div class="epg-list">
      {#each entries as entry, i (entry.startsAtMillis + ':' + i)}
        {@const onAir = clock.now >= entry.startsAtMillis && clock.now < entry.endsAtMillis}
        {@const clickable = Boolean(entry.item.pageHref || entry.item.playerHref)}
        {@const thumb = imageFor(entry.item, 'LANDSCAPE')}
        <button
          class="epg-row"
          class:on-air={onAir}
          class:inert-row={!clickable}
          disabled={!clickable}
          onclick={() => clickable && openItem(entry.item)}
        >
          <span class="time-col">
            <span class="range">{timeRangeLabel(entry.startsAtMillis, entry.endsAtMillis)}</span>
            {#if onAir}<CardParts part="liveDot" />{/if}
          </span>
          {#if thumb}
            <span class="thumb">
              <Artwork url={thumb} ratio={16 / 9} />
            </span>
          {/if}
          <span class="info">
            <span class="title">{entry.item.title}</span>
            {#if entry.item.subtitle}<span class="sub">{entry.item.subtitle}</span>{/if}
            {#if entry.item.description}<span class="desc">{entry.item.description}</span>{/if}
          </span>
        </button>
      {/each}
    </div>
  {/if}
</div>

<style>
  .days {
    padding-top: 4px;
    padding-bottom: 12px;
  }

  .epg-list {
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 0 calc(var(--gutter) - 8px);
    max-width: 960px;
  }

  .epg-row {
    display: flex;
    align-items: flex-start;
    gap: 14px;
    width: 100%;
    padding: 10px 8px;
    border-radius: var(--radius);
    text-align: left;
    transition: background-color 0.15s;
  }

  .epg-row:not(.inert-row):hover {
    background: var(--surface);
  }

  .epg-row.on-air {
    background: var(--surface-2);
    border-left: 3px solid var(--accent);
  }

  .epg-row.inert-row {
    cursor: default;
  }

  .time-col {
    flex: none;
    width: 104px;
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding-top: 2px;
  }

  .range {
    font-size: 0.85rem;
    font-weight: 600;
    color: var(--text);
    font-variant-numeric: tabular-nums;
  }

  .thumb {
    flex: none;
    width: 120px;
  }

  @media (max-width: 520px) {
    .thumb {
      display: none;
    }

    .time-col {
      width: 92px;
    }
  }

  .info {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  .title {
    font-weight: 600;
    font-size: 0.96rem;
    line-height: 1.3;
  }

  .sub {
    color: var(--muted);
    font-size: 0.84rem;
  }

  .desc {
    color: var(--faint);
    font-size: 0.8rem;
    line-height: 1.4;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    margin-top: 2px;
  }
</style>
