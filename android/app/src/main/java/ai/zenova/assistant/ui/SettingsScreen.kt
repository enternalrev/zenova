package ai.zenova.assistant.ui

import ai.zenova.assistant.BuildConfig
import ai.zenova.assistant.ChatViewModel
import ai.zenova.assistant.ZenovaState
import ai.zenova.assistant.data.PROVIDERS
import ai.zenova.assistant.data.Provider
import ai.zenova.assistant.voice.FloatingBubbleService
import ai.zenova.assistant.voice.ZenovaService
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp, start = 4.dp),
    )
}

@Composable
private fun CardBox(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String = "", checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text("$label: ${"%.2f".format(value)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun SettingsScreen(vm: ChatViewModel) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val accent = accentFor(vm.settings.accent)
    val s = vm.settings
    val config by ZenovaState.config.collectAsState()

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    var providerMenu by remember { mutableStateOf(false) }
    var apiKeyInput by remember(s.provider) { mutableStateOf(vm.apiKeyFor(s.provider)) }
    var keySaved by remember(s.provider) { mutableStateOf(false) }
    var modelInput by remember(s.provider) { mutableStateOf(s.model) }
    var baseUrlInput by remember(s.provider) { mutableStateOf(s.baseUrl) }
    var systemPromptInput by remember { mutableStateOf(s.systemPrompt) }
    var wakePhrasesInput by remember { mutableStateOf(s.wakePhrases) }
    var languageInput by remember { mutableStateOf(s.language) }
    var userNameInput by remember { mutableStateOf(s.userName) }

    // custom model form
    var cpName by remember { mutableStateOf("") }
    var cpUrl by remember { mutableStateOf("") }
    var cpModel by remember { mutableStateOf("") }
    var cpKey by remember { mutableStateOf("") }
    var cpNeedsKey by remember { mutableStateOf(true) }
    var cpMessage by remember { mutableStateOf("") }

    val allProviders: List<Provider> = remember(config.extraProviders, vm.settings.customProvidersJson) {
        PROVIDERS + config.extraProviders + vm.customProviders.map {
            Provider(it.id, it.name, it.baseUrl, it.model, it.models, it.needsKey)
        }
    }
    val currentProvider = allProviders.firstOrNull { it.id == s.provider }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Text("Settings", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onBackground, modifier = Modifier.padding(top = 14.dp))

        // ---------------- AI MODEL ----------------
        SectionTitle("AI model")
        CardBox {
            Text("Provider", fontSize = 12.sp, color = scheme.onSurfaceVariant)
            Box {
                OutlinedButton(
                    onClick = { providerMenu = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(vm.providerLabelOf(s.provider), modifier = Modifier.weight(1f), color = scheme.onSurface)
                    Text("▾", color = scheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                    allProviders.forEach { p ->
                        DropdownMenuItem(
                            text = { Text(p.label) },
                            onClick = {
                                providerMenu = false
                                vm.updateSettings {
                                    it.copy(
                                        provider = p.id,
                                        model = if (p.id == "custom") it.model else p.defaultModel,
                                        baseUrl = if (p.id == "custom") it.baseUrl else p.baseUrl,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = modelInput,
                onValueChange = { modelInput = it; vm.updateSettings { st -> st.copy(model = it.trim()) } },
                label = { Text("Model") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            val modelOptions = currentProvider?.models.orEmpty()
            if (modelOptions.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    modelOptions.forEach { m ->
                        val selected = s.model == m
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) accent.primary.copy(alpha = 0.25f) else scheme.surfaceVariant)
                                .clickable {
                                    modelInput = m
                                    vm.updateSettings { st -> st.copy(model = m) }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) { Text(m, fontSize = 11.sp, color = if (selected) accent.primary else scheme.onSurfaceVariant) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = baseUrlInput,
                onValueChange = { baseUrlInput = it; vm.updateSettings { st -> st.copy(baseUrl = it.trim()) } },
                label = { Text("Base URL (optional for built-in providers)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it; keySaved = false },
                label = { Text("API key (encrypted on device)${if (currentProvider?.needsKey == false) " — not required" else ""}") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
            )
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        vm.setApiKey(s.provider, apiKeyInput)
                        keySaved = true
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Save key") }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (keySaved) "Saved securely" else if (apiKeyInput.isNotBlank()) "Unsaved changes" else "No key stored",
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            SliderRow("Temperature", s.temperature, 0f..1.5f) { v -> vm.updateSettings { it.copy(temperature = v) } }
            SliderRow("Max tokens (${s.maxTokens})", s.maxTokens.toFloat(), 128f..4096f) { v ->
                val rounded = (v / 64).toInt() * 64
                vm.updateSettings { it.copy(maxTokens = rounded.coerceAtLeast(128)) }
            }
            SwitchRow("Stream replies", "Show words as they arrive", s.stream) { v -> vm.updateSettings { it.copy(stream = v) } }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = systemPromptInput,
                onValueChange = { systemPromptInput = it },
                label = { Text("System prompt / personality") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp),
            )
            Button(
                onClick = { vm.updateSettings { it.copy(systemPrompt = systemPromptInput.ifBlank { ai.zenova.assistant.data.DEFAULT_SYSTEM_PROMPT }) } },
                modifier = Modifier.padding(top = 6.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text("Save prompt") }
        }

        // ---------------- CUSTOM MODELS ----------------
        SectionTitle("Custom models")
        CardBox {
            Text(
                "Add any OpenAI-compatible endpoint (Antigem/FreeLLMAPI, Ollama, LM Studio, a proxy, a hosted API). It appears in the provider list and works exactly like the built-in ones.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
            vm.customProviders.forEach { cp ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(cp.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
                        Text("${cp.baseUrl} · ${cp.model}", fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                    OutlinedButton(onClick = { vm.removeCustomProvider(cp.id) }) { Text("Remove") }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = cpName, onValueChange = { cpName = it }, label = { Text("Name (e.g. My Antigem)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
            OutlinedTextField(value = cpUrl, onValueChange = { cpUrl = it }, label = { Text("Base URL (e.g. http://127.0.0.1:8080/v1)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, shape = RoundedCornerShape(14.dp))
            OutlinedTextField(value = cpModel, onValueChange = { cpModel = it }, label = { Text("Models (comma separated)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, shape = RoundedCornerShape(14.dp))
            OutlinedTextField(value = cpKey, onValueChange = { cpKey = it }, label = { Text("API key (optional)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp))
            SwitchRow("Needs API key", "", cpNeedsKey) { cpNeedsKey = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        if (cpName.isBlank() || cpUrl.isBlank() || cpModel.isBlank()) {
                            cpMessage = "Name, base URL and model are required."
                        } else {
                            vm.addCustomProvider(cpName, cpUrl, cpModel, cpKey, cpNeedsKey)
                            cpMessage = "Added ${cpName.trim()} — selected as provider."
                            cpName = ""; cpUrl = ""; cpModel = ""; cpKey = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Add custom model") }
            }
            if (cpMessage.isNotBlank()) Text(cpMessage, fontSize = 12.sp, color = accent.secondary, modifier = Modifier.padding(top = 6.dp))
        }

        // ---------------- VOICE ----------------
        SectionTitle("Voice & wake word")
        CardBox {
            SwitchRow("Hands-free background listening", "Say \"Zenova\" to wake her, even with the screen off", s.wakeEnabled) { on ->
                vm.updateSettings { it.copy(wakeEnabled = on) }
                if (on) {
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        try { ZenovaService.start(context) } catch (_: Exception) {}
                    }
                } else {
                    try { ZenovaService.stop(context) } catch (_: Exception) {}
                }
            }
            OutlinedTextField(
                value = wakePhrasesInput,
                onValueChange = { wakePhrasesInput = it; vm.updateSettings { st -> st.copy(wakePhrases = it) } },
                label = { Text("Wake phrases (comma separated)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            SwitchRow("Send command right after wake word", "\"Zenova open YouTube\" runs immediately", s.autoSendAfterWake) { v -> vm.updateSettings { it.copy(autoSendAfterWake = v) } }
            SwitchRow("Speak replies (TTS)", "", s.speakReplies) { v -> vm.updateSettings { it.copy(speakReplies = v) } }
            SliderRow("Voice speed", s.ttsRate, 0.5f..2.0f) { v -> vm.updateSettings { it.copy(ttsRate = v) } }
            SliderRow("Voice pitch", s.ttsPitch, 0.5f..2.0f) { v -> vm.updateSettings { it.copy(ttsPitch = v) } }
            OutlinedTextField(
                value = languageInput,
                onValueChange = { languageInput = it; vm.updateSettings { st -> st.copy(language = it) } },
                label = { Text("Language (e.g. en-US, es-ES, hi-IN)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            SwitchRow("Haptic feedback", "", s.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
            OutlinedButton(
                onClick = {
                    var tts: TextToSpeech? = null
                    tts = TextToSpeech(context) { status ->
                        if (status == TextToSpeech.SUCCESS) {
                            try {
                                val engine = tts
                                if (engine != null) {
                                    engine.setLanguage(java.util.Locale.forLanguageTag(vm.settings.language))
                                    engine.setSpeechRate(vm.settings.ttsRate)
                                    engine.setPitch(vm.settings.ttsPitch)
                                    engine.speak("Hi, I'm Zenova. I'm ready to help.", TextToSpeech.QUEUE_FLUSH, null, "test")
                                }
                            } catch (_: Exception) {}
                        }
                    }
                },
                modifier = Modifier.padding(top = 6.dp),
            ) { Text("Test voice") }
        }

        // ---------------- AVATAR & LOOK ----------------
        SectionTitle("Avatar & appearance")
        CardBox {
            SwitchRow("Show 3D anime avatar", "Zenova — Latina anime companion", s.avatarEnabled) { v -> vm.updateSettings { it.copy(avatarEnabled = v) } }
            Text("Theme", fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("dark", "light", "system").forEach { t ->
                    val sel = s.theme == t
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (sel) accent.primary.copy(alpha = 0.25f) else scheme.surfaceVariant)
                            .clickable { vm.updateSettings { it.copy(theme = t) } }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) { Text(t.replaceFirstChar { it.uppercase() }, fontSize = 12.sp, color = if (sel) accent.primary else scheme.onSurfaceVariant) }
                }
            }
            Text("Accent", fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ACCENTS.forEach { a ->
                    val sel = s.accent == a.id
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { vm.updateSettings { it.copy(accent = a.id) } }) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a.primary, a.glow)))
                                .border(if (sel) 2.dp else 0.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                                .padding(18.dp),
                        )
                        Text(a.label, fontSize = 10.sp, color = if (sel) accent.primary else scheme.onSurfaceVariant)
                    }
                }
            }
        }

        // ---------------- BACKGROUND & PERMISSIONS ----------------
        SectionTitle("Background & permissions")
        CardBox {
            SwitchRow("Floating Z orb", "Draggable bubble: tap to talk, long-press to open app", s.floatingBubble) { on ->
                if (on && !FloatingBubbleService.hasOverlayPermission(context)) {
                    try {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (_: Exception) {}
                }
                vm.updateSettings { it.copy(floatingBubble = on) }
                if (on) {
                    if (FloatingBubbleService.hasOverlayPermission(context)) FloatingBubbleService.start(context)
                } else {
                    FloatingBubbleService.stop(context)
                }
            }
            SwitchRow("Start on boot", "Restart hands-free and orb after reboot", s.bootStart) { v -> vm.updateSettings { it.copy(bootStart = v) } }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }, modifier = Modifier.weight(1f)) { Text("Mic", fontSize = 12.sp) }
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    }
                }, modifier = Modifier.weight(1f)) { Text("Notifications", fontSize = 12.sp) }
            }
            OutlinedButton(
                onClick = {
                    try {
                        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                        if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    } catch (_: Exception) {
                        try {
                            context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {}
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) { Text("Battery optimization — allow background") }
            OutlinedButton(
                onClick = {
                    try {
                        context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) { Text("Accessibility — enable \"Zenova device control\" for typing & navigation") }
        }

        // ---------------- PRIVACY ----------------
        SectionTitle("Privacy")
        CardBox {
            SwitchRow("Private mode", "Don't save chats, voice history or commands", s.privateMode) { v -> vm.updateSettings { it.copy(privateMode = v) } }
            OutlinedTextField(
                value = userNameInput,
                onValueChange = { userNameInput = it; vm.updateSettings { st -> st.copy(userName = it) } },
                label = { Text("Your name (so Zenova knows who she's talking to)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
        }

        // ---------------- UPDATES ----------------
        SectionTitle("Updates")
        CardBox {
            Text("Zenova v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
            Text("Updates download from GitHub Releases and install over the app — your chats and settings stay.", fontSize = 11.sp, color = scheme.onSurfaceVariant)
            SwitchRow("Check for updates on launch", "", s.autoCheckUpdates) { v -> vm.updateSettings { it.copy(autoCheckUpdates = v) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.checkForUpdate(false) }, enabled = !vm.updateChecking, shape = RoundedCornerShape(12.dp)) {
                    Text(if (vm.updateChecking) "Checking…" else "Check now")
                }
                Spacer(Modifier.width(10.dp))
                if (vm.updateMessage.isNotBlank()) Text(vm.updateMessage, fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
            vm.updateInfo?.let { info ->
                Text("What's new in v${info.version}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent.secondary, modifier = Modifier.padding(top = 8.dp))
                Text(info.notes.take(800), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                vm.updateProgress?.let { p ->
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                Button(
                    onClick = { vm.downloadAndInstallUpdate() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(if (vm.updateProgress != null) "Downloading…" else "Download & install v${info.version}") }
            }
        }

        // ---------------- REMOTE CONFIG ----------------
        SectionTitle("Remote config (secrets)")
        CardBox {
            Text(
                "Hosted at config/zenova.json in the GitHub repo. Edit it on GitHub to push announcements, wake phrases, system-prompt tweaks, extra model providers and feature flags to installed apps without reinstalling.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
            SwitchRow("Sync remote config", "", s.remoteConfigEnabled) { v -> vm.updateSettings { it.copy(remoteConfigEnabled = v) } }
            if (config.announcement.isNotBlank()) {
                Text("Announcement: ${config.announcement}", fontSize = 12.sp, color = accent.secondary, modifier = Modifier.padding(top = 6.dp))
            }
            Text(
                if (config.syncedAt > 0) "Last synced: ${DateFormat.getDateTimeInstance().format(Date(config.syncedAt))}" else "Not synced yet.",
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Button(onClick = { vm.refreshRemoteConfig() }, enabled = !vm.remoteSyncing, shape = RoundedCornerShape(12.dp)) {
                    Text(if (vm.remoteSyncing) "Syncing…" else "Sync now")
                }
                Spacer(Modifier.width(10.dp))
                if (vm.remoteMessage.isNotBlank()) Text(vm.remoteMessage, fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
            if (config.extraProviders.isNotEmpty()) {
                Text("Remote providers: ${config.extraProviders.joinToString { it.label }}", fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            if (config.featureFlags.isNotEmpty()) {
                Text("Flags: ${config.featureFlags.entries.joinToString { "${it.key}=${it.value}" }}", fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }

        SectionTitle("About")
        CardBox {
            Text("Zenova — AI voice assistant with a 3D anime companion.", fontSize = 13.sp, color = scheme.onSurface)
            Text("Wake word · background service · device actions · custom models · OTA updates · remote config.", fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Text("github.com/enternalrev/zenova", fontSize = 11.sp, color = accent.primary, modifier = Modifier.padding(top = 4.dp))
        }

        Spacer(Modifier.height(30.dp))
    }
}
