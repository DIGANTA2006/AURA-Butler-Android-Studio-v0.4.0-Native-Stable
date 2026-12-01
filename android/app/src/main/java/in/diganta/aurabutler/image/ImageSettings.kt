package `in`.diganta.aurabutler.image

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class ImageProvider(val label: String) {
    AUTO("Auto"),
    NVIDIA("NVIDIA FLUX.2 Klein 4B (one key)"),
    MODAL_GPU("Modal GPU (fast)"),
    OPENAI("OpenAI (paid)"),
    FREE("Free (no key)")
}

/** Image provider choice and keys, kept in encrypted storage. Keys are never logged or shown in full. */
class ImageSettings(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context.applicationContext,
        "aura_image_settings",
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var provider: ImageProvider
        get() = runCatching {
            ImageProvider.valueOf(prefs.getString(KEY_PROVIDER, ImageProvider.AUTO.name).orEmpty())
        }.getOrDefault(ImageProvider.AUTO)
        set(value) {
            prefs.edit().putString(KEY_PROVIDER, value.name).apply()
        }

    var modalEndpoint: String
        get() = prefs.getString(KEY_MODAL_URL, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_MODAL_URL, value.trim()).apply()
        }

    var modalToken: String
        get() = prefs.getString(KEY_MODAL_TOKEN, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_MODAL_TOKEN, value.trim()).apply()
        }

    var openAiKey: String
        get() = prefs.getString(KEY_OPENAI, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_OPENAI, value.trim()).apply()
        }

    private companion object {
        const val KEY_PROVIDER = "provider"
        const val KEY_MODAL_URL = "modal_url"
        const val KEY_MODAL_TOKEN = "modal_token"
        const val KEY_OPENAI = "openai_key"
    }
}