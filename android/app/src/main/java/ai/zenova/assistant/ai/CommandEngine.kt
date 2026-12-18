package ai.zenova.assistant.ai

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings as AndroidSettings
import ai.zenova.assistant.data.ChatStore
import ai.zenova.assistant.voice.ZenovaAccessibilityService
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CommandResult(val handled: Boolean, val reply: String = "", val speak: Boolean = true)

/** On-device actions Zenova can do instantly without any AI model. */
class CommandEngine(private val context: Context) {
    private val app = context.applicationContext
    private val http = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private var torchOn = false

    private val appAliases: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "instagram" to listOf("com.instagram.android"),
        "chrome" to listOf("com.android.chrome"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps", "com.google.android.apps.mapslite"),
        "spotify" to listOf("com.spotify.music"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "snapchat" to listOf("com.snapchat.android"),
        "camera" to listOf("com.android.camera2", "com.google.android.GoogleCamera", "com.samsung.android.camera"),
        "gallery" to listOf("com.google.android.apps.photos", "com.android.gallery3d", "com.sec.android.gallery3d"),
        "settings" to listOf("com.android.settings"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "calendar" to listOf("com.google.android.calendar"),
        "phone" to listOf("com.google.android.dialer", "com.android.dialer"),
        "messages" to listOf("com.google.android.apps.messaging", "com.android.mms"),
        "play store" to listOf("com.android.vending"),
        "twitter" to listOf("com.twitter.android"),
        "x" to listOf("com.twitter.android"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "zoom" to listOf("us.zoom.videomeetings"),
        "discord" to listOf("com.discord"),
        "reddit" to listOf("com.reddit.frontpage"),
        "pinterest" to listOf("com.pinterest"),
        "uber" to listOf("com.ubercab"),
        "files" to listOf("com.google.android.documentsui", "com.android.documentsui"),
    )

    suspend fun handle(raw: String, settings: ai.zenova.assistant.data.Settings): CommandResult {
        val text = raw.trim()
        val t = text.lowercase(Locale.US).trim(' ', '.', '!', '?', ',')

        // Stop / cancel
        if (t in setOf("stop", "stop talking", "be quiet", "quiet", "shut up", "cancel")) {
            return CommandResult(true, "", speak = false)
        }

        // Calculator
        val mathPrefix = listOf("calculate ", "what is ", "what's ", "how much is ", "compute ")
        val mathMatch = mathPrefix.firstOrNull { t.startsWith(it) }
        if (mathMatch != null && t.any { it.isDigit() }) {
            val expr = t.removePrefix(mathMatch)
            MathEval.evaluate(expr)?.let { return CommandResult(true, "That's ${MathEval.format(it)}.") }
        }
        if (t.matches(Regex("^[-+*/%^().\\d\\s]+$")) && t.any { it.isDigit() } && t.length > 2) {
            MathEval.evaluate(t)?.let { return CommandResult(true, "That's ${MathEval.format(it)}.") }
        }

        // Time & date
        if (t in setOf("what time is it", "what's the time", "whats the time", "time", "tell me the time", "current time")) {
            val sdf = SimpleDateFormat("h:mm a", Locale.US)
            return CommandResult(true, "It's ${sdf.format(Date())}.")
        }
        if (t in setOf("what's the date", "whats the date", "what is today's date", "what is the date", "today's date", "date", "what day is it")) {
            val sdf = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US)
            return CommandResult(true, "Today is ${sdf.format(Date())}.")
        }

        // Battery
        if (t.contains("battery") && (t.startsWith("what") || t.startsWith("check") || t.startsWith("battery") || t.contains("percentage") || t.contains("level"))) {
            val bm = app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val intent = app.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val charging = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) in setOf(
                BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL,
            )
            return CommandResult(true, "Battery is at $pct%${if (charging) " and charging" else ""}.")
        }

        // Flashlight
        if (t.contains("flashlight") || t.contains("torch")) {
            val on = when {
                t.contains("off") || t.contains("close") || t.contains("stop") -> false
                t.contains("on") || t.contains("turn") || t.contains("open") || t.contains("start") -> true
                else -> !torchOn
            }
            val ok = setTorch(on)
            return CommandResult(true, if (ok) "Flashlight ${if (on) "on" else "off"}." else "I couldn't control the flashlight on this phone.")
        }

        // Volume
        if (t.startsWith("volume") || t.contains("mute") || t.contains("unmute")) {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            return when {
                t.contains("mute") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); CommandResult(true, "Muted.")
                }
                t.contains("unmute") || t.contains("max") || t.contains("full") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0); CommandResult(true, "Volume maxed out.")
                }
                t.contains("up") || t.contains("increase") -> {
                    val next = (cur + max / 5).coerceAtMost(max); am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    CommandResult(true, "Volume up.")
                }
                t.contains("down") || t.contains("decrease") || t.contains("lower") -> {
                    val next = (cur - max / 5).coerceAtLeast(0); am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    CommandResult(true, "Volume down.")
                }
                else -> CommandResult(true, "Volume is at ${(cur * 100) / max}%.")
            }
        }

        // Media control
        if (t in setOf("play", "pause", "play music", "pause music", "next song", "next track", "previous song", "previous track", "resume music")) {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val key = when {
                t.contains("pause") -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                t.contains("next") -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                t.contains("previous") -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            }
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
            return CommandResult(true, "Done.")
        }

        // Notes
        if (t.startsWith("take a note") || t.startsWith("make a note") || t.startsWith("note that") || t.startsWith("note ") || t.startsWith("remember that") || t.startsWith("remember ")) {
            val body = text.substringAfterFirstWordSequence(
                listOf("take a note", "make a note", "note that", "note", "remember that", "remember"),
            ).trim().trimStart(':', '-', ' ').ifBlank { text }
            val store = ChatStore(app)
            store.saveNotes(store.loadNotes() + body)
            return CommandResult(true, "Saved to your notes.")
        }
        if (t in setOf("read my notes", "read notes", "show notes", "what are my notes", "open notes")) {
            val notes = ChatStore(app).loadNotes()
            return CommandResult(true, if (notes.isEmpty()) "You have no notes yet." else "You have ${notes.size} notes. " + notes.takeLast(3).joinToString(". "))
        }

        // Open URL / website
        Regex("^(?:open|go to|browse|visit) (https?://\\S+)$").find(t)?.let { m ->
            openUrl(m.groupValues[1]); return CommandResult(true, "Opening it.")
        }
        Regex("^(?:open|go to|browse|visit) ([a-z0-9-]+\\.(?:com|org|net|io|ai|app|dev|co|in|me|tv|xyz|site|online)(?:/\\S*)?)$").find(t)?.let { m ->
            openUrl("https://" + m.groupValues[1]); return CommandResult(true, "Opening ${m.groupValues[1]}.")
        }
        Regex("^(?:search google for|google|search for|search) (.+)$").find(t)?.let { m ->
            val q = text.substringAfter(':').let { _ -> m.groupValues[1] }
            openUrl("https://www.google.com/search?q=" + Uri.encode(q))
            return CommandResult(true, "Searching for $q.")
        }
        Regex("^(?:play|search) (?:on )?youtube (.+)$").find(t)?.let { m ->
            openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(m.groupValues[1]))
            return CommandResult(true, "Searching YouTube for ${m.groupValues[1]}.")
        }

        // Weather
        if (t.startsWith("weather") || t.contains("weather in") || t.contains("temperature in")) {
            val city = Regex("(?:weather|temperature)(?: like)?(?: in| for| at)?\\s*(.*)$").find(t)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val reply = fetchWeather(city.ifBlank { "auto" })
            return CommandResult(true, reply)
        }

        // Alarm
        Regex("^(?:set|make|create)(?: an)? alarm(?: for| at)? (.+)$").find(t)?.let { m ->
            val (h, min) = parseTime(m.groupValues[1]) ?: return@let
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, min)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (start(intent)) CommandResult(true, "Alarm set for ${formatTime(h, min)}.") else CommandResult(true, "I couldn't open the alarm app.")
        }

        // Timer
        Regex("^(?:set|start)(?: a)? timer(?: for)? (.+)$").find(t)?.let { m ->
            val secs = parseDurationSeconds(m.groupValues[1])
            if (secs != null && secs > 0) {
                val intent = Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, "Zenova timer")
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return if (start(intent)) CommandResult(true, "Timer started for ${humanDuration(secs)}.") else CommandResult(true, "I couldn't open the clock app.")
            }
        }

        // Call
        Regex("^(?:call|dial|phone) (.+)$").find(t)?.let { m ->
            val target = m.groupValues[1].trim()
            val digits = target.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.trim()
            if (digits.count { it.isDigit() } >= 3) {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(digits))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return if (start(intent)) CommandResult(true, "Opening the dialer for $target.") else CommandResult(true, "I couldn't open the dialer.")
            }
            val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (start(intent)) CommandResult(true, "Opening the dialer for $target.") else CommandResult(true, "I couldn't open the dialer.")
        }

        // SMS
        Regex("^(?:send (?:a )?(?:text|sms|message) to|text|sms) (.+)$").find(t)?.let { m ->
            val body = m.groupValues[1]
            val number = body.takeWhile { it.isDigit() || it == '+' || it == ' ' }.trim()
            val message = if (number.count { it.isDigit() } >= 3) body.removePrefix(number).trim().trimStart(':', '-', ' ').trim() else ""
            val uri = if (number.count { it.isDigit() } >= 3) Uri.parse("smsto:$number") else Uri.parse("smsto:")
            val intent = Intent(Intent.ACTION_SENDTO, uri)
            if (message.isNotBlank()) intent.putExtra("sms_body", message)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (start(intent)) CommandResult(true, "Opening your messaging app.") else CommandResult(true, "I couldn't open messaging.")
        }

        // Type text via accessibility service
        Regex("^(?:type|write|enter) (.+)$").find(t)?.let { m ->
            val body = text.substringAfterFirstWordSequence(listOf("type", "write", "enter")).trim()
            val acc = ZenovaAccessibilityService.instance
            if (acc != null && acc.typeText(body)) return CommandResult(true, "Typed it.")
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Zenova", body))
            return CommandResult(true, "Accessibility typing is off, so I copied \"$body\" to your clipboard. Enable Zenova device control in Accessibility settings to type directly.")
        }

        // Navigation via accessibility
        if (t in setOf("go home", "home", "home screen")) {
            val acc = ZenovaAccessibilityService.instance
            if (acc != null) { acc.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); return CommandResult(true, "Home.") }
            start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return CommandResult(true, "Home.")
        }
        if (t in setOf("go back", "back", "back button")) {
            val acc = ZenovaAccessibilityService.instance
            if (acc != null) { acc.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); return CommandResult(true, "Back.") }
            return CommandResult(true, "Enable Zenova device control in Accessibility settings to press Back.")
        }
        if (t in setOf("recent apps", "recents", "show recent apps")) {
            val acc = ZenovaAccessibilityService.instance
            if (acc != null) { acc.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS); return CommandResult(true, "Recent apps.") }
            return CommandResult(true, "Enable Zenova device control in Accessibility settings for recent apps.")
        }
        if (t in setOf("open notification shade", "open notifications", "pull down notifications")) {
            val acc = ZenovaAccessibilityService.instance
            if (acc != null) { acc.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); return CommandResult(true, "Opening notifications.") }
            return CommandResult(true, "Enable Zenova device control in Accessibility settings for this.")
        }

        // Open app (check after URL/search so "open youtube.com" stays a URL)
        Regex("^(?:open|launch|start|run) (?:the )?(.+?)(?: app)?$").find(t)?.let { m ->
            val query = m.groupValues[1].trim()
            if (query in setOf("notes", "note", "my notes")) return@let
            if (query in setOf("flashlight", "torch")) return@let
            val opened = openApp(query)
            if (opened != null) return CommandResult(true, "Opening $opened.")
            if (query !in appAliases.keys) return CommandResult(true, "I couldn't find an app called \"$query\" on this phone.")
        }

        // Copy to clipboard
        Regex("^(?:copy|write) (.+?) to (?:the )?clipboard$").find(text.lowercase())?.let { m ->
            val body = text.substring(0, text.lowercase().lastIndexOf(" to ")).substringAfterFirstWordSequence(listOf("copy", "write")).trim()
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Zenova", body))
            return CommandResult(true, "Copied to clipboard.")
        }

        // Device info
        if (t in setOf("what phone is this", "device info", "what device is this", "about this phone")) {
            return CommandResult(true, "This is a ${Build.MANUFACTURER} ${Build.MODEL} running Android ${Build.VERSION.RELEASE}.")
        }

        return CommandResult(false)
    }

    /** Executes an [[ACTION:type|arg]] directive emitted by the AI model. */
    suspend fun executeDirective(type: String, arg: String, settings: ai.zenova.assistant.data.Settings): String {
        val result = when (type) {
            "open_app" -> openApp(arg.lowercase())?.let { "Opened $it." } ?: "Couldn't find app $arg."
            "open_url" -> { openUrl(normalizeUrl(arg)); "Opened $arg." }
            "search" -> { openUrl("https://www.google.com/search?q=" + Uri.encode(arg)); "Searched for $arg." }
            "youtube" -> { openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(arg)); "Searching YouTube for $arg." }
            "call" -> { start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(arg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Opening dialer." }
            "sms" -> { start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(arg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Opening messages." }
            "flashlight" -> { val on = arg.trim().lowercase() !in setOf("off", "false", "0"); setTorch(on); "Flashlight ${if (on) "on" else "off"}." }
            "note" -> { val s = ChatStore(app); s.saveNotes(s.loadNotes() + arg); "Saved to notes." }
            "type" -> { ZenovaAccessibilityService.instance?.typeText(arg)?.let { "Typed it." } ?: "Copied to clipboard.".also { val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; cm.setPrimaryClip(ClipData.newPlainText("Zenova", arg)) } }
            "home" -> { ZenovaAccessibilityService.instance?.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Home." }
            "back" -> { ZenovaAccessibilityService.instance?.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); "Back." }
            "recents" -> { ZenovaAccessibilityService.instance?.performGlobal(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS); "Recent apps." }
            "alarm" -> handle("set alarm at $arg", settings).reply
            "timer" -> handle("set timer for $arg", settings).reply
            "volume" -> handle("volume $arg", settings).reply
            "media" -> handle(arg, settings).reply
            "weather" -> fetchWeather(arg)
            else -> ""
        }
        return result
    }

    private fun normalizeUrl(arg: String): String {
        val a = arg.trim()
        return if (a.startsWith("http://") || a.startsWith("https://")) a else "https://$a"
    }

    private fun openUrl(url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(intent)
    }

    private fun start(intent: Intent): Boolean = try {
        app.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    private fun openApp(query: String): String? {
        val pm = app.packageManager
        val q = query.trim().lowercase()
        // 1. Known alias packages
        appAliases[q]?.forEach { pkg ->
            val i = pm.getLaunchIntentForPackage(pkg)
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (start(i)) return query
            }
        }
        // 2. Direct package name
        if (q.contains('.')) {
            val i = pm.getLaunchIntentForPackage(query)
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (start(i)) return query
            }
        }
        // 3. Installed launcher apps by label
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(launcher, 0)
        val best = activities
            .map { it to it.loadLabel(pm).toString() }
            .filter { (_, label) -> label.lowercase().let { it == q || it.contains(q) || q.contains(it) } }
            .sortedBy { (_, label) -> if (label.equals(query, true)) 0 else if (label.lowercase().startsWith(q)) 1 else 2 }
            .firstOrNull() ?: return null
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(best.first.activityInfo.packageName, best.first.activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return if (start(intent)) best.second else null
    }

    private fun setTorch(on: Boolean): Boolean = try {
        val cm = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull { camId ->
            cm.getCameraCharacteristics(camId).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return false
        cm.setTorchMode(id, on)
        torchOn = on
        true
    } catch (_: Exception) {
        false
    }

    private suspend fun fetchWeather(city: String): String {
        return try {
            val place = if (city.isBlank() || city == "auto") {
                "New York"
            } else city
            val geoReq = Request.Builder()
                .url("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(place))
                .build()
            val geo = http.newCall(geoReq).execute().use { r ->
                if (!r.isSuccessful) return "Weather is unavailable right now."
                JSONObject(r.body?.string().orEmpty())
            }
            val result = geo.optJSONArray("results")?.optJSONObject(0)
                ?: return "I couldn't find a place called $place."
            val lat = result.optDouble("latitude")
            val lon = result.optDouble("longitude")
            val name = result.optString("name", place)
            val wReq = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?current_weather=true&latitude=$lat&longitude=$lon")
                .build()
            val w = http.newCall(wReq).execute().use { r ->
                if (!r.isSuccessful) return "Weather is unavailable right now."
                JSONObject(r.body?.string().orEmpty())
            }.optJSONObject("current_weather") ?: return "Weather is unavailable right now."
            val temp = w.optDouble("temperature")
            val wind = w.optDouble("windspeed")
            val code = w.optInt("weathercode")
            "In $name it's ${temp.toInt()}°C with ${weatherText(code)} and wind around ${wind.toInt()} km/h."
        } catch (_: Exception) {
            "I couldn't reach the weather service right now."
        }
    }

    private fun weatherText(code: Int): String = when (code) {
        0 -> "clear skies"
        1, 2, 3 -> "partly cloudy skies"
        45, 48 -> "fog"
        51, 53, 55, 56, 57 -> "drizzle"
        61, 63, 65, 66, 67, 80, 81, 82 -> "rain"
        71, 73, 75, 77, 85, 86 -> "snow"
        95, 96, 99 -> "thunderstorms"
        else -> "mixed conditions"
    }

    private fun parseTime(s: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(s) ?: return null
        var h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val ap = m.groupValues[3].lowercase()
        if (ap == "pm" && h < 12) h += 12
        if (ap == "am" && h == 12) h = 0
        if (h !in 0..23 || min !in 0..59) return null
        return h to min
    }

    private fun formatTime(h: Int, m: Int): String {
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
        return SimpleDateFormat("h:mm a", Locale.US).format(cal.time)
    }

    private fun parseDurationSeconds(s: String): Int? {
        var total = 0
        var found = false
        Regex("(\\d+)\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)").findAll(s).forEach { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@forEach
            val unit = m.groupValues[2]
            total += when {
                unit.startsWith("h") -> n * 3600
                unit.startsWith("m") -> n * 60
                else -> n
            }
            found = true
        }
        if (!found) s.trim().toIntOrNull()?.let { total = it * 60; found = true }
        return if (found) total else null
    }

    private fun humanDuration(secs: Int): String {
        val h = secs / 3600; val m = (secs % 3600) / 60; val s = secs % 60
        return listOfNotNull(
            if (h > 0) "$h hour${if (h > 1) "s" else ""}" else null,
            if (m > 0) "$m minute${if (m > 1) "s" else ""}" else null,
            if (s > 0) "$s second${if (s > 1) "s" else ""}" else null,
        ).joinToString(" ")
    }

    private fun String.substringAfterFirstWordSequence(prefixes: List<String>): String {
        val lower = lowercase()
        for (p in prefixes) {
            if (lower.startsWith(p)) return substring(p.length)
        }
        return this
    }
}
