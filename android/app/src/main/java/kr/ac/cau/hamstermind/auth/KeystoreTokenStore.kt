package kr.ac.cau.hamstermind.auth

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [TokenStore] encrypted with a key that never leaves the Android Keystore.
 *
 * ## Why not EncryptedSharedPreferences
 *
 * Issue #28 proposed `androidx.security:security-crypto`. Its 1.1.0 release
 * marks `EncryptedSharedPreferences` and `MasterKey` `@Deprecated`: the library
 * is abandoned. What it did for us fits in this class: an AES-256-GCM key
 * generated inside the Keystore (hardware-backed where the device has it, never
 * extractable), and the ciphertext in an ordinary SharedPreferences file.
 *
 * Same properties as the ticket asked for: the file on disk holds no plaintext
 * token, and access is synchronous, so the OkHttp interceptor reads it with no
 * `runBlocking`. DataStore was rejected for the reason the ticket gives: it is
 * suspending and encrypts nothing by itself.
 *
 * ## When the stored token cannot be decrypted
 *
 * A backup restored onto another device, a partial reinstall, a wiped Keystore:
 * the file is there but the key that wrote it is not. That is not an error the
 * user can do anything about, so it is never thrown — the storage is wiped and
 * [get] answers `null`. The user logs in again, instead of an app that crashes
 * on every launch. (The file is also excluded from backups, see
 * `res/xml/backup_rules.xml`, which removes the most common cause.)
 */
class KeystoreTokenStore(context: Context) : TokenStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    private val lock = Any()

    // The in-memory copy. `loaded` distinguishes "not read from disk yet" from
    // "read, and there is no token".
    @Volatile private var cached: String? = null
    @Volatile private var loaded = false

    override fun get(): String? {
        if (loaded) return cached
        synchronized(lock) {
            if (!loaded) {
                cached = readFromDisk()
                loaded = true
            }
            return cached
        }
    }

    override fun save(token: String) {
        require(token.isNotBlank()) { "refusing to store a blank token" }
        synchronized(lock) {
            // commit, not apply: apply only queues the disk write, and a
            // process killed right after login (crash, force-stop, low-memory
            // kill) would lose it. One small file, once per login.
            prefs.edit(commit = true) { putString(KEY_TOKEN, encrypt(token)) }
            cached = token
            loaded = true
        }
    }

    override fun clear() {
        synchronized(lock) {
            // commit for the same reason: a logout must not come back.
            prefs.edit(commit = true) { remove(KEY_TOKEN) }
            cached = null
            loaded = true
        }
    }

    private fun readFromDisk(): String? {
        val stored = prefs.getString(KEY_TOKEN, null) ?: return null
        return try {
            decrypt(stored)
        } catch (e: GeneralSecurityException) {
            wipe(e)
        } catch (e: IllegalArgumentException) {
            // Not our format, or not valid Base64.
            wipe(e)
        }
    }

    private fun wipe(cause: Exception): String? {
        Log.w(TAG, "Stored token unreadable, starting over logged out", cause)
        prefs.edit(commit = true) { remove(KEY_TOKEN) }
        // The key may be the broken part: drop it, the next save makes a new one.
        try {
            keyStore().deleteEntry(KEY_ALIAS)
        } catch (_: GeneralSecurityException) {
        }
        return null
    }

    // --- crypto -----------------------------------------------------------
    // Stored value: "v1:" + Base64(iv || ciphertext-with-GCM-tag). The prefix
    // lets a later format change recognise, and discard, this one.

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore generates the IV itself (12 bytes) and refuses a
        // caller-supplied one for encryption: IV reuse is GCM's fatal mistake.
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return FORMAT_PREFIX + Base64.encodeToString(iv + sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        require(stored.startsWith(FORMAT_PREFIX)) { "unknown token format" }
        val bytes = Base64.decode(stored.removePrefix(FORMAT_PREFIX), Base64.NO_WRAP)
        require(bytes.size > IV_BYTES) { "stored token too short" }

        // No key means whatever wrote this file is gone: treat as unreadable
        // rather than creating a fresh key that cannot decrypt it anyway.
        val key = existingKey() ?: throw GeneralSecurityException("token key missing from the Keystore")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? =
        (keyStore().getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey

    private fun key(): SecretKey = existingKey() ?: KeyGenerator
        .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        .apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    // No setUserAuthenticationRequired: the interceptor reads
                    // the token in the background, with no user present to
                    // unlock anything.
                    .build(),
            )
        }
        .generateKey()

    internal companion object {
        /** Also named in res/xml/backup_rules.xml and data_extraction_rules.xml. */
        const val PREFS_FILE = "hamstermind_session"
        const val KEY_TOKEN = "token"
        const val KEY_ALIAS = "hamstermind_token_key"

        private const val TAG = "TokenStore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val FORMAT_PREFIX = "v1:"
    }
}
