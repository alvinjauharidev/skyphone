package dev.skyphone.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class AssistantClient(private val store: SecureProviderStore) {
    fun listModels(kind: ProviderKind, baseUrl: String, apiKey: String): List<AvailableModel> {
        require(apiKey.isNotBlank()) { "Enter an API key first" }
        val endpoint = when (kind) {
            ProviderKind.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models?key=${URLEncoder.encode(apiKey, "UTF-8")}"
            ProviderKind.OPENROUTER -> "https://openrouter.ai/api/v1/models"
            ProviderKind.OPENAI_COMPATIBLE -> {
                val base = baseUrl.trimEnd('/')
                require(base.startsWith("https://") || base.startsWith("http://")) { "Base URL must start with http:// or https://" }
                "$base/models"
            }
        }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            if (kind != ProviderKind.GEMINI) connection.setRequestProperty("Authorization", "Bearer $apiKey")
            val status = connection.responseCode
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) error("Model list failed (HTTP $status)")
            val root = JSONObject(body)
            val items = if (kind == ProviderKind.GEMINI) root.optJSONArray("models") else root.optJSONArray("data")
            requireNotNull(items) { "Provider returned no model list" }
            return (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val id = when (kind) {
                    ProviderKind.GEMINI -> item.optString("name").removePrefix("models/")
                    else -> item.optString("id")
                }
                if (id.isBlank()) return@mapNotNull null
                val supported = if (kind == ProviderKind.GEMINI) {
                    val methods = item.optJSONArray("supportedGenerationMethods")
                    methods != null && (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                } else true
                if (!supported) return@mapNotNull null
                AvailableModel(id, item.optString("displayName").ifBlank { item.optString("name").ifBlank { id } })
            }.distinctBy(AvailableModel::id).sortedBy(AvailableModel::name)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun answer(prompt: String, onChunk: suspend (String) -> Unit): String = withContext(Dispatchers.IO) {
        val config = store.load()
        val key = store.apiKey()?.takeIf(String::isNotBlank)
            ?: error("Add an API key in provider settings first")
        require(config.model.isNotBlank()) { "Choose a model in provider settings first" }

        val endpoint = when (config.kind) {
            ProviderKind.GEMINI -> {
                val model = config.model
                "https://generativelanguage.googleapis.com/v1beta/models/${URLEncoder.encode(model, "UTF-8")}:streamGenerateContent?alt=sse&key=${URLEncoder.encode(key, "UTF-8")}"
            }
            ProviderKind.OPENROUTER -> "https://openrouter.ai/api/v1/chat/completions"
            ProviderKind.OPENAI_COMPATIBLE -> {
                val base = config.baseUrl.trimEnd('/')
                require(base.startsWith("https://") || base.startsWith("http://")) { "Base URL must start with http:// or https://" }
                "$base/chat/completions"
            }
        }
        val body = when (config.kind) {
            ProviderKind.GEMINI -> JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .toString()
            else -> JSONObject()
                .put("model", config.model)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                .put("stream", true)
                .toString()
        }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            if (config.kind != ProviderKind.GEMINI) connection.setRequestProperty("Authorization", "Bearer $key")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val safeMessage = connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?.take(500).orEmpty()
                error("Provider request failed (HTTP $status)${safeMessage.takeIf(String::isNotBlank)?.let { ": $it" }.orEmpty()}")
            }
            val answer = StringBuilder()
            connection.inputStream.bufferedReader().use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    val chunk = when (config.kind) {
                        ProviderKind.GEMINI -> json.optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
                        else -> json.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("delta")?.optString("content").orEmpty()
                    }
                    if (chunk.isNotEmpty()) {
                        answer.append(chunk)
                        withContext(Dispatchers.Main) { onChunk(chunk) }
                    }
                }
            }
            check(answer.isNotEmpty()) { "Provider returned an empty response" }
            answer.toString()
        } finally {
            connection.disconnect()
        }
    }
}
