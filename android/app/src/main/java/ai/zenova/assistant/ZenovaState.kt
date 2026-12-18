package ai.zenova.assistant

import ai.zenova.assistant.data.RemoteConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shared UI/voice state observed by the Compose screens and the voice service. */
object ZenovaState {
    const val IDLE = "idle"
    const val LISTENING = "listening"
    const val THINKING = "thinking"
    const val SPEAKING = "speaking"

    private val _state = MutableStateFlow(IDLE)
    val state: StateFlow<String> = _state.asStateFlow()

    private val _transcript = MutableStateFlow("")
    val transcript: StateFlow<String> = _transcript.asStateFlow()

    private val _reply = MutableStateFlow("")
    val reply: StateFlow<String> = _reply.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial.asStateFlow()

    private val _wakeArmed = MutableStateFlow(false)
    val wakeArmed: StateFlow<Boolean> = _wakeArmed.asStateFlow()

    private val _announcement = MutableStateFlow("")
    val announcement: StateFlow<String> = _announcement.asStateFlow()

    private val _config = MutableStateFlow(RemoteConfig())
    val config: StateFlow<RemoteConfig> = _config.asStateFlow()

    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()

    fun setState(s: String) { _state.value = s }
    fun setTranscript(s: String) { _transcript.value = s }
    fun setReply(s: String) { _reply.value = s }
    fun setAmplitude(a: Float) { _amplitude.value = a.coerceIn(0f, 1f) }
    fun setPartial(s: String) { _partial.value = s }
    fun setWakeArmed(b: Boolean) { _wakeArmed.value = b }
    fun setAnnouncement(s: String) { _announcement.value = s }
    fun setConfig(c: RemoteConfig) { _config.value = c }
    fun setError(s: String) { _error.value = s }
}
