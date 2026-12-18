package ai.zenova.assistant.data

import android.content.Context
import android.content.SharedPreferences
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class RemoteConfig(
    val announcement: String = "",
    val systemPromptAppend: String = "",
    val wakePhrases: List<String> = emptyList(),
    val extraProviders: List<Provider> = emptyList(),
    val featureFlags: Map<String, Boolean> = emptyMap(),
    val defaultProvider: String = "",
    val defaultModel: String = "",
    val updatedAt: Long = 0L,
    val syncedAt: Long = 0L,
    val raw: String = "",
)

/**
 * Remote config ("secrets") hosted at config/zenova.json on GitHub.
 * The app fetches it on launch and caches it, so announcements, system-prompt
 * tweaks, wake phrases, extra model providers and feature flags can be changed
 * later from the repo without reinstalling the app.
 */
class RemoteConfigRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("remote_config", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun loadCached(): RemoteConfig {
        val raw = prefs.getString("raw", "") ?: ""
        return parse(raw, prefs.getLong("synced_at", 0L))
    }

    fun fetch(url: String): RemoteConfig {
        val request = Request.Builder().url(url).header("User-Agent", "Zenova").build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("Remote config HTTP ${resp.code}")
            val raw = resp.body?.string().orEmpty()
            val synced = System.currentTimeMillis()
            prefs.edit().putString("raw", raw).putLong("synced_at", synced).apply()
            return parse(raw, synced)
        }
    }

    fun parse(raw: String, syncedAt: Long): RemoteConfig {
        if (raw.isBlank()) return RemoteConfig(syncedAt = syncedAt)
        return try {
            val o = JSONObject(raw)
            val providers = ArrayList<Provider>()
            o.optJSONArray("providers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val models = p.optJSONArray("models")?.let { m ->
                        (0 until m.length()).map { m.optString(it) }
                    }.orEmpty().filter { it.isNotBlank() }
                    providers.add(
                        Provider(
                            id = p.optString("id"),
                            label = p.optString("label", p.optString("id")),
                            baseUrl = p.optString("base_url", p.optString("baseUrl", "")),
                            defaultModel = p.optString("default_model", p.optString("defaultModel", models.firstOrNull() ?: "")),
                            models = models,
                            needsKey = p.optBoolean("needs_key", p.optBoolean("needsKey", true)),
                        ),
                    )
                }
            }
            val flags = HashMap<String, Boolean>()
            o.optJSONObject("feature_flags")?.let { f ->
                val keys = f.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    flags[k] = f.optBoolean(k, false)
                }
            }
            val wake = o.optJSONArray("wake_phrases")?.let { a ->
                (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty()
            RemoteConfig(
                announcement = o.optString("announcement", ""),
                systemPromptAppend = o.optString("system_prompt_append", ""),
                wakePhrases = wake,
                extraProviders = providers,
                featureFlags = flags,
                defaultProvider = o.optString("default_provider", ""),
                defaultModel = o.optString("default_model", ""),
                updatedAt = o.optLong("updated_at", 0L),
                syncedAt = syncedAt,
                raw = raw,
            )
        } catch (_: Exception) {
            RemoteConfig(syncedAt = syncedAt, raw = raw)
        }
    }
}
