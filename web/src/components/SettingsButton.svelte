<script lang="ts">
  import { nav } from '../lib/ui/nav.svelte';
  import Icon from './Icon.svelte';

  /**
   * Ajustes en el móvil: un engranaje arriba a la derecha de Inicio, Directos y Explorar.
   * En pantallas anchas Ajustes va al pie del panel lateral y este botón no se muestra.
   */
  let { veil = false }: { veil?: boolean } = $props();
</script>

<button class="icon-btn settings-btn" class:veil onclick={() => nav.navigate({ name: 'settings' })} aria-label="Ajustes" title="Ajustes">
  <Icon name="settings" />
</button>

<style>
  .veil {
    background: rgb(0 0 0 / 0.35);
    color: white;
  }

  .veil:hover {
    background: rgb(0 0 0 / 0.55);
  }

  @media (min-width: 840px) {
    .settings-btn {
      display: none;
    }
  }
</style>
