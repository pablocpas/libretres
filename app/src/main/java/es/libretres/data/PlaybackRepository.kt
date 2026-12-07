package es.libretres.data

import es.libretres.domain.AtresplayerUrls
import es.libretres.domain.BlockReason
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.PlaybackDecision
import es.libretres.domain.PlaybackSource
import es.libretres.domain.PlaybackSourcePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Obtiene la URL reproducible de un item. Se pide al servidor **en cada
 * reproducción**: los manifiestos van firmados (`pulse`) o con ventana temporal
 * y caducan en minutos, así que no se cachean ni se guardan.
 */
interface PlaybackRepository {
    suspend fun resolve(item: CatalogItem, startOver: Boolean = false): PlaybackDecision
}

class DefaultPlaybackRepository(
    private val catalog: CatalogRepository,
    private val parser: AtresplayerJsonParser,
    /** Los parámetros con los que la app oficial pide el reproductor. */
    private val officialQuery: OfficialPlayerQuery? = null,
) : PlaybackRepository {
    override suspend fun resolve(item: CatalogItem, startOver: Boolean): PlaybackDecision {
        if (item.live?.geoblocked == true) return PlaybackDecision.Blocked(BlockReason.GEO_RESTRICTED)
        if (item.live?.isUpcomingAt(System.currentTimeMillis()) == true) {
            return PlaybackDecision.Blocked(BlockReason.NOT_STARTED_YET)
        }
        val href = playerHref(item) ?: return PlaybackDecision.Blocked(BlockReason.NO_SOURCE)

        val payload = try {
            val raw = catalog.loadPlayback(officialQuery?.appendTo(href) ?: href)
            withContext(Dispatchers.Default) { parser.parsePlayer(raw) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (denied: HttpStatusException) {
            return PlaybackDecision.Blocked(denied.toBlockReason())
        } catch (_: Exception) {
            return PlaybackDecision.Blocked(BlockReason.NO_SOURCE)
        }

        if (payload.geoblocked == true) return PlaybackDecision.Blocked(BlockReason.GEO_RESTRICTED)

        val live = payload.isLive || item.kind == ContentKind.LIVE
        val candidates = when {
            !live -> payload.sources
            startOver -> payload.startOverSources.ifEmpty { payload.liveSources }
            else -> payload.liveSources.ifEmpty { payload.sources }
        }
        val source = PlaybackSourcePolicy.choose(candidates) ?: return PlaybackDecision.Blocked(
            if (PlaybackSourcePolicy.hasOnlyProtected(candidates)) BlockReason.DRM_PROTECTED
            else if (live) BlockReason.NOT_STARTED_YET
            else BlockReason.NO_SOURCE,
        )

        val startOverSource = if (live && !startOver) PlaybackSourcePolicy.choose(payload.startOverSources) else null
        return PlaybackDecision.Ready(
            uri = source.src,
            mimeType = source.type,
            title = payload.title ?: item.title,
            // La clave del historial y el "siguiente" son del recurso, no del ítem.
            historyKey = item.resourceId.ifBlank { item.id }.takeIf { !live && item.kind != ContentKind.RECORDING },
            nextEpisodeOf = item.resourceId.ifBlank { item.id }.takeIf { !live && item.kind == ContentKind.EPISODE },
            isLive = live,
            isAudio = item.isAudio,
            isVertical = item.isVertical,
            // El manifiesto de start over ya arranca al principio del programa, así que
            // el desfase que publica la API (`timeVideoStartOver`) no hace falta aquí.
            startOverUri = startOverSource?.src,
        )
    }

    /**
     * Endpoint del reproductor. Si la ficha ya lo publicó (`urlVideo`) se usa tal
     * cual; si no, se compone con el id y el tipo, que es la misma ruta.
     */
    private fun playerHref(item: CatalogItem): String? {
        item.playerHref?.takeIf { it.isNotBlank() }?.let { return it }
        val id = (item.resourceId.ifBlank { item.id }).takeIf { it.isNotBlank() } ?: return null
        val path = when (item.kind) {
            ContentKind.EPISODE -> "episode"
            ContentKind.VIDEO -> "video"
            ContentKind.LIVE -> "live"
            ContentKind.RECORDING -> "recording"
            else -> return null
        }
        return "${AtresplayerUrls.API}player/v1/$path/$id"
    }

    /**
     * La API usa el mismo 403 para dos cosas muy distintas y sólo el campo `error`
     * del cuerpo las separa: `required_registered` es contenido gratuito que pide
     * cuenta, y `required_paid` es contenido de pago. Tratarlas igual daba un
     * mensaje de premium a contenido que en la plataforma se ve gratis.
     */
    private fun HttpStatusException.toBlockReason(): BlockReason = when (apiError) {
        "required_registered", "required_registered_user" -> BlockReason.LOGIN_REQUIRED
        "required_paid", "required_paid_user" -> BlockReason.SUBSCRIPTION_REQUIRED
        "unauthorized", "invalid_session", "invalid_grant", "invalid_credentials" -> BlockReason.LOGIN_REQUIRED
        else -> when (statusCode) {
            401 -> BlockReason.LOGIN_REQUIRED
            // 403 sin código de la API: no queda nada reproducible en claro.
            else -> BlockReason.NO_SOURCE
        }
    }
}
