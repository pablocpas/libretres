<script lang="ts">
  import { gridLayout, type CatalogItem, type Channel, type RowLayout, type RowSize } from '../lib/domain/models';
  import ItemCard from './ItemCard.svelte';

  /** Rejilla completa de una fila ("Ver todo"), una página de una sola fila o resultados. */
  let {
    items,
    layout,
    size = 'L',
    channels = {},
    onopen,
  }: {
    items: CatalogItem[];
    layout: RowLayout;
    size?: RowSize;
    channels?: Record<string, Channel>;
    onopen: (item: CatalogItem) => void;
  } = $props();

  const cardLayout = $derived(gridLayout(layout));
  const kind = $derived(cardLayout === 'POSTER' ? 'poster' : cardLayout === 'SQUARE' ? 'square' : 'landscape');
</script>

<div class="grid {kind}">
  {#each items as item, index (item.id + ':' + index)}
    <ItemCard
      {item}
      layout={cardLayout}
      {size}
      rank={cardLayout === 'RANKED' ? index + 1 : null}
      channel={item.channelId ? channels[item.channelId] ?? null : null}
      onclick={() => onopen(item)}
    />
  {/each}
</div>
