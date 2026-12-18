package ai.zenova.assistant.ui

import ai.zenova.assistant.ChatViewModel
import ai.zenova.assistant.ZenovaState
import ai.zenova.assistant.voice.FloatingBubbleService
import ai.zenova.assistant.voice.ZenovaService
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(vm: ChatViewModel, onOpenChat: () -> Unit) {
    val context = LocalContext.current
    val state by ZenovaState.state.collectAsState()
    val transcript by ZenovaState.transcript.collectAsState()
    val partial by ZenovaState.partial.collectAsState()
    val reply by ZenovaState.reply.collectAsState()
    val announcement by ZenovaState.announcement.collectAsState()
    val error by ZenovaState.error.collectAsState()
    val settings = vm.settings
    val accent = accentFor(settings.accent)
    val scheme = MaterialTheme.colorScheme

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            try { ZenovaService.listenNow(context) } catch (_: Exception) {}
        }
    }

    fun startVoice() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    micPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } catch (_: Exception) {}
        }
        try { ZenovaService.listenNow(context) } catch (_: Exception) {}
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ZENOVA", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp, color = scheme.primary)
                Text("Your Latina AI voice companion", fontSize = 12.sp, color = scheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.checkForUpdate(false) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Check updates", tint = scheme.onSurfaceVariant)
            }
        }

        if (announcement.isNotBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = scheme.secondaryContainer.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = scheme.secondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(announcement, fontSize = 13.sp, color = scheme.onSecondaryContainer)
                }
            }
        }

        // Avatar stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(350.dp)
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.primary.copy(alpha = 0.22f),
                            accent.glow.copy(alpha = 0.16f),
                            Color(0xFF0B0B16).copy(alpha = 0.9f),
                        ),
                    ),
                )
                .border(1.dp, accent.primary.copy(alpha = 0.35f), RoundedCornerShape(28.dp)),
        ) {
            if (settings.avatarEnabled) {
                AvatarView(Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Zenova", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = accent.primary)
                }
            }
            Surface(
                color = Color(0xCC0B0B16),
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when (state) {
                                    ZenovaState.LISTENING -> accent.secondary
                                    ZenovaState.THINKING -> accent.glow
                                    ZenovaState.SPEAKING -> accent.primary
                                    else -> Color(0xFF64748B)
                                },
                            ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (state) {
                            ZenovaState.LISTENING -> "Listening…"
                            ZenovaState.THINKING -> "Thinking…"
                            ZenovaState.SPEAKING -> "Speaking"
                            else -> if (settings.wakeEnabled) "Say \"Zenova\" to wake me" else "Tap the mic to talk"
                        },
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                }
            }
            Surface(
                color = Color(0xCC0B0B16),
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                Text(
                    "Zenova · 3D anime companion",
                    color = accent.secondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        if (error.isNotBlank()) {
            Text(error, color = scheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }

        // Transcript / reply card
        val showText = partial.isNotBlank() || transcript.isNotBlank() || reply.isNotBlank()
        if (showText) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    if (partial.isNotBlank()) {
                        Text("YOU", fontSize = 10.sp, letterSpacing = 2.sp, color = accent.secondary, fontWeight = FontWeight.Bold)
                        Text(partial, fontSize = 15.sp, color = scheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                    } else if (transcript.isNotBlank()) {
                        Text("YOU", fontSize = 10.sp, letterSpacing = 2.sp, color = accent.secondary, fontWeight = FontWeight.Bold)
                        Text(transcript, fontSize = 15.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (reply.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("ZENOVA", fontSize = 10.sp, letterSpacing = 2.sp, color = accent.primary, fontWeight = FontWeight.Bold)
                        Text(reply, fontSize = 16.sp, color = scheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }

        // Mic + hands-free controls
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { startVoice() },
                modifier = Modifier.weight(1f).height(60.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent.primary, contentColor = Color(0xFF160A12)),
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (state == ZenovaState.LISTENING) "Listening…" else "Talk to Zenova", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = {
                    val next = !settings.wakeEnabled
                    vm.updateSettings { it.copy(wakeEnabled = next) }
                    if (next) {
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            try { ZenovaService.start(context) } catch (_: Exception) {}
                        }
                    } else {
                        try { ZenovaService.stop(context) } catch (_: Exception) {}
                    }
                },
                modifier = Modifier.height(60.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (settings.wakeEnabled) accent.secondary else scheme.surfaceVariant,
                    contentColor = if (settings.wakeEnabled) Color(0xFF1A1206) else scheme.onSurfaceVariant,
                ),
            ) {
                Icon(if (settings.wakeEnabled) Icons.Rounded.GraphicEq else Icons.Rounded.MicOff, contentDescription = "Hands-free wake word")
            }
        }
        Text(
            if (settings.wakeEnabled) "Hands-free is ON — say \"Zenova\" anytime, even with the screen off."
            else "Hands-free is OFF. Turn it on to keep listening for \"Zenova\" in the background.",
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
            textAlign = TextAlign.Center,
        )

        // Quick actions
        Text("Quick actions", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        val chips = listOf(
            "Open YouTube",
            "What's the weather in Miami?",
            "Set alarm for 7:00 am",
            "Flashlight on",
            "Battery",
            "Take a note: buy flowers",
            "Calculate 128 * 4",
            "Set timer for 5 minutes",
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { chip ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.surfaceVariant,
                    modifier = Modifier.clickable {
                        vm.send(chip)
                        onOpenChat()
                    },
                ) {
                    Text(chip, fontSize = 13.sp, color = scheme.onSurface, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
