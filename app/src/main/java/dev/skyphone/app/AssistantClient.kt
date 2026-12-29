package dev.skyphone.app

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

class AssistantClient(private val store: SecureProviderStore) {
    fun answer(prompt: String): String {
        val config = store.load()
        val key = store.apiKey()?.takeIf(String::isNotBlank)
            ?: error("Add an API key in provider settings first")
        require(config.model.isNotBlank()) { "Choose a model in provider settings first" }

        val endpoint = when (config.kind) {
            ProviderKind.GEMINI -> {
                val model = config.model
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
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
            val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) error("Provider request failed (HTTP $status)")
            val json = JSONObject(response)
            return when (config.kind) {
                ProviderKind.GEMINI -> json.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                else -> json.getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content")
            }
        } finally {
            connection.disconnect()
        }
    }
}
