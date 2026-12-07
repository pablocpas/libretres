@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package es.libretres.ui.mobile

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.libretres.R
import es.libretres.data.SessionState
import es.libretres.data.Settings
import es.libretres.ui.AccountUiState
import es.libretres.ui.formatBytes
import es.libretres.ui.rememberSettingsScreen
import es.libretres.ui.text

/** Ajustes de cuenta, reproducción, caché y acerca de. */
@Composable
fun SettingsScreen(
    app: es.libretres.AppContainer,
    onBack: () -> Unit,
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
    SettingsContent(
        settings = settings,
        account = account,
        cacheBytes = cacheBytes,
        versionName = versionName,
        onBack = onBack,
        onUpdate = screen.viewModel::update,
        onEmailChange = screen.viewModel::setEmail,
        onPasswordChange = screen.viewModel::setPassword,
        onSignIn = screen.viewModel::signIn,
        onSignOut = screen.viewModel::signOut,
        onClearCache = {
            screen.viewModel.clearCache()
            onMessage(cacheCleared)
        },
        onCheckUpdates = app.updates::checkNow,
    )
}

@Composable
internal fun SettingsContent(
    settings: Settings,
    account: AccountUiState,
    cacheBytes: Long?,
    versionName: String,
    onBack: () -> Unit,
    onUpdate: ((Settings) -> Settings) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onClearCache: () -> Unit,
    onCheckUpdates: () -> Unit = {},
) {
    val itemColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background)
    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(topBarScroll.nestedScrollConnection)) {
        ScreenTopBar(title = stringResource(R.string.settings_title), onBack = onBack, scrollBehavior = topBarScroll)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_account))
            AccountSection(account, onEmailChange, onPasswordChange, onSignIn, onSignOut)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_playback))
            SwitchRow(
                title = stringResource(R.string.settings_pip),
                summary = stringResource(R.string.settings_pip_summary),
                checked = settings.pictureInPictureOnLeave,
                onCheckedChange = { value -> onUpdate { it.copy(pictureInPictureOnLeave = value) } },
            )
            SwitchRow(
                title = stringResource(R.string.settings_autoplay),
                summary = stringResource(R.string.settings_autoplay_summary),
                checked = settings.autoplayNext,
                onCheckedChange = { value -> onUpdate { it.copy(autoplayNext = value) } },
            )
            SwitchRow(
                title = stringResource(R.string.settings_background_audio),
                summary = stringResource(R.string.settings_background_audio_summary),
                checked = settings.backgroundAudio,
                onCheckedChange = { value -> onUpdate { it.copy(backgroundAudio = value) } },
            )
            SwitchRow(
                title = stringResource(R.string.settings_subtitles),
                summary = stringResource(R.string.settings_subtitles_summary),
                checked = settings.subtitlesByDefault,
                onCheckedChange = { value -> onUpdate { it.copy(subtitlesByDefault = value) } },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_max_quality)) },
                supportingContent = { Text(stringResource(R.string.settings_max_quality_summary)) },
                colors = itemColors,
            )
            QualityChoices(
                selected = settings.maxVideoHeight,
                onSelect = { height -> onUpdate { it.copy(maxVideoHeight = height) } },
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_storage))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_clear_cache)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_cache_size, cacheBytes?.let(::formatBytes) ?: "…"))
                },
                colors = itemColors,
                modifier = Modifier.clickable(onClick = onClearCache),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_about))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_version, versionName)) },
                supportingContent = { Text(stringResource(R.string.settings_about_summary)) },
                colors = itemColors,
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_check_now)) },
                supportingContent = { Text(stringResource(R.string.settings_check_now_summary)) },
                colors = itemColors,
                modifier = Modifier.clickable(onClick = onCheckUpdates),
            )
            SwitchRow(
                title = stringResource(R.string.settings_check_updates),
                summary = stringResource(R.string.settings_check_updates_summary),
                checked = settings.checkUpdates,
                onCheckedChange = { value -> onUpdate { it.copy(checkUpdates = value) } },
            )
        }
    }
}

/**
 * Acceso con cuenta de atresplayer. Hace falta para el contenido que la API marca
 * como gratuito pero `required_registered`: hay que tener sesión para que sirva
 * el manifiesto.
 */
@Composable
private fun AccountSection(
    account: AccountUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp)) {
        if (account.isSignedIn) {
            Text(
                text = stringResource(R.string.account_signed_in),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            (account.session as? SessionState.SignedIn)?.account?.displayName?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onSignOut) { Text(stringResource(R.string.account_sign_out)) }
        } else {
            Text(
                text = stringResource(R.string.account_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = account.email,
                onValueChange = onEmailChange,
                singleLine = true,
                enabled = !account.isSigningIn,
                label = { Text(stringResource(R.string.account_email)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = account.password,
                onValueChange = onPasswordChange,
                singleLine = true,
                enabled = !account.isSigningIn,
                label = { Text(stringResource(R.string.account_password)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSignIn() }),
                modifier = Modifier.fillMaxWidth(),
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onSignIn, enabled = account.canSubmit) {
                    Text(
                        stringResource(
                            if (account.isSigningIn) R.string.account_signing_in else R.string.account_sign_in,
                        ),
                    )
                }
                if (account.isSigningIn) {
                    Spacer(Modifier.width(12.dp))
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.account_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QualityChoices(selected: Int, onSelect: (Int) -> Unit) {
    val options = listOf(0, 1080, 720, 576, 480)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ScreenPadding, vertical = 4.dp),
    ) {
        options.forEach { height ->
            FilterChip(
                selected = selected == height,
                onClick = { onSelect(height) },
                label = {
                    Text(if (height == 0) stringResource(R.string.player_quality_auto) else "${height}p")
                },
            )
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
        modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp),
    )
}

/** Ajuste con interruptor: `ListItem` de Material 3, con toda la fila pulsable. */
@Composable
private fun SwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.clickable { onCheckedChange(!checked) },
    )
}
