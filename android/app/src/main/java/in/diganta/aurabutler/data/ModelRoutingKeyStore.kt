package `in`.diganta.aurabutler.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted per-model API key and custom NIM endpoint overrides for AURA's routing table.
 * Any blank NVIDIA model key automatically falls back to the main NVIDIA API key in Settings.
 */
class ModelRoutingKeyStore(context: Context) {
    private val prefs: SharedPreferences = sharedPrefs(context.applicationContext)

    var fluxApiKey: String
        get() = prefs.getString(KEY_FLUX, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_FLUX, value.trim()).apply() }

    var rivaTranslateApiKey: String
        get() = prefs.getString(KEY_RIVA, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_RIVA, value.trim()).apply() }

    var pageElementsApiKey: String
        get() = prefs.getString(KEY_PAGE_ELEMENTS, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_PAGE_ELEMENTS, value.trim()).apply() }

    var pageElementsEndpoint: String
        get() = prefs.getString(KEY_PAGE_ELEMENTS_URL, NemotronPageElementsClient.ENDPOINT)
            .orEmpty()
            .ifBlank { NemotronPageElementsClient.ENDPOINT }
        set(value) {
            val cleaned = value.trim().ifBlank { NemotronPageElementsClient.ENDPOINT }
            prefs.edit().putString(KEY_PAGE_ELEMENTS_URL, cleaned).apply()
        }

    var cosmosApiKey: String
        get() = prefs.getString(KEY_COSMOS, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_COSMOS, value.trim()).apply() }

    var speechNimApiKey: String
        get() = prefs.getString(KEY_SPEECH_NIM, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_SPEECH_NIM, value.trim()).apply() }

    var speechNimEndpoint: String
        get() = prefs.getString(KEY_SPEECH_NIM_URL, DEFAULT_SPEECH_NIM_ENDPOINT)
            .orEmpty()
            .ifBlank { DEFAULT_SPEECH_NIM_ENDPOINT }
        set(value) {
            val cleaned = value.trim().ifBlank { DEFAULT_SPEECH_NIM_ENDPOINT }
            prefs.edit().putString(KEY_SPEECH_NIM_URL, cleaned).apply()
        }

    var fourCastNetApiKey: String
        get() = prefs.getString(KEY_FOURCASTNET, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_FOURCASTNET, value.trim()).apply() }

    var fourCastNetEndpoint: String
        get() = prefs.getString(KEY_FOURCASTNET_URL, DEFAULT_FOURCASTNET_ENDPOINT)
            .orEmpty()
            .ifBlank { DEFAULT_FOURCASTNET_ENDPOINT }
        set(value) {
            val cleaned = value.trim().ifBlank { DEFAULT_FOURCASTNET_ENDPOINT }
            prefs.edit().putString(KEY_FOURCASTNET_URL, cleaned).apply()
        }

    companion object {
        const val DEFAULT_SPEECH_NIM_ENDPOINT = "https://grpc.nvcf.nvidia.com:443"
        const val DEFAULT_FOURCASTNET_ENDPOINT = "https://climate.api.nvidia.com/v1/nvidia/fourcastnet"

        /** Pure helper: returns the model-specific override key if set, otherwise the NVIDIA master key. */
        fun resolveKey(overrideKey: String, masterNvidiaKey: String): String =
            overrideKey.trim().ifBlank { masterNvidiaKey.trim() }

        private const val PREFS_FILE = "aura_model_routing_keys"

        @Volatile
        private var cachedPrefs: SharedPreferences? = null
        private val lock = Any()

        private fun sharedPrefs(appContext: Context): SharedPreferences {
            cachedPrefs?.let { return it }
            synchronized(lock) {
                cachedPrefs?.let { return it }
                val opened = try {
                    openEncrypted(appContext)
                } catch (_: Exception) {
                    appContext.deleteSharedPreferences(PREFS_FILE)
                    openEncrypted(appContext)
                }
                cachedPrefs = opened
                return opened
            }
        }

        private fun openEncrypted(appContext: Context): SharedPreferences =
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_FILE,
                MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )

        private const val KEY_FLUX = "flux_api_key"
        private const val KEY_RIVA = "riva_translate_api_key"
        private const val KEY_PAGE_ELEMENTS = "page_elements_api_key"
        private const val KEY_PAGE_ELEMENTS_URL = "page_elements_endpoint"
        private const val KEY_COSMOS = "cosmos_api_key"
        private const val KEY_SPEECH_NIM = "speech_nim_api_key"
        private const val KEY_SPEECH_NIM_URL = "speech_nim_endpoint"
        private const val KEY_FOURCASTNET = "fourcastnet_api_key"
        private const val KEY_FOURCASTNET_URL = "fourcastnet_endpoint"
    }
}