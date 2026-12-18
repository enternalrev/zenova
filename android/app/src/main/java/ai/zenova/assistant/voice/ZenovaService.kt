package ai.zenova.assistant.voice

import ai.zenova.assistant.AssistantEngine
import ai.zenova.assistant.MainActivity
import ai.zenova.assistant.R
import ai.zenova.assistant.ZenovaApp
import ai.zenova.assistant.ZenovaState
import ai.zenova.assistant.data.Message
import ai.zenova.assistant.data.Settings
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Zenova's hands-free voice service.
 *  - Keeps the microphone open in the background and listens for the wake word ("Zenova").
 *  - On wake, captures one command, thinks, answers with TTS and goes back to wake listening.
 *  - Runs as a microphone foreground service with an ongoing notification.
 */
class ZenovaService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var engine: AssistantEngine
    private lateinit var app: ZenovaApp
    private var settings: Settings = Settings()

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mode = MODE_WAKE
    private var lastPartial = ""
    private var captureFromWake = false
    private var amplitudeJob: Job? = null
    private var pendingRestart: Runnable? = null
    private var silenceTimeout: Runnable? = null
    private var speakText = ""
    private var currentState = ZenovaState.IDLE

    override fun onCreate() {
        super.onCreate()
        app = application as ZenovaApp
        engine = AssistantEngine(app)
        settings = app.settingsRepo.load()
        isRunning = true
        initTts()
        main.post { refreshNotification() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        settings = app.settingsRepo.load()
        ensureForeground()
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN -> {
                stopSpeaking()
                startCaptureFromUser()
            }
            else -> {
                if (settings.wakeEnabled) {
                    enterWakeMode()
                } else {
                    startCaptureFromUser()
                }
            }
        }
        return START_STICKY
    }

    private fun ensureForeground() {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val talk = PendingIntent.getService(
            this, 1, Intent(this, ZenovaService::class.java).setAction(ACTION_LISTEN),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ZenovaService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val status = when (currentState) {
            ZenovaState.LISTENING -> "Listening…"
            ZenovaState.THINKING -> "Thinking…"
            ZenovaState.SPEAKING -> "Speaking"
            else -> if (settings.wakeEnabled) "Say \"Zenova\" to wake me" else "Ready"
        }
        val notif: Notification = NotificationCompat.Builder(this, ZenovaApp.CHANNEL_VOICE)
            .setSmallIcon(R.drawable.ic_zenova_notif)
            .setContentTitle("Zenova")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(content)
            .addAction(0, "Talk", talk)
            .addAction(0, "Stop", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (hasMic) type = type or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = type or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notif, type)
        } catch (_: Exception) {
            // Some ROMs reject the mic type if permission was revoked; retry without a type.
            try { ServiceCompat.startForeground(this, NOTIFICATION_ID, notif, 0) } catch (_: Exception) {}
        }
    }

    private fun refreshNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val talk = PendingIntent.getService(
            this, 1, Intent(this, ZenovaService::class.java).setAction(ACTION_LISTEN),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, ZenovaService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val status = when (currentState) {
            ZenovaState.LISTENING -> "Listening…"
            ZenovaState.THINKING -> "Thinking…"
            ZenovaState.SPEAKING -> "Speaking"
            else -> if (settings.wakeEnabled) "Say \"Zenova\" to wake me" else "Ready"
        }
        val notif = NotificationCompat.Builder(this, ZenovaApp.CHANNEL_VOICE)
            .setSmallIcon(R.drawable.ic_zenova_notif)
            .setContentTitle("Zenova")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(content)
            .addAction(0, "Talk", talk)
            .addAction(0, "Stop", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try { nm.notify(NOTIFICATION_ID, notif) } catch (_: Exception) {}
    }

    private fun setState(s: String) {
        currentState = s
        ZenovaState.setState(s)
        refreshNotification()
    }

    // ---------------- TTS ----------------

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                configureTts()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { startAmplitudeAnimation() }
            override fun onDone(utteranceId: String?) { main.post { onSpeechFinished() } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { main.post { onSpeechFinished() } }
            override fun onError(utteranceId: String?, errorCode: Int) { main.post { onSpeechFinished() } }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { /* interrupted by us */ }
        })
    }

    private fun configureTts() {
        val t = tts ?: return
        val locale = try { Locale.forLanguageTag(settings.language) } catch (_: Exception) { Locale.US }
        try { t.setLanguage(locale) } catch (_: Exception) {}
        t.setSpeechRate(settings.ttsRate.coerceIn(0.5f, 2.0f))
        t.setPitch(settings.ttsPitch.coerceIn(0.5f, 2.0f))
    }

    private fun speak(text: String) {
        val clean = text.replace(Regex("[*_`#>]"), "").trim()
        if (clean.isEmpty() || !settings.speakReplies || !ttsReady) {
            onSpeechFinished()
            return
        }
        setState(ZenovaState.SPEAKING)
        configureTts()
        val params = Bundle()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, UTTERANCE_ID)
    }

    private fun stopSpeaking() {
        try { tts?.stop() } catch (_: Exception) {}
        amplitudeJob?.cancel()
        ZenovaState.setAmplitude(0f)
    }

    private fun startAmplitudeAnimation() {
        amplitudeJob?.cancel()
        amplitudeJob = scope.launch {
            var t = 0.0
            while (isActive && currentState == ZenovaState.SPEAKING) {
                t += 0.45
                val v = 0.25 + 0.55 * kotlin.math.abs(kotlin.math.sin(t)) * (0.7 + 0.3 * kotlin.math.sin(t * 2.3))
                ZenovaState.setAmplitude(v.toFloat())
                delay(55)
            }
        }
    }

    private fun onSpeechFinished() {
        amplitudeJob?.cancel()
        ZenovaState.setAmplitude(0f)
        setState(ZenovaState.IDLE)
        if (settings.wakeEnabled) {
            enterWakeMode()
        } else {
            stopSelf()
        }
    }

    // ---------------- Speech recognition ----------------

    private fun destroyRecognizer() {
        pendingRestart?.let { main.removeCallbacks(it) }
        silenceTimeout?.let { main.removeCallbacks(it) }
        pendingRestart = null
        silenceTimeout = null
        try { recognizer?.cancel() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    private fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun enterWakeMode() {
        destroyRecognizer()
        if (!hasMic()) {
            ZenovaState.setError("Microphone permission is needed for wake word and voice commands.")
            setState(ZenovaState.IDLE)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            ZenovaState.setError("This device has no speech recognizer. Install/enable Google speech services.")
            setState(ZenovaState.IDLE)
            return
        }
        mode = MODE_WAKE
        captureFromWake = false
        setState(ZenovaState.IDLE)
        startListening()
    }

    private fun startCaptureFromUser() {
        destroyRecognizer()
        if (!hasMic()) {
            ZenovaState.setError("Microphone permission is needed for voice commands.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            ZenovaState.setError("This device has no speech recognizer.")
            return
        }
        mode = MODE_CAPTURE
        captureFromWake = false
        lastPartial = ""
        ZenovaState.setPartial("")
        setState(ZenovaState.LISTENING)
        startListening()
    }

    private fun startListening() {
        if (mode != MODE_WAKE && mode != MODE_CAPTURE) return
        try { recognizer?.cancel() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.language.ifBlank { "en-US" })
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        try { r.startListening(intent) } catch (_: Exception) {
            scheduleRestart(400)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (mode != MODE_WAKE && mode != MODE_CAPTURE) return
        pendingRestart?.let { main.removeCallbacks(it) }
        val runnable = Runnable {
            pendingRestart = null
            if (mode == MODE_WAKE || mode == MODE_CAPTURE) startListening()
        }
        pendingRestart = runnable
        main.postDelayed(runnable, delayMs)
    }

    private fun wakePhrases(): List<String> =
        WakeWord.parsePhrases(settings.wakePhrases, ZenovaState.config.value.wakePhrases)

    private fun handleWake(match: WakeWord.Match) {
        if (mode != MODE_WAKE) return
        vibrate(30)
        val command = match.command.trim()
        if (command.length >= 2 && settings.autoSendAfterWake) {
            destroyRecognizer()
            process(command)
        } else {
            // Only the wake word was said: switch to capture mode for the next utterance.
            mode = MODE_CAPTURE
            captureFromWake = true
            lastPartial = ""
            ZenovaState.setPartial("")
            setState(ZenovaState.LISTENING)
            scheduleRestart(120)
        }
    }

    private fun finishCapture(text: String) {
        if (mode != MODE_CAPTURE) return
        val clean = text.trim()
        if (clean.isEmpty()) {
            if (settings.wakeEnabled) enterWakeMode() else stopSelf()
            return
        }
        destroyRecognizer()
        process(clean)
    }

    private fun process(text: String) {
        mode = MODE_BUSY
        ZenovaState.setTranscript(text)
        ZenovaState.setPartial("")
        setState(ZenovaState.THINKING)
        app.chatStore.addCommandHistory(text)
        scope.launch {
            val history = app.chatStore.loadConversations().firstOrNull { it.id == "voice" }?.messages?.takeLast(10) ?: emptyList()
            val reply = engine.ask(
                userText = text,
                history = history,
                settings = app.settingsRepo.load(),
                allowCommands = true,
                saveVoice = true,
            )
            ZenovaState.setReply(reply)
            if (reply.isBlank()) {
                onSpeechFinished()
            } else {
                speak(reply)
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            val a = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (mode != MODE_BUSY) ZenovaState.setAmplitude(a * 0.6f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (t.isBlank()) return
            lastPartial = t
            if (mode == MODE_WAKE) {
                val m = WakeWord.match(t, wakePhrases())
                if (m != null) handleWake(m)
            } else if (mode == MODE_CAPTURE) {
                ZenovaState.setPartial(t)
                silenceTimeout?.let { main.removeCallbacks(it) }
                val runnable = Runnable {
                    if (mode == MODE_CAPTURE && lastPartial.isNotBlank()) finishCapture(lastPartial)
                }
                silenceTimeout = runnable
                main.postDelayed(runnable, 4500)
            }
        }

        override fun onResults(results: Bundle?) {
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val t = list.firstOrNull { it.isNotBlank() } ?: lastPartial
            lastPartial = ""
            when (mode) {
                MODE_WAKE -> {
                    val m = WakeWord.match(t, wakePhrases())
                    if (m != null) {
                        handleWake(m)
                    } else {
                        scheduleRestart(150)
                    }
                }
                MODE_CAPTURE -> {
                    if (t.isNotBlank()) finishCapture(t) else scheduleRestart(150)
                }
                else -> {}
            }
        }

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    ZenovaState.setError("Microphone permission is needed for wake word and voice commands.")
                    setState(ZenovaState.IDLE)
                    mode = MODE_IDLE
                }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (mode == MODE_CAPTURE && lastPartial.isNotBlank()) {
                        finishCapture(lastPartial)
                    } else if (mode == MODE_WAKE || mode == MODE_CAPTURE) {
                        scheduleRestart(350)
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> scheduleRestart(500)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> scheduleRestart(900)
                SpeechRecognizer.ERROR_AUDIO -> scheduleRestart(700)
                else -> scheduleRestart(400)
            }
        }
    }

    private fun vibrate(ms: Long) {
        if (!settings.haptics) return
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(ms)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        isRunning = false
        destroyRecognizer()
        stopSpeaking()
        try { tts?.shutdown() } catch (_: Exception) {}
        tts = null
        if (currentState != ZenovaState.IDLE) {
            ZenovaState.setState(ZenovaState.IDLE)
            ZenovaState.setAmplitude(0f)
            ZenovaState.setPartial("")
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "ai.zenova.assistant.action.START"
        const val ACTION_STOP = "ai.zenova.assistant.action.STOP"
        const val ACTION_LISTEN = "ai.zenova.assistant.action.LISTEN"
        const val NOTIFICATION_ID = 7101
        const val UTTERANCE_ID = "zenova_reply"

        private const val MODE_IDLE = 0
        private const val MODE_WAKE = 1
        private const val MODE_CAPTURE = 2
        private const val MODE_BUSY = 3

        @Volatile var isRunning = false

        fun start(context: Context) {
            val i = Intent(context, ZenovaService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ZenovaService::class.java).setAction(ACTION_STOP))
        }

        fun listenNow(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ZenovaService::class.java).setAction(ACTION_LISTEN))
        }
    }
}
