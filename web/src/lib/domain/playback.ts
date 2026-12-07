/**
 * Política de fuentes reproducibles (PlaybackPolicy.kt).
 * Solo fuentes en claro (sin Widevine DRM), prefiriendo HLS sobre DASH y
 * descartando variantes con inserción de anuncios en servidor (`+ssai`).
 */

export type BlockReason =
  | 'GEO_RESTRICTED'
  | 'LOGIN_REQUIRED'
  | 'SUBSCRIPTION_REQUIRED'
  | 'DRM_PROTECTED'
  | 'NO_SOURCE'
  | 'NOT_STARTED_YET';

export interface PlaybackSource {
  type: string;
  src: string;
  drmWidevine: string | null;
}

export interface PlaybackReady {
  type: 'ready';
  uri: string;
  mimeType: string | null;
  title: string;
  historyKey: string | null;
  isLive: boolean;
  isAudio: boolean;
  isVertical: boolean;
  startOverUri: string | null;
  nextEpisodeOf: string | null;
}

export interface PlaybackBlocked {
  type: 'blocked';
  reason: BlockReason;
}

export type PlaybackDecision = PlaybackReady | PlaybackBlocked;

const API_HLS = 'application/vnd.apple.mpegurl';
const API_DASH = 'application/dash+xml';
export const SHAKA_HLS = 'application/x-mpegurl';
export const SHAKA_DASH = 'application/dash+xml';

export function isAdInserted(type: string): boolean {
  const lower = type.toLowerCase();
  return lower === 'application/hls+ssai' || lower === 'application/dash+ssai';
}

export function normalizeMimeType(apiType: string): string | null {
  switch (apiType.toLowerCase()) {
    case API_HLS:
    case 'application/x-mpegurl':
    case 'application/hls+legacy':
    case 'application/hls+legacyv3':
    case 'application/hls+ssai':
      return SHAKA_HLS;
    case API_DASH:
    case 'application/dashvo+xml':
    case 'application/dash+ssai':
      return SHAKA_DASH;
    default:
      return null;
  }
}

function rank(type: string): number {
  switch (type.toLowerCase()) {
    case API_HLS: return 0;
    case API_DASH: return 1;
    case 'application/hls+legacy': return 2;
    case 'application/dashvo+xml': return 3;
    case 'application/hls+legacyv3': return 4;
    case 'application/hls+ssai': return 5;
    case 'application/dash+ssai': return 6;
    default: return 7;
  }
}

export function choosePlaybackSource(sources: readonly PlaybackSource[]): PlaybackSource | null {
  let best: PlaybackSource | null = null;
  let bestRank = Infinity;
  for (const s of sources) {
    if (s.drmWidevine != null || !s.src.trim() || isAdInserted(s.type)) continue;
    const r = rank(s.type);
    if (r < bestRank) {
      best = s;
      bestRank = r;
    }
  }
  return best;
}

export function hasOnlyProtected(sources: readonly PlaybackSource[]): boolean {
  return sources.length > 0 && choosePlaybackSource(sources) == null;
}
