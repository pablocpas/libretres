package es.libretres

import android.content.Context
import es.libretres.data.AccountService
import es.libretres.data.AppSettings
import es.libretres.data.AppUpdates
import es.libretres.data.AtresplayerJsonParser
import es.libretres.data.DefaultCatalogRepository
import es.libretres.data.DefaultPlaybackRepository
import es.libretres.data.DeepLinkResolver
import es.libretres.data.Favorites
import es.libretres.data.DeviceProfile
import es.libretres.data.OfficialClient
import es.libretres.data.OfficialPlayerQuery
import es.libretres.data.OfficialVersionCheck
import es.libretres.data.RawDocumentCache
import es.libretres.data.SafeHttpsClient
import es.libretres.data.SessionCookieJar
import es.libretres.data.SessionRepository
import es.libretres.data.WatchHistory
import es.libretres.domain.AtresplayerHostPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.CookieJar
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val hostPolicy = AtresplayerHostPolicy()

    /** Cookie de sesión (`A3PSID`), persistida en el almacenamiento privado de la app. */
    val sessionCookieJar = SessionCookieJar(context.filesDir.resolve("session-cookies.json"))

    /** Único cliente de red de la app: lo comparten catálogo, reproducción e imágenes. */
    val okHttpClient: OkHttpClient = SafeHttpsClient.buildOkHttpClient(hostPolicy, sessionCookieJar)

    /**
     * Imágenes: como las pide la oficial (Glide), con su User-Agent y sin cookies: la
     * de sesión no viaja a `imagenes.atresplayer.com`.
     */
    val imageHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .addInterceptor { chain ->
            val agent = OfficialClient.imageUserAgent
            chain.proceed(
                if (agent == null) chain.request()
                else chain.request().newBuilder().header("User-Agent", agent).build(),
            )
        }
        .build()
    private val device = DeviceProfile.of(context)

    /**
     * Qué versión de la app oficial presentar: la guardada se adopta ya, antes de la
     * primera petición, y se vuelve a consultar al arrancar.
     */
    private val officialVersion = OfficialVersionCheck(context, okHttpClient, device)
    private val httpClient = SafeHttpsClient(okHttpClient, hostPolicy)
    private val parser = AtresplayerJsonParser()

    val documentCache = RawDocumentCache(context.cacheDir.resolve("catalog"))
    val catalogRepository = DefaultCatalogRepository(
        httpClient = httpClient,
        parser = parser,
        cache = documentCache,
    )
    val playbackRepository = DefaultPlaybackRepository(
        catalogRepository,
        parser,
        OfficialPlayerQuery(catalogRepository, device),
    )
    val settings = AppSettings(context)
    /** Versiones nuevas desde GitHub Releases, con un cliente propio limitado a GitHub. */
    val updates = AppUpdates(context, okHttpClient, settings)
    val deepLinkResolver = DeepLinkResolver(catalogRepository)
    val watchHistory = WatchHistory(context.filesDir.resolve("watch-history.json"))
    val favorites = Favorites(context.filesDir.resolve("favorites.json"))

    val session = SessionRepository(sessionCookieJar, AccountService(httpClient))

    /**
     * La sesión guardada se recupera nada más arrancar: si tarda, la primera
     * reproducción de contenido que pide cuenta fallaría sin motivo.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch { session.restore() }
        scope.launch { officialVersion.refresh() }
    }
}
