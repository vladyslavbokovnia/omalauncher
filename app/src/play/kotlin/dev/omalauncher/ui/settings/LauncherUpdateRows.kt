package dev.omalauncher.ui.settings

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.omalauncher.BuildConfig
import dev.omalauncher.LauncherUpdates
import dev.omalauncher.R
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.TextSize

@Composable
internal fun LauncherUpdateRows(
    launcher: LauncherUpdates,
    busy: Boolean,
    playScreen: ActivityResultLauncher<IntentSenderRequest>,
) {
    val line = launcher.version?.let { stringResource(R.string.settings_launcher_update_github, BuildConfig.VERSION_NAME, it) }
        ?: stringResource(R.string.settings_launcher_update_available)
    if (launcher.available) UpdateLines(listOf(line), launcher.available && !busy) { launcher.start(playScreen) }
    if (launcher.failed) BasicText(stringResource(R.string.settings_launcher_update_failed), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
}
