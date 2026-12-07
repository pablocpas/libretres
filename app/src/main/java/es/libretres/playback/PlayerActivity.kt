package es.libretres.playback

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import es.libretres.LibreTresApplication
import es.libretres.R
import es.libretres.domain.CatalogItem
import es.libretres.domain.PlaybackDecision
import es.libretres.domain.PlaybackSourcePolicy
import es.libretres.ui.theme.LibreTresTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reproductor de vídeo. Es una actividad efímera sobre el `MediaSessionService`:
 * la sesión es de la app (notificación, PiP y reproducción en segundo plano), y
 * aquí solo se monta la vista y se le engancha el controlador.
 *
 * Hereda la estructura del reproductor de OpenRTVE, sin lo que no aplica aquí: no
 * hay DRM (solo se reproducen fuentes en claro), no hay radio ni pódcast (todo el
 * catálogo con audio es vídeo) y la API no publica la geometría de las miniaturas,
 * así que la barra no muestra previsualizaciones al arrastrar.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var errorRes by mutableStateOf<Int?>(null)
    private var inPictureInPicture by mutableStateOf(false)
    private var locked by mutableStateOf(false)
    private var showUnlock by mutableStateOf(false)
    private var feedback by mutableStateOf<GestureFeedback?>(null)
    private var title by mutableStateOf("")
    /** Solo no nulo mientras se reproduce un directo. */
    private var liveState by mutableStateOf<LiveState?>(null)
    private var menu by mutableStateOf<PlayerMenu?>(null)
    private var nextItem by mutableStateOf<CatalogItem?>(null)
    private var nextCountdown by mutableStateOf<Int?>(null)
    private var showNext by mutableStateOf(false)
    private var extrasJob: Job? = null
    private var liveTicker: Job? = null
    private var startJob: Job? = null
    private var request: PlaybackRequest? = null
    internal var playerView: PlayerView? = null

    /** Estado del directo: en el borde en vivo o rezagado dentro de la ventana DVR. */
    internal data class LiveState(val atLiveEdge: Boolean)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val playerListener = object : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            title = mediaMetadata.title?.toString().orEmpty()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = refreshLiveState()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = refreshLiveState()

        override fun onIsPlayingChanged(isPlaying: Boolean) = refreshLiveState()

        override fun onTracksChanged(tracks: Tracks) {
            if (menu != null) controller?.let { menu = buildPlayerMenu(this@PlayerActivity, it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && nextItem != null && settings.current.autoplayNext) playNext()
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = controller ?: return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                // Contrato documentado: reconstruir el item y volver al borde en directo.
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            errorRes = error.toMessageRes()
        }
    }

    private val settings get() = (application as LibreTresApplication).container.settings
    private val history get() = (application as LibreTresApplication).container.watchHistory
    private val container get() = (application as LibreTresApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        request = PlaybackRequest.from(intent)
        applyPresentation()

        setContent {
            LibreTresTheme {
                PlaybackScreen(
                    controller = controller,
                    errorRes = errorRes,
                    title = title,
                    liveState = liveState,
                    onGoLive = { controller?.seekToDefaultPosition() },
                    menu = menu,
                    onOpenMenu = { controller?.let { menu = buildPlayerMenu(this, it) } },
                    onSelectOption = { option ->
                        controller?.let { mediaController ->
                            option.apply(mediaController)
                            menu = buildPlayerMenu(this, mediaController)
                        }
                    },
                    onCloseMenu = { menu = null },
                    nextTitle = nextItem?.takeIf { showNext }?.title,
                    nextCountdown = nextCountdown,
                    onPlayNext = ::playNext,
                    controlsEnabled = !inPictureInPicture && !locked,
                    locked = locked,
                    showUnlock = showUnlock && !inPictureInPicture,
                    feedback = feedback,
                    canPictureInPicture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && canEnterPictureInPicture(),
                    onBack = ::finish,
                    onPictureInPicture = ::enterPictureInPictureNow,
                    onLock = { locked = true; showUnlock = true },
                    onUnlock = { locked = false; showUnlock = false },
                    onLockedTap = { showUnlock = true },
                    onFeedback = { feedback = it },
                    onUnlockShown = { showUnlock = false },
                )
            }
        }
        connect()
    }

    /**
     * En TV el mando envía teclas a la vista con foco, que suele ser la raíz de
     * Compose: se reenvían al PlayerView para que muestre los controles y, una vez
     * visibles, el foco pasa a sus botones.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (menu != null) return super.onKeyDown(keyCode, event)
        val view = playerView
        if (view != null && !locked && view.useController && view.dispatchKeyEvent(event)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = PlaybackRequest.from(intent)
        errorRes = null
        applyPresentation()
        controller?.let(::startRequested)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            canEnterPictureInPicture() &&
            settings.current.pictureInPictureOnLeave &&
            controller?.isPlaying == true
        ) {
            enterPictureInPictureMode(pictureInPictureParams().build())
        }
    }

    /**
     * Comportamiento estándar de un reproductor de vídeo: al salir de la pantalla
     * se pausa, y al cerrarla (atrás, o cerrar la ventana PiP) se detiene y vacía
     * la sesión.
     */
    override fun onStop() {
        super.onStop()
        saveProgress()
        val player = controller ?: return
        val inPictureInPicture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        // Un pódcast sigue sonando con su notificación mientras el ajuste lo permita;
        // el vídeo se pausa al salir, como en cualquier reproductor.
        val keepPlaying = request?.isAudio == true && settings.current.backgroundAudio
        if (keepPlaying) return
        when {
            isFinishing -> {
                player.stop()
                player.clearMediaItems()
            }
            !inPictureInPicture -> player.pause()
        }
    }

    override fun onDestroy() {
        extrasJob?.cancel()
        liveTicker?.cancel()
        startJob?.cancel()
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        super.onDestroy()
    }

    private fun connect() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { connected ->
                        connected.addListener(playerListener)
                        title = connected.mediaMetadata.title?.toString().orEmpty()
                        applyTrackPreferences(connected)
                        controller = connected
                        startRequested(connected)
                        liveTicker = lifecycleScope.launch {
                            var ticks = 0
                            while (true) {
                                delay(LIVE_TICK_MS)
                                refreshLiveState()
                                refreshNextState()
                                if (++ticks % PROGRESS_SAVE_EVERY_TICKS == 0 && controller?.isPlaying == true) {
                                    saveProgress()
                                }
                            }
                        }
                    }
                    .onFailure { errorRes = R.string.player_error_connect }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    /**
     * Solo carga el item si difiere del que ya tiene la sesión: al rotar, entrar en
     * PiP o volver desde la notificación se reanuda en vez de empezar de cero.
     */
    private fun startRequested(player: MediaController) {
        val request = request
        if (request == null) {
            if (player.currentMediaItem == null) errorRes = R.string.player_error_nothing
            return
        }
        if (player.currentMediaItem?.mediaId == request.mediaId) {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            return
        }
        loadExtras(request)
        startJob?.cancel()
        startJob = lifecycleScope.launch { play(player, request.toMediaItem()) }
    }

    /**
     * Arranca el item reanudando donde se dejó, salvo que el usuario haya pedido
     * empezar de cero. Un directo se sitúa en el presente: la ventana DVR no marca
     * el inicio del programa en curso.
     */
    private fun play(player: MediaController, item: MediaItem) {
        errorRes = null
        applyTrackPreferences(player)
        val current = request
        val resumeAt = current?.takeUnless { it.restart || it.isLive }?.historyKey
            ?.let { history.entryFor(it)?.takeIf { entry -> entry.inProgress }?.positionMs }
            ?: 0L
        if (resumeAt > 0) player.setMediaItem(item, resumeAt) else player.setMediaItem(item)
        player.prepare()
        player.play()
        if (current?.isLive == true) player.seekToDefaultPosition()
    }

    private fun applyTrackPreferences(player: MediaController) {
        val prefs = settings.current
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply {
                if (prefs.maxVideoHeight > 0) {
                    setMaxVideoSize(Int.MAX_VALUE, prefs.maxVideoHeight)
                } else {
                    clearVideoSizeConstraints()
                }
                // Los manifiestos de atresplayer traen pistas de subtítulos marcadas
                // como preferentes, así que hay que apagarlas explícitamente: si no,
                // salían puestas en cualquier reproducción.
                setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !prefs.subtitlesByDefault)
                if (prefs.subtitlesByDefault) setPreferredTextLanguages("es", "spa")
            }
            .build()
    }

    /** El siguiente episodio: un extra que no bloquea la reproducción. */
    private fun loadExtras(request: PlaybackRequest) {
        extrasJob?.cancel()
        nextItem = null
        showNext = false
        nextCountdown = null
        val episodeId = request.nextEpisodeOf ?: return
        extrasJob = lifecycleScope.launch {
            nextItem = try {
                container.catalogRepository.loadNextEpisode(episodeId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun refreshNextState() {
        val player = controller ?: return
        val next = nextItem
        if (next == null || player.isCurrentMediaItemLive || player.duration == C.TIME_UNSET) {
            showNext = false
            return
        }
        val remaining = player.duration - player.currentPosition
        showNext = remaining in 0..NEXT_PROMPT_BEFORE_END_MS
        nextCountdown = if (showNext && settings.current.autoplayNext) {
            (remaining / 1_000L).toInt().coerceAtLeast(0)
        } else {
            null
        }
    }

    private fun playNext() {
        val next = nextItem ?: return
        val player = controller ?: return
        // La resolución del manifiesto es de red: se pide justo antes de reproducir.
        startJob?.cancel()
        startJob = lifecycleScope.launch {
            val decision = container.playbackRepository.resolve(next) as? PlaybackDecision.Ready ?: return@launch
            history.register(next)
            request = PlaybackRequest.from(decision, next, restart = false)
            errorRes = null
            showNext = false
            nextCountdown = null
            nextItem = null
            applyPresentation()
            startRequested(player)
        }
    }

    private fun refreshLiveState() {
        val player = controller ?: return
        liveState = if (player.isCurrentMediaItemLive) {
            LiveState(
                atLiveEdge = player.currentLiveOffset in 0..LIVE_EDGE_TOLERANCE_MS ||
                    player.currentLiveOffset == C.TIME_UNSET,
            )
        } else {
            null
        }
    }

    /** Guarda la posición para "Seguir viendo"; el ticker lo llama cada 10 s y onStop al salir. */
    private fun saveProgress() {
        val player = controller ?: return
        val key = request?.historyKey ?: return
        if (player.isCurrentMediaItemLive) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0 || player.currentPosition <= 0) return
        history.updateProgress(key, player.currentPosition, duration)
    }

    private fun applyPresentation() {
        val isVideo = request?.isAudio == false
        // Solo el audio sigue en segundo plano con notificación; el vídeo no la necesita.
        if (request?.isAudio == true) requestNotificationPermissionIfNeeded()
        // El vídeo ocupa la pantalla; las barras del sistema vuelven al deslizar.
        // El audio mantiene las barras visibles.
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        if (isVideo) {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
        refreshPictureInPictureParams()
    }

    /**
     * Parámetros de PiP para el sistema: entrada automática al salir y, con la vista
     * ya medida, el recuadro del vídeo como origen para que la transición salga de él.
     */
    internal fun refreshPictureInPictureParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        setPictureInPictureParams(
            pictureInPictureParams()
                .setAutoEnterEnabled(canEnterPictureInPicture() && settings.current.pictureInPictureOnLeave)
                .setSeamlessResizeEnabled(false)
                .build(),
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pictureInPictureParams(): PictureInPictureParams.Builder =
        PictureInPictureParams.Builder()
            .setAspectRatio(if (request?.isVertical == true) Rational(9, 16) else Rational(16, 9))
            .apply {
                val rect = Rect()
                if (playerView?.videoSurfaceView?.getGlobalVisibleRect(rect) == true) setSourceRectHint(rect)
            }

    /**
     * La PiP existe desde Android 7 y no tiene sentido para audio: un pódcast se
     * queda sonando en segundo plano, no en una ventana flotante.
     */
    @RequiresApi(Build.VERSION_CODES.N)
    private fun canEnterPictureInPicture(): Boolean =
        request?.isAudio == false &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun enterPictureInPictureNow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && canEnterPictureInPicture()) {
            enterPictureInPictureMode(pictureInPictureParams().build())
        }
    }

    @StringRes
    private fun PlaybackException.toMessageRes(): Int {
        val httpStatus = (cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return when {
            httpStatus == 401 -> R.string.player_error_connect
            // Un 403 del CDN es geobloqueo: la firma del manifiesto lleva el país.
            // El contenido que pide cuenta o suscripción se bloquea antes, al pedir
            // el manifiesto a la API, y allí sí se distingue por el campo `error`.
            httpStatus == 403 -> R.string.player_error_geo
            httpStatus == 404 || httpStatus == 410 -> R.string.player_error_not_found
            errorCode in PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED..PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                R.string.player_error_offline
            errorCode in PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED..PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                R.string.player_error_not_found
            else -> R.string.player_error_generic
        }
    }

    companion object {
        private const val EXTRA_URI = "playback_uri"
        private const val EXTRA_MIME_TYPE = "playback_mime_type"
        private const val EXTRA_TITLE = "playback_title"
        private const val EXTRA_HISTORY_KEY = "playback_history_key"
        private const val EXTRA_NEXT_EPISODE_OF = "playback_next_episode_of"
        private const val EXTRA_LIVE = "playback_live"
        private const val EXTRA_AUDIO = "playback_audio"
        private const val EXTRA_VERTICAL = "playback_vertical"
        private const val EXTRA_RESTART = "playback_restart"

        private const val LIVE_TICK_MS = 1_000L
        private const val PROGRESS_SAVE_EVERY_TICKS = 10
        private const val LIVE_EDGE_TOLERANCE_MS = 20_000L
        private const val NEXT_PROMPT_BEFORE_END_MS = 20_000L

        fun intent(
            context: Context,
            decision: PlaybackDecision.Ready,
            item: CatalogItem,
            restart: Boolean = false,
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_URI, decision.uri)
            putExtra(EXTRA_MIME_TYPE, decision.mimeType)
            putExtra(EXTRA_TITLE, decision.title.ifBlank { item.title })
            putExtra(EXTRA_HISTORY_KEY, decision.historyKey)
            putExtra(EXTRA_NEXT_EPISODE_OF, decision.nextEpisodeOf)
            putExtra(EXTRA_LIVE, decision.isLive)
            putExtra(EXTRA_AUDIO, decision.isAudio)
            putExtra(EXTRA_VERTICAL, decision.isVertical)
            putExtra(EXTRA_RESTART, restart)
        }
    }

    /** Todo lo que el reproductor necesita para montar el item en la sesión. */
    private data class PlaybackRequest(
        val uri: String,
        /** Ya traducido al MIME que entiende Media3; `null` deja que lo deduzca de la URL. */
        val media3MimeType: String?,
        val title: String,
        val historyKey: String?,
        /** Emisión cuyo "siguiente" hay que buscar, si procede. */
        val nextEpisodeOf: String?,
        val isLive: Boolean,
        val isAudio: Boolean,
        val isVertical: Boolean,
        val restart: Boolean,
    ) {
        /**
         * El `restart` entra en el identificador a propósito: empezar de cero el
         * mismo vídeo que ya está en la sesión tiene que recargarlo, no reanudarlo.
         */
        val mediaId: String get() = "$uri|$restart"

        fun toMediaItem(): MediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMimeType(media3MimeType)
            .setMediaId(mediaId)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()

        companion object {
            fun from(decision: PlaybackDecision.Ready, item: CatalogItem, restart: Boolean = false) = PlaybackRequest(
                uri = decision.uri,
                media3MimeType = PlaybackSourcePolicy.media3MimeType(decision.mimeType),
                title = decision.title.ifBlank { item.title },
                historyKey = decision.historyKey,
                nextEpisodeOf = decision.nextEpisodeOf,
                isLive = decision.isLive,
                isAudio = decision.isAudio,
                isVertical = decision.isVertical,
                restart = restart,
            )

            fun from(intent: Intent): PlaybackRequest? {
                val uri = intent.getStringExtra(EXTRA_URI)?.takeIf(String::isNotBlank) ?: return null
                val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)?.takeIf(String::isNotBlank) ?: return null
                return PlaybackRequest(
                    uri = uri,
                    // Se traduce también aquí: el extra puede venir de un intent antiguo.
                    media3MimeType = PlaybackSourcePolicy.media3MimeType(mimeType),
                    title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                    historyKey = intent.getStringExtra(EXTRA_HISTORY_KEY),
                    nextEpisodeOf = intent.getStringExtra(EXTRA_NEXT_EPISODE_OF),
                    isLive = intent.getBooleanExtra(EXTRA_LIVE, false),
                    isAudio = intent.getBooleanExtra(EXTRA_AUDIO, false),
                    isVertical = intent.getBooleanExtra(EXTRA_VERTICAL, false),
                    restart = intent.getBooleanExtra(EXTRA_RESTART, false),
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlaybackScreen(
    controller: MediaController?,
    @StringRes errorRes: Int?,
    title: String,
    liveState: PlayerActivity.LiveState?,
    onGoLive: () -> Unit,
    menu: PlayerMenu?,
    onOpenMenu: () -> Unit,
    onSelectOption: (PlayerOption) -> Unit,
    onCloseMenu: () -> Unit,
    nextTitle: String?,
    nextCountdown: Int?,
    onPlayNext: () -> Unit,
    controlsEnabled: Boolean,
    locked: Boolean,
    showUnlock: Boolean,
    feedback: GestureFeedback?,
    canPictureInPicture: Boolean,
    onBack: () -> Unit,
    onPictureInPicture: () -> Unit,
    onLock: () -> Unit,
    onUnlock: () -> Unit,
    onLockedTap: () -> Unit,
    onFeedback: (GestureFeedback?) -> Unit,
    onUnlockShown: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black),
    ) {
        when {
            errorRes != null -> Text(
                text = stringResource(errorRes),
                color = ComposeColor.White,
                modifier = Modifier.padding(24.dp),
            )
            controller == null -> CircularProgressIndicator()
            else -> AndroidView(
                factory = { context ->
                    val view = LayoutInflater.from(context)
                        .inflate(R.layout.player_view, FrameLayout(context), false) as PlayerView
                    val activity = context as PlayerActivity
                    view.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                        if (l != oldL || t != oldT || r != oldR || b != oldB) activity.refreshPictureInPictureParams()
                    }
                    view.findViewById<ImageButton>(R.id.player_back).setOnClickListener { onBack() }
                    view.findViewById<ImageButton>(R.id.player_lock).setOnClickListener {
                        view.hideController()
                        onLock()
                    }
                    view.findViewById<ImageButton>(R.id.player_pip).apply {
                        visibility = if (canPictureInPicture) View.VISIBLE else View.GONE
                        setOnClickListener { onPictureInPicture() }
                    }
                    view.findViewById<ImageButton>(R.id.player_settings).setOnClickListener {
                        view.hideController()
                        onOpenMenu()
                    }
                    view.findViewById<ImageButton>(R.id.player_next).setOnClickListener { onPlayNext() }
                    view.findViewById<ImageButton>(R.id.player_aspect).setOnClickListener {
                        view.resizeMode = if (view.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                    activity.playerView = view
                    view.setOnTouchListener(
                        PlayerGestures(
                            playerView = view,
                            window = activity.window,
                            isLocked = { !view.useController },
                            onLockedTap = onLockedTap,
                            onFeedback = onFeedback,
                        ),
                    )
                    view
                },
                update = { view ->
                    view.player = controller
                    view.findViewById<TextView>(R.id.player_title).text = title
                    view.useController = controlsEnabled && menu == null
                    if (!controlsEnabled || menu != null) view.hideController()
                    view.findViewById<ImageButton>(R.id.player_next).visibility =
                        if (nextTitle != null) View.VISIBLE else View.GONE
                    // Directo: sin tiempos absolutos (la ventana DVR no es una duración)
                    // y con indicador, rojo en el borde en vivo y gris si se ha quedado atrás.
                    val live = view.findViewById<TextView>(R.id.player_live)
                    val isLive = liveState != null
                    view.findViewById<TextView>(androidx.media3.ui.R.id.exo_position).visibility =
                        if (isLive) View.GONE else View.VISIBLE
                    view.findViewById<TextView>(androidx.media3.ui.R.id.exo_duration).visibility =
                        if (isLive) View.GONE else View.VISIBLE
                    live.visibility = if (isLive) View.VISIBLE else View.GONE
                    if (liveState != null) {
                        live.setText(if (liveState.atLiveEdge) R.string.player_live else R.string.player_go_live)
                        live.alpha = if (liveState.atLiveEdge) 1f else 0.6f
                        live.setOnClickListener { if (!liveState.atLiveEdge) onGoLive() }
                    }
                },
                onRelease = { view ->
                    view.player = null
                    (view.context as? PlayerActivity)?.playerView = null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (nextTitle != null && menu == null) {
            NextEpisodeCard(nextTitle, nextCountdown, onPlayNext)
        }
        menu?.let {
            BackHandler(onBack = onCloseMenu)
            PlayerSettingsPanel(it, onSelectOption, onCloseMenu)
        }
        feedback?.let { effect ->
            GestureFeedbackLabel(
                text = when (effect) {
                    is GestureFeedback.Brightness -> stringResource(R.string.player_brightness, effect.percent)
                    is GestureFeedback.Volume -> stringResource(R.string.player_volume, effect.percent)
                },
            )
        }
        if (locked && showUnlock) {
            LaunchedEffect(showUnlock) {
                delay(UNLOCK_VISIBLE_MS)
                onUnlockShown()
            }
            IconButton(
                onClick = onUnlock,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .background(ComposeColor.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_unlock),
                    contentDescription = stringResource(R.string.player_unlock),
                    tint = ComposeColor.White,
                )
            }
        }
    }
}

private const val UNLOCK_VISIBLE_MS = 3_000L
