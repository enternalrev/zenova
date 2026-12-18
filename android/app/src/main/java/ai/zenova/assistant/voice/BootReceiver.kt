package ai.zenova.assistant.voice

import ai.zenova.assistant.ZenovaApp
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts Zenova hands-free mode after a reboot or app update when the user enabled it. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as? ZenovaApp ?: return
        val settings = app.settingsRepo.load()
        if (settings.bootStart && settings.wakeEnabled) {
            try { ZenovaService.start(context) } catch (_: Exception) {}
        }
        if (settings.bootStart && settings.floatingBubble) {
            try { FloatingBubbleService.start(context) } catch (_: Exception) {}
        }
    }
}
