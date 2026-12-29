package dev.skyphone.app

import android.os.Bundle
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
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
    var listening by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsLanguageAvailable by remember { mutableStateOf(false) }
    var screenContext by remember { mutableStateOf("") }
    var screenContextStatus by remember { mutableStateOf("Screen context off") }
    var appPackageInput by remember { mutableStateOf("") }
    var actionPreview by remember { mutableStateOf("") }
    var actionStatus by remember { mutableStateOf("") }
    var clickTargets by remember { mutableStateOf(emptyList<ScreenContextService.ClickTarget>()) }
    var clickFromCache by remember { mutableStateOf(false) }
    var pendingClick by remember { mutableStateOf<ScreenContextService.ClickTarget?>(null) }
    var pendingClickFromCache by remember { mutableStateOf(false) }
    var editableTargets by remember { mutableStateOf(emptyList<ScreenContextService.EditableTarget>()) }
    var editableFromCache by remember { mutableStateOf(false) }
    var pendingEdit by remember { mutableStateOf<ScreenContextService.EditableTarget?>(null) }
    var pendingEditFromCache by remember { mutableStateOf(false) }
    var textToSet by remember { mutableStateOf("SKYPHONE-TEST") }
    var askToOpen by remember { mutableStateOf(false) }
    val phonePolicy = remember { PhoneActionPolicy(context.applicationContext) }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    val tts = remember {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsLanguageAvailable = engine.setLanguage(java.util.Locale.forLanguageTag("id-ID")) >= TextToSpeech.LANG_AVAILABLE
                ttsReady = true
            } else {
                voiceError = "Android text-to-speech engine unavailable"
            }
        }
        engine
    }
    DisposableEffect(recognizer, tts) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) { listening = false; voiceError = "Speech error: $error" }
                override fun onResults(results: Bundle?) {
                    listening = false
                    input = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (input.isBlank()) voiceError = "No speech recognized. Try again or type your message."
                }
            override fun onPartialResults(partialResults: Bundle?) {
                input = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        onDispose {
            recognizer?.destroy()
            tts.stop()
            tts.shutdown()
        }
    }
    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = Unit
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) = Unit
            override fun onError(utteranceId: String?, errorCode: Int) { voiceError = "Speech playback failed ($errorCode)" }
        })
        onDispose { tts.setOnUtteranceProgressListener(null) }
    }
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (recognizer == null) voiceError = "No Android speech recognition service is available"
            else startListening(context, recognizer)
        } else voiceError = "Microphone permission denied. You can still type a message."
    }
    LaunchedEffect(Unit) { messages.addAll(history.load()) }

    fun persist() = history.save(messages)

    fun showOverlayPanel(preview: String, action: ScreenContextService.OverlayAction): Boolean {
        val shown = ScreenContextService.showActionPanel(context.packageName, preview, action)
        if (shown) (context as? ComponentActivity)?.moveTaskToBack(true)
        return shown
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("SkyPhone", style = MaterialTheme.typography.headlineMedium)
            Text("AI assistant · phone control off", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { context.startActivity(Intent(context, ProviderSettingsActivity::class.java)) }) {
                Text("Provider settings")
            }
            Button(onClick = { context.startActivity(Intent(context, PhoneControlSettingsActivity::class.java)) }) {
                Text("Phone control settings")
            }
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text("Enable screen context in Accessibility settings")
            }
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                messages.forEach { message ->
                    Text(
                        (if (message.role == "user") "You: " else "SkyPhone: ") + message.text,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                }
            }
            if (voiceError.isNotBlank()) Text(voiceError, color = MaterialTheme.colorScheme.error)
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
                            val screen = screenContext
                            val content = if (screen.isBlank()) prompt else "$prompt\n\n[Screen context supplied by user]\n$screen"
                            messages += ChatMessage(role = "user", text = content)
                            persist()
                            input = ""
                            screenContext = ""
                            screenContextStatus = "Screen context sent with this message"
                            busy = true
                        activeJob = scope.launch {
                            val answerIndex = messages.size
                            messages += ChatMessage(role = "assistant", text = "")
                            persist()
                            val result = runCatching {
                                AssistantClient(SecureProviderStore(context.applicationContext)).answer(content) { chunk ->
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
            OutlinedTextField(
                value = appPackageInput,
                onValueChange = { appPackageInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("App package to open") },
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { appPackageInput = "com.android.settings" }) { Text("Settings package") }
                Button(onClick = { appPackageInput = "com.samsung.android.app.notes" }) { Text("Samsung Notes package") }
            }
            Button(onClick = {
                val packageName = appPackageInput.trim()
                if (packageName.isBlank()) actionStatus = "Enter an app package first"
                else {
                    actionPreview = "Open app: $packageName"
                    askToOpen = phonePolicy.mode() == ConfirmationMode.ALWAYS
                    if (!askToOpen) {
                        actionStatus = phonePolicy.openApp(context, packageName).fold({ "App opened" }, { it.message ?: "Could not open app" })
                    }
                }
            }) { Text("Preview open app") }
            if (actionPreview.isNotBlank()) {
                Text("Action preview: $actionPreview")
                if (askToOpen) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            askToOpen = false
                            actionStatus = phonePolicy.openApp(context, appPackageInput.trim())
                                .fold({ "App opened" }, { it.message ?: "Could not open app" })
                        }) { Text("Confirm") }
                        Button(onClick = { askToOpen = false; actionPreview = ""; actionStatus = "Action cancelled" }) { Text("Cancel") }
                    }
                }
            }
            if (actionStatus.isNotBlank()) Text(actionStatus, style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                val inspection = ScreenContextService.inspectClickableTargets(context.packageName)
                clickFromCache = inspection?.fromCache == true
                clickTargets = inspection?.targets.orEmpty()
                actionStatus = when {
                    inspection == null -> "No recent target app controls yet. Open the target app, then return to SkyPhone."
                    clickTargets.isEmpty() -> "No labeled clickable controls in ${inspection.packageName}"
                    inspection.fromCache -> "Last-seen controls from ${inspection.packageName}. Select one, then Show overlay panel to bring that app back."
                    else -> "Review ${inspection.packageName} targets; selecting one only opens overlay preview"
                }
            }) { Text("Inspect clickable controls") }
            clickTargets.forEach { target ->
                Button(onClick = {
                    pendingClick = target
                    pendingClickFromCache = clickFromCache
                    actionPreview = "Tap '${target.label}' in ${target.packageName}"
                    actionStatus = ""
                }) { Text("Select: ${target.label} (${target.bounds})") }
            }
            pendingClick?.let { target ->
                Text("Confirm tap: '${target.label}' in ${target.packageName} at ${target.bounds}")
                if (pendingClickFromCache) {
                    Text("Last-seen control from ${target.packageName}. Show overlay panel moves SkyPhone to the background so the target app is visible; Confirm only succeeds if the same control is still there.")
                }
                Button(onClick = {
                    val shown = showOverlayPanel(
                        "Tap '${target.label}' in ${target.packageName} at ${target.bounds}",
                        ScreenContextService.OverlayAction.Click(target.fingerprint, target.label, target.bounds),
                    )
                    if (shown) {
                        actionStatus = "Overlay panel shown on target app"
                        pendingClick = null
                        clickTargets = emptyList()
                        actionPreview = ""
                    } else {
                        actionStatus = "Could not show overlay panel; Accessibility service may be off."
                    }
                }) { Text("Show overlay panel") }
                if (!pendingClickFromCache) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val clicked = ScreenContextService.clickTarget(context.packageName, target.fingerprint, target.label, target.bounds)
                            actionStatus = if (clicked) "Tap performed" else "Target changed or click failed; no action performed"
                            pendingClick = null
                            clickTargets = emptyList()
                            actionPreview = ""
                        }) { Text("Confirm tap") }
                        Button(onClick = { pendingClick = null; actionPreview = ""; actionStatus = "Tap cancelled" }) { Text("Cancel") }
                    }
                } else {
                    Button(onClick = { pendingClick = null; actionPreview = ""; actionStatus = "Tap cancelled" }) { Text("Cancel") }
                }
            }
            Button(onClick = {
                val inspection = ScreenContextService.inspectEditableTargets(context.packageName)
                editableFromCache = inspection?.fromCache == true
                editableTargets = inspection?.targets.orEmpty().filterNot { it.password }
                actionStatus = when {
                    inspection == null -> "No recent target app fields yet. Open the target app, then return to SkyPhone."
                    editableTargets.isEmpty() -> "No non-password editable fields in ${inspection.packageName}"
                    inspection.fromCache -> "Last-seen fields from ${inspection.packageName}. Reopen target app to run an action."
                    else -> "Select a field in ${inspection.packageName}; text will only be set after confirmation"
                }
            }) { Text("Inspect editable fields") }
            editableTargets.forEach { target ->
                Button(onClick = {
                    pendingEdit = target
                    pendingEditFromCache = editableFromCache
                    actionPreview = "Set text in ${target.packageName} field '${target.label}' at ${target.bounds}"
                    actionStatus = ""
                }) { Text("Select field: ${target.label} (${target.bounds})") }
            }
            pendingEdit?.let { target ->
                OutlinedTextField(value = textToSet, onValueChange = { textToSet = it }, label = { Text("Text to enter (test only)") })
                if (pendingEditFromCache) {
                    Text("Cached from ${target.packageName}. Text entry is not available while SkyPhone covers that app; no action will run.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pendingEdit = null; actionPreview = ""; actionStatus = "Text entry cancelled" }) { Text("Cancel") }
                    }
                } else {
                    Text("Confirm will replace field contents. Password fields are excluded; do not use for messages or sensitive data.")
                    Button(onClick = {
                        val shown = showOverlayPanel(
                            "Set text in ${target.packageName} field '${target.label}' to '${textToSet.take(40)}'",
                            ScreenContextService.OverlayAction.SetText(target.fingerprint, target.label, target.bounds, textToSet),
                        )
                        if (shown) {
                            actionStatus = "Overlay panel shown on target app"
                            pendingEdit = null
                            editableTargets = emptyList()
                            actionPreview = ""
                        } else {
                            actionStatus = "Could not show overlay panel; Accessibility service may be off."
                        }
                    }, enabled = textToSet.isNotEmpty()) { Text("Show overlay panel") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val changed = ScreenContextService.setTargetText(context.packageName, target.fingerprint, textToSet, target.label, target.bounds)
                            actionStatus = if (changed) "Text set" else "Field changed or action failed; no text set"
                            pendingEdit = null
                            editableTargets = emptyList()
                            actionPreview = ""
                        }, enabled = textToSet.isNotEmpty()) { Text("Confirm set text") }
                        Button(onClick = { pendingEdit = null; actionPreview = ""; actionStatus = "Text entry cancelled" }) { Text("Cancel") }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    voiceError = ""
                    if (recognizer == null) voiceError = "No Android speech recognition service is available"
                    else if (listening) recognizer.stopListening()
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening(context, recognizer)
                    else requestMic.launch(Manifest.permission.RECORD_AUDIO)
                }, enabled = recognizer != null) { Text(if (listening) "Stop listening" else "Talk") }
                Button(onClick = {
                    val last = messages.lastOrNull { it.role == "assistant" }?.text.orEmpty()
                    voiceError = when {
                        !ttsReady -> "Android text-to-speech engine is still loading"
                        !ttsLanguageAvailable -> "Indonesian voice is unavailable. Choose/install an Indonesian TTS voice in Android settings."
                        last.isBlank() -> "No assistant reply to read yet"
                        tts.speak(last, TextToSpeech.QUEUE_FLUSH, null, "skyphone-answer") == TextToSpeech.ERROR -> "Could not start speech playback"
                        else -> ""
                    }
                }, enabled = ttsReady) { Text("Speak") }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val manager = context.getSystemService(AccessibilityManager::class.java)
                        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                            .any { it.resolveInfo.serviceInfo.name == ScreenContextService::class.java.name }
                        if (enabled) {
                            val captured = ScreenContextService.snapshotOtherApp(context.packageName).orEmpty()
                            screenContext = captured
                            screenContextStatus = if (captured.isBlank()) {
                                "No recent other-app snapshot. Open target app first, then return to SkyPhone."
                            } else {
                                "Review preview, then Send to include this snapshot"
                            }
                        } else screenContextStatus = "Enable SkyPhone screen context in Accessibility settings first"
                    },
                    enabled = !busy,
                ) { Text(if (screenContext.isBlank()) "Capture other app screen" else "Refresh other app screen") }
                if (screenContextStatus.isNotBlank()) Text(screenContextStatus, style = MaterialTheme.typography.bodySmall)
                if (screenContext.isNotBlank()) {
                    Text(
                        screenContext,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()).padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { screenContext = ""; screenContextStatus = "Screen context removed from draft" }) {
                        Text("Remove screen context")
                    }
                }
            }
        }
    }
}

private fun startListening(context: android.content.Context, recognizer: SpeechRecognizer?) {
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }
    recognizer?.startListening(intent)
}
