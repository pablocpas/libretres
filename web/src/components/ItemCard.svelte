<script lang="ts">
  import {
    imageFor,
    isOnAirAt,
    isUpcomingAt,
    layoutAspectRatio,
    liveFormatTitle,
    liveProgressAt,
    type CatalogItem,
    type Channel,
    type RowLayout,
    type RowSize,
  } from '../lib/domain/models';
  import { clock } from '../lib/ui/messages.svelte';
  import { scheduleLabel, tagTypeLabel } from '../lib/ui/text';
  import Artwork from './Artwork.svelte';
  import CardParts from './CardParts.svelte';

  /**
   * Tarjeta de catálogo: respeta la proporción exacta del recorte pedido al servidor
   * (16:9, 9:16 o 1:1), `hideText`, directos con progreso y logo, ranking y pegatina.
   */
  let {
    item,
    onclick,
    layout = 'LANDSCAPE',
    size = 'L',
    rank = null,
    progress = null,
    channel = null,
  }: {
    item: CatalogItem;
    onclick: () => void;
    layout?: RowLayout;
    size?: RowSize;
    rank?: number | null;
    progress?: number | null;
    channel?: Channel | null;
  } = $props();

  const ratio = $derived(layoutAspectRatio(layout) || 16 / 9);
  const vertical = $derived(layout === 'POSTER');
  const live = $derived(item.live);
  const onAir = $derived(live ? isOnAirAt(live, clock.now) : false);
  const upcoming = $derived(live ? isUpcomingAt(live, clock.now) : false);
  const liveProgress = $derived(live && onAir ? liveProgressAt(live, clock.now) : null);
  const logoSrc = $derived(channel?.whiteLogoUrl ?? channel?.logoUrl ?? item.channelLogoUrl ?? null);
  const badgeText = $derived(item.sticker ?? tagTypeLabel(item.tagType));
  const displayTitle = $derived(liveFormatTitle(item) ?? item.title);
  const displaySubtitle = $derived(
    item.episodeTitle ?? item.subtitle ?? (item.kind === 'EPISODE' ? item.formatTitle : null),
  );
  const artworkUrl = $derived(imageFor(item, layout, size));
  const showCaption = $derived(!item.hideText && layout !== 'PROMOTION');
</script>

<button class="card" class:vertical {onclick} title={item.title}>
  <Artwork url={artworkUrl} {ratio}>
    {#if logoSrc && (item.kind === 'LIVE' || layout === 'CHANNEL')}
      <CardParts part="logo" src={logoSrc} />
    {:else if item.kind === 'LIVE' && layout === 'SQUARE'}
      <CardParts part="liveBadge" />
    {/if}
    {#if badgeText && item.kind !== 'LIVE' && layout !== 'CHANNEL'}
      <CardParts part="badge" text={badgeText} />
    {/if}
    {#if rank != null}<CardParts part="rank" value={rank} />{/if}
    {#if liveProgress != null}<CardParts part="progress" value={liveProgress} />{/if}
    {#if progress != null}<CardParts part="progress" value={progress} />{/if}
  </Artwork>
  {#if showCaption}
    <span class="caption">
      {#if live && upcoming}
        <span class="schedule">{scheduleLabel(live, clock.now)}</span>
      {:else if item.kind === 'LIVE' && layout !== 'SQUARE'}
        <CardParts part="liveDot" />
      {/if}
      <span class="title">{displayTitle}</span>
      {#if displaySubtitle && !vertical && !upcoming}
        <span class="subtitle">{displaySubtitle}</span>
      {/if}
    </span>
  {/if}
</button>

<style>
  .card {
    display: flex;
    flex-direction: column;
    width: 100%;
    text-align: left;
    border-radius: var(--radius);
    outline-offset: 3px;
  }

  .card :global(.artwork) {
    transition: transform 0.2s ease, box-shadow 0.2s ease;
  }

  @media (hover: hover) {
    .card:hover :global(.artwork) {
      transform: translateY(-2px);
      box-shadow: 0 0 0 2px rgb(255 255 255 / 0.85), 0 10px 24px rgb(0 0 0 / 0.45);
    }
  }

  .card:focus-visible {
    outline: none;
  }

  .card:focus-visible :global(.artwork) {
    box-shadow: 0 0 0 3px var(--accent);
  }

  .caption {
    display: flex;
    flex-direction: column;
    gap: 1px;
    padding: 8px 2px 4px;
    min-width: 0;
  }

  .title {
    font-size: 0.92rem;
    font-weight: 500;
    line-height: 1.3;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }

  .subtitle,
  .schedule {
    font-size: 0.8rem;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
</style>
