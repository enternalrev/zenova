package ai.zenova.assistant.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

const val DEFAULT_SYSTEM_PROMPT =
    "You are Zenova, a warm, witty and capable voice assistant. Keep spoken answers short, natural and friendly unless the user asks for detail. You can control the phone: to run a device action, put a directive on its own line in the form [[ACTION:type|argument]]. Types: open_app, open_url, search, call, sms, alarm, timer, flashlight, volume, media, note, type, home, back, recents, weather. Use at most one action per reply and still say a short sentence."

data class Provider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val models: List<String>,
    val needsKey: Boolean = true,
)

val PROVIDERS = listOf(
    Provider(
        "openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini",
        listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1", "o4-mini"),
    ),
    Provider(
        "openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
        listOf(
            "openai/gpt-4o-mini",
            "anthropic/claude-3.5-sonnet",
            "google/gemini-2.0-flash-001",
            "meta-llama/llama-3.3-70b-instruct",
            "deepseek/deepseek-chat",
        ),
    ),
    Provider(
        "anthropic", "Anthropic Claude", "https://api.anthropic.com", "claude-3-5-haiku-latest",
        listOf(
            "claude-3-5-haiku-latest",
            "claude-3-5-sonnet-latest",
            "claude-sonnet-4-20250514",
            "claude-opus-4-20250514",
        ),
    ),
    Provider(
        "gemini", "Google Gemini", "https://generativelanguage.googleapis.com", "gemini-2.0-flash",
        listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-pro", "gemini-1.5-flash"),
    ),
    Provider(
        "deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat",
        listOf("deepseek-chat", "deepseek-reasoner"),
    ),
    Provider(
        "groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile",
        listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "mixtral-8x7b-32768"),
    ),
    Provider(
        "mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-small-latest",
        listOf("mistral-small-latest", "mistral-large-latest", "open-mistral-nemo"),
    ),
    Provider(
        "xai", "xAI Grok", "https://api.x.ai/v1", "grok-2-latest",
        listOf("grok-2-latest", "grok-beta"),
    ),
    Provider(
        "antigem", "Antigem / FreeLLMAPI (local gateway)", "http://127.0.0.1:8080/v1", "auto",
        listOf("auto", "gpt-4o-mini", "claude-3-5-sonnet-latest", "gemini-2.0-flash"),
        needsKey = false,
    ),
    Provider(
        "ollama", "Ollama (local)", "http://127.0.0.1:11434/v1", "llama3.1",
        listOf("llama3.1", "qwen2.5", "mistral", "gemma2", "phi3"),
        needsKey = false,
    ),
    Provider(
        "lmstudio", "LM Studio (local)", "http://127.0.0.1:1234/v1", "local-model",
        listOf("local-model"),
        needsKey = false,
    ),
    Provider(
        "custom", "Custom (OpenAI-compatible)", "", "my-model",
        listOf("my-model"),
        needsKey = false,
    ),
)

fun providerLabel(id: String, custom: List<CustomProvider> = emptyList()): String =
    PROVIDERS.firstOrNull { it.id == id }?.label ?: custom.firstOrNull { it.id == id }?.name ?: id

data class CustomProvider(
    val id: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val models: List<String>,
    val needsKey: Boolean,
)

fun parseCustomProviders(raw: String): List<CustomProvider> {
    if (raw.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { "custom_" + i }
            val models = o.optJSONArray("models")?.let { a -> (0 until a.length()).map { a.optString(it) } }
                .orEmpty().filter { it.isNotBlank() }
            CustomProvider(
                id = id,
                name = o.optString("name", id),
                baseUrl = o.optString("base_url", o.optString("baseUrl", "")),
                model = o.optString("model", models.firstOrNull() ?: "my-model"),
                models = models.ifEmpty { listOf(o.optString("model", "my-model")) },
                needsKey = o.optBoolean("needs_key", o.optBoolean("needsKey", true)),
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

fun encodeCustomProviders(list: List<CustomProvider>): String {
    val arr = JSONArray()
    list.forEach { p ->
        arr.put(
            JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("base_url", p.baseUrl)
                .put("model", p.model)
                .put("models", JSONArray(p.models))
                .put("needs_key", p.needsKey),
        )
    }
    return arr.toString()
}

data class Settings(
    val provider: String = "openrouter",
    val model: String = "openai/gpt-4o-mini",
    val baseUrl: String = "",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 700,
    val stream: Boolean = true,
    val speakReplies: Boolean = true,
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.08f,
    val language: String = "en-US",
    val wakeEnabled: Boolean = false,
    val wakePhrases: String = "zenova, hey zenova, ok zenova",
    val theme: String = "dark",
    val accent: String = "sunset",
    val autoCheckUpdates: Boolean = true,
    val floatingBubble: Boolean = false,
    val bootStart: Boolean = false,
    val privateMode: Boolean = false,
    val haptics: Boolean = true,
    val avatarEnabled: Boolean = true,
    val autoSendAfterWake: Boolean = true,
    val remoteConfigEnabled: Boolean = true,
    val customProvidersJson: String = "",
    val voiceName: String = "",
    val userName: String = "",
)

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): Settings {
        val d = Settings()
        return Settings(
            provider = prefs.getString("provider", d.provider) ?: d.provider,
            model = prefs.getString("model", d.model) ?: d.model,
            baseUrl = prefs.getString("base_url", d.baseUrl) ?: d.baseUrl,
            systemPrompt = prefs.getString("system_prompt", d.systemPrompt) ?: d.systemPrompt,
            temperature = prefs.getFloat("temperature", d.temperature),
            maxTokens = prefs.getInt("max_tokens", d.maxTokens),
            stream = prefs.getBoolean("stream", d.stream),
            speakReplies = prefs.getBoolean("speak_replies", d.speakReplies),
            ttsRate = prefs.getFloat("tts_rate", d.ttsRate),
            ttsPitch = prefs.getFloat("tts_pitch", d.ttsPitch),
            language = prefs.getString("language", d.language) ?: d.language,
            wakeEnabled = prefs.getBoolean("wake_enabled", d.wakeEnabled),
            wakePhrases = prefs.getString("wake_phrases", d.wakePhrases) ?: d.wakePhrases,
            theme = prefs.getString("theme", d.theme) ?: d.theme,
            accent = prefs.getString("accent", d.accent) ?: d.accent,
            autoCheckUpdates = prefs.getBoolean("auto_check_updates", d.autoCheckUpdates),
            floatingBubble = prefs.getBoolean("floating_bubble", d.floatingBubble),
            bootStart = prefs.getBoolean("boot_start", d.bootStart),
            privateMode = prefs.getBoolean("private_mode", d.privateMode),
            haptics = prefs.getBoolean("haptics", d.haptics),
            avatarEnabled = prefs.getBoolean("avatar_enabled", d.avatarEnabled),
            autoSendAfterWake = prefs.getBoolean("auto_send_after_wake", d.autoSendAfterWake),
            remoteConfigEnabled = prefs.getBoolean("remote_config_enabled", d.remoteConfigEnabled),
            customProvidersJson = prefs.getString("custom_providers", d.customProvidersJson) ?: d.customProvidersJson,
            voiceName = prefs.getString("voice_name", d.voiceName) ?: d.voiceName,
            userName = prefs.getString("user_name", d.userName) ?: d.userName,
        )
    }

    fun save(s: Settings) {
        prefs.edit()
            .putString("provider", s.provider)
            .putString("model", s.model)
            .putString("base_url", s.baseUrl)
            .putString("system_prompt", s.systemPrompt)
            .putFloat("temperature", s.temperature)
            .putInt("max_tokens", s.maxTokens)
            .putBoolean("stream", s.stream)
            .putBoolean("speak_replies", s.speakReplies)
            .putFloat("tts_rate", s.ttsRate)
            .putFloat("tts_pitch", s.ttsPitch)
            .putString("language", s.language)
            .putBoolean("wake_enabled", s.wakeEnabled)
            .putString("wake_phrases", s.wakePhrases)
            .putString("theme", s.theme)
            .putString("accent", s.accent)
            .putBoolean("auto_check_updates", s.autoCheckUpdates)
            .putBoolean("floating_bubble", s.floatingBubble)
            .putBoolean("boot_start", s.bootStart)
            .putBoolean("private_mode", s.privateMode)
            .putBoolean("haptics", s.haptics)
            .putBoolean("avatar_enabled", s.avatarEnabled)
            .putBoolean("auto_send_after_wake", s.autoSendAfterWake)
            .putBoolean("remote_config_enabled", s.remoteConfigEnabled)
            .putString("custom_providers", s.customProvidersJson)
            .putString("voice_name", s.voiceName)
            .putString("user_name", s.userName)
            .apply()
    }
}
