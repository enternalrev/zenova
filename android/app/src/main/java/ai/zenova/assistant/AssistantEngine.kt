package ai.zenova.assistant

import ai.zenova.assistant.ai.AiClient
import ai.zenova.assistant.ai.CommandEngine
import ai.zenova.assistant.data.Conversation
import ai.zenova.assistant.data.Message
import ai.zenova.assistant.data.Settings
import ai.zenova.assistant.data.parseCustomProviders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The brain shared by the voice service and the chat screen.
 * 1. Tries instant on-device commands (open apps, alarm, flashlight, notes...).
 * 2. Otherwise asks the selected AI model, streaming the reply.
 * 3. Executes any [[ACTION:type|arg]] directives the model emits.
 */
class AssistantEngine(private val app: ZenovaApp) {
    private val ai = AiClient(extraProviders = { ZenovaState.config.value.extraProviders })
    private val commands = CommandEngine(app)
    private val directive = Regex("\\[\\[ACTION:\\s*([a-zA-Z_]+)\\s*\\|([^\\]]*)\\]\\]")

    fun buildSystemPrompt(settings: Settings): String {
        val cfg = ZenovaState.config.value
        val now = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(Date())
        return buildString {
            append(settings.systemPrompt.trim())
            if (cfg.systemPromptAppend.isNotBlank()) append("\n\n").append(cfg.systemPromptAppend.trim())
            append("\n\nCurrent date and time: ").append(now).append('.')
            if (settings.userName.isNotBlank()) append(" The user's name is ").append(settings.userName).append('.')
            append(" Reply in the user's language. Keep spoken replies concise and warm.")
        }
    }

    suspend fun ask(
        userText: String,
        history: List<Message>,
        settings: Settings = app.settingsRepo.load(),
        allowCommands: Boolean = true,
        saveVoice: Boolean = false,
        onDelta: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val text = userText.trim()
        if (text.isEmpty()) return@withContext ""

        if (allowCommands) {
            val local = commands.handle(text, settings)
            if (local.handled) {
                if (local.reply.isNotBlank()) onDelta(local.reply)
                if (saveVoice && !settings.privateMode) saveVoiceExchange(text, local.reply, settings)
                return@withContext local.reply
            }
        }

        val custom = parseCustomProviders(settings.customProvidersJson)
        val providerId = settings.provider
        val key = app.secretStore.get("key_$providerId")
        val effective = settings.copy(systemPrompt = buildSystemPrompt(settings))
        val fullHistory = (history + Message("user", text)).takeLast(20)
        val raw = try {
            ai.generate(effective, key, fullHistory, custom) { piece -> onDelta(piece) }
        } catch (e: Exception) {
            val msg = "I couldn't reach the model: ${e.message ?: "unknown error"}"
            onDelta(msg)
            return@withContext msg
        }

        var reply = raw
        val actions = directive.findAll(raw).toList()
        if (actions.isNotEmpty()) {
            reply = raw.replace(directive, "").replace(Regex("\n{3,}"), "\n\n").trim()
            actions.forEach { m ->
                val type = m.groupValues[1]
                val arg = m.groupValues[2].trim()
                try {
                    commands.executeDirective(type, arg, settings)
                } catch (_: Exception) {
                    // An action failing should never hide the spoken reply.
                }
            }
        }
        val finalReply = reply.trim().ifBlank { raw.trim() }
        if (saveVoice && !settings.privateMode) saveVoiceExchange(text, finalReply, settings)
        finalReply
    }

    private fun saveVoiceExchange(userText: String, reply: String, settings: Settings) {
        val store = app.chatStore
        val all = store.loadConversations().toMutableList()
        val existing = all.firstOrNull { it.id == "voice" }
        val msgs = (existing?.messages ?: emptyList()) + listOf(
            Message("user", userText), Message("assistant", reply),
        )
        val updated = Conversation("voice", "Voice conversation", System.currentTimeMillis(), msgs.takeLast(40))
        all.removeAll { it.id == "voice" }
        all.add(updated)
        store.saveConversations(all)
    }
}
