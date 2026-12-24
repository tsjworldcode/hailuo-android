package io.github.tsjworldcode.hailuome.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 站主 JWT 的本机加密存储（W2 保持登录）。
 *
 * - AES-GCM 密钥由 Android Keystore 生成且不可导出；SharedPreferences 只保存密文与 IV。
 * - 按节点 origin 隔离（key 用 origin 的 SHA-256 摘要），不同节点互不串用。
 * - 只存短时 JWT（网页端 24h TTL），不保存密码；应用 manifest 已设置 allowBackup=false。
 */
class SessionVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun put(origin: String, token: String): Boolean {
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val ciphertext = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val encoded = "v1:" +
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            prefs.edit().putString(keyFor(origin), encoded).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun get(origin: String): String? {
        val stored = prefs.getString(keyFor(origin), null) ?: return null
        return try {
            val parts = stored.split(':')
            if (parts.size != 3 || parts[0] != "v1") {
                clear(origin)
                return null
            }
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val key = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (key == null) {
                clear(origin)
                return null
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            // 密钥失效、密文损坏或版本不识别：删掉坏数据，让网页端回登录页重新登录
            clear(origin)
            null
        }
    }

    fun clear(origin: String) {
        prefs.edit().remove(keyFor(origin)).apply()
    }

    /** 冷启动时判断该节点是否有加密保存的登录态（实际有效性仍由网页向节点校验）。 */
    fun has(origin: String): Boolean = prefs.contains(keyFor(origin))

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun keyFor(origin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(origin.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
        return "jwt_${hex.take(32)}"
    }

    private companion object {
        const val PREFS_NAME = "hailuo_session_vault"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "hailuo_session_vault_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
