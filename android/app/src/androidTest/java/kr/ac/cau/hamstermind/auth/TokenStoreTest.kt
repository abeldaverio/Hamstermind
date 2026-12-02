package kr.ac.cau.hamstermind.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.KeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A new [KeystoreTokenStore] reads from disk, exactly like a relaunched
 * process, since nothing but the file and the Keystore survives between two
 * instances. The real kill-and-relaunch check is `ProcessDeathTokenTest`.
 */
@RunWith(AndroidJUnit4::class)
class TokenStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.c2lnbmF0dXJl"

    private fun prefsFile() = File(context.dataDir, "shared_prefs/${KeystoreTokenStore.PREFS_FILE}.xml")

    @Before
    fun freshInstall() {
        context.getSharedPreferences(KeystoreTokenStore.PREFS_FILE, Context.MODE_PRIVATE)
            .edit().clear().commit()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry(KeystoreTokenStore.KEY_ALIAS)
    }

    @Test
    fun freshInstallHasNoToken() {
        assertNull(KeystoreTokenStore(context).get())
    }

    @Test
    fun tokenSurvivesANewInstance() {
        KeystoreTokenStore(context).save(token)
        assertEquals(token, KeystoreTokenStore(context).get())
    }

    @Test
    fun clearIsPersisted() {
        KeystoreTokenStore(context).apply { save(token); clear() }
        assertNull(KeystoreTokenStore(context).get())
    }

    @Test
    fun theFileOnDiskHoldsNoPlaintext() {
        KeystoreTokenStore(context).save(token) // commit(): on disk when save() returns

        val onDisk = prefsFile().readText()
        assertTrue("prefs file not written", onDisk.contains("v1:"))
        assertFalse(onDisk.contains(token))
        assertFalse(onDisk.contains("eyJ"))
    }

    @Test
    fun aLostKeyLogsOutInsteadOfCrashing() {
        KeystoreTokenStore(context).save(token)
        // What a backup restore onto another device looks like: the file came
        // back, the Keystore key did not.
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry(KeystoreTokenStore.KEY_ALIAS)

        assertNull(KeystoreTokenStore(context).get())
        // And the unreadable value is gone, not retried on every launch.
        assertNull(
            context.getSharedPreferences(KeystoreTokenStore.PREFS_FILE, Context.MODE_PRIVATE)
                .getString(KeystoreTokenStore.KEY_TOKEN, null),
        )
        // A new login still works afterwards.
        KeystoreTokenStore(context).save(token)
        assertEquals(token, KeystoreTokenStore(context).get())
    }

    @Test
    fun garbageInTheFileLogsOut() {
        context.getSharedPreferences(KeystoreTokenStore.PREFS_FILE, Context.MODE_PRIVATE)
            .edit().putString(KeystoreTokenStore.KEY_TOKEN, "v1:not base64!!").commit()
        assertNull(KeystoreTokenStore(context).get())
    }

    @Test
    fun readableFromABackgroundThreadWithNoRunBlocking() {
        val store = KeystoreTokenStore(context).apply { save(token) }
        var seen: String? = null
        Thread { seen = store.currentToken() }.apply { start(); join() }
        assertEquals(token, seen)
    }
}
