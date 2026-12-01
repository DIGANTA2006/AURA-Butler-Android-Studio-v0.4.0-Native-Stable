package `in`.diganta.aurabutler.image

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

enum class ImageStudioMode(val label: String) {
    GENERATE("Generate"),
    EDIT("Edit photo")
}

enum class ImageProvider(val label: String) {
    AUTO("Auto"),
    NVIDIA("NVIDIA FLUX.2 Klein 4B (one key)"),
    MODAL_GPU("Modal GPU (fast)"),
    OPENAI("OpenAI (paid)"),
    FREE("Free (no key)")
}

enum class ImageEditProvider(val label: String) {
    GEMINI("Gemini (existing key)"),
    QWEN("Qwen Image Edit"),
    OPENAI("OpenAI (gpt-image-1)"),
    MODAL_GPU("Modal GPU")
}

/** Image provider choice and keys, kept in encrypted storage. Keys are never logged or shown in full. */
class ImageSettings(context: Context) {
    private val prefs: SharedPreferences = sharedPrefs(context.applicationContext)

    var provider: ImageProvider
        get() = runCatching {
            ImageProvider.valueOf(prefs.getString(KEY_PROVIDER, ImageProvider.AUTO.name).orEmpty())
        }.getOrDefault(ImageProvider.AUTO)
        set(value) {
            prefs.edit().putString(KEY_PROVIDER, value.name).apply()
        }

    var editProvider: ImageEditProvider
        get() = runCatching {
            ImageEditProvider.valueOf(prefs.getString(KEY_EDIT_PROVIDER, ImageEditProvider.GEMINI.name).orEmpty())
        }.getOrDefault(ImageEditProvider.GEMINI)
        set(value) {
            prefs.edit().putString(KEY_EDIT_PROVIDER, value.name).apply()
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

    var qwenEditEndpoint: String
        get() = prefs.getString(KEY_QWEN_EDIT_URL, DEFAULT_QWEN_EDIT_ENDPOINT)
            .orEmpty()
            .ifBlank { DEFAULT_QWEN_EDIT_ENDPOINT }
        set(value) {
            val cleaned = value.trim().ifBlank { DEFAULT_QWEN_EDIT_ENDPOINT }
            prefs.edit().putString(KEY_QWEN_EDIT_URL, cleaned).apply()
        }

    var qwenEditKey: String
        get() = prefs.getString(KEY_QWEN_EDIT_KEY, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_QWEN_EDIT_KEY, value.trim()).apply()
        }

    companion object {
        const val DEFAULT_QWEN_EDIT_ENDPOINT =
            "https://dashscope-intl.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation"

        private const val IMAGE_PREFS_FILE = "aura_image_settings"

        @Volatile
        private var cachedPrefs: SharedPreferences? = null
        private val cachedPrefsLock = Any()

        /** One encrypted handle per process; opening it talks to the Android Keystore. */
        private fun sharedPrefs(appContext: Context): SharedPreferences {
            cachedPrefs?.let { return it }
            synchronized(cachedPrefsLock) {
                cachedPrefs?.let { return it }
                val opened = try {
                    openImagePrefs(appContext)
                } catch (error: Exception) {
                    // Unreadable image keys are reset rather than crashing the Settings screen.
                    appContext.deleteSharedPreferences(IMAGE_PREFS_FILE)
                    openImagePrefs(appContext)
                }
                cachedPrefs = opened
                return opened
            }
        }

        private fun openImagePrefs(appContext: Context): SharedPreferences =
            EncryptedSharedPreferences.create(
                appContext,
                IMAGE_PREFS_FILE,
                MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )

        private const val KEY_PROVIDER = "provider"
        private const val KEY_EDIT_PROVIDER = "edit_provider"
        private const val KEY_MODAL_URL = "modal_url"
        private const val KEY_MODAL_TOKEN = "modal_token"
        private const val KEY_OPENAI = "openai_key"
        private const val KEY_QWEN_EDIT_URL = "qwen_edit_url"
        private const val KEY_QWEN_EDIT_KEY = "qwen_edit_key"
    }
}