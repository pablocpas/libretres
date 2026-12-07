import type { LoadError } from '../data/http';
import type { CatalogItem, FormatDetail, LiveInfo } from '../domain/models';
import type { BlockReason } from '../domain/playback';

/* Textos de la interfaz (strings.xml y UiText.kt). */

export function errorText(error: LoadError): string {
  switch (error.type) {
    case 'offline': return 'Sin conexión a Internet';
    case 'timeout': return 'atresplayer está tardando demasiado en responder';
    case 'http': return `atresplayer respondió con un error (HTTP ${error.status})`;
    default: return 'No se pudo cargar el contenido';
  }
}

export function blockedText(reason: BlockReason): string {
  switch (reason) {
    case 'GEO_RESTRICTED': return 'No disponible en tu ubicación';
    case 'LOGIN_REQUIRED': return 'Este contenido requiere iniciar sesión en atresplayer';
    case 'SUBSCRIPTION_REQUIRED': return 'Requiere una suscripción activa de atresplayer';
    case 'DRM_PROTECTED': return 'Este contenido lleva protección DRM y no se reproduce aquí';
    case 'NOT_STARTED_YET': return 'Todavía no ha empezado';
    case 'NO_SOURCE': return 'Este contenido todavía no tiene una fuente reproducible';
  }
}

const timeFormat = new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit' });
const dateFormat = new Intl.DateTimeFormat('es-ES', { day: '2-digit', month: '2-digit' });
const pubDateFormat = new Intl.DateTimeFormat('es-ES', { day: '2-digit', month: '2-digit', year: 'numeric' });
const fullDayFormat = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'short' });
const dayKey = (t: number) => new Date(t).toDateString();

export const timeLabel = (millis: number) => timeFormat.format(millis);
export const timeRangeLabel = (startsAtMillis: number, endsAtMillis: number) =>
  `${timeFormat.format(startsAtMillis)} - ${timeFormat.format(endsAtMillis)}`;

/** "Hoy · 16:10", "Mañana · 16:10" o "15/09 · 16:10", según el reloj. */
export function scheduleLabel(live: LiveInfo, now: number): string | null {
  const start = live.startsAtMillis;
  if (start == null) return null;
  const day =
    dayKey(start) === dayKey(now) ? 'Hoy' : dayKey(start) === dayKey(now + 86_400_000) ? 'Mañana' : dateFormat.format(start);
  return `${day} · ${timeFormat.format(start)}`;
}

/** "Ayer", "Hoy", "Mañana" o fecha legible para la parrilla. */
export function dayLabel(now: number, offsetDays: number): string {
  if (offsetDays === 0) return 'Hoy';
  if (offsetDays === -1) return 'Ayer';
  if (offsetDays === 1) return 'Mañana';
  const text = fullDayFormat.format(now + offsetDays * 86_400_000);
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** Formato que espera la API de parrilla: `dd-MM-yyyy`. */
export function apiDateForOffset(offsetDays: number, now = Date.now()): string {
  const d = new Date(now + offsetDays * 86_400_000);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(d.getDate())}-${pad(d.getMonth() + 1)}-${d.getFullYear()}`;
}

/** "52 min" o "1 h 25 min", redondeando; nada por debajo del medio minuto. */
export function durationLabel(durationMs: number | null | undefined): string | null {
  if (durationMs == null) return null;
  const minutes = Math.floor((durationMs + 30_000) / 60_000);
  if (minutes <= 0) return null;
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}

export function publicationLabel(millis: number | null | undefined): string | null {
  if (millis == null || millis <= 0) return null;
  return pubDateFormat.format(millis);
}

/** Rótulos de la app oficial: `PLUS_12` -> `+12`, `SIN` -> `SC`, `ERI` -> `TP`, `PLUS_X` -> `X`. */
export function ageRatingLabel(raw: string | null | undefined): string | null {
  if (!raw?.trim()) return null;
  const code = raw.trim().toUpperCase();
  if (code === 'SIN') return 'SC';
  if (code === 'ERI') return 'TP';
  if (code === 'PLUS_X' || code === 'X') return 'X';
  if (code.startsWith('PLUS_')) return `+${code.slice(5)}`;
  return raw.trim();
}

/** `ORIGINAL` -> `Original`, `EXCLUSIVE` -> `Exclusivo`, etc. */
export function tagTypeLabel(raw: string | null | undefined): string | null {
  if (!raw?.trim()) return null;
  switch (raw.trim().toUpperCase()) {
    case 'ORIGINAL': return 'Original';
    case 'EXCLUSIVE': return 'Exclusivo';
    case 'NOVELTY': return 'Novedad';
    case 'PREVIEW': return 'Preestreno';
    default: {
      const clean = raw.trim().toLowerCase().replaceAll('_', ' ');
      return clean.charAt(0).toUpperCase() + clean.slice(1);
    }
  }
}

export function programTitleOf(item: CatalogItem): string | null {
  return item.formatTitle?.trim() && item.formatTitle !== item.title ? item.formatTitle : null;
}

export function fichaTitleOf(item: CatalogItem): string {
  return programTitleOf(item) ?? item.title;
}

/** Línea de datos de una fila de capítulo: "Temporada 1 · T1 E8 · 52 min". */
export function itemMetaLine(item: CatalogItem): string | null {
  const parts = [
    item.seasonTitle,
    item.seasonEpNumber ?? (item.episodeNumber != null ? `E${item.episodeNumber}` : null),
    durationLabel(item.durationMs),
  ].filter(Boolean);
  return parts.length ? parts.join(' · ') : null;
}

/** Línea de datos de cabecera de vídeo. */
export function videoDetailMetaLine(item: CatalogItem): string | null {
  const parts = [
    item.genre,
    item.seasonTitle,
    item.seasonEpNumber ?? (item.episodeNumber != null ? `E${item.episodeNumber}` : null),
    durationLabel(item.durationMs),
    publicationLabel(item.publicationDateMs),
    ageRatingLabel(item.ageRating),
    item.originalTitle ? `Título original: ${item.originalTitle}` : null,
  ].filter(Boolean);
  return parts.length ? parts.join(' · ') : null;
}

/** Línea de datos de cabecera de formato (con duración si es una película de un solo vídeo). */
export function formatMetaLine(detail: FormatDetail, durationMs: number | null = null): string | null {
  const parts = [
    detail.productionYear,
    durationLabel(durationMs),
    ageRatingLabel(detail.ageRating),
    detail.genre ?? detail.category,
  ].filter(Boolean);
  return parts.length ? parts.join(' · ') : null;
}

const languageNames = new Intl.DisplayNames(['es'], { type: 'language' });

export function languageName(code: string): string {
  try {
    const name = languageNames.of(code) ?? code;
    return name.charAt(0).toUpperCase() + name.slice(1);
  } catch {
    return code;
  }
}

export function formatBytes(bytes: number): string {
  if (bytes >= 1 << 20) return `${(bytes / (1 << 20)).toFixed(1).replace('.', ',')} MB`;
  if (bytes >= 1 << 10) return `${Math.floor(bytes / 1024)} KB`;
  return `${bytes} B`;
}

/** "1:02:05" o "12:05". */
export function formatClock(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) seconds = 0;
  const s = Math.floor(seconds % 60);
  const m = Math.floor((seconds / 60) % 60);
  const h = Math.floor(seconds / 3600);
  const pad = (n: number) => String(n).padStart(2, '0');
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${m}:${pad(s)}`;
}

/** Sinopsis con HTML sencillo reducida a párrafos de texto plano. */
export function htmlToParagraphs(html: string | null | undefined): string[] {
  if (!html) return [];
  if (typeof DOMParser === 'undefined') {
    return html
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<\/p>/gi, '\n')
      .replace(/<[^>]+>/g, '')
      .split(/\n+/)
      .map((p) => p.replace(/\s+/g, ' ').trim())
      .filter(Boolean);
  }
  const doc = new DOMParser().parseFromString(html.replace(/<br\s*\/?>/gi, '\n').replace(/<\/p>/gi, '\n'), 'text/html');
  return (doc.body.textContent ?? '')
    .split(/\n+/)
    .map((p) => p.replace(/\s+/g, ' ').trim())
    .filter(Boolean);
}
