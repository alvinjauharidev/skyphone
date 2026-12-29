package dev.skyphone.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

class ProviderSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SecureProviderStore(applicationContext)
        setContent {
            MaterialTheme {
                ProviderSettingsScreen(
                    initial = store.load(),
                    onSave = { config, key -> store.save(config, key) },
                    onBack = ::finish,
                )
            }
        }
    }
}

@Composable
private fun ProviderSettingsScreen(
    initial: ProviderConfig,
    onSave: (ProviderConfig, String) -> Unit,
    onBack: () -> Unit,
) {
    var kind by remember { mutableStateOf(initial.kind) }
    var model by remember { mutableStateOf(initial.model) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    Surface {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("AI provider", style = MaterialTheme.typography.headlineMedium)
            Text("Selected: ${kind.label}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderKind.entries.forEach { option ->
                    Button(onClick = { kind = option; saved = false }) { Text(option.label) }
                }
            }
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; saved = false },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Model ID") },
                singleLine = true,
            )
            if (kind == ProviderKind.OPENAI_COMPATIBLE) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; saved = false },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Base URL") },
                    singleLine = true,
                )
            }
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; saved = false },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (initial.hasApiKey) "API key (blank keeps saved key)" else "API key") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
            )
            Button(
                onClick = {
                    val config = ProviderConfig(kind, model.trim(), baseUrl.trim(), hasApiKey = true)
                    if (apiKey.isNotBlank()) onSave(config, apiKey.trim())
                    saved = true
                    apiKey = ""
                },
                enabled = model.isNotBlank() && (initial.hasApiKey || apiKey.isNotBlank()),
            ) { Text("Save provider") }
            if (saved) Text("Saved securely on this device")
            Button(onClick = onBack) { Text("Back to chat") }
        }
    }
}
