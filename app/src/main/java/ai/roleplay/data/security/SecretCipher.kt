package ai.roleplay.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API Key 加密（docs/providers.md §5）。
 *
 * Keystore AES-GCM：密钥材料永不离开硬件/系统 keystore；
 * 密文格式 base64(iv ‖ ciphertext)，存于 providers.api_key_enc。
 * 界面只显前 4 后 4 位；导出/备份默认排除。
 */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(encoded: String): String
    /** 掩码展示：abcd…wxyz；过短则 ***。 */
    fun mask(encodedOrPlain: String, isEncrypted: Boolean): String
}

class KeystoreSecretCipher(
    private val alias: String = "roleplay_api_key",
) : SecretCipher {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    override fun decrypt(encoded: String): String {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 12)
        val ct = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, getOrCreateKey(),
            GCMParameterSpec(128, iv),
        )
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    override fun mask(encodedOrPlain: String, isEncrypted: Boolean): String {
        val value = if (isEncrypted) runCatching { decrypt(encodedOrPlain) }.getOrNull() ?: return "***"
        else encodedOrPlain
        return when {
            value.length <= 8 -> "***"
            else -> value.take(4) + "…" + value.takeLast(4)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }
}