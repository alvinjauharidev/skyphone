package dev.skyphone.app

import android.content.Context
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureProviderStore(context: Context) {
    private val prefs = context.getSharedPreferences("provider_config", Context.MODE_PRIVATE)
    private val keyAlias = "skyphone-provider-key"

    fun save(config: ProviderConfig, apiKey: String) {
        val editor = prefs.edit()
            .putString("provider", config.kind.name)
            .putString("model", config.model)
            .putString("base_url", config.baseUrl)
        if (apiKey.isNotBlank()) editor.putString("api_key", encrypt(apiKey))
        editor.apply()
    }

    fun load(): ProviderConfig = ProviderConfig(
        kind = prefs.getString("provider", null)?.let { runCatching { ProviderKind.valueOf(it) }.getOrNull() }
            ?: ProviderKind.GEMINI,
        model = prefs.getString("model", "").orEmpty(),
        baseUrl = prefs.getString("base_url", "").orEmpty(),
        hasApiKey = !prefs.getString("api_key", null).isNullOrEmpty(),
    )

    fun apiKey(): String? = prefs.getString("api_key", null)?.let(::decrypt)

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    keyAlias,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                        android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String? = runCatching {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }.doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString()
    }.getOrNull()
}
