package com.kyant.backdrop.catalog

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * 登录凭据加密存储：写入密文、读取解密、空白/损坏清理、旧明文迁移。
 *
 * 真机上加密由 Android Keystore 完成；这里用假 Codec + 内存 SharedPreferences
 * 验证存取与迁移语义（Keystore 本身由真机启动登录流程覆盖）。
 */
class CredentialStoreTest {
    private class FakePrefs(
        private val values: MutableMap<String, Any?> = LinkedHashMap(),
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = LinkedHashMap(values)

        override fun getString(
            key: String?,
            defValue: String?,
        ): String? = values[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? MutableSet<String>) ?: defValues

        override fun getInt(
            key: String?,
            defValue: Int,
        ): Int = values[key] as? Int ?: defValue

        override fun getLong(
            key: String?,
            defValue: Long,
        ): Long = values[key] as? Long ?: defValue

        override fun getFloat(
            key: String?,
            defValue: Float,
        ): Float = values[key] as? Float ?: defValue

        override fun getBoolean(
            key: String?,
            defValue: Boolean,
        ): Boolean = values[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor(values)

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private class FakeEditor(
        private val values: MutableMap<String, Any?>,
    ) : SharedPreferences.Editor {
        private val ops = LinkedHashMap<String, Any?>()
        private var clearFirst = false

        override fun putString(
            key: String?,
            value: String?,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = value
            }

        override fun putStringSet(
            key: String?,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = values
            }

        override fun putInt(
            key: String?,
            value: Int,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = value
            }

        override fun putLong(
            key: String?,
            value: Long,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = value
            }

        override fun putFloat(
            key: String?,
            value: Float,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = value
            }

        override fun putBoolean(
            key: String?,
            value: Boolean,
        ): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = value
            }

        override fun remove(key: String?): SharedPreferences.Editor =
            apply {
                if (key != null) ops[key] = null
            }

        override fun clear(): SharedPreferences.Editor =
            apply {
                clearFirst = true
                ops.clear()
            }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clearFirst) values.clear()
            ops.forEach { (key, value) ->
                if (value == null) values.remove(key) else values[key] = value
            }
        }
    }

    private class FakeCodec : CredentialStore.Codec {
        var failEncrypt = false
        var failDecrypt = false

        override fun encrypt(plain: String): String {
            if (failEncrypt) error("keystore unavailable")
            return PREFIX + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        }

        override fun decrypt(encoded: String): String {
            if (failDecrypt) error("keystore unavailable")
            require(encoded.startsWith(PREFIX)) { "bad ciphertext" }
            return String(Base64.getDecoder().decode(encoded.removePrefix(PREFIX)), Charsets.UTF_8)
        }

        companion object {
            const val PREFIX = "enc:"
        }
    }

    @Test
    fun putEncryptsAndGetDecryptsAcrossInstances() {
        val prefs = FakePrefs()
        val store = CredentialStore(prefs, FakeCodec())

        assertTrue(store.put("cookie_tx", " uin=1; qqmusic_key=secret"))
        val stored = prefs.getString("cookie_tx", null)!!
        assertTrue(stored.startsWith(FakeCodec.PREFIX))
        assertFalse(stored.contains("secret"))
        assertNotEquals(" uin=1; qqmusic_key=secret", stored)

        assertEquals(" uin=1; qqmusic_key=secret", store.get("cookie_tx"))
        // 新实例（模拟重启）没有内存缓存，仍能从密文解出
        assertEquals(" uin=1; qqmusic_key=secret", CredentialStore(prefs, FakeCodec()).get("cookie_tx"))
    }

    @Test
    fun putBlankRemovesEntryAndCache() {
        val prefs = FakePrefs()
        val store = CredentialStore(prefs, FakeCodec())
        store.put("cookie_kg", "token=t;userid=1")

        assertTrue(store.put("cookie_kg", "   "))

        assertNull(store.get("cookie_kg"))
        assertFalse(prefs.contains("cookie_kg"))
    }

    @Test
    fun removeClearsCacheAndPrefs() {
        val prefs = FakePrefs()
        val store = CredentialStore(prefs, FakeCodec())
        store.put("cookie", "MUSIC_U=abc")

        store.remove("cookie")

        assertNull(store.get("cookie"))
        assertFalse(prefs.contains("cookie"))
    }

    @Test
    fun corruptOrUndecryptableValueIsDropped() {
        val prefs = FakePrefs()
        prefs.edit().putString("cookie_tx", "garbage-not-a-ciphertext").apply()
        val store = CredentialStore(prefs, FakeCodec())

        assertNull(store.get("cookie_tx"))
        assertFalse(prefs.contains("cookie_tx"))

        val codec = FakeCodec()
        store.put("cookie_kg", "token=t;userid=1")
        codec.failDecrypt = true
        // 新实例才会真正走解密路径（旧实例命中内存缓存）
        val failing = CredentialStore(prefs, codec)
        assertNull(failing.get("cookie_kg"))
        assertFalse(prefs.contains("cookie_kg"))
    }

    @Test
    fun putFailureReturnsFalseAndKeepsExistingValue() {
        val prefs = FakePrefs()
        val codec = FakeCodec()
        val store = CredentialStore(prefs, codec)
        store.put("cookie_tx", "old-cookie")

        codec.failEncrypt = true
        assertFalse(store.put("cookie_tx", "new-cookie"))

        // 加密失败不能清掉旧凭据
        assertEquals("old-cookie", store.get("cookie_tx"))
        assertTrue(prefs.contains("cookie_tx"))
    }

    @Test
    fun migrateLegacyEncryptsValidEntriesAndRemovesLegacyCopies() {
        val prefs = FakePrefs()
        val store = CredentialStore(prefs, FakeCodec())
        store.put("cookie_kg", "new-kg")
        val legacy = FakePrefs()
        legacy
            .edit()
            .putString("cookie_tx", "old-tx")
            .putString("cookie_kg", "old-kg")
            .putString("cookie", "")
            .apply()

        store.migrateLegacy(
            legacy,
            mapOf(
                "cookie_tx" to "cookie_tx",
                "cookie_kg" to "cookie_kg",
                "cookie" to "cookie",
            ),
        )

        assertEquals("old-tx", store.get("cookie_tx"))
        // 新存储里已有的值不被旧明文覆盖
        assertEquals("new-kg", store.get("cookie_kg"))
        assertFalse(legacy.contains("cookie_tx"))
        assertFalse(legacy.contains("cookie_kg"))
        assertFalse(legacy.contains("cookie"))
    }

    @Test
    fun migrateLegacyKeepsLegacyCopyWhenEncryptionFails() {
        val prefs = FakePrefs()
        val codec = FakeCodec()
        val store = CredentialStore(prefs, codec)
        val legacy = FakePrefs()
        legacy.edit().putString("cookie_tx", "old-tx").apply()

        codec.failEncrypt = true
        store.migrateLegacy(legacy, mapOf("cookie_tx" to "cookie_tx"))

        assertNull(store.get("cookie_tx"))
        assertTrue(legacy.contains("cookie_tx"))
        assertEquals("old-tx", legacy.getString("cookie_tx", null))
    }
}
