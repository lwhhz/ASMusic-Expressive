package com.kyant.backdrop.catalog

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts login cookies/tokens with an Android Keystore AES-GCM key before they
 * touch SharedPreferences. The key never leaves the Keystore and ciphertext is kept
 * in a dedicated preferences file that backup rules exclude.
 */
class CredentialStore internal constructor(
    private val prefs: SharedPreferences,
    private val codec: Codec,
) {
    constructor(
        context: Context,
        prefsName: String = "music_credentials",
        keyStoreAlias: String = "asmusic_credentials_v1",
    ) : this(
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
        codec = KeyStoreCodec(keyStoreAlias),
    )

    private val cache = ConcurrentHashMap<String, String>()

    @Synchronized
    fun get(name: String): String? {
        cache[name]?.let { return it }
        val encoded = prefs.getString(name, null)?.takeIf { it.isNotBlank() } ?: return null
        val plain =
            runCatching { codec.decrypt(encoded) }
                .onFailure { Log.w(TAG, "decrypt failed for $name: ${it.javaClass.simpleName}") }
                .getOrNull()
        if (plain == null) {
            prefs.edit().remove(name).apply()
            return null
        }
        cache[name] = plain
        return plain
    }

    /** Returns false when Keystore encryption failed; callers must not delete a legacy copy. */
    @Synchronized
    fun put(
        name: String,
        value: String?,
    ): Boolean {
        if (value.isNullOrBlank()) {
            remove(name)
            return true
        }
        val encoded =
            runCatching { codec.encrypt(value) }
                .onFailure { Log.w(TAG, "encrypt failed for $name: ${it.javaClass.simpleName}") }
                .getOrNull() ?: return false
        prefs.edit().putString(name, encoded).apply()
        cache[name] = value
        return true
    }

    @Synchronized
    fun remove(name: String) {
        cache.remove(name)
        prefs.edit().remove(name).apply()
    }

    /**
     * One-way migration from old plaintext keys in `music_app.xml`. A legacy value is
     * removed only after it has been encrypted successfully.
     */
    @Synchronized
    fun migrateLegacy(
        legacyPrefs: SharedPreferences,
        mapping: Map<String, String>,
    ) {
        val editor = legacyPrefs.edit()
        var changed = false
        for ((name, legacyKey) in mapping) {
            val legacy = legacyPrefs.getString(legacyKey, null) ?: continue
            if (legacy.isNotBlank() && get(name) == null) {
                if (!put(name, legacy)) continue
            }
            editor.remove(legacyKey)
            changed = true
        }
        if (changed) editor.apply()
    }

    /** 加解密实现；生产环境是 [KeyStoreCodec]，单测可注入假实现验证存取/迁移语义。 */
    internal interface Codec {
        fun encrypt(plain: String): String

        fun decrypt(encoded: String): String
    }

    private class KeyStoreCodec(
        private val alias: String,
    ) : Codec {
        override fun encrypt(plain: String): String {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(iv + body, Base64.NO_WRAP)
        }

        override fun decrypt(encoded: String): String {
            val all = Base64.decode(encoded, Base64.NO_WRAP)
            require(all.size > IV_BYTES) { "ciphertext too short" }
            val iv = all.copyOfRange(0, IV_BYTES)
            val body = all.copyOfRange(IV_BYTES, all.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            return String(cipher.doFinal(body), Charsets.UTF_8)
        }

        @Synchronized
        private fun key(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec
                    .Builder(
                        alias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }
    }

    private companion object {
        const val TAG = "CredentialStore"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
