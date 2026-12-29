package dev.skyphone.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class PhoneControlSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val policy = PhoneActionPolicy(applicationContext)
        setContent {
            var mode by remember { mutableStateOf(policy.mode()) }
            MaterialTheme {
                Surface {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Phone control policy", style = MaterialTheme.typography.headlineMedium)
                        Text("MVP currently supports opening an app only. AI-triggered actions are not enabled.")
                        ConfirmationMode.entries.forEach { option ->
                            androidx.compose.foundation.layout.Row {
                                RadioButton(selected = mode == option, onClick = {
                                    mode = option
                                    policy.setMode(option)
                                })
                                Text(option.label, modifier = Modifier.padding(top = 12.dp))
                            }
                        }
                        Button(onClick = ::finish) { Text("Done") }
                    }
                }
            }
        }
    }
}
