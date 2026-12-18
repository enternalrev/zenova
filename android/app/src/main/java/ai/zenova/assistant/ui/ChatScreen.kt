package ai.zenova.assistant.ui

import ai.zenova.assistant.ChatViewModel
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChatScreen(vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val accent = accentFor(vm.settings.accent)
    val listState = rememberLazyListState()
    val count = vm.messages.size + if (vm.busy) 1 else 0

    LaunchedEffect(count, vm.streamingText.length) {
        if (count > 0) listState.animateScrollToItem((count - 1).coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Chat", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onBackground)
                Text(
                    "${vm.providerLabelOf(vm.settings.provider)} · ${vm.settings.model}",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.newChat() }) {
                Icon(Icons.Rounded.Add, contentDescription = "New chat", tint = accent.primary)
            }
        }

        if (vm.messages.isEmpty() && !vm.busy) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Text("Ask Zenova anything", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Type a question or command — she can open apps, set alarms, write notes, check the weather, do math and more.",
                        fontSize = 13.sp,
                        color = scheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.messages) { msg ->
                    val user = msg.role == "user"
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start,
                    ) {
                        Surface(
                            color = if (user) accent.primary else scheme.surfaceVariant,
                            contentColor = if (user) Color(0xFF160A12) else scheme.onSurface,
                            shape = RoundedCornerShape(
                                topStart = 18.dp, topEnd = 18.dp,
                                bottomStart = if (user) 18.dp else 4.dp,
                                bottomEnd = if (user) 4.dp else 18.dp,
                            ),
                            modifier = Modifier.fillMaxWidth(0.86f),
                        ) {
                            Text(msg.text, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                    }
                }
                if (vm.busy) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            Surface(color = scheme.surfaceVariant, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(0.86f)) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (vm.streamingText.isBlank()) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent.primary)
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Text(vm.streamingText.ifBlank { "Thinking…" }, fontSize = 15.sp, color = scheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (vm.error.isNotBlank()) {
            Text(vm.error, color = scheme.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = vm.input,
                onValueChange = { vm.input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message Zenova…") },
                maxLines = 5,
                shape = RoundedCornerShape(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { vm.send() },
                enabled = !vm.busy && vm.input.isNotBlank(),
                modifier = Modifier.size(52.dp).background(
                    if (vm.input.isNotBlank() && !vm.busy) accent.primary else scheme.surfaceVariant,
                    RoundedCornerShape(18.dp),
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color(0xFF160A12))
            }
        }
    }
}
