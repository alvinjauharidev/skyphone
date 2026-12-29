package dev.skyphone.app

import android.os.Bundle
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import android.os.Handler
import android.os.Looper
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
    var askToOpen by remember { mutableStateOf(false) }
    var askBack by remember { mutableStateOf(false) }
    var backTarget by remember { mutableStateOf<ScreenContextService.ScreenState?>(null) }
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
            Button(onClick = { context.startActivity(Intent(context, PhoneControlSettingsActivity::class.java)) }) {
                Text("Phone control settings")
            }
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text("Enable screen context in Accessibility settings")
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages) { message ->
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
                actionStatus = "SkyPhone hidden; inspecting target screen"
                (context as? ComponentActivity)?.moveTaskToBack(true)
                Handler(Looper.getMainLooper()).postDelayed({
                    val target = ScreenContextService.inspectTarget(context.packageName)
                    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    if (target == null) {
                        actionStatus = "Could not inspect another app. Open a readable, non-sensitive screen first."
                        actionPreview = ""
                        askBack = false
                    } else {
                        backTarget = target
                        actionPreview = "Press Android Back in ${target.packageName}\nScreen fingerprint: ${target.fingerprint}\nVisible text stays hidden in this preview."
                        actionStatus = "Target captured. Confirm only if target screen stays unchanged."
                        askBack = true
                    }
                }, 700L)
            }) { Text("Preview Back") }
            if (askBack) {
                Text("Confirm only if package and visible text match current target screen. Screen will be checked again before Back.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val expected = backTarget
                        askBack = false
                        actionStatus = "SkyPhone hidden; rechecking target screen"
                        (context as? ComponentActivity)?.moveTaskToBack(true)
                        Handler(Looper.getMainLooper()).postDelayed({
                            val current = ScreenContextService.inspectTarget(context.packageName)
                            val valid = expected != null && current != null &&
                                expected.packageName == current.packageName && expected.fingerprint == current.fingerprint
                            if (!valid) {
                                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                                actionStatus = "Screen changed; Back cancelled. Preview again on the target screen."
                                actionPreview = ""
                            } else {
                                actionStatus = if (ScreenContextService.pressBack()) "Back action performed on ${current.packageName}" else "Back failed; check Accessibility service"
                            }
                        }, 700L)
                    }) { Text("Confirm Back") }
                    Button(onClick = { askBack = false; backTarget = null; actionPreview = ""; actionStatus = "Action cancelled" }) { Text("Cancel") }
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
                modifier = Modifier.fillMaxWidth().weight(0.8f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val manager = context.getSystemService(AccessibilityManager::class.java)
                        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                            .any { it.resolveInfo.serviceInfo.name == ScreenContextService::class.java.name }
                        if (enabled) {
                            screenContextStatus = "SkyPhone hidden; switch to target app now"
                            (context as? ComponentActivity)?.moveTaskToBack(true)
                            Handler(Looper.getMainLooper()).postDelayed({
                                val captured = ScreenContextService.snapshotOtherApp(context.packageName).orEmpty()
                                screenContext = captured
                                screenContextStatus = if (captured.isBlank()) {
                                    "No other-app content captured. Open target app, return, and try again."
                                } else {
                                    "Review preview, then Send to include this snapshot"
                                }
                            }, 1_500L)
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
