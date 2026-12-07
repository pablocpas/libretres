package es.libretres.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import es.libretres.AppContainer
import es.libretres.R
import es.libretres.data.SessionState
import es.libretres.ui.AccountUiState
import es.libretres.ui.SettingsViewModel
import es.libretres.ui.formatBytes
import es.libretres.ui.rememberSettingsScreen
import es.libretres.ui.text

/** Ajustes en TV: mismos ajustes que en móvil, con filas y controles nativos de tv-material. */
@Composable
fun TvSettingsScreen(
    app: AppContainer,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val screen = rememberSettingsScreen(app)
    val settings by screen.viewModel.settings.collectAsStateWithLifecycle()
    val cacheBytes by screen.viewModel.cacheBytes.collectAsStateWithLifecycle()
    val account = screen.account
    val cacheCleared = stringResource(R.string.settings_cache_cleared)
    val versionName = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(TvRowPadding)
            .padding(vertical = TvVerticalMargin),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        TvSettingsLabel(stringResource(R.string.settings_playback))
        TvSwitchRow(
            title = stringResource(R.string.settings_pip),
            summary = stringResource(R.string.settings_pip_summary),
            checked = settings.pictureInPictureOnLeave,
            modifier = Modifier.initialFocus(),
        ) { value -> screen.viewModel.update { it.copy(pictureInPictureOnLeave = value) } }
        TvSwitchRow(
            title = stringResource(R.string.settings_autoplay),
            summary = stringResource(R.string.settings_autoplay_summary),
            checked = settings.autoplayNext,
        ) { value -> screen.viewModel.update { it.copy(autoplayNext = value) } }
        TvSwitchRow(
            title = stringResource(R.string.settings_background_audio),
            summary = stringResource(R.string.settings_background_audio_summary),
            checked = settings.backgroundAudio,
        ) { value -> screen.viewModel.update { it.copy(backgroundAudio = value) } }
        TvSwitchRow(
            title = stringResource(R.string.settings_subtitles),
            summary = stringResource(R.string.settings_subtitles_summary),
            checked = settings.subtitlesByDefault,
        ) { value -> screen.viewModel.update { it.copy(subtitlesByDefault = value) } }

        Text(stringResource(R.string.settings_max_quality), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.settings_max_quality_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(0, 1080, 720, 576, 480).forEach { height ->
                TvChoiceButton(
                    label = if (height == 0) stringResource(R.string.player_quality_auto) else "${height}p",
                    selected = settings.maxVideoHeight == height,
                ) { screen.viewModel.update { it.copy(maxVideoHeight = height) } }
            }
        }

        Spacer(Modifier.height(8.dp))
        TvSettingsLabel(stringResource(R.string.settings_account))
        TvAccountSection(account, screen.viewModel)

        Spacer(Modifier.height(8.dp))
        TvSettingsLabel(stringResource(R.string.settings_storage))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Button(
                onClick = {
                    screen.viewModel.clearCache()
                    onMessage(cacheCleared)
                },
            ) { Text(stringResource(R.string.settings_clear_cache)) }
            Text(
                text = stringResource(R.string.settings_cache_size, cacheBytes?.let(::formatBytes) ?: "…"),
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        Spacer(Modifier.height(8.dp))
        TvSettingsLabel(stringResource(R.string.settings_about))
        Text(
            text = stringResource(R.string.settings_version, versionName),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.settings_about_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        )
        Button(onClick = app.updates::checkNow) { Text(stringResource(R.string.settings_check_now)) }
        TvSwitchRow(
            title = stringResource(R.string.settings_check_updates),
            summary = stringResource(R.string.settings_check_updates_summary),
            checked = settings.checkUpdates,
        ) { value -> screen.viewModel.update { it.copy(checkUpdates = value) } }
    }
}

@Composable
private fun TvSettingsLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** `ListItem` de tv-material: toda la fila es enfocable y el centro del mando conmuta el interruptor. */
@Composable
private fun TvSwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        selected = false,
        onClick = { onChange(!checked) },
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = modifier.fillMaxWidth(0.7f),
    )
}

/**
 * Cuenta en TV. El mando no es cómodo para escribir, pero el teclado del sistema
 * existe en casi todos los televisores y es la misma cuenta que en el móvil.
 */
@Composable
private fun TvAccountSection(
    account: AccountUiState,
    viewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
        unfocusedBorderColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
        focusedTextColor = MaterialTheme.colorScheme.onBackground,
        unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
        cursorColor = MaterialTheme.colorScheme.primary,
    )
    Column {
        if (account.isSignedIn) {
            Text(
                text = stringResource(R.string.account_signed_in),
                style = MaterialTheme.typography.titleSmall,
            )
            (account.session as? SessionState.SignedIn)?.account?.displayName?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = viewModel::signOut) { Text(stringResource(R.string.account_sign_out)) }
        } else {
            Text(
                text = stringResource(R.string.account_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = account.email,
                onValueChange = viewModel::setEmail,
                singleLine = true,
                enabled = !account.isSigningIn,
                label = { androidx.compose.material3.Text(stringResource(R.string.account_email)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                colors = textFieldColors,
                modifier = Modifier.width(416.dp),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = account.password,
                onValueChange = viewModel::setPassword,
                singleLine = true,
                enabled = !account.isSigningIn,
                label = { androidx.compose.material3.Text(stringResource(R.string.account_password)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = textFieldColors,
                modifier = Modifier.width(416.dp),
            )
            account.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = it.text(context),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = viewModel::signIn,
                enabled = account.canSubmit,
            ) {
                Text(
                    stringResource(
                        if (account.isSigningIn) R.string.account_signing_in else R.string.account_sign_in,
                    ),
                )
            }
        }
    }
}
