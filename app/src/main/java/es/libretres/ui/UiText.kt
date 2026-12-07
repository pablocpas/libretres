package es.libretres.ui

import android.content.Context
import es.libretres.R
import es.libretres.domain.BlockReason
import es.libretres.domain.CatalogItem
import es.libretres.domain.ExploreEntry
import es.libretres.data.SignInError
import es.libretres.domain.LiveInfo
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

fun LoadError.text(context: Context): String = when (this) {
    LoadError.Offline -> context.getString(R.string.error_offline)
    LoadError.Timeout -> context.getString(R.string.error_timeout)
    is LoadError.Http -> context.getString(R.string.error_http, statusCode)
    LoadError.Unknown -> context.getString(R.string.error_unknown)
}

fun BlockReason.text(context: Context): String = when (this) {
    BlockReason.GEO_RESTRICTED -> context.getString(R.string.blocked_geo)
    BlockReason.LOGIN_REQUIRED -> context.getString(R.string.blocked_login)
    BlockReason.SUBSCRIPTION_REQUIRED -> context.getString(R.string.blocked_paid)
    BlockReason.DRM_PROTECTED -> context.getString(R.string.blocked_drm)
    BlockReason.NO_SOURCE -> context.getString(R.string.blocked_no_source)
    BlockReason.NOT_STARTED_YET -> context.getString(R.string.blocked_not_started)
}

fun SignInError.text(context: Context): String = when (this) {
    SignInError.INVALID_CREDENTIALS -> context.getString(R.string.account_error_invalid_credentials)
    SignInError.INVALID_REQUEST -> context.getString(R.string.account_error_invalid_request)
    SignInError.OFFLINE -> context.getString(R.string.account_error_offline)
    SignInError.UNKNOWN -> context.getString(R.string.account_error_unknown)
}

fun UiMessage.text(context: Context): String = when (this) {
    is UiMessage.Error -> error.text(context)
    is UiMessage.Blocked -> reason.text(context)
    is UiMessage.Text -> text
    is UiMessage.StartsAt -> context.getString(R.string.blocked_starts_at, schedule)
    UiMessage.LinkNotFound -> context.getString(R.string.deeplink_not_found)
    is UiMessage.RemovedFromHistory -> context.getString(R.string.continue_removed, entry.item.title)
    is UiMessage.RemovedFromMyList -> context.getString(R.string.favorites_removed, entry.item.title)
    UiMessage.OpeningLink -> context.getString(R.string.deeplink_opening)
}

/** "Hoy · 16:10", "Mañana · 16:10" o "15/09 · 16:10", según el reloj. */
fun LiveInfo.scheduleLabel(context: Context, nowMillis: Long): String? {
    val start = startsAtMillis ?: return null
    val formats = DateFormats.current()
    val startDay = formats.day.format(start).toInt()
    val today = formats.day.format(nowMillis).toInt()
    val tomorrow = formats.day.format(nowMillis + DAY_MS).toInt()
    val day = when (startDay) {
        today -> context.getString(R.string.schedule_today)
        tomorrow -> context.getString(R.string.schedule_tomorrow)
        else -> formats.date.format(start)
    }
    return "$day · ${formats.time.format(start)}"
}

/** "16:10 - 17:05", la franja de un programa de la parrilla. */
fun timeRangeLabel(startsAtMillis: Long, endsAtMillis: Long): String {
    val formats = DateFormats.current()
    return "${formats.time.format(startsAtMillis)} - ${formats.time.format(endsAtMillis)}"
}

fun timeLabel(millis: Long): String = DateFormats.current().time.format(millis)

/** Reloj ("16:10") de la emisión en curso, para las tarjetas de directo. */
fun LiveInfo.timeLabel(): String? = startsAtMillis?.let(::timeLabel)

/** "Hoy", "Ayer", "Mañana" o "dd/MM/yyyy" para la cabecera de la parrilla. */
fun dayLabel(context: Context, nowMillis: Long, offsetDays: Int): String = when (offsetDays) {
    0 -> context.getString(R.string.programming_date_today)
    -1 -> context.getString(R.string.programming_date_yesterday)
    1 -> context.getString(R.string.programming_date_tomorrow)
    else -> DateFormats.current().fullDate.format(nowMillis + offsetDays * DAY_MS)
}

/**
 * Formateadores del horario, uno por hilo (`SimpleDateFormat` no es thread-safe)
 * y renovados si cambian idioma o zona.
 */
private class DateFormats(val locale: Locale, val zone: TimeZone) {
    val time = SimpleDateFormat("HH:mm", locale).apply { timeZone = zone }
    val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { timeZone = zone }
    val date = SimpleDateFormat("dd/MM", locale).apply { timeZone = zone }
    val publication = SimpleDateFormat("dd/MM/yyyy", locale).apply { timeZone = zone }
    val fullDate = SimpleDateFormat("EEEE d MMM", locale).apply { timeZone = zone }

    companion object {
        private val perThread = ThreadLocal<DateFormats>()

        fun current(): DateFormats {
            val locale = Locale.getDefault()
            val zone = TimeZone.getDefault()
            val cached = perThread.get()
            if (cached != null && cached.locale == locale && cached.zone == zone) return cached
            return DateFormats(locale, zone).also(perThread::set)
        }
    }
}

private const val DAY_MS = 24L * 60 * 60 * 1_000

/**
 * Clasificación por edades tal como la publica la API (`PLUS_12`, `TP`, `X`…),
 * en algo que se lea, con los mismos rótulos que la app oficial: `+12`, `TP`,
 * `SC` (sin calificar, `SIN`), `X`. Si algún día llega un valor nuevo, se enseña
 * tal cual en vez de tragárselo.
 */
fun String.ageRatingLabel(): String {
    val code = uppercase()
    return when {
        code == "SIN" -> "SC"
        // Especialmente recomendado para la infancia: la oficial lo rotula como TP.
        code == "ERI" -> "TP"
        code == "PLUS_X" || code == "X" -> "X"
        code.startsWith("PLUS_") -> "+" + code.removePrefix("PLUS_")
        else -> this
    }
}

/**
 * Pegatina editorial de la API (`ORIGINAL`, `EXCLUSIVE`…) como se enseña en la app
 * oficial. Un valor nuevo se enseña capitalizado en vez de desaparecer.
 */
fun String.tagTypeLabel(): String = when (uppercase()) {
    "ORIGINAL" -> "Original"
    "EXCLUSIVE" -> "Exclusivo"
    "NOVELTY" -> "Novedad"
    "PREVIEW" -> "Preestreno"
    else -> lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/**
 * Una etiqueta de la ficha (categoría o género) como algo que se puede abrir: lleva
 * su propio enlace, así que es una página como cualquier otra.
 */
fun ExploreEntry.toItem(): CatalogItem = CatalogItem(
    id = id,
    title = title,
    kind = kind,
    pageHref = contentUrl.takeIf { it.isNotBlank() },
)

/**
 * El programa al que pertenece el ítem, cuando la ficha es de un episodio o un clip.
 *
 * El título de un episodio ("Julio Iglesias Jr.") dice poco por sí solo: la app
 * oficial encabeza la ficha con el programa y deja el título del episodio debajo.
 */
val CatalogItem.programTitle: String? get() = formatTitle?.takeIf { it.isNotBlank() && it != title }

/** Encabezado de una ficha de vídeo: el programa si se conoce, si no el título. */
val CatalogItem.fichaTitle: String get() = programTitle ?: title

/**
 * Línea de datos de una ficha: género, temporada y capítulo, duración, fecha, edad y
 * título original. El programa **no** entra aquí: va en el encabezado.
 */
fun CatalogItem.detailMetaLine(context: Context): String? = listOfNotNull(
    genre,
    seasonTitle,
    seasonEpNumber ?: episodeNumber?.let { context.getString(R.string.meta_episode, it) },
    durationMs?.let(::durationLabel),
    publicationLabel(publicationDateMs),
    ageRating?.ageRatingLabel(),
    originalTitle?.let { context.getString(R.string.meta_original_title, it) },
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** "Temporada 16 · E8 · 1 h 25 min", omitiendo lo que falte. */
fun CatalogItem.metaLine(context: Context): String? = listOfNotNull(
    seasonTitle,
    // La API ya publica "T1 E8" en muchos ítems; solo se compone si falta.
    seasonEpNumber ?: episodeNumber?.let { context.getString(R.string.meta_episode, it) },
    durationMs?.let { durationLabel(it) },
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** Fecha de publicación como `dd/MM/yyyy`. */
fun publicationLabel(millis: Long?): String? = millis?.takeIf { it > 0 }
    ?.let { DateFormats.current().publication.format(it) }

/** "52 min" o "1 h 25 min", redondeando; nada por debajo del medio minuto. */
fun durationLabel(durationMs: Long): String? {
    val minutes = ((durationMs + 30_000L) / 60_000L).toInt()
    if (minutes <= 0) return null
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "$hours h" else "$hours h $rest min"
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1L shl 10 -> "%d KB".format(bytes / 1024)
    else -> "$bytes B"
}

/** Rótulo de un orden de categoría, como en la app oficial. */
@androidx.annotation.StringRes
fun es.libretres.domain.SortOrder.labelRes(): Int = when (this) {
    es.libretres.domain.SortOrder.POPULAR -> es.libretres.R.string.sort_popular
    es.libretres.domain.SortOrder.LATEST -> es.libretres.R.string.sort_latest
    es.libretres.domain.SortOrder.AZ -> es.libretres.R.string.sort_az
    es.libretres.domain.SortOrder.ZA -> es.libretres.R.string.sort_za
    es.libretres.domain.SortOrder.RECOMMENDED -> es.libretres.R.string.sort_recommended
}

/**
 * Título de una portada abierta desde la app: el nombre que se tocó («Series»), como en
 * la app oficial. La API titula las categorías con la marca delante («atresplayer
 * Series»); sin nombre de origen (un enlace), se usa el suyo sin la marca.
 */
fun portadaTitle(requested: String, fromApi: String): String =
    requested.trim().ifBlank { fromApi.trim().removePrefix("atresplayer ").trim() }

