package es.libretres.ui.tv

import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.LiveInfo
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.metaLine
import es.libretres.ui.mobile.LoadMoreOnGridScrollEnd
import es.libretres.ui.mobile.colorFromHex
import es.libretres.ui.scheduleLabel
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.delay
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.CompositionLocalProvider
import es.libretres.ui.FavoriteToggle
import androidx.tv.material3.Icon
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.Icons

/**
 * Si la pantalla ya dio su foco inicial. Es estado de la pantalla, no del elemento
 * que lo pide: un elemento de una lista perezosa sale de la composición al hacer
 * scroll y, al volver (también cuando la lista lo compone para buscar adónde
 * mover el foco), traía un "foco inicial" nuevo que se lo quitaba al usuario.
 */
@Stable
internal class ScreenInitialFocus {
    var granted by mutableStateOf(false)
}

private val LocalScreenInitialFocus = staticCompositionLocalOf<ScreenInitialFocus?> { null }

/** Un foco inicial por pantalla (o diálogo): se crea al entrar y se olvida al salir. */
@Composable
internal fun ProvideScreenInitialFocus(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalScreenInitialFocus provides remember { ScreenInitialFocus() }, content = content)
}

/**
 * Pide el foco al entrar en la pantalla. Sin esto, al abrir un destino desde el
 * drawer el foco se queda en el drawer y la pantalla parece "muerta". Con
 * [enabled] a `false` (un botón aún deshabilitado) espera a que se pueda enfocar.
 * Solo lo obtiene el primero que lo consigue en cada pantalla.
 */
@Composable
internal fun Modifier.initialFocus(enabled: Boolean = true): Modifier {
    val screen = LocalScreenInitialFocus.current ?: remember { ScreenInitialFocus() }
    val requester = remember { FocusRequester() }
    LaunchedEffect(screen, enabled) {
        if (enabled) requestFocusUntilGranted(requester) { screen.granted }
    }
    return onFocusChanged { if (it.hasFocus) screen.granted = true }.focusRequester(requester)
}

/**
 * Pide el foco hasta que llega, durante un instante. Al abrir la app, Android da su
 * foco inicial (al menú lateral) cuando la ventana gana el foco, después de la
 * primera composición: una sola petición se perdía. [granted] lo confirma quien
 * observa el foco de verdad, no el que la petición no lance excepción.
 */
internal suspend fun requestFocusUntilGranted(requester: FocusRequester, granted: () -> Boolean) {
    repeat(FOCUS_ATTEMPTS) {
        if (granted()) return
        // El destino puede ser un ítem perezoso: se espera a que esté compuesto y medido.
        withFrameNanos { }
        runCatching { requester.requestFocus() }
        delay(FOCUS_RETRY_MS)
    }
}

private const val FOCUS_ATTEMPTS = 20
private const val FOCUS_RETRY_MS = 60L

/**
 * Para lo que se abre con una pulsación larga de OK (los menús contextuales).
 * Al aparecer, el botón del mando sigue pulsado: llegan más repeticiones y, al
 * soltarlo, un KEY_UP que tv-material convierte en clic del botón que acaba de
 * recibir el foco. El menú se cerraba solo y elegía la primera opción.
 * Hasta una pulsación nueva (KEY_DOWN sin repetición) se descartan los eventos de OK.
 */
@Composable
internal fun Modifier.ignoreHeldSelectKey(): Modifier {
    val armed = remember { booleanArrayOf(false) }
    return onPreviewKeyEvent { event ->
        if (event.key !in SelectKeys) return@onPreviewKeyEvent false
        if (!armed[0] && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) armed[0] = true
        !armed[0]
    }
}

private val SelectKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/* Guía de diseño de TV: márgenes de overscan de 48 dp en horizontal y 27 dp en vertical. */
internal val TvHorizontalMargin = 48.dp
internal val TvVerticalMargin = 27.dp
internal val TvRowPadding = PaddingValues(horizontal = TvHorizontalMargin)
internal val TvCardShape = RoundedCornerShape(12.dp)
internal val TvLandscapeWidth = 260.dp
internal val TvPosterWidth = 150.dp
internal val TvSquareWidth = 180.dp
internal val TvMosaicWidth = 320.dp
internal val TvHeroWidth = 380.dp
internal val TvRowGap = 24.dp

/** Degradado de las tarjetas con el título sobre la imagen. */
internal val TvTitleScrim = Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))

/** Ancho de tarjeta en TV, algo mayor que en móvil para que el mando recorra menos. */
internal fun RowLayout.tvCardWidth(): Dp = when (this) {
    RowLayout.HERO, RowLayout.PROMOTION -> TvHeroWidth
    RowLayout.LANDSCAPE, RowLayout.RANKED -> TvLandscapeWidth
    RowLayout.MOSAIC -> TvMosaicWidth
    RowLayout.POSTER -> TvPosterWidth
    RowLayout.SQUARE, RowLayout.CHANNEL, RowLayout.CATEGORY -> TvSquareWidth
    RowLayout.NONE -> 0.dp
}

internal val RowLayout.isVerticalCard: Boolean get() = this == RowLayout.POSTER

/**
 * Superficie enfocable con la respuesta al foco que piden las guías de TV:
 * escala 1.08, borde claro y un ligero brillo. Es la base de todas las tarjetas.
 */
@Composable
internal fun TvFocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = TvCardShape,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    /** Pulsación larga del botón central del mando: el menú contextual de Google TV. */
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            focusedContainerColor = containerColor,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f, pressedScale = 1.08f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface), shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), elevation = 12.dp),
        ),
        modifier = modifier,
        content = content,
    )
}

@Composable
internal fun TvArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(modifier.background(MaterialTheme.colorScheme.surface)) {
        url?.let {
            AsyncImage(
                model = it,
                contentDescription = null,
                contentScale = contentScale,
                alignment = if (contentScale == ContentScale.Crop) Alignment.TopCenter else Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun TvProgressStrip(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(5.dp)
            .background(Color.White.copy(alpha = 0.35f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(5.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
internal fun TvChannelLogo(url: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        modifier = modifier
            .padding(8.dp)
            .height(24.dp)
            .width(80.dp),
    )
}

@Composable
internal fun TvLiveDot(modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(0xFFE53935)),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.kind_live),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFE53935),
        )
    }
}

@Composable
internal fun TvLiveBadge(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.kind_live).uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = modifier
            .padding(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFD32F2F))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
internal fun TvRankBadge(rank: Int, modifier: Modifier = Modifier) {
    Text(
        text = "$rank",
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
        color = Color.White,
        modifier = modifier
            .padding(start = 8.dp, bottom = 4.dp)
            .background(Color.Black.copy(alpha = 0.55f), TvCardShape)
            .padding(horizontal = 8.dp),
    )
}

/** Tarjeta de contenido según la presentación de la fila. El texto va debajo, fuera de la zona que escala. */
@Composable
internal fun TvItemCard(
    item: CatalogItem,
    layout: RowLayout,
    size: RowSize,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    /** Posición en un ranking ("Tendencias"); se pinta grande sobre la imagen. */
    rank: Int? = null,
    /** Sin él, el menú general de la tarjeta ("Mi lista", ficha); ver [itemMenuLongClick]. */
    onLongClick: (() -> Unit)? = null,
) {
    val live = item.live
    val bar = progress ?: item.progress
    val longClick = onLongClick ?: itemMenuLongClick(item)
    Column(modifier.width(layout.tvCardWidth())) {
        if (live == null) {
            val context = LocalContext.current
            TvFocusSurface(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().aspectRatio(layout.aspectRatio),
                onLongClick = longClick,
            ) {
                TvArtwork(item.imageFor(layout, size), Modifier.fillMaxSize())
                rank?.let { TvRankBadge(it, Modifier.align(Alignment.BottomStart)) }
                bar?.let { TvProgressStrip(it, Modifier.align(Alignment.BottomCenter)) }
                // Casilla de calendario cerrada: apagada y con candado.
                if (item.locked) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .matchParentSize()
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)),
                    ) {
                        androidx.tv.material3.Icon(
                            androidx.compose.material.icons.Icons.Filled.Lock,
                            contentDescription = stringResource(es.libretres.R.string.calendar_locked_generic),
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }
            }
            if (item.hideText) return@Column
            val second = (item.sticker ?: item.subtitle ?: item.metaLine(context)).takeIf { !layout.isVerticalCard }
            // Sin nada que escribir (una casilla de calendario), no se deja un hueco.
            if (item.title.isBlank() && second == null) return@Column
            Spacer(Modifier.height(12.dp))
            TvCardTitle(item.title, layout)
            second?.let { TvCardSubtitle(it) }
        } else {
            TvLiveItemCard(item, live, layout, size, onClick, rank)
        }
    }
}

/**
 * Cuerpo de la tarjeta de un directo. Solo aquí se lee el reloj compartido: así
 * el tick de 30 s recompone las tarjetas de directos y no todas las demás.
 */
@Composable
private fun ColumnScope.TvLiveItemCard(
    item: CatalogItem,
    live: LiveInfo,
    layout: RowLayout,
    size: RowSize,
    onClick: () -> Unit,
    rank: Int?,
) {
    val now = LocalNowMillis.current
    val context = LocalContext.current
    val onAir = live.isOnAirAt(now)
    val upcoming = live.isUpcomingAt(now)
    TvFocusSurface(onClick = onClick, modifier = Modifier.fillMaxWidth().aspectRatio(layout.aspectRatio)) {
        TvArtwork(item.imageFor(layout, size), Modifier.fillMaxSize())
        item.channelLogoUrl?.let { TvChannelLogo(it, Modifier.align(Alignment.TopStart)) }
        rank?.let { TvRankBadge(it, Modifier.align(Alignment.BottomStart)) }
        live.takeIf { onAir }?.progressAt(now)?.let { TvProgressStrip(it, Modifier.align(Alignment.BottomCenter)) }
    }
    if (item.hideText) return
    Spacer(Modifier.height(12.dp))
    if (upcoming) {
        live.scheduleLabel(context, now)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else if (onAir) {
        TvLiveDot()
    }
    TvCardTitle(item.liveFormatTitle ?: item.title, layout)
    if (!layout.isVerticalCard && !upcoming) {
        (item.episodeTitle?.takeIf { it != item.title } ?: item.channelTitle ?: item.subtitle)?.let { TvCardSubtitle(it) }
    }
}

@Composable
private fun TvCardTitle(title: String, layout: RowLayout) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        maxLines = if (layout.isVerticalCard) 2 else 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun TvCardSubtitle(subtitle: String) {
    Text(
        text = subtitle,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Tarjeta de canal en TV: fondo con el color de marca y logo en blanco sin recortar. */
@Composable
internal fun TvChannelCard(
    title: String,
    channel: Channel?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackLogoUrl: String? = null,
) {
    val logo = channel?.whiteLogoUrl ?: channel?.logoUrl ?: fallbackLogoUrl
    val bg = colorFromHex(channel?.color) ?: MaterialTheme.colorScheme.surfaceVariant
    Column(modifier.width(TvSquareWidth)) {
        TvFocusSurface(
            onClick = onClick,
            containerColor = bg,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            if (logo != null) {
                AsyncImage(
                    model = logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Última tarjeta de cada fila: abre la rejilla completa sin sacar el foco de la fila. */
@Composable
internal fun TvSeeAllCard(layout: RowLayout, onClick: () -> Unit) {
    Column(Modifier.width(layout.tvCardWidth())) {
        TvFocusSurface(onClick = onClick, modifier = Modifier.fillMaxWidth().aspectRatio(layout.aspectRatio)) {
            Text(
                text = stringResource(R.string.action_see_all),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
internal fun TvImageTile(title: String, imageUrl: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TvFocusSurface(onClick = onClick, modifier = modifier.aspectRatio(16f / 9f)) {
        TvArtwork(imageUrl, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(TvTitleScrim))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
        )
    }
}

/** Fila enfocable de TV con su título y foco restaurable al cambiar de fila. */
@Composable
internal fun <T> TvRow(
    title: String,
    items: List<T>,
    modifier: Modifier = Modifier,
    rowModifier: Modifier = Modifier,
    /** La fila pide no llevar rótulo (`hideTitle`). */
    hideTitle: Boolean = false,
    topPadding: Dp = TvRowGap,
    key: ((index: Int, item: T) -> Any)? = null,
    trailing: (LazyListScope.() -> Unit)? = null,
    content: @Composable (index: Int, item: T) -> Unit,
) {
    if (items.isEmpty()) return
    Column(modifier.padding(top = topPadding)) {
        if (title.isNotBlank() && !hideTitle) {
            TvSectionTitle(title)
            Spacer(Modifier.height(12.dp))
        }
        TvLazyRow(
            contentPadding = TvRowPadding,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = rowModifier.focusRestorer(),
        ) {
            itemsIndexed(items, key = key) { index, item -> content(index, item) }
            trailing?.invoke(this)
        }
    }
}

/** Aviso de la app (errores, bloqueos) en la parte baja de la pantalla. */
@Composable
internal fun BoxScope.TvMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = TvVerticalMargin)
            .background(MaterialTheme.colorScheme.primary, TvCardShape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

/** Título de pantalla de TV, con el margen de overscan. */
@Composable
internal fun TvScreenTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = TvHorizontalMargin, end = TvHorizontalMargin, top = TvVerticalMargin, bottom = 16.dp),
    )
}

@Composable
internal fun TvSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(TvRowPadding),
    )
}

/** Botón de elección (pestañas del buscador, días de la parrilla) con el foco de TV. */
@Composable
internal fun TvChoiceButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier,
    ) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Mensaje centrado, con reintento opcional enfocable por defecto. */
@Composable
internal fun TvCenterMessage(text: String, onRetry: (() -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Spacer(Modifier.weight(1f))
        Text(text, style = MaterialTheme.typography.titleLarge)
        if (onRetry != null) {
            Button(onClick = onRetry, modifier = Modifier.initialFocus()) {
                Text(stringResource(R.string.action_retry))
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Rejilla de tarjetas con foco inicial, foco restaurado y paginación. */
@Composable
internal fun TvItemGrid(
    items: List<CatalogItem>,
    layout: RowLayout,
    onOpen: (CatalogItem) -> Unit,
    progressById: (CatalogItem) -> Float? = { null },
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    focusFirstItem: Boolean = true,
    gridState: LazyGridState = rememberLazyGridState(),
    /** Para seguir el foco de cada tarjeta (ver [TvMyListScreen]). */
    itemModifier: (index: Int, item: CatalogItem) -> Modifier = { _, _ -> Modifier },
) {
    val gridLayout = layout.gridLayout
    LoadMoreOnGridScrollEnd(gridState, threshold = 6, enabled = hasMore, loadMore = onLoadMore)
    // La fila enfocada sube hasta arriba, con aire para la tarjeta ampliada (ver TvScrolling).
    ProvideTvVerticalScroll(top = TvFocusScaleRoom) { LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = gridLayout.tvCardWidth()),
        contentPadding = PaddingValues(
            start = TvHorizontalMargin,
            end = TvHorizontalMargin,
            top = TvFocusScaleRoom,
            bottom = TvVerticalMargin,
        ),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier
            .fillMaxSize()
            .tvTopFade(TvFocusScaleRoom)
            .focusRestorer(),
    ) {
        itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "card" }) { index, item ->
            TvItemCard(
                item = item,
                layout = gridLayout,
                size = RowSize.L,
                onClick = { onOpen(item) },
                progress = progressById(item),
                rank = (index + 1).takeIf { gridLayout == RowLayout.RANKED },
                modifier = (if (index == 0 && focusFirstItem) Modifier.initialFocus() else Modifier)
                    .then(itemModifier(index, item)),
            )
        }
        if (hasMore) {
            item(key = "load-more") {
                Column(Modifier.width(gridLayout.tvCardWidth())) {
                    TvFocusSurface(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth().aspectRatio(gridLayout.aspectRatio),
                    ) {
                        Text(
                            text = stringResource(if (isLoadingMore) R.string.state_loading else R.string.action_load_more),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    } }
}

/** Botón de "Mi lista" de las fichas, como en el móvil: "+ Mi lista" o "✓ En Mi lista". */
@Composable
internal fun TvFavoriteButton(favorite: FavoriteToggle, modifier: Modifier = Modifier) {
    Button(onClick = favorite.toggle, modifier = modifier) {
        Icon(
            if (favorite.isFavorite) Icons.Filled.Check else Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (favorite.isFavorite) R.string.favorites_in_list else R.string.favorites_title))
    }
}
