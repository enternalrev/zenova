package ai.zenova.assistant

import ai.zenova.assistant.data.ChatStore
import ai.zenova.assistant.data.RemoteConfigRepository
import ai.zenova.assistant.data.SecretStore
import ai.zenova.assistant.data.SettingsRepository
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ZenovaApp : Application() {
    lateinit var settingsRepo: SettingsRepository
    lateinit var secretStore: SecretStore
    lateinit var chatStore: ChatStore
    lateinit var remoteConfig: RemoteConfigRepository

    override fun onCreate() {
        super.onCreate()
        settingsRepo = SettingsRepository(this)
        secretStore = SecretStore(this)
        chatStore = ChatStore(this)
        remoteConfig = RemoteConfigRepository(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_VOICE, "Zenova voice", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Wake word listening and voice conversations"
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_BUBBLE, "Zenova floating bubble", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Floating quick-access orb"
                },
            )
        }

        // Apply cached remote config immediately, then refresh from GitHub in the background.
        ZenovaState.setConfig(remoteConfig.loadCached())
        applyRemoteConfig(remoteConfig.loadCached())
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val settings = settingsRepo.load()
            if (!settings.remoteConfigEnabled) return@launch
            try {
                val fresh = remoteConfig.fetch(BuildConfig.REMOTE_CONFIG_URL)
                ZenovaState.setConfig(fresh)
                applyRemoteConfig(fresh)
            } catch (_: Exception) {
                // Offline: cached config stays active.
            }
        }
    }

    fun applyRemoteConfig(cfg: ai.zenova.assistant.data.RemoteConfig) {
        ZenovaState.setAnnouncement(cfg.announcement)
        if (cfg.wakePhrases.isNotEmpty()) {
            ZenovaState.setWakeArmed(true)
        }
    }

    companion object {
        const val CHANNEL_VOICE = "zenova_voice"
        const val CHANNEL_BUBBLE = "zenova_bubble"
    }
}
