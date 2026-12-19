package `in`.diganta.aurabutler.data

import android.content.SharedPreferences
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Reports encrypted-preference failures without silently deleting the encrypted file or
 * writing secrets to an unencrypted fallback. A memory-only preference handle keeps the
 * UI available for this process, but values entered through it are deliberately transient.
 */
object EncryptedPrefsRecovery {
    private val notices = ConcurrentHashMap<String, String>()
    private val memoryOnlyStores = Collections.synchronizedMap(WeakHashMap<SharedPreferences, Boolean>())

    fun fallback(storeName: String, error: Throwable): SharedPreferences {
        val message = buildString {
            append("Encrypted storage for ")
            append(storeName)
            append(" could not be unlocked (")
            append(error.javaClass.simpleName)
            append("). Existing encrypted data was preserved. AURA is using temporary memory-only settings for this run; newly entered keys will not persist until Android Keystore access is restored and the app is restarted.")
        }
        notices[storeName] = message
        val memoryOnly = MemoryOnlySharedPreferences()
        memoryOnlyStores[memoryOnly] = true
        return memoryOnly
    }

    /** True only when a store is backed by the real persistent SharedPreferences implementation. */
    fun isPersistent(preferences: SharedPreferences): Boolean = !memoryOnlyStores.containsKey(preferences)

    /**
     * EncryptedSharedPreferences may defer key/value decryption until the first read.
     * Probe all entries at store construction so recovery happens inside the factory's
     * try/catch, not halfway through a settings screen or API request.
     */
    fun verifyReadable(preferences: SharedPreferences): SharedPreferences {
        preferences.all
        return preferences
    }

    fun report(storeName: String, message: String) {
        notices[storeName] = message.take(600)
    }

    fun currentWarnings(): List<String> = notices.toSortedMap().values.toList()

    fun hasWarnings(): Boolean = notices.isNotEmpty()
}

/** In-memory SharedPreferences implementation; it never serializes values to disk. */
private class MemoryOnlySharedPreferences : SharedPreferences {
    private val lock = Any()
    private val values = LinkedHashMap<String, Any>()
    private val listeners = CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = synchronized(lock) {
        values.mapValuesTo(LinkedHashMap()) { (_, value) -> copyValue(value) }
    }

    override fun getString(key: String, defValue: String?): String? = synchronized(lock) {
        values[key] as? String ?: defValue
    }

    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = synchronized(lock) {
        (values[key] as? Set<*>)?.filterIsInstance<String>()?.toMutableSet() ?: defValues?.toMutableSet()
    }

    override fun getInt(key: String, defValue: Int): Int = synchronized(lock) {
        values[key] as? Int ?: defValue
    }

    override fun getLong(key: String, defValue: Long): Long = synchronized(lock) {
        values[key] as? Long ?: defValue
    }

    override fun getFloat(key: String, defValue: Float): Float = synchronized(lock) {
        values[key] as? Float ?: defValue
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean = synchronized(lock) {
        values[key] as? Boolean ?: defValue
    }

    override fun contains(key: String): Boolean = synchronized(lock) { values.containsKey(key) }

    override fun edit(): SharedPreferences.Editor = MemoryEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners += listener
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners -= listener
    }

    private fun copyValue(value: Any): Any = if (value is Set<*>) {
        value.filterIsInstance<String>().toMutableSet()
    } else value

    private inner class MemoryEditor : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private val removed = LinkedHashSet<String>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = applyChange(key, value)
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
            applyChange(key, values?.toMutableSet())
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = applyChange(key, value)
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = applyChange(key, value)
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = applyChange(key, value)
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = applyChange(key, value)
        override fun remove(key: String): SharedPreferences.Editor = apply {
            pending.remove(key)
            removed += key
        }
        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

        private fun applyChange(key: String, value: Any?): SharedPreferences.Editor = apply {
            removed -= key
            pending[key] = value?.let(::copyValue)
        }

        override fun commit(): Boolean {
            // Values are visible during this process, but this store is deliberately
            // memory-only. SharedPreferences.commit() promises disk persistence; never
            // report success when no persistent write occurred.
            applyChanges()
            return false
        }

        override fun apply() = applyChanges()

        private fun applyChanges() {
            val changed = LinkedHashSet<String>()
            synchronized(lock) {
                if (clearAll) {
                    changed += values.keys
                    values.clear()
                    clearAll = false
                }
                removed.forEach { key -> if (values.remove(key) != null) changed += key }
                removed.clear()
                pending.forEach { (key, value) ->
                    if (value == null) {
                        if (values.remove(key) != null) changed += key
                    } else {
                        values[key] = copyValue(value)
                        changed += key
                    }
                }
                pending.clear()
            }
            changed.forEach { key -> listeners.forEach { it.onSharedPreferenceChanged(this@MemoryOnlySharedPreferences, key) } }
        }
    }
}
