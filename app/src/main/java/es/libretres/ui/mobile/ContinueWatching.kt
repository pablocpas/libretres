package es.libretres.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.libretres.R
import es.libretres.data.WatchEntry
import es.libretres.domain.CatalogItem

/** Ancho de las tarjetas de "Seguir viendo": como las apaisadas grandes de la portada. */
private val ContinueCardWidth = 240.dp

/**
 * "Seguir viendo", como en la web: tocar la tarjeta continúa donde se dejó; su
 * menú (⋮) lleva también a empezar de cero, a la ficha o a quitarla, con
 * deshacer. La imagen y el texto son un solo objetivo táctil; el menú, otro.
 */
@Composable
internal fun ContinueWatchingRow(
    entries: List<WatchEntry>,
    onResume: (CatalogItem) -> Unit,
    onRestart: (CatalogItem) -> Unit,
    onOpenDetails: (CatalogItem) -> Unit,
    onRemove: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = stringResource(R.string.continue_watching),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = ScreenPadding, end = 4.dp, bottom = 12.dp),
        )
        // Lo último visto pasa delante al volver del reproductor. Si la fila se conservara,
        // la tarjeta entraría deslizándose (o fuera de pantalla, porque la lista sigue
        // anclada a la que antes iba primera): con otra cabeza, la fila se pinta de nuevo
        // desde el principio. Quitar una tarjeta sí se anima.
        key(entries.firstOrNull()?.item?.key) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(entries, key = { it.item.key }) { entry ->
                    ContinueWatchingCard(
                        entry = entry,
                        onResume = { onResume(entry.item) },
                        onRestart = { onRestart(entry.item) },
                        onOpenDetails = { onOpenDetails(entry.item) },
                        onRemove = { onRemove(entry.item) },
                        modifier = Modifier.width(ContinueCardWidth).animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: WatchEntry,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onOpenDetails: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resume = stringResource(R.string.action_continue)
    Column(modifier) {
        Artwork(
            url = entry.item.imageUrl,
            aspectRatio = 16f / 9f,
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .clickable(onClickLabel = resume, role = Role.Button, onClick = onResume),
        ) {
            ProgressStrip(entry.progress, Modifier.align(Alignment.BottomCenter))
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(top = 8.dp)
                    // El texto también continúa: el objetivo táctil es toda la tarjeta menos el menú.
                    .clickable(onClickLabel = resume, onClick = onResume),
            ) {
                Text(
                    text = entry.item.title,
                    style = CardTitleStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // El programa y lo que queda: «(04-12-26) Programa 1667» solo no dice de qué es.
                val caption = listOfNotNull(
                    entry.item.formatTitle?.takeIf { it.isNotBlank() && !entry.item.title.contains(it, ignoreCase = true) },
                    remainingMinutes(entry)
                        ?.let { minutes -> pluralStringResource(R.plurals.continue_remaining_minutes, minutes, minutes) },
                ).takeIf { it.isNotEmpty() }?.joinToString(" · ")
                caption?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CardMenu(
                listOf(
                    CardMenuAction(stringResource(R.string.action_continue), Icons.Filled.PlayArrow, onResume),
                    CardMenuAction(stringResource(R.string.action_restart), Icons.Filled.Refresh, onRestart),
                    CardMenuAction(stringResource(R.string.continue_open_details), Icons.AutoMirrored.Filled.List, onOpenDetails),
                    CardMenuAction(stringResource(R.string.continue_remove), Icons.Filled.Delete, onRemove),
                ),
            )
        }
    }
}

internal class CardMenuAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val onClick: () -> Unit)

/** "⋮" de una tarjeta; el menú de Material 3 se ancla al botón que lo abre. */
@Composable
internal fun CardMenu(actions: List<CardMenuAction>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.continue_more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    onClick = {
                        expanded = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** Minutos que faltan, redondeando hacia arriba; nada si no se conoce la duración. */
internal fun remainingMinutes(entry: WatchEntry): Int? =
    (entry.durationMs - entry.positionMs).takeIf { entry.durationMs > 0 && it > 0 }
        ?.let { ((it + 59_999L) / 60_000L).toInt() }
