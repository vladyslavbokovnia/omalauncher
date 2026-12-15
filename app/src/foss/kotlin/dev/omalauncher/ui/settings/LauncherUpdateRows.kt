package dev.omalauncher.ui.settings

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.BuildConfig
import dev.omalauncher.LauncherUpdates
import dev.omalauncher.R
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.TextSize

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun LauncherUpdateRows(
    launcher: LauncherUpdates,
    busy: Boolean,
    playScreen: ActivityResultLauncher<IntentSenderRequest>,
) {
    val missing = stringResource(R.string.settings_launcher_not_published)
    val original = launcher.originalRelease?.version ?: missing
    val fork = launcher.forkRelease?.version ?: missing
    Column(Modifier.padding(top = 4.dp)) {
        BasicText(
            stringResource(R.string.settings_launcher_installed_version, BuildConfig.VERSION_NAME),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            stringResource(R.string.settings_launcher_original_latest, original),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            stringResource(R.string.settings_launcher_fork_latest, fork),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (launcher.checking) BasicText(stringResource(R.string.settings_checking), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
        launcher.downloadProgress?.let {
            BasicText(
                stringResource(R.string.settings_launcher_downloading_fork, it),
                style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
            )
        }
        if (launcher.installPermissionNeeded) {
            BasicText(stringResource(R.string.settings_launcher_install_permission), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 2)
        } else if (launcher.downloadFailed) {
            BasicText(stringResource(R.string.settings_launcher_download_failed), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small), maxLines = 2)
        } else if (launcher.failed) {
            BasicText(stringResource(R.string.settings_launcher_check_failed), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small), maxLines = 2)
        } else if (launcher.forkUpdateHasNoApk) {
            BasicText(stringResource(R.string.settings_launcher_fork_no_apk), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 2)
        }
        if (launcher.available && !busy) {
            BracketAction(
                stringResource(R.string.settings_launcher_download_fork),
                Palette.accent,
                onClick = launcher::startUpdate,
            )
        }
    }
}
