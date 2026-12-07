<script lang="ts">
  import { untrack, type Snippet } from 'svelte';
  import { nearScreen } from '../lib/ui/nearViewport';

  /**
   * Imagen con proporción fija sobre un fondo neutro. Las medidas las elige
   * `CatalogModels` entre los tamaños exactos que sirve `imagenes.atresplayer.com`.
   */
  let {
    url,
    ratio,
    fallback = null,
    eager = false,
    rounded = true,
    class: className = '',
    children,
  }: {
    url: string | null | undefined;
    ratio: number;
    fallback?: string | null;
    eager?: boolean;
    rounded?: boolean;
    class?: string;
    children?: Snippet;
  } = $props();

  let near = $state(untrack(() => eager));
  let attempt = $state(0);
  let loaded = $state(false);

  let shownFor = untrack(() => `${url}|${fallback}`);
  $effect.pre(() => {
    const key = `${url}|${fallback}`;
    if (key !== shownFor) {
      shownFor = key;
      attempt = 0;
      loaded = false;
    }
  });

  const src = $derived.by(() => {
    if (attempt === 0 && url) return url;
    if (attempt <= 1 && fallback && fallback !== url) return fallback;
    return null;
  });

  function onerror() {
    loaded = false;
    if (attempt === 0 && fallback && fallback !== url) attempt = 1;
    else attempt = 2;
  }
</script>

<div class="artwork {className}" class:rounded style:aspect-ratio={ratio} use:nearScreen={() => (near = true)}>
  {#if src}
    <img
      {src}
      alt=""
      loading={near ? 'eager' : 'lazy'}
      fetchpriority={eager ? 'high' : 'auto'}
      decoding="async"
      class:loaded
      class:instant={eager}
      onload={() => (loaded = true)}
      {onerror}
      draggable="false"
    />
  {/if}
  {@render children?.()}
</div>

<style>
  .artwork {
    position: relative;
    width: 100%;
    overflow: hidden;
    background: var(--surface);
    isolation: isolate;
  }

  .rounded {
    border-radius: var(--radius);
  }

  img {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
    object-position: top center;
    opacity: 0;
    transition: opacity 0.25s ease;
    z-index: -1;
  }

  img.loaded {
    opacity: 1;
  }

  img.instant {
    opacity: 1;
    transition: none;
  }
</style>
