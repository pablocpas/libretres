<script lang="ts">
  import { onMount } from 'svelte';
  import ContentNotice from './components/ContentNotice.svelte';
  import NavBar from './components/NavBar.svelte';
  import Toast from './components/Toast.svelte';
  import { AtresplayerUrls } from './lib/domain/urls';
  import { openIncomingLink } from './lib/ui/actions';
  import { contentNotice } from './lib/ui/contentNotice.svelte';
  import { isPlayerRoute, nav, routeToPath, screenKey, type Entry, type Route } from './lib/ui/nav.svelte';
  import { loadPlayerScreen } from './lib/ui/playerPreload';
  import Portada from './screens/Portada.svelte';

  /*
   * Solo la portada va en el arranque; el resto de pantallas son trozos aparte que se
   * piden al necesitarlas y, en cuanto el navegador queda libre, todas: así arrancar
   * cuesta menos y cambiar de pantalla sigue siendo instantáneo.
   */
  const lazyScreens = {
    live: () => import('./screens/Live.svelte'),
    programming: () => import('./screens/Programming.svelte'),
    search: () => import('./screens/Search.svelte'),
    explore: () => import('./screens/Explore.svelte'),
    mylist: () => import('./screens/MyList.svelte'),
    settings: () => import('./screens/Settings.svelte'),
    module: () => import('./screens/Module.svelte'),
    program: () => import('./screens/Program.svelte'),
    video: () => import('./screens/Video.svelte'),
  };
  type LazyName = keyof typeof lazyScreens;
  type LazyScreens = { [K in LazyName]?: Awaited<ReturnType<(typeof lazyScreens)[K]>>['default'] };

  let screens = $state.raw<LazyScreens>({});
  const requested = new Set<string>();

  function need(name: string) {
    if (!(name in lazyScreens) || requested.has(name)) return;
    requested.add(name);
    const key = name as LazyName;
    lazyScreens[key]().then(
      (module) => (screens = { ...screens, [key]: module.default }),
      () => requested.delete(name),
    );
  }

  $effect(() => {
    for (const entry of nav.mounted) need(entry.route.name);
  });

  onMount(() => {
    const prefetch = () => Object.keys(lazyScreens).forEach(need);
    const idle = () => ('requestIdleCallback' in window ? requestIdleCallback(prefetch, { timeout: 5000 }) : setTimeout(prefetch, 2000));
    if (document.readyState === 'complete') idle();
    else window.addEventListener('load', idle, { once: true });
  });

  const activeKey = $derived(screenKey(nav.background));
  const playerEntry = $derived(nav.current && isPlayerRoute(nav.current.route) ? nav.current : null);
  const playerModule = $derived(playerEntry && !contentNotice.open ? loadPlayerScreen() : null);

  const scrollers: Record<string, HTMLElement | undefined> = $state({});

  $effect(() => {
    const route = nav.current?.route;
    if (route?.name === 'link') void openIncomingLink(route.url, { replace: true });
  });

  $effect(() => {
    const route = nav.background.route;
    if (playerEntry) return;
    const fixed: Partial<Record<Route['name'], string>> = {
      live: 'Directos',
      search: 'Buscar',
      explore: 'Explorar',
      mylist: 'Mi lista',
      settings: 'Ajustes',
    };
    const title = 'title' in route && typeof route.title === 'string' && route.title ? route.title : fixed[route.name] ?? '';
    document.title = title ? `${title} · LibreTres` : 'LibreTres';
  });

  const keyFor = (entry: Entry) => `${screenKey(entry)}|${routeToPath(entry.route)}`;
</script>

<div class="app" class:playing={!!playerEntry}>
  <NavBar />
  <main class="screens">
    {#each nav.mounted as entry (keyFor(entry))}
      {@const key = screenKey(entry)}
      {@const active = key === activeKey && !playerEntry}
      <div class="screen" class:hidden={key !== activeKey} inert={key !== activeKey || !!playerEntry} bind:this={scrollers[key]}>
        {#if entry.route.name === 'home'}
          <Portada url={AtresplayerUrls.HOME} isRoot {active} scroller={scrollers[key]} />
        {:else if entry.route.name === 'live' && screens.live}
          <screens.live {active} scroller={scrollers[key]} />
        {:else if entry.route.name === 'programming' && screens.programming}
          <screens.programming channelId={entry.route.channelId} title={entry.route.title} />
        {:else if entry.route.name === 'search' && screens.search}
          <screens.search initialQuery={entry.route.query} {active} />
        {:else if entry.route.name === 'explore' && screens.explore}
          <screens.explore {active} scroller={scrollers[key]} />
        {:else if entry.route.name === 'mylist' && screens.mylist}
          <screens.mylist scroller={scrollers[key]} />
        {:else if entry.route.name === 'settings' && screens.settings}
          <screens.settings />
        {:else if entry.route.name === 'portada'}
          <Portada url={entry.route.url} title={entry.route.title} {active} scroller={scrollers[key]} />
        {:else if entry.route.name === 'module' && screens.module}
          <screens.module
            url={entry.route.url}
            layout={entry.route.layout}
            size={entry.route.size}
            rowType={entry.route.rowType}
            title={entry.route.title}
            {active}
          />
        {:else if entry.route.name === 'program' && screens.program}
          <screens.program id={entry.route.id} title={entry.route.title} scroller={scrollers[key]} />
        {:else if entry.route.name === 'video' && screens.video}
          <screens.video id={entry.route.id} href={entry.route.href} title={entry.route.title} scroller={scrollers[key]} />
        {/if}
      </div>
    {/each}
  </main>
</div>

{#if playerEntry && playerEntry.route.name === 'play' && playerModule}
  {#await playerModule}
    <div class="player-loading" aria-label="Cargando reproductor"><span></span></div>
  {:then { default: Player }}
    {#key routeToPath(playerEntry.route)}
      <Player
        id={playerEntry.route.id}
        kind={playerEntry.route.kind}
        playerHref={playerEntry.route.playerHref}
        restart={playerEntry.route.restart}
        startOver={playerEntry.route.startOver}
        title={playerEntry.route.title}
      />
    {/key}
  {/await}
{/if}

<Toast />
<ContentNotice />

<style>
  .app {
    height: 100%;
  }

  .screens {
    position: absolute;
    inset: 0 0 calc(var(--bottom-nav-h) + env(safe-area-inset-bottom)) 0;
  }

  @media (min-width: 840px) {
    .screens {
      inset: 0 0 0 var(--rail-w);
    }
  }

  .screen.hidden {
    visibility: hidden;
    content-visibility: hidden;
    pointer-events: none;
  }

  .player-loading {
    position: fixed;
    inset: 0;
    z-index: 200;
    display: grid;
    place-items: center;
    background: black;
  }

  .player-loading span {
    width: 56px;
    height: 56px;
    border-radius: 50%;
    border: 4px solid rgb(255 255 255 / 0.2);
    border-top-color: var(--accent);
    animation: spin 0.9s linear infinite;
  }

  @keyframes spin {
    to {
      transform: rotate(360deg);
    }
  }
</style>
