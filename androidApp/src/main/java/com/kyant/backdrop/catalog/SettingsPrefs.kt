package com.kyant.backdrop.catalog

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger

/**
 * DataStore-backed replacement for the settings SharedPreferences file.
 *
 * Getters read a process-local snapshot synchronously (so existing UI code does not
 * need to become suspend), while every write updates the snapshot first and commits
 * atomically on a single background writer thread instead of calling fsync on the
 * main thread. The legacy `music_app` SharedPreferences file is migrated once on
 * first initialization.
 */
internal class SettingsPrefs internal constructor(
    private val dataStore: DataStore<Preferences>,
    val legacyPrefs: SharedPreferences?,
) {
    constructor(context: Context) : this(
        sharedDataStore(context),
        context.getSharedPreferences(LEGACY_NAME, Context.MODE_PRIVATE),
    )

    private val lock = Any()
    private val values = HashMap<String, Any?>()
    private var initialized = false

    fun initialize() {
        if (initialized) return
        initialized = true
        val loaded =
            runCatching {
                runBlocking(Dispatchers.IO) { dataStore.data.first() }
            }.getOrNull()
        synchronized(lock) {
            values.clear()
            loaded?.asMap()?.forEach { (key, value) -> values[key.name] = value }
        }
    }

    fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = synchronized(lock) { values[key] as? Boolean } ?: defValue

    fun getString(
        key: String,
        defValue: String?,
    ): String? = synchronized(lock) { values[key] as? String } ?: defValue

    fun getInt(
        key: String,
        defValue: Int,
    ): Int = synchronized(lock) { values[key] as? Int } ?: defValue

    fun getLong(
        key: String,
        defValue: Long,
    ): Long = synchronized(lock) { values[key] as? Long } ?: defValue

    fun getFloat(
        key: String,
        defValue: Float,
    ): Float = synchronized(lock) { values[key] as? Float } ?: defValue

    fun edit(): Editor = Editor()

    inner class Editor {
        private val ops = LinkedHashMap<String, Any?>()
        private var clearFirst = false

        fun putString(
            key: String,
            value: String?,
        ): Editor =
            apply {
                ops[key] = value
            }

        fun putBoolean(
            key: String,
            value: Boolean,
        ): Editor =
            apply {
                ops[key] = value
            }

        fun putInt(
            key: String,
            value: Int,
        ): Editor =
            apply {
                ops[key] = value
            }

        fun putLong(
            key: String,
            value: Long,
        ): Editor =
            apply {
                ops[key] = value
            }

        fun putFloat(
            key: String,
            value: Float,
        ): Editor =
            apply {
                ops[key] = value
            }

        fun remove(key: String): Editor =
            apply {
                ops[key] = null
            }

        fun clear(): Editor =
            apply {
                clearFirst = true
                ops.clear()
            }

        fun apply() {
            if (!clearFirst && ops.isEmpty()) return
            val snapshot = LinkedHashMap(ops)
            synchronized(lock) {
                if (clearFirst) values.clear()
                snapshot.forEach { (key, value) ->
                    if (value == null) values.remove(key) else values[key] = value
                }
                pendingWrites.incrementAndGet()
                writeScope.launch {
                    try {
                        runCatching {
                            dataStore.edit { prefs ->
                                if (clearFirst) prefs.clear()
                                snapshot.forEach { (key, value) ->
                                    when (value) {
                                        null -> prefs.remove(stringPreferencesKey(key))
                                        is String -> prefs[stringPreferencesKey(key)] = value
                                        is Boolean -> prefs[booleanPreferencesKey(key)] = value
                                        is Int -> prefs[intPreferencesKey(key)] = value
                                        is Long -> prefs[longPreferencesKey(key)] = value
                                        is Float -> prefs[floatPreferencesKey(key)] = value
                                    }
                                }
                            }
                        }
                    } finally {
                        pendingWrites.decrementAndGet()
                    }
                }
            }
        }

        fun commit(): Boolean {
            apply()
            return true
        }
    }

    internal suspend fun awaitWrites() {
        while (pendingWrites.get() > 0) delay(5L)
    }

    companion object {
        const val LEGACY_NAME = "music_app"
        private val writeDispatcher = Dispatchers.IO.limitedParallelism(1)
        private val writeScope = CoroutineScope(SupervisorJob() + writeDispatcher)
        private val pendingWrites = AtomicInteger(0)

        @Volatile
        private var sharedStore: DataStore<Preferences>? = null

        private fun sharedDataStore(context: Context): DataStore<Preferences> {
            sharedStore?.let { return it }
            return synchronized(this) {
                sharedStore ?: PreferenceDataStoreFactory
                    .create(
                        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)),
                        migrations =
                            listOf(
                                SharedPreferencesMigration(context.applicationContext, LEGACY_NAME),
                            ),
                        produceFile = { context.applicationContext.preferencesDataStoreFile("asmusic_settings") },
                    ).also { sharedStore = it }
            }
        }
    }
}
