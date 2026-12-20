package `in`.ashinsabu.flick

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Called only on IO. Never replace an unreadable identity with a new membership.
internal object MembershipKey {
    private const val ALIAS = "flick.memberships.v1"
    private const val PREFIX = "v1:"

    @Synchronized
    fun read(prefs: SharedPreferences, account: String, create: Boolean = false): String {
        val saved = prefs.getString("device", null)
        check(saved != null || create)
        val encrypted = saved?.startsWith(PREFIX) == true
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = store.getKey(ALIAS, null) as? SecretKey ?: run {
            check(!encrypted)
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                generateKey()
            }
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (encrypted) {
            val bytes = Base64.decode(checkNotNull(saved).removePrefix(PREFIX), Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
            cipher.updateAAD(account.toByteArray())
            return String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
        }
        val identity = saved ?: UUID.randomUUID().toString()
        UUID.fromString(identity)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(account.toByteArray())
        check(cipher.iv.size == 12)
        val value = PREFIX + Base64.encodeToString(cipher.iv + cipher.doFinal(identity.toByteArray()), Base64.NO_WRAP)
        check(prefs.edit().putString("device", value).commit())
        return identity
    }
}
