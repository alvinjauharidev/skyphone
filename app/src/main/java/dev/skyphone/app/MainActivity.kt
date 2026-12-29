package dev.skyphone.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { SkyPhoneChat() } }
    }
}

@Composable
private fun SkyPhoneChat() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history = remember { ChatHistoryStore(context.applicationContext) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(Unit) { messages.addAll(history.load()) }

    fun persist() = history.save(messages)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("SkyPhone", style = MaterialTheme.typography.headlineMedium)
            Text("AI assistant · phone control off", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { context.startActivity(Intent(context, ProviderSettingsActivity::class.java)) }) {
                Text("Provider settings")
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages) { message ->
                    Text(
                        (if (message.role == "user") "You: " else "SkyPhone: ") + message.text,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Message") },
                    enabled = !busy,
                )
                Button(onClick = {
                    input.trim().takeIf(String::isNotEmpty)?.let { prompt ->
                        messages += ChatMessage(role = "user", text = prompt)
                        persist()
                        input = ""
                        busy = true
                        activeJob = scope.launch {
                            val answerIndex = messages.size
                            messages += ChatMessage(role = "assistant", text = "")
                            persist()
                            val result = runCatching {
                                AssistantClient(SecureProviderStore(context.applicationContext)).answer(prompt) { chunk ->
                                    messages[answerIndex] = messages[answerIndex].copy(text = messages[answerIndex].text + chunk)
                                    persist()
                                }
                            }
                            result.onFailure { failure ->
                                messages[answerIndex] = messages[answerIndex].copy(
                                    text = if (failure is kotlinx.coroutines.CancellationException) messages[answerIndex].text + " [stopped]"
                                    else "Error: ${failure.message ?: "Request failed"}",
                                )
                                persist()
                            }
                            busy = false
                            activeJob = null
                        }
                    }
                }, enabled = !busy) { Text(if (busy) "Working…" else "Send") }
                if (busy) Button(onClick = { activeJob?.cancel(); busy = false }) { Text("Stop") }
            }
        }
    }
}
