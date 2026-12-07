package es.libretres.ui.mobile

import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.material3.AssistChip
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.ui.FichaFacts
import es.libretres.domain.ExploreEntry
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import es.libretres.ui.LocalNowMillis
import es.libretres.ui.durationLabel
import es.libretres.ui.metaLine
import es.libretres.ui.tagTypeLabel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

internal val ScreenPadding = 16.dp

/** Ancho de la columna de etiquetas de la pestaña de detalles. */
internal val LabelColumn = 104.dp
/** Esquinas de tarjeta: el radio medio de la escala de formas de Material 3. */
internal val CardShape = RoundedCornerShape(12.dp)
private val FeaturedShape = RoundedCornerShape(14.dp)
private val SquareCornerShape = RoundedCornerShape(0.dp)
private val LiveColor = Color(0xFFE23B3B)

/** Ancho de tarjeta, del tamaño editorial de la fila (`rowSize`) y su presentación. */
internal fun cardWidth(layout: RowLayout, size: RowSize): Dp = when (layout) {
    RowLayout.LANDSCAPE -> when (size) {
        RowSize.S, RowSize.M -> 168.dp
        RowSize.L -> 208.dp
        RowSize.XL -> 248.dp
    }
    RowLayout.POSTER -> when (size) {
        RowSize.S -> 96.dp
        RowSize.M -> 120.dp
        RowSize.L -> 144.dp
        RowSize.XL -> 168.dp
    }
    RowLayout.MOSAIC -> if (size == RowSize.S || size == RowSize.M) 220.dp else 280.dp
    RowLayout.RANKED -> 200.dp
    RowLayout.SQUARE -> 112.dp
    RowLayout.CHANNEL -> 136.dp
    RowLayout.CATEGORY -> 200.dp
    RowLayout.HERO, RowLayout.PROMOTION -> 280.dp
    RowLayout.NONE -> 0.dp
}

/** Barra superior común (Material 3): título, flecha atrás opcional y acciones. Lleva su inset de estado. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    /** Con él, la barra se funde con la página en reposo y se tiñe al desplazar, como en las fichas. */
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surface,
        ),
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = { actions() },
    )
}

/** Proporción de la imagen de una tarjeta según la presentación de su fila. */
internal val RowLayout.artworkAspectRatio: Float
    get() = if (this == RowLayout.POSTER) 9f / 16f else aspectRatio

/** Imagen con proporción fija sobre un fondo neutro, recortada con [shape], con marcadores encima. */
@Composable
internal fun Artwork(
    url: String?,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = CardShape,
    contentScale: ContentScale = ContentScale.Crop,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = contentScale,
                // Si hay que recortar, mejor perder los pies que la cara.
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
        overlay()
    }
}

/** Tarjeta de catálogo: portada y, debajo, título y subtítulo. */
@Composable
internal fun ContentCard(
    item: CatalogItem,
    layout: RowLayout,
    size: RowSize,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Posición en una lista clasificada (`TOP_10`). */
    rank: Int? = null,
    /** Progreso de "Seguir viendo": el local manda, si no el que publica la API. */
    progress: Float? = null,
) {
    val bar = progress ?: item.progress
    val context = LocalContext.current
    Column(
        modifier = modifier
            .width(cardWidth(layout, size))
            .clip(CardShape)
            .clickable(onClick = onClick),
    ) {
        Artwork(
            url = item.imageFor(layout, size),
            aspectRatio = layout.artworkAspectRatio,
            contentScale = if (layout == RowLayout.CHANNEL) ContentScale.Fit else ContentScale.Crop,
        ) {
            // El reloj compartido: el tick de 30 s recompone sólo las tarjetas con directo.
            val onAir = item.live?.let { live -> live.isOnAirAt(LocalNowMillis.current) } == true
            if (onAir) {
                LiveBadge(Modifier.align(Alignment.TopStart))
            } else {
                // Pegatina editorial: "Original", "Exclusivo", "Novedad", "Preestreno".
                item.tagType?.let { TagBadge(it.tagTypeLabel(), Modifier.align(Alignment.TopStart)) }
            }
            if (item.requiresSubscription) PremiumBadge(Modifier.align(Alignment.TopEnd))
            rank?.let { RankBadge(it, Modifier.align(Alignment.BottomStart)) }
            bar?.let { ProgressStrip(it, Modifier.align(Alignment.BottomCenter)) }
            if (item.locked) LockedVeil()
        }
        // `hideTextRow`: la API pide no escribir nada, la imagen ya lleva el rótulo.
        if (item.hideText) return@Column
        // La pegatina de los últimos 7 días ("Emitido en TV") es más útil que el subtítulo.
        val second = item.sticker ?: item.subtitle ?: item.metaLine(context)
        // Sin nada que escribir (una casilla de calendario), no se deja un hueco.
        if (item.title.isBlank() && second == null) return@Column
        CardCaption(item.title, second)
    }
}

/** Estilo del título de tarjeta. */
internal val CardTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)

/**
 * Texto bajo la tarjeta, con la altura que necesite. Si la fila cambia de alto al
 * desplazarse, `animateItem()` en la portada suaviza lo que hay debajo.
 */
@Composable
internal fun CardCaption(title: String, subtitle: String?) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = title,
        style = CardTitleStyle,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    subtitle?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * Tarjeta de canal: fondo del color de marca, **logo en blanco** y nombre. Abre su
 * directo.
 *
 * El servicio de propiedades publica dos logos, uno en color y otro en blanco: el
 * de color sobre el fondo del mismo color desaparece, así que siempre se prefiere
 * el blanco y el de color queda como último recurso.
 */
@Composable
internal fun ChannelCard(
    title: String,
    logoUrl: String?,
    whiteLogoUrl: String?,
    color: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val logo = whiteLogoUrl ?: logoUrl
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(cardWidth(RowLayout.CHANNEL, RowSize.L))
            .clip(CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(CardShape)
                .background(colorFromHex(color) ?: MaterialTheme.colorScheme.surfaceVariant),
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
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Acceso suelto (una categoría, un género) como pastilla. Las filas `TAGS` de la
 * portada son listas de nombres sin imagen: pintarlas como tarjetas deja cajas
 * vacías, y una pastilla es lo que hace la app oficial.
 */
@Composable
internal fun TagChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** Carrusel destacado a ancho completo, con título superpuesto e indicador de página. */
@Composable
internal fun HeroPager(
    items: List<CatalogItem>,
    onClick: (CatalogItem) -> Unit,
    fullBleed: Boolean = false,
) {
    val pagerState = rememberPagerState { items.size }
    Column {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = if (fullBleed) 0.dp else ScreenPadding),
            pageSpacing = if (fullBleed) 0.dp else 12.dp,
        ) { page ->
            val item = items[page]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (fullBleed) 4f / 3f else 16f / 9f)
                    .clip(if (fullBleed) SquareCornerShape else FeaturedShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onClick(item) },
            ) {
                item.imageFor(RowLayout.HERO, RowSize.XL)?.let {
                    AsyncImage(
                        model = it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))),
                )
                // Sin etiqueta de directo: el destacado es arte editorial y el rótulo
                // competía con el título. El directo tiene su propia pestaña.
                if (item.requiresSubscription) PremiumBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                ) {
                    // Altura fija de dos líneas: el subtítulo no salta entre páginas.
                    val titleStyle = MaterialTheme.typography.titleLarge
                    val titleBlockHeight = with(LocalDensity.current) { (titleStyle.lineHeight * 2).toDp() }
                    Box(Modifier.height(titleBlockHeight), contentAlignment = Alignment.BottomStart) {
                        Text(
                            text = item.title,
                            style = titleStyle,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val second = item.subtitle ?: item.claim
                    second?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (items.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 12.dp)
                    .height(8.dp),
            ) {
                repeat(items.size) { index ->
                    val active = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .size(if (active) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.3f),
                            ),
                    )
                }
            }
        }
    }
}

/** Sección de la portada: título, "Ver todo" y su fila de tarjetas. */
@Composable
internal fun <T> SectionRow(
    title: String,
    items: List<T>,
    onSeeAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** La fila pide no llevar rótulo (`hideTitle`): es un bloque sin encabezado. */
    hideTitle: Boolean = false,
    topPadding: Dp = 16.dp,
    key: ((index: Int, item: T) -> Any)? = null,
    content: @Composable (index: Int, item: T) -> Unit,
) {
    if (items.isEmpty()) return
    Column(modifier = modifier.padding(top = topPadding)) {
        if (title.isNotBlank() && !hideTitle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ScreenPadding, end = 4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onSeeAll != null) {
                    TextButton(onClick = onSeeAll) { Text(stringResource(R.string.action_see_all)) }
                }
            }
        }
        // Hueco entre el rótulo y las tarjetas.
        if (title.isNotBlank() && !hideTitle) Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(items, key = key) { index, item -> content(index, item) }
        }
    }
}

/** Indicador en línea de directo: punto rojo y etiqueta, sin el padding de overlay de [LiveBadge]. */
@Composable
internal fun LiveDot(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(LiveColor),
        )
        Text(
            text = stringResource(R.string.kind_live),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = LiveColor,
        )
    }
}

/** Fila de episodio: miniatura (16:9 en vídeo, 1:1 en audio), título, metadatos, progreso y distintivo. */
@Composable
internal fun EpisodeRow(
    item: CatalogItem,
    entry: es.libretres.data.WatchEntry?,
    onClick: () -> Unit,
    badge: String? = null,
    highlighted: Boolean = false,
) {
    val context = LocalContext.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding, vertical = 4.dp)
            .clip(CardShape)
            .then(if (highlighted) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Artwork(
            url = if (item.isAudio) item.imageFor(RowLayout.SQUARE, RowSize.L) else item.imageUrl,
            aspectRatio = if (item.isAudio) 1f else 16f / 9f,
            modifier = Modifier.width(if (item.isAudio) 88.dp else 140.dp),
        ) {
            entry?.takeIf { it.inProgress }?.let { ProgressStrip(it.progress, Modifier.align(Alignment.BottomCenter)) }
            if (entry?.finished == true) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(R.string.episode_watched),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            badge?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = item.metaLine(context) ?: item.durationMs?.let(::durationLabel)
            // Las listas de capítulos de un programa no traen temporada ni duración, pero
            // sí la entradilla: sin ella, «Marc Márquez» era todo lo que se leía.
            val text = meta ?: item.description?.takeIf { it.isNotBlank() }
            text?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (meta != null) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(LiveColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.player_live),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

/** Pegatina editorial sobre la imagen, como las de la app oficial. */
@Composable
internal fun TagBadge(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
internal fun PremiumBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.kind_premium),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

/** Número de ranking sobre la esquina de la imagen. */
@Composable
internal fun RankBadge(rank: Int, modifier: Modifier = Modifier) {
    Text(
        text = rank.toString(),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
        color = Color.White,
        modifier = modifier
            .padding(start = 8.dp, bottom = 4.dp)
            .background(Color.Black.copy(alpha = 0.55f), CardShape)
            .padding(horizontal = 8.dp),
    )
}

/** Barra fina de progreso sobre la imagen ("Seguir viendo"). */
@Composable
internal fun ProgressStrip(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(Color.White.copy(alpha = 0.35f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
internal fun LoadingPanel() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
internal fun EmptyPanel(message: String, onRetry: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(message, textAlign = TextAlign.Center)
            if (onRetry != null) {
                Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        }
    }
}

/** Pide más contenido al llegar cerca del final de una rejilla. */
@Composable
internal fun LoadMoreOnGridScrollEnd(state: androidx.compose.foundation.lazy.grid.LazyGridState, threshold: Int, enabled: Boolean, loadMore: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(state, enabled) {
        if (!enabled) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val info = state.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .filter { (last, total) -> total > 0 && last >= total - threshold }
            .collect { loadMore() }
    }
}

/** Color de marca de un canal (`#RRGGBB`); `null` si no se entiende. */
internal fun colorFromHex(value: String?): Color? {
    val hex = value?.removePrefix("#")?.takeIf { it.length == 6 || it.length == 8 } ?: return null
    return runCatching {
        val argb = if (hex.length == 6) 0xFF000000L or hex.toLong(16) else hex.toLong(16)
        Color(argb.toULong().toLong())
    }.getOrNull()
}

/** Progreso guardado de un item, si el historial tiene una entrada a medias. */
internal fun progressFor(item: CatalogItem, entries: Map<String, es.libretres.data.WatchEntry>): Float? =
    (entries[item.key] ?: entries[item.id])?.takeIf { it.inProgress }?.progress

/** Botón de Ajustes: lo usan la cabecera de las subpáginas y el destacado de la portada raíz. */
@Composable
internal fun SettingsIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            Icons.Filled.Settings,
            contentDescription = stringResource(R.string.settings_title),
            tint = tint,
        )
    }
}

// ------------------------------------------------------- ficha: detalles y reparto

/** Fila etiqueta/valor de la pestaña de detalles, como las de la app oficial. */
@Composable
internal fun DetailRow(label: String, value: String, logoUrl: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(LabelColumn),
        )
        // Un hueco entre la etiqueta y su valor: sin él se tocaban.
        Spacer(Modifier.width(12.dp))
        if (logoUrl != null) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(24.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Categorías y géneros por los que se puede navegar. Material 3: los chips describen
 * etiquetas, van **en conjunto** y, si llevan a otro sitio, son de acción.
 */
@Composable
internal fun TagChipSet(tags: List<ExploreEntry>, onOpen: (ExploreEntry) -> Unit) {
    if (tags.isEmpty()) return
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tags, key = { it.contentUrl }) { tag ->
            AssistChip(
                onClick = { onOpen(tag) },
                label = { Text(tag.title) },
            )
        }
    }
}

/**
 * Reparto en carrusel, con **"ver todos" al final**: así se ve quién sale sin
 * cambiar de pestaña, y quien quiera la lista completa la tiene a un toque.
 */
@Composable
internal fun CastCarousel(items: List<CatalogItem>, onOpen: (CatalogItem) -> Unit, onSeeAll: () -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.id }) { person ->
            CastMember(person, onOpen)
        }
        item(key = "cast-see-all") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(96.dp)
                    .clip(CardShape)
                    .clickable(onClick = onSeeAll)
                    .padding(vertical = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.action_see_all),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Un intérprete: retrato circular y su nombre debajo. */
@Composable
internal fun CastMember(person: CatalogItem, onOpen: (CatalogItem) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(96.dp)
            .clip(CardShape)
            .clickable { onOpen(person) }
            .padding(vertical = 4.dp),
    ) {
        AsyncImage(
            model = person.characterUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = person.title,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            // Dos líneas siempre, aunque el nombre quepa en una: si no, las fichas de
            // la cuadrícula quedan a distinta altura y se ve desordenado.
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * La pestaña de detalles, igual en la ficha de un formato y en la de un capítulo:
 * sinopsis, datos, etiquetas y reparto, en el orden en que se consultan.
 */
@Composable
internal fun FormatDetailsPanel(
    facts: FichaFacts,
    /** El canal de la cadena, resuelto por su id: el logo del formato no es el suyo. */
    channel: Channel?,
    cast: List<CatalogItem>,
    expandedCast: Boolean,
    onExpandCast: () -> Unit,
    onCollapseCast: () -> Unit,
    onOpenTag: (ExploreEntry) -> Unit,
    onOpenPerson: (CatalogItem) -> Unit,
) {
    // La sinopsis no está aquí: va en la cabecera de la ficha, plegada.
    Column {
        Spacer(Modifier.height(8.dp))
        facts.rows.forEach { (label, value) ->
            DetailRow(
                label = stringResource(label),
                value = if (label == R.string.detail_channel) channel?.title ?: value else value,
                logoUrl = if (label == R.string.detail_channel) channel?.logoUrl else null,
            )
        }
        if (facts.tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            TagChipSet(facts.tags, onOpenTag)
        }
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.detail_cast),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = 8.dp),
            )
            if (expandedCast) {
                CastGrid(cast, onOpenPerson)
                // Mismo margen que el resto y el texto alineado con la cuadrícula: el
                // botón lleva su propio relleno, así que se anula el horizontal.
                TextButton(
                    onClick = onCollapseCast,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    modifier = Modifier.padding(start = ScreenPadding, top = 4.dp),
                ) { Text(stringResource(R.string.action_less)) }
            } else {
                CastCarousel(cast, onOpenPerson, onExpandCast)
            }
        }
    }
}

/**
 * Reparto: retrato circular y nombre debajo. Material 3 no trae componente de
 * reparto; esta es la convención.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CastGrid(items: List<CatalogItem>, onOpen: (CatalogItem) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding, vertical = 8.dp),
        // Centrada: en filas de tres, los que sobran quedaban arrimados a la izquierda.
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        maxItemsInEachRow = 3,
    ) {
        items.forEach { person -> CastMember(person, onOpen) }
    }
}

/** Casilla de calendario aún cerrada: la imagen, apagada y con un candado encima. */
@Composable
private fun BoxScope.LockedVeil() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.calendar_locked_generic), tint = Color.White)
    }
}

