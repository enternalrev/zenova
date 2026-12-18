package ai.zenova.assistant

import ai.zenova.assistant.data.Conversation
import ai.zenova.assistant.data.CustomProvider
import ai.zenova.assistant.data.Message
import ai.zenova.assistant.data.Settings
import ai.zenova.assistant.data.encodeCustomProviders
import ai.zenova.assistant.data.parseCustomProviders
import ai.zenova.assistant.data.providerLabel
import ai.zenova.assistant.update.UpdateInfo
import ai.zenova.assistant.update.Updater
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ZenovaApp
    private val engine = AssistantEngine(app)
    private val updater = Updater(app)

    var settings by mutableStateOf(app.settingsRepo.load())
        private set
    var conversations by mutableStateOf(app.chatStore.loadConversations())
        private set
    var currentConversationId by mutableStateOf<String?>(null)
        private set
    var messages by mutableStateOf<List<Message>>(emptyList())
        private set
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var streamingText by mutableStateOf("")
        private set
    var error by mutableStateOf("")
        private set

    // Updates
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf<Float?>(null)
        private set
    var updateMessage by mutableStateOf("")
        private set
    var downloadedApk by mutableStateOf<File?>(null)
        private set

    var remoteSyncing by mutableStateOf(false)
        private set
    var remoteMessage by mutableStateOf("")
        private set

    val customProviders: List<CustomProvider>
        get() = parseCustomProviders(settings.customProvidersJson)

    val appContext: ZenovaApp get() = app

    init {
        if (settings.autoCheckUpdates) checkForUpdate(silent = true)
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        val next = transform(settings)
        settings = next
        app.settingsRepo.save(next)
        if (next.floatingBubble && !next.wakeEnabled) { /* bubble can run alone */ }
    }

    fun apiKeyFor(providerId: String): String = app.secretStore.get("key_$providerId")

    fun setApiKey(providerId: String, key: String) {
        app.secretStore.put("key_$providerId", key.trim())
    }

    fun addCustomProvider(name: String, baseUrl: String, model: String, apiKey: String, needsKey: Boolean) {
        val id = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]"), "_").ifBlank { UUID.randomUUID().toString().take(6) }
        val existing = customProviders.filter { it.id != id }
        val models = model.split(',').map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf("my-model") }
        val cp = CustomProvider(id, name.ifBlank { "Custom" }, baseUrl.trim(), models.first(), models, needsKey)
        updateSettings { it.copy(customProvidersJson = encodeCustomProviders(existing + cp), provider = id, model = cp.model, baseUrl = cp.baseUrl) }
        if (apiKey.isNotBlank()) setApiKey(id, apiKey)
    }

    fun removeCustomProvider(id: String) {
        val remaining = customProviders.filter { it.id != id }
        updateSettings {
            val next = if (it.provider == id) it.copy(provider = "openrouter", model = "openai/gpt-4o-mini", baseUrl = "") else it
            next.copy(customProvidersJson = encodeCustomProviders(remaining))
        }
    }

    // ---------- Chat ----------

    fun newChat() {
        currentConversationId = null
        messages = emptyList()
        error = ""
        streamingText = ""
    }

    fun openConversation(id: String) {
        val c = conversations.firstOrNull { it.id == id } ?: return
        currentConversationId = c.id
        messages = c.messages
        error = ""
    }

    fun deleteConversation(id: String) {
        val remaining = conversations.filter { it.id != id }
        conversations = remaining
        app.chatStore.saveConversations(remaining)
        if (currentConversationId == id) newChat()
    }

    fun send(textOverride: String? = null) {
        val text = (textOverride ?: input).trim()
        if (text.isEmpty() || busy) return
        if (textOverride == null) input = ""
        error = ""
        val userMsg = Message("user", text)
        val history = messages
        messages = messages + userMsg
        streamingText = ""
        busy = true
        viewModelScope.launch {
            val reply = engine.ask(
                userText = text,
                history = history,
                settings = settings,
                allowCommands = true,
                saveVoice = false,
            ) { piece ->
                viewModelScope.launch { streamingText += piece }
            }
            val finalReply = reply.trim()
            busy = false
            streamingText = ""
            if (finalReply.isNotEmpty()) {
                val assistant = Message("assistant", finalReply)
                messages = messages + assistant
                persistCurrent()
            }
        }
    }

    private fun persistCurrent() {
        if (settings.privateMode) return
        val id = currentConversationId ?: UUID.randomUUID().toString()
        currentConversationId = id
        val firstUser = messages.firstOrNull { it.role == "user" }?.text.orEmpty()
        val title = if (firstUser.length > 42) firstUser.take(42).trimEnd() + "…" else firstUser.ifBlank { "New chat" }
        val conv = Conversation(id, title, System.currentTimeMillis(), messages)
        val updated = conversations.filter { it.id != id } + conv
        conversations = updated.sortedByDescending { it.updatedAt }
        app.chatStore.saveConversations(conversations)
    }

    fun clearAllHistory() {
        app.chatStore.clearHistory()
        conversations = emptyList()
        newChat()
    }

    // ---------- Notes ----------

    var notes by mutableStateOf(app.chatStore.loadNotes())
        private set

    fun addNote(text: String) {
        if (text.isBlank()) return
        notes = notes + text.trim()
        app.chatStore.saveNotes(notes)
    }

    fun deleteNote(index: Int) {
        notes = notes.filterIndexed { i, _ -> i != index }
        app.chatStore.saveNotes(notes)
    }

    fun refreshNotes() { notes = app.chatStore.loadNotes() }

    // ---------- Updates ----------

    fun checkForUpdate(silent: Boolean = false) {
        if (updateChecking) return
        updateChecking = true
        if (!silent) updateMessage = "Checking for updates…"
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) {
                    updater.latest(BuildConfig.UPDATE_REPO, BuildConfig.VERSION_NAME)
                }
                updateInfo = info
                updateMessage = if (info == null) "Zenova is up to date (v${BuildConfig.VERSION_NAME})." else "Update v${info.version} is available."
            } catch (e: Exception) {
                updateMessage = if (silent) "" else "Update check failed: ${e.message}"
            } finally {
                updateChecking = false
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = updateInfo ?: return
        if (!updater.canInstallPackages()) {
            updateMessage = "Allow Zenova to install unknown apps, then tap Update again."
            updater.openInstallPermissionSettings()
            return
        }
        viewModelScope.launch {
            try {
                updateMessage = "Downloading v${info.version}…"
                updateProgress = 0f
                val file = withContext(Dispatchers.IO) { updater.download(info) { p -> updateProgress = p } }
                downloadedApk = file
                updateMessage = "Downloaded. Opening the installer…"
                updater.install(file)
            } catch (e: Exception) {
                updateMessage = "Download failed: ${e.message}"
            } finally {
                updateProgress = null
            }
        }
    }

    // ---------- Remote config ("secrets") ----------

    fun refreshRemoteConfig() {
        if (remoteSyncing) return
        remoteSyncing = true
        remoteMessage = "Syncing remote config…"
        viewModelScope.launch {
            try {
                val cfg = withContext(Dispatchers.IO) { app.remoteConfig.fetch(BuildConfig.REMOTE_CONFIG_URL) }
                ZenovaState.setConfig(cfg)
                app.applyRemoteConfig(cfg)
                remoteMessage = "Synced. Announcement, wake phrases and extra providers are up to date."
            } catch (e: Exception) {
                remoteMessage = "Sync failed: ${e.message}"
            } finally {
                remoteSyncing = false
            }
        }
    }

    fun providerLabelOf(id: String): String = providerLabel(id, customProviders)
}
