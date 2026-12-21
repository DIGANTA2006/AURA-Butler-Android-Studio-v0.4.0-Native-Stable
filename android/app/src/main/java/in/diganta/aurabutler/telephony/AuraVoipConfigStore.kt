package `in`.diganta.aurabutler.telephony

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import `in`.diganta.aurabutler.data.EncryptedPrefsRecovery

/** Stores the WSS endpoint and signed device token using Android Keystore-backed encryption. */
@Suppress("DEPRECATION")
class AuraVoipConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = try {
        EncryptedPrefsRecovery.verifyReadable(
            EncryptedSharedPreferences.create(
                appContext,
                "aura_encrypted_voip_config",
                MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        )
    } catch (error: Exception) {
        // Never erase saved WSS/device credentials automatically on a Keystore error.
        EncryptedPrefsRecovery.fallback("VoIP configuration", error)
    }

    @Synchronized
    fun load(): AuraVoipConfig = AuraVoipConfig(
        signalingUrl = preferences.getString(KEY_URL, "").orEmpty(),
        clientId = preferences.getString(KEY_CLIENT, "").orEmpty(),
        accessToken = preferences.getString(KEY_TOKEN, "").orEmpty(),
        preferredLanguage = preferences.getString(KEY_LANGUAGE, "auto").orEmpty()
    )

    @Synchronized
    fun save(config: AuraVoipConfig) {
        require(config.validate() == null) { config.validate() ?: "Invalid VoIP configuration." }
        val saved = preferences.edit()
            .putString(KEY_URL, config.signalingUrl.trim())
            .putString(KEY_CLIENT, config.clientId.trim())
            .putString(KEY_TOKEN, config.accessToken.trim())
            .putString(KEY_LANGUAGE, config.preferredLanguage.lowercase())
            .commit()
        if (!saved && EncryptedPrefsRecovery.isPersistent(preferences)) {
            throw IllegalStateException("Encrypted VoIP settings could not be committed.")
        }
    }

    @Synchronized
    fun clear() {
        val cleared = preferences.edit().clear().commit()
        if (!cleared && EncryptedPrefsRecovery.isPersistent(preferences)) {
            throw IllegalStateException("Encrypted VoIP settings could not be cleared.")
        }
    }

    private companion object {
        const val KEY_URL = "wss_url_v1"
        const val KEY_CLIENT = "client_id_v1"
        const val KEY_TOKEN = "device_token_v1"
        const val KEY_LANGUAGE = "language_v1"
    }
}
