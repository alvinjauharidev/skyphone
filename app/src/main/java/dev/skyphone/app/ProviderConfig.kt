package dev.skyphone.app

enum class ProviderKind(val label: String) {
    GEMINI("Gemini"),
    OPENROUTER("OpenRouter"),
    OPENAI_COMPATIBLE("OpenAI-compatible"),
}

data class ProviderConfig(
    val kind: ProviderKind = ProviderKind.GEMINI,
    val model: String = "",
    val baseUrl: String = "",
    val hasApiKey: Boolean = false,
)

data class AvailableModel(val id: String, val name: String)
