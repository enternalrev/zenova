package ai.zenova.assistant

import ai.zenova.assistant.ui.AppRoot
import ai.zenova.assistant.ui.ZenovaTheme
import ai.zenova.assistant.voice.FloatingBubbleService
import ai.zenova.assistant.voice.ZenovaService
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {
    private val vm: ChatViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ZenovaApp
        val settings = app.settingsRepo.load()
        val needed = mutableListOf<String>()
        if (settings.wakeEnabled) {
            needed += Manifest.permission.RECORD_AUDIO
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) needed += Manifest.permission.POST_NOTIFICATIONS
            if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
        }
        if (settings.wakeEnabled) {
            try { ZenovaService.start(this) } catch (_: Exception) {}
        }
        if (settings.floatingBubble && FloatingBubbleService.hasOverlayPermission(this)) {
            try { FloatingBubbleService.start(this) } catch (_: Exception) {}
        }
        if (intent?.action == Intent.ACTION_ASSIST) {
            try { ZenovaService.listenNow(this) } catch (_: Exception) {}
        }

        setContent {
            val state = vm.settings
            ZenovaTheme(theme = state.theme, accentId = state.accent) {
                AppRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST) {
            try { ZenovaService.listenNow(this) } catch (_: Exception) {}
        }
    }
}
