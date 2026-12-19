package `in`.diganta.aurabutler.image

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import `in`.diganta.aurabutler.data.EncryptedPrefsRecovery

enum class ImageStudioMode(val label: String) {
    GENERATE("Generate"),
    EDIT("Edit photo")
}

enum class ImageProvider(val label: String) {
    AUTO("Auto"),
    NVIDIA("NVIDIA FLUX.2 Klein 4B (one key)"),
    OPENAI("OpenAI (gpt-image-1)"),
    FREE("Free (no key)")
}

enum class ImageEditProvider(val label: String) {
    GEMINI("Gemini (existing key)"),
    QWEN("Qwen Image Edit"),
    OPENAI("OpenAI (gpt-image-1)")
}

/** Image provider choice and keys, kept in encrypted storage. Keys are never logged or shown in full. */
class ImageSettings(context: Context) {
    private val prefs: SharedPreferences = sharedPrefs(context.applicationContext)
    private val routingKeys = `in`.diganta.aurabutler.data.ModelRoutingKeyStore(context)

    val isPersistentStorageAvailable: Boolean
        get() = EncryptedPrefsRecovery.isPersistent(prefs)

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

    var openAiKey: String
        get() = prefs.getString(KEY_OPENAI, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_OPENAI, value.trim()).apply()
        }

    /** Qwen Edit key - uses ModelRoutingKeyStore as single source of truth. */
    var qwenEditKey: String
        get() = routingKeys.qwenEditApiKey
        set(value) {
            routingKeys.qwenEditApiKey = value
        }

    /** Qwen Edit endpoint - uses ModelRoutingKeyStore as single source of truth. */
    var qwenEditEndpoint: String
        get() = routingKeys.qwenEditEndpoint
        set(value) {
            routingKeys.qwenEditEndpoint = value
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
                    // Preserve the original encrypted file; never silently discard saved provider keys.
                    EncryptedPrefsRecovery.fallback("image-studio settings", error)
                }
                cachedPrefs = opened
                return opened
            }
        }

        private fun openImagePrefs(appContext: Context): SharedPreferences =
            EncryptedPrefsRecovery.verifyReadable(
                EncryptedSharedPreferences.create(
                    appContext,
                    IMAGE_PREFS_FILE,
                    MasterKey.Builder(appContext)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build(),
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            )

        private const val KEY_PROVIDER = "provider"
        private const val KEY_EDIT_PROVIDER = "edit_provider"
        private const val KEY_OPENAI = "openai_key"
    }
}