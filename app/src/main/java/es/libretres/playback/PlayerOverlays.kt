package es.libretres.playback

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.libretres.R

/**
 * Panel de ajustes del reproductor, como el de atresplayer: calidad, velocidad,
 * audio y subtítulos en una sola hoja. Panel lateral con filas enfocables, así
 * sirve igual para el táctil y para el mando.
 *
 * Atrás lo cierra a la primera: Compose usa Atrás para sacar el foco de su grupo
 * antes que para volver, y con el fondo y la columna como niveles hacían falta
 * tres o cuatro pulsaciones. Ni el fondo ni la columna reciben el foco.
 */
@Composable
internal fun PlayerSettingsPanel(menu: PlayerMenu, onSelect: (PlayerOption) -> Unit, onDismiss: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Back && event.key != Key.Escape) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onDismiss()
                true
            }
            .background(Color.Black.copy(alpha = 0.45f))
            .focusProperties { canFocus = false }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(320.dp)
                .background(Color(0xF0141620))
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp)
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            val sections = listOf(
                stringResource(R.string.player_quality) to menu.qualities,
                stringResource(R.string.player_speed) to menu.speeds,
                stringResource(R.string.player_audio_track) to menu.audios,
                stringResource(R.string.player_subtitles) to menu.subtitles,
            ).filter { it.second.isNotEmpty() }
            sections.forEachIndexed { sectionIndex, (title, options) ->
                SectionTitle(title)
                options.forEachIndexed { index, option ->
                    val focus = if (sectionIndex == 0 && index == 0) Modifier.focusRequester(firstFocus) else Modifier
                    OptionRow(option, focus) { onSelect(option) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

/** Con el mando, la fila enfocada va en blanco con texto oscuro, como en Google TV: se ve desde el sofá. */
@Composable
private fun OptionRow(option: PlayerOption, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(interactionSource = interaction, indication = if (focused) null else LocalIndication.current, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(
            text = option.label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (focused || option.selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (focused) Color(0xFF0B0C10) else Color.White,
            modifier = Modifier.weight(1f),
        )
        if (option.selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = if (focused) Color(0xFF0B0C10) else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** "Siguiente: título" al final del episodio, con cuenta atrás si la reproducción automática está activa. */
@Composable
internal fun NextEpisodeCard(title: String, secondsLeft: Int?, onPlay: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Button(
            onClick = onPlay,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 96.dp),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (secondsLeft != null) stringResource(R.string.player_next_in, title, secondsLeft)
                else stringResource(R.string.player_next, title),
            )
        }
    }
}

/** Aviso central de un gesto (brillo o volumen). */
@Composable
internal fun GestureFeedbackLabel(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

