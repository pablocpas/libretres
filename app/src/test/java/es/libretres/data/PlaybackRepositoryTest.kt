package es.libretres.data

import es.libretres.domain.BlockReason
import es.libretres.domain.ContentKind
import es.libretres.domain.PlaybackDecision
import es.libretres.domain.Visibility
import es.libretres.testing.FakeCatalogRepository
import es.libretres.testing.sampleItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRepositoryTest {
    private val catalog = FakeCatalogRepository()
    private val repository = DefaultPlaybackRepository(catalog, AtresplayerJsonParser())

    private val episode = sampleItem(id = "ep-1", kind = ContentKind.EPISODE)

    @Test
    fun `un episodio gratuito devuelve la fuente HLS en claro`() = runTest {
        catalog.playback = PLAYER_HLS

        val decision = repository.resolve(episode) as PlaybackDecision.Ready

        assertEquals("https://nogeovod-fy.atresplayer.com/x/playlist.m3u8", decision.uri)
        assertEquals("application/vnd.apple.mpegurl", decision.mimeType)
        assertEquals("ep-1", decision.historyKey)
        assertTrue(!decision.isLive)
    }

    @Test
    fun `se prefiere HLS aunque DASH venga antes`() = runTest {
        catalog.playback = PLAYER_BOTH
        val decision = repository.resolve(episode) as PlaybackDecision.Ready
        assertEquals("https://nogeovod-fy.atresplayer.com/x/playlist.m3u8", decision.uri)
    }

    @Test
    fun `un contenido solo con DRM se bloquea`() = runTest {
        catalog.playback = PLAYER_DRM
        val decision = repository.resolve(episode)
        assertEquals(PlaybackDecision.Blocked(BlockReason.DRM_PROTECTED), decision)
    }

    @Test
    fun `sin fuentes se bloquea sin fuente`() = runTest {
        catalog.playback = """{"id":"ep-1","sources":[]}"""
        assertEquals(PlaybackDecision.Blocked(BlockReason.NO_SOURCE), repository.resolve(episode))
    }

    @Test
    fun `un 403 required_paid es suscripción requerida`() = runTest {
        catalog.failWith = HttpStatusException(403, "required_paid")
        assertEquals(PlaybackDecision.Blocked(BlockReason.SUBSCRIPTION_REQUIRED), repository.resolve(episode))
    }

    @Test
    fun `un 403 required_registered es cuenta requerida, no premium`() = runTest {
        // El contenido gratuito que pide cuenta se servía con el mensaje de premium.
        catalog.failWith = HttpStatusException(403, "required_registered")
        assertEquals(PlaybackDecision.Blocked(BlockReason.LOGIN_REQUIRED), repository.resolve(episode))
    }

    @Test
    fun `un 403 sin código de la API no se confunde con premium`() = runTest {
        catalog.failWith = HttpStatusException(403)
        assertEquals(PlaybackDecision.Blocked(BlockReason.NO_SOURCE), repository.resolve(episode))
    }

    @Test
    fun `un 401 de la API es sesión requerida`() = runTest {
        catalog.failWith = HttpStatusException(401)
        assertEquals(PlaybackDecision.Blocked(BlockReason.LOGIN_REQUIRED), repository.resolve(episode))
    }

    @Test
    fun `una sesión caducada se trata como cuenta requerida`() = runTest {
        catalog.failWith = HttpStatusException(401, "invalid_session")
        assertEquals(PlaybackDecision.Blocked(BlockReason.LOGIN_REQUIRED), repository.resolve(episode))
    }

    @Test
    fun `un directo en curso usa la señal en vivo y ofrece start over`() = runTest {
        catalog.playback = PLAYER_LIVE
        val live = sampleItem(id = "ch-1", kind = ContentKind.LIVE).copy(
            live = es.libretres.domain.LiveInfo(startsAtMillis = 1L, endsAtMillis = System.currentTimeMillis() + 3_600_000L),
        )

        val decision = repository.resolve(live) as PlaybackDecision.Ready

        assertEquals("https://atres-live.atresplayer.com/live.m3u8", decision.uri)
        assertEquals("https://atres-live.atresplayer.com/startover.m3u8", decision.startOverUri)
        assertTrue(decision.isLive)
        assertEquals("un directo no guarda progreso", null, decision.historyKey)
    }

    @Test
    fun `pedir start over devuelve la señal desde el principio`() = runTest {
        catalog.playback = PLAYER_LIVE
        val live = sampleItem(id = "ch-1", kind = ContentKind.LIVE)
        val decision = repository.resolve(live, startOver = true) as PlaybackDecision.Ready
        assertEquals("https://atres-live.atresplayer.com/startover.m3u8", decision.uri)
    }

    @Test
    fun `un directo bloqueado geográficamente no llega a pedir el manifiesto`() = runTest {
        val blocked = sampleItem(id = "ch-1", kind = ContentKind.LIVE).copy(
            live = es.libretres.domain.LiveInfo(geoblocked = true),
        )
        assertEquals(PlaybackDecision.Blocked(BlockReason.GEO_RESTRICTED), repository.resolve(blocked))
        assertTrue(catalog.requests.isEmpty())
    }

    @Test
    fun `un directo todavía no empezado se bloquea`() = runTest {
        val upcoming = sampleItem(id = "ch-1", kind = ContentKind.LIVE).copy(
            live = es.libretres.domain.LiveInfo(startsAtMillis = System.currentTimeMillis() + 3_600_000L),
        )
        assertEquals(PlaybackDecision.Blocked(BlockReason.NOT_STARTED_YET), repository.resolve(upcoming))
    }

    @Test
    fun `el endpoint se compone con el tipo cuando la ficha no lo trajo`() = runTest {
        repository.resolve(sampleItem(id = "ep-9", kind = ContentKind.EPISODE))
        assertEquals("https://api.atresplayer.com/player/v1/episode/ep-9", catalog.requests.first())

        repository.resolve(sampleItem(id = "v-9", kind = ContentKind.VIDEO))
        assertEquals("https://api.atresplayer.com/player/v1/video/v-9", catalog.requests.last())

        repository.resolve(sampleItem(id = "r-9", kind = ContentKind.RECORDING))
        assertEquals("https://api.atresplayer.com/player/v1/recording/r-9", catalog.requests.last())
    }

    @Test
    fun `un formato no es reproducible directamente`() = runTest {
        catalog.playback = PLAYER_HLS
        val format = sampleItem(id = "f-1", kind = ContentKind.FORMAT)
        assertEquals(PlaybackDecision.Blocked(BlockReason.NO_SOURCE), repository.resolve(format))
    }

    @Test
    fun `una grabación no guarda progreso`() = runTest {
        catalog.playback = PLAYER_HLS
        val recording = sampleItem(id = "rec-1", kind = ContentKind.RECORDING)
        val decision = repository.resolve(recording) as PlaybackDecision.Ready
        assertEquals(null, decision.historyKey)
    }

    @Test
    fun `un contenido premium declarado en la ficha se puede distinguir`() {
        val premium = sampleItem().copy(visibility = Visibility.PREMIUM)
        assertTrue(premium.requiresSubscription)
    }

    private companion object {
        const val PLAYER_HLS = """{"id":"ep-1","titulo":"Capítulo","live":false,
            "sources":[{"type":"application/vnd.apple.mpegurl","src":"https://nogeovod-fy.atresplayer.com/x/playlist.m3u8"}]}"""

        const val PLAYER_BOTH = """{"id":"ep-1","live":false,"sources":[
            {"type":"application/dash+xml","src":"https://voddash-fy.atresplayer.com/x/manifest.mpd"},
            {"type":"application/vnd.apple.mpegurl","src":"https://nogeovod-fy.atresplayer.com/x/playlist.m3u8"}]}"""

        const val PLAYER_DRM = """{"id":"ep-1","live":false,"sources":[
            {"type":"application/dash+xml","src":"https://voddash-fy.atresplayer.com/x/manifest.mpd",
             "drm":{"widevine":"https://license/widevine"}}]}"""

        const val PLAYER_LIVE = """{"id":"ch-1","titulo":"Canal 1","live":true,
            "sourcesLive":[{"type":"application/vnd.apple.mpegurl","src":"https://atres-live.atresplayer.com/live.m3u8"}],
            "sourcesStartOver":[{"type":"application/vnd.apple.mpegurl","src":"https://atres-live.atresplayer.com/startover.m3u8"}]}"""
    }
}
