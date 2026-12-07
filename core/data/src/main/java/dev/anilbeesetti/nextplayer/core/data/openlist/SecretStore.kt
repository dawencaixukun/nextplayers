package dev.anilbeesetti.nextplayer.core.data.openlist

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.koin.core.annotation.Single

/**
 * Encrypts the cloud account secrets at rest.
 *
 * The account table stores an OpenList password and session token. Plain text in a SQLite file is
 * readable by anything that can copy the database, so both fields go through an AES-GCM key that
 * lives in the Android Keystore and never leaves it.
 *
 * Values are tagged `v1:` so a stored plain value from an older build still decrypts as itself and
 * is re-encrypted on the next save.
 */
@Single
class SecretStore {

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (
            store.getEntry(
                KEY_ALIAS,
                null,
            ) as? KeyStore.SecretKeyEntry
            )?.let { entry ->
            return entry.secretKey
        }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    /** Returns the ciphertext for [plain], or the empty string when there is nothing to hide. */
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key(),
            )
            val payload = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.encodeToString(
                payload,
                Base64.NO_WRAP,
            )
        } catch (t: Throwable) {
            // Keystore failures can surface as Error subclasses, not just Exception.
            t.printStackTrace()
            plain
        }
    }

    /** Returns the plaintext of [stored]; an untagged value is already plain and passes through. */
    fun decrypt(stored: String): String {
        if (stored.isEmpty() || !stored.startsWith(PREFIX)) return stored
        return try {
            val payload = Base64.decode(
                stored.removePrefix(PREFIX),
                Base64.NO_WRAP,
            )
            val iv = payload.copyOfRange(
                0,
                IV_LENGTH_BYTES,
            )
            val body = payload.copyOfRange(
                IV_LENGTH_BYTES,
                payload.size,
            )
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key(),
                GCMParameterSpec(
                    TAG_LENGTH_BITS,
                    iv,
                ),
            )
            String(
                cipher.doFinal(body),
                Charsets.UTF_8,
            )
        } catch (t: Throwable) {
            // A KeyStore that lost its key throws Error subclasses here; degraded decrypt
            // must surface as "needs re-login", never as a crash.
            t.printStackTrace()
            ""
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nextplayer_cloud_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val TAG_LENGTH_BITS = 128
        const val IV_LENGTH_BYTES = 12
        const val PREFIX = "v1:"
    }
}
