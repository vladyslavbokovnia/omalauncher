package dev.omalauncher

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.ui.settings.SettingsPage
import dev.omalauncher.ui.myvoice.MyVoiceScreen

class MyVoiceActivity : InstantActivity() {
    private var opens by mutableIntStateOf(0)

    private var shown by mutableStateOf(false)

    override fun create(savedInstanceState: Bundle?) {
        if (!runtime.bootstrap.wanted) {
            finishAndRemoveTask()
            return
        }
        if (runtime.linuxStopped) {
            runtime.openSettings(SettingsPage.Linux)
            finishAndRemoveTask()
            return
        }
        runtime.start()
        opens = 1
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        runtime.voice.openedAnew(if (again) null else null)
        setInstantContent {
            MyVoiceScreen(runtime, opens = opens, shown = shown, onExit = ::backInstantly)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opens++
        runtime.voice.openedAnew(null)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing || shown) return
        shown = true
        runtime.voice.opened()
    }

    override fun onStop() {
        if (shown) {
            shown = false
            runtime.voice.closed()
        }
        super.onStop()
    }
}
