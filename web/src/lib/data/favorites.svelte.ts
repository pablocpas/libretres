import { itemKey, type CatalogItem } from '../domain/models';
import { slim } from './watchHistory.svelte';

/*
 * "Mi lista" local, sin cuenta: formatos, series, películas y vídeos que se guardan
 * para después, lo último añadido primero, en `localStorage`.
 */

export interface FavoriteEntry {
  item: CatalogItem;
  addedAt: number;
}

const KEY = 'libretres.favorites.v1';
const MAX_ENTRIES = 200;

export const canAddToMyList = (item: Pick<CatalogItem, 'kind'>) =>
  item.kind === 'FORMAT' || item.kind === 'SEASON' || item.kind === 'EPISODE' || item.kind === 'VIDEO';

function load(): FavoriteEntry[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(KEY) ?? '[]');
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((e) => e && typeof e.item?.id === 'string' && typeof e.item?.title === 'string' && canAddToMyList(e.item))
      .map((e) => ({ item: slim(e.item as CatalogItem), addedAt: Number(e.addedAt) || 0 }))
      .sort((a, b) => b.addedAt - a.addedAt);
  } catch {
    return [];
  }
}

class Favorites {
  entries = $state<FavoriteEntry[]>(load());

  items = $derived(this.entries.map((e) => e.item));

  keys = $derived(new Set(this.entries.map((e) => itemKey(e.item))));

  constructor() {
    if (typeof window !== 'undefined') {
      window.addEventListener('storage', (e) => {
        if (e.key === KEY) this.entries = load();
      });
    }
  }

  contains(key: string): boolean {
    return this.keys.has(key);
  }

  toggle(item: CatalogItem): boolean {
    const key = itemKey(item);
    if (this.contains(key)) {
      this.remove(key);
      return false;
    }
    if (!canAddToMyList(item)) return false;
    this.#save([{ item: slim(item), addedAt: Date.now() }, ...this.entries]);
    return true;
  }

  remove(key: string): FavoriteEntry | undefined {
    const removed = this.entries.find((e) => itemKey(e.item) === key);
    if (removed) this.#save(this.entries.filter((e) => itemKey(e.item) !== key));
    return removed;
  }

  restore(entry: FavoriteEntry) {
    const key = itemKey(entry.item);
    this.#save([...this.entries.filter((e) => itemKey(e.item) !== key), entry]);
  }

  #save(entries: FavoriteEntry[]) {
    const seen = new Set<string>();
    this.entries = entries
      .filter((e) => {
        const key = itemKey(e.item);
        if (seen.has(key)) return false;
        seen.add(key);
        return true;
      })
      .sort((a, b) => b.addedAt - a.addedAt)
      .slice(0, MAX_ENTRIES);
    try {
      localStorage.setItem(KEY, JSON.stringify(this.entries));
    } catch {
      // Sin almacenamiento: vive durante la sesión.
    }
  }
}

export const favorites = new Favorites();
