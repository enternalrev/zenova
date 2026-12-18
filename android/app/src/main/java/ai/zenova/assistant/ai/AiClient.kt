package ai.zenova.assistant.ai

import ai.zenova.assistant.data.CustomProvider
import ai.zenova.assistant.data.Message
import ai.zenova.assistant.data.PROVIDERS
import ai.zenova.assistant.data.Provider
import ai.zenova.assistant.data.Settings
import ai.zenova.assistant.data.providerLabel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Blocking, model-agnostic chat client. Supports streaming and non-streaming for:
 *  - OpenAI, OpenRouter, DeepSeek, Groq, Mistral, xAI, Antigem/FreeLLMAPI, Ollama,
 *    LM Studio and any OpenAI-compatible endpoint (/chat/completions)
 *  - Anthropic Messages API
 *  - Google Gemini generateContent
 *
 * Call from a background thread. [onDelta] is invoked on the calling thread.
 */
class AiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val extraProviders: () -> List<Provider> = { emptyList() },
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun generate(
        settings: Settings,
        apiKey: String,
        history: List<Message>,
        customProviders: List<CustomProvider> = emptyList(),
        onDelta: (String) -> Unit,
    ): String {
        val provider = resolveProvider(settings, customProviders)
        val needsKey = provider?.needsKey ?: true
        if (apiKey.isBlank() && needsKey) {
            throw IOException(
                "No API key set. Open Settings and paste your ${providerLabel(settings.provider, customProviders)} key.",
            )
        }
        return when (settings.provider) {
            "anthropic" -> anthropic(settings, apiKey, history, onDelta)
            "gemini" -> gemini(settings, apiKey, history, onDelta)
            else -> openAiCompatible(settings, apiKey, history, customProviders, onDelta)
        }
    }

    private fun resolveProvider(settings: Settings, custom: List<CustomProvider>): Provider? {
        PROVIDERS.firstOrNull { it.id == settings.provider }?.let { return it }
        extraProviders().firstOrNull { it.id == settings.provider }?.let { return it }
        custom.firstOrNull { it.id == settings.provider }?.let { c ->
            return Provider(c.id, c.name, c.baseUrl, c.model, c.models, c.needsKey)
        }
        return null
    }

    private fun baseUrlFor(settings: Settings, custom: List<CustomProvider>): String {
        if (settings.provider == "custom" && settings.baseUrl.isNotBlank()) return settings.baseUrl.trim()
        custom.firstOrNull { it.id == settings.provider }?.let { if (it.baseUrl.isNotBlank()) return it.baseUrl.trim() }
        PROVIDERS.firstOrNull { it.id == settings.provider }?.let { if (it.baseUrl.isNotBlank()) return it.baseUrl.trim() }
        extraProviders().firstOrNull { it.id == settings.provider }?.let { if (it.baseUrl.isNotBlank()) return it.baseUrl.trim() }
        return settings.baseUrl.trim()
    }

    private fun openAiCompatible(
        settings: Settings,
        apiKey: String,
        history: List<Message>,
        custom: List<CustomProvider>,
        onDelta: (String) -> Unit,
    ): String {
        val base = baseUrlFor(settings, custom).trimEnd('/')
        if (base.isBlank()) {
            throw IOException("Set a Base URL for this provider, e.g. http://192.168.1.10:11434/v1")
        }
        val url = when {
            base.endsWith("/chat/completions") -> base
            base.endsWith("/v1") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }

        val messages = JSONArray()
        if (settings.systemPrompt.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", settings.systemPrompt))
        }
        history.forEach { m ->
            messages.put(
                JSONObject()
                    .put("role", if (m.role == "assistant") "assistant" else "user")
                    .put("content", m.text),
            )
        }

        val body = JSONObject()
            .put("model", settings.model)
            .put("messages", messages)
            .put("temperature", settings.temperature.toDouble())
            .put("max_tokens", settings.maxTokens)
            .put("stream", settings.stream)

        val builder = Request.Builder()
            .url(url)
            .header("HTTP-Referer", "https://github.com/enternalrev/zenova")
            .header("X-Title", "Zenova")
            .post(body.toString().toRequestBody(jsonType))
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")

        http.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw httpError(resp.code, resp.body?.string().orEmpty())
            if (!settings.stream) {
                val text = parseOpenAiJson(JSONObject(resp.body!!.string()))
                if (text.isNotEmpty()) onDelta(text)
                return text
            }
            val sb = StringBuilder()
            val source = resp.body!!.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substring(5).trim()
                if (data.isEmpty()) continue
                if (data == "[DONE]") break
                val chunk = try { JSONObject(data) } catch (_: Exception) { continue }
                val choices = chunk.optJSONArray("choices") ?: continue
                if (choices.length() == 0) continue
                val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue
                val piece = delta.optString("content", "")
                if (piece.isNotEmpty()) { sb.append(piece); onDelta(piece) }
            }
            return sb.toString()
        }
    }

    private fun anthropic(settings: Settings, apiKey: String, history: List<Message>, onDelta: (String) -> Unit): String {
        val messages = JSONArray()
        history.forEach { m ->
            messages.put(JSONObject().put("role", if (m.role == "assistant") "assistant" else "user").put("content", m.text))
        }
        val body = JSONObject()
            .put("model", settings.model)
            .put("max_tokens", settings.maxTokens)
            .put("temperature", settings.temperature.toDouble())
            .put("messages", messages)
            .put("stream", settings.stream)
        if (settings.systemPrompt.isNotBlank()) body.put("system", settings.systemPrompt)

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(jsonType))
            .build()

        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw httpError(resp.code, resp.body?.string().orEmpty())
            if (!settings.stream) {
                val json = JSONObject(resp.body!!.string())
                val content = json.optJSONArray("content")
                val text = content?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text")
                    }.joinToString("")
                }.orEmpty()
                if (text.isNotEmpty()) onDelta(text)
                return text
            }
            val sb = StringBuilder()
            val source = resp.body!!.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substring(5).trim()
                if (data.isEmpty()) continue
                val chunk = try { JSONObject(data) } catch (_: Exception) { continue }
                when (chunk.optString("type")) {
                    "content_block_delta" -> {
                        val piece = chunk.optJSONObject("delta")?.optString("text", "") ?: ""
                        if (piece.isNotEmpty()) { sb.append(piece); onDelta(piece) }
                    }
                    "error" -> throw IOException(chunk.optJSONObject("error")?.optString("message") ?: "Anthropic streaming error")
                }
            }
            return sb.toString()
        }
    }

    private fun gemini(settings: Settings, apiKey: String, history: List<Message>, onDelta: (String) -> Unit): String {
        val contents = JSONArray()
        history.forEach { m ->
            contents.put(
                JSONObject()
                    .put("role", if (m.role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", m.text))),
            )
        }
        val generationConfig = JSONObject()
            .put("temperature", settings.temperature.toDouble())
            .put("maxOutputTokens", settings.maxTokens)
        val body = JSONObject().put("contents", contents).put("generationConfig", generationConfig)
        if (settings.systemPrompt.isNotBlank()) {
            body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", settings.systemPrompt))))
        }
        val model = settings.model.trim().removePrefix("models/")
        val path = if (settings.stream) "streamGenerateContent?alt=sse&key=$apiKey" else "generateContent?key=$apiKey"
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:$path"
        val request = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType)).build()

        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw httpError(resp.code, resp.body?.string().orEmpty())
            if (!settings.stream) {
                val text = parseGeminiJson(JSONObject(resp.body!!.string()))
                if (text.isNotEmpty()) onDelta(text)
                return text
            }
            val sb = StringBuilder()
            val source = resp.body!!.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substring(5).trim()
                if (data.isEmpty() || data == "[DONE]") continue
                val chunk = try { JSONObject(data) } catch (_: Exception) { continue }
                val piece = parseGeminiJson(chunk)
                if (piece.isNotEmpty()) { sb.append(piece); onDelta(piece) }
            }
            return sb.toString()
        }
    }

    private fun parseOpenAiJson(json: JSONObject): String {
        val choices = json.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""
        val c = choices.getJSONObject(0)
        val content = c.optJSONObject("message")?.opt("content")
        return when (content) {
            is String -> content
            is JSONArray -> (0 until content.length()).joinToString("") { i ->
                content.optJSONObject(i)?.optString("text", "") ?: ""
            }
            else -> c.optString("text", "")
        }
    }

    private fun parseGeminiJson(json: JSONObject): String {
        val candidates = json.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text", "") ?: "")
        return sb.toString()
    }

    private fun httpError(code: Int, raw: String): IOException {
        val message = try {
            val json = JSONObject(raw)
            when (val err = json.opt("error")) {
                is JSONObject -> err.optString("message", raw)
                is String -> err
                else -> raw
            }
        } catch (_: Exception) {
            raw
        }
        return IOException("HTTP $code: ${message.take(400)}")
    }
}
