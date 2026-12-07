import { isUpcomingAt, itemKey, type CatalogItem } from '../domain/models';
import {
  choosePlaybackSource,
  hasOnlyProtected,
  normalizeMimeType,
  type BlockReason,
  type PlaybackDecision,
} from '../domain/playback';
import { AtresplayerUrls } from '../domain/urls';
import { HttpStatusError, isAbort } from './http';
import { officialPlayerHref } from './officialPlayerQuery';
import { parsePlayer } from './parser';
import { repository } from './repository';

/**
 * Resuelve la URL reproducible de un ítem (PlaybackRepository.kt).
 * Nunca se cachea: los manifiestos llevan firma temporal y caducan en minutos.
 */

export function playerHrefFor(item: Pick<CatalogItem, 'id' | 'resourceId' | 'kind' | 'playerHref'>): string | null {
  if (item.playerHref?.trim()) return item.playerHref;
  const id = (item.resourceId || item.id).trim();
  if (!id) return null;
  const kindPath: Partial<Record<CatalogItem['kind'], string>> = {
    EPISODE: 'episode',
    VIDEO: 'video',
    LIVE: 'live',
    RECORDING: 'recording',
  };
  const seg = kindPath[item.kind];
  return seg ? `${AtresplayerUrls.API}player/v1/${seg}/${encodeURIComponent(id)}` : null;
}

export function httpErrorToBlockReason(error: HttpStatusError): BlockReason {
  switch (error.apiError) {
    case 'required_registered':
    case 'required_registered_user':
    case 'unauthorized':
    case 'invalid_session':
    case 'invalid_grant':
    case 'invalid_credentials':
      return 'LOGIN_REQUIRED';
    case 'required_paid':
    case 'required_paid_user':
      return 'SUBSCRIPTION_REQUIRED';
    default:
      return error.status === 401 ? 'LOGIN_REQUIRED' : 'NO_SOURCE';
  }
}

export async function resolvePlayback(
  item: CatalogItem,
  { startOver = false, signal }: { startOver?: boolean; signal?: AbortSignal } = {},
): Promise<PlaybackDecision> {
  if (item.live?.geoblocked === true) return { type: 'blocked', reason: 'GEO_RESTRICTED' };
  if (item.live && isUpcomingAt(item.live, Date.now())) return { type: 'blocked', reason: 'NOT_STARTED_YET' };

  const href = playerHrefFor(item);
  if (!href) return { type: 'blocked', reason: 'NO_SOURCE' };

  let payload;
  try {
    const raw = await repository.loadPlayback(await officialPlayerHref(href, signal), signal);
    payload = parsePlayer(raw);
  } catch (error) {
    if (isAbort(error)) throw error;
    if (error instanceof HttpStatusError) return { type: 'blocked', reason: httpErrorToBlockReason(error) };
    return { type: 'blocked', reason: 'NO_SOURCE' };
  }

  if (payload.geoblocked === true) return { type: 'blocked', reason: 'GEO_RESTRICTED' };

  const isLive = payload.isLive || item.kind === 'LIVE';
  const candidates = !isLive
    ? payload.sources
    : startOver
      ? payload.startOverSources.length
        ? payload.startOverSources
        : payload.liveSources
      : payload.liveSources.length
        ? payload.liveSources
        : payload.sources;

  const chosen = choosePlaybackSource(candidates);
  if (!chosen) {
    const reason: BlockReason = hasOnlyProtected(candidates)
      ? 'DRM_PROTECTED'
      : isLive
        ? 'NOT_STARTED_YET'
        : 'NO_SOURCE';
    return { type: 'blocked', reason };
  }

  const startOverSource = isLive && !startOver ? choosePlaybackSource(payload.startOverSources) : null;
  const key = itemKey(item);

  return {
    type: 'ready',
    uri: chosen.src,
    mimeType: normalizeMimeType(chosen.type),
    title: payload.title || item.title,
    historyKey: !isLive && item.kind !== 'RECORDING' ? key : null,
    nextEpisodeOf: !isLive && item.kind === 'EPISODE' ? key : null,
    isLive,
    isAudio: item.isAudio,
    isVertical: item.isVertical,
    startOverUri: startOverSource?.src ?? null,
  };
}
