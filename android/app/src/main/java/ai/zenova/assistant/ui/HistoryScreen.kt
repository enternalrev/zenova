package ai.zenova.assistant.ui

import ai.zenova.assistant.ChatViewModel
import ai.zenova.assistant.ZenovaState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val accent = accentFor(vm.settings.accent)
    val config by ZenovaState.config.collectAsState()
    var noteInput by remember { mutableStateOf("") }
    val store = vm.appContext.chatStore
    var commandHistory by remember { mutableStateOf(store.loadCommandHistory()) }

    LaunchedEffect(vm.messages.size) { vm.refreshNotes() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("History", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onBackground)
                    Text("${vm.conversations.size} conversations · ${vm.notes.size} notes", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = {
                    vm.clearAllHistory()
                    commandHistory = emptyList()
                }) { Text("Clear all") }
            }
        }

        if (vm.conversations.isEmpty()) {
            item { Text("No conversations yet.", fontSize = 13.sp, color = scheme.onSurfaceVariant) }
        }
        items(vm.conversations) { c ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { vm.openConversation(c.id) },
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, maxLines = 1)
                        Text(
                            "${c.messages.size} messages · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.updatedAt))}",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.deleteConversation(c.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = scheme.error)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Notes", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Add a note…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    if (noteInput.isNotBlank()) {
                        vm.addNote(noteInput)
                        noteInput = ""
                    }
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add note", tint = accent.primary)
                }
            }
        }
        itemsIndexed(vm.notes) { i, n ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(n, fontSize = 14.sp, color = scheme.onSurface, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteNote(i) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete note", tint = scheme.error)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Voice commands", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        }
        if (commandHistory.isEmpty()) {
            item { Text("Commands you say to Zenova will appear here.", fontSize = 13.sp, color = scheme.onSurfaceVariant) }
        }
        items(commandHistory) { cmd ->
            Text("• $cmd", fontSize = 13.sp, color = scheme.onSurfaceVariant)
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text("Remote config", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            Text(
                if (config.syncedAt > 0) "Last synced ${DateFormat.getDateTimeInstance().format(Date(config.syncedAt))}"
                else "Not synced yet — connect to the internet.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
            if (config.raw.isNotBlank()) {
                Text(config.raw.take(1200), fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
