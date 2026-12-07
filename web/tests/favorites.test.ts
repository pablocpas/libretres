import { describe, expect, it } from 'vitest';
import { canAddToMyList, favorites } from '../src/lib/data/favorites.svelte';
import { referenceItem } from '../src/lib/domain/models';

describe('Mi lista local', () => {
  it('añade, quita y restaura formatos y episodios pero ignora directos', () => {
    const format = referenceItem('fmt-1', 'FORMAT', 'Serie de prueba');
    const live = referenceItem('live-1', 'LIVE', 'Canal en directo');

    expect(canAddToMyList(format)).toBe(true);
    expect(canAddToMyList(live)).toBe(false);

    expect(favorites.toggle(live)).toBe(false);
    expect(favorites.toggle(format)).toBe(true);
    expect(favorites.contains('fmt-1')).toBe(true);

    const removed = favorites.remove('fmt-1');
    expect(removed?.item.id).toBe('fmt-1');
    expect(favorites.contains('fmt-1')).toBe(false);

    favorites.restore(removed!);
    expect(favorites.contains('fmt-1')).toBe(true);
    favorites.remove('fmt-1');
  });
});
