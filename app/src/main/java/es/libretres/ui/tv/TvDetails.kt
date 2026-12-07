package es.libretres.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import es.libretres.R
import es.libretres.data.WatchEntry
import es.libretres.domain.CatalogItem
import es.libretres.domain.Channel
import es.libretres.domain.ExploreEntry
import es.libretres.ui.FichaFacts
import es.libretres.ui.HomeSection
import es.libretres.ui.SectionState
import es.libretres.ui.mobile.progressFor
import kotlinx.coroutines.launch

/**
 * Ficha de TV, común a la de un programa y la de un vídeo: el fondo a pantalla
 * completa con su degradado y, encima, una página con scroll vertical. Arriba va la
 * cabecera ([header]); debajo, una fila por sección ([sections]). El foco baja de
 * fila en fila y la página se desplaza sola.
 */
@Composable
internal fun TvDetailsScaffold(
    backdrop: String?,
    header: @Composable () -> Unit,
    sections: LazyListScope.() -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        if (backdrop != null) {
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to background,
                            0.55f to background.copy(alpha = 0.88f),
                            1f to background.copy(alpha = 0.3f),
                        ),
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to background)),
            )
        }
        // Más margen que en la portada: sobre los capítulos van su título y las temporadas.
        ProvideTvVerticalScroll(top = TvFichaFocusedRowTop) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = TvVerticalMargin, bottom = TvVerticalMargin),
                modifier = Modifier.fillMaxSize().tvTopFade(),
            ) {
                item(key = "header") {
                    // Con el foco en la cabecera, la página entera vuelve arriba: el título
                    // no puede quedar cortado por haber bajado antes a una fila.
                    Box(Modifier.onFocusChanged { if (it.hasFocus) scope.launch { listState.animateScrollToItem(0) } }) {
                        Column(
                            Modifier
                                .fillMaxWidth(0.65f)
                                .padding(horizontal = TvHorizontalMargin),
                        ) { header() }
                    }
                }
                sections()
            }
        }
    }
}

/**
 * Textos de la cabecera: título, subtítulo, línea de datos, reclamo, aviso y la
 * sinopsis plegada en [synopsisLines] líneas. Lo que falte se omite sin dejar hueco.
 */
@Composable
internal fun TvDetailsHeaderText(
    title: String,
    subtitle: String? = null,
    meta: String? = null,
    claim: String? = null,
    notice: String? = null,
    synopsis: String? = null,
    synopsisLines: Int = 3,
) {
    val muted = MaterialTheme.colorScheme.onBackground
    Text(
        text = title,
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    subtitle?.takeIf { it.isNotBlank() }?.let {
        Spacer(Modifier.height(4.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.titleMedium,
            color = muted.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    meta?.takeIf { it.isNotBlank() }?.let {
        Spacer(Modifier.height(8.dp))
        Text(text = it, style = MaterialTheme.typography.titleSmall, color = muted.copy(alpha = 0.75f))
    }
    listOfNotNull(claim, notice).filter { it.isNotBlank() }.forEach {
        Spacer(Modifier.height(8.dp))
        Text(text = it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
    synopsis?.takeIf { it.isNotBlank() }?.let {
        Spacer(Modifier.height(12.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodyLarge,
            color = muted.copy(alpha = 0.85f),
            maxLines = synopsisLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(16.dp))
}

/** La fila de botones de la cabecera, con su separación. */
@Composable
internal fun TvDetailsActions(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        content()
    }
    Spacer(Modifier.height(16.dp))
}

/** Una sección que no se pudo cargar o no tiene nada: el motivo y, si lo hay, su reintento. */
@Composable
internal fun TvSectionMessage(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = TvHorizontalMargin, top = TvRowGap),
    ) {
        Text(text = message, style = MaterialTheme.typography.titleMedium)
        onRetry?.let {
            Button(onClick = it) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

/**
 * Las filas secundarias de la ficha, una por sección y solo las que ya trajeron algo.
 * En televisión no se esconden cosas tras pestañas: todo va en secciones y se recorre
 * con el mando, que es lo que recomienda la guía de Android TV.
 */
internal fun LazyListScope.tvDetailsRows(
    sections: List<HomeSection>,
    entriesById: Map<String, WatchEntry>,
    onOpen: (CatalogItem) -> Unit,
) {
    sections.forEach { section ->
        val loaded = section.state as? SectionState.Loaded ?: return@forEach
        if (loaded.items.isEmpty()) return@forEach
        item(key = "row-${section.row.id}") {
            TvRow(
                title = section.title,
                items = loaded.items,
                key = { _, related -> related.id },
            ) { _, related ->
                TvItemCard(
                    item = related,
                    layout = section.row.layout,
                    size = section.row.size,
                    onClick = { onOpen(related) },
                    progress = progressFor(related, entriesById),
                )
            }
        }
    }
}

/**
 * Detalles al pie de la ficha: filas etiqueta/valor, etiquetas y reparto. Son los
 * mismos [FichaFacts] que la pestaña Detalles del móvil.
 */
internal fun LazyListScope.tvDetailsPanel(
    facts: FichaFacts,
    channel: Channel?,
    cast: List<CatalogItem>,
    onOpenTag: (ExploreEntry) -> Unit,
    onOpenPerson: (CatalogItem) -> Unit,
) {
    if (!facts.hasDetails && cast.isEmpty()) return
    item(key = "details") {
        TvDetailsPanel(facts, channel, cast, onOpenTag, onOpenPerson)
    }
}

@Composable
private fun TvDetailsPanel(
    facts: FichaFacts,
    channel: Channel?,
    cast: List<CatalogItem>,
    onOpenTag: (ExploreEntry) -> Unit,
    onOpenPerson: (CatalogItem) -> Unit,
) {
    // El canal resuelto por su id tiene el nombre bueno; el de la ficha es el respaldo.
    val shown = channel?.title?.let { facts.copy(channelTitle = it) } ?: facts
    Column(Modifier.padding(start = TvHorizontalMargin, end = TvHorizontalMargin, top = TvRowGap)) {
        if (shown.hasDetails) {
            TvPanelTitle(stringResource(R.string.tab_details))
            shown.rows.forEach { (label, value) ->
                Row(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        modifier = Modifier.width(160.dp),
                    )
                    Text(text = value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (shown.tags.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                TvLazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusRestorer(),
                ) {
                    items(shown.tags, key = { it.contentUrl }) { tag ->
                        TvChoiceButton(label = tag.title, selected = false) { onOpenTag(tag) }
                    }
                }
            }
        }
        // En televisión el reparto va en su fila: se recorre con el mando y no hace
        // falta esconder nada tras un "ver todos".
        if (cast.isNotEmpty()) {
            if (shown.hasDetails) Spacer(Modifier.height(TvRowGap))
            TvPanelTitle(stringResource(R.string.detail_cast))
            TvLazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(cast, key = { it.id }) { person ->
                    TvCastMember(person) { onOpenPerson(person) }
                }
            }
        }
    }
}

@Composable
private fun TvPanelTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

/** Personaje del reparto en televisión: retrato circular enfocable y su nombre debajo. */
@Composable
private fun TvCastMember(person: CatalogItem, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(112.dp),
    ) {
        TvFocusSurface(
            onClick = onClick,
            shape = CircleShape,
            modifier = Modifier.size(96.dp),
        ) {
            TvArtwork(person.characterUrl, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = person.title,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
