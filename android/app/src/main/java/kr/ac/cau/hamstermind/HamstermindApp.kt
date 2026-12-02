package kr.ac.cau.hamstermind

import android.app.Application
import kotlin.concurrent.thread
import kr.ac.cau.hamstermind.auth.ApiAuthRepository
import kr.ac.cau.hamstermind.auth.AuthRepository
import kr.ac.cau.hamstermind.auth.KeystoreTokenStore
import kr.ac.cau.hamstermind.auth.SessionEvents
import kr.ac.cau.hamstermind.auth.TokenStore
import kr.ac.cau.hamstermind.net.HamstermindApi
import kr.ac.cau.hamstermind.net.Network

/**
 * Holds the objects that must exist once per process. No DI framework: at
 * this size a field on the Application is the whole of it.
 *
 * From a composable or a ViewModel factory:
 * `(context.applicationContext as HamstermindApp).api`
 */
class HamstermindApp : Application() {

    /** The session token, persisted and encrypted. See [KeystoreTokenStore]. */
    val tokens: TokenStore by lazy { KeystoreTokenStore(this) }

    /** 401s from the API, for the SessionViewModel (#31). */
    val sessionEvents = SessionEvents()

    /** One OkHttpClient for the app: each one owns its own connection pool and threads. */
    val api: HamstermindApi by lazy { Network.createApi(tokens, onUnauthorized = sessionEvents) }

    /** Register (and login, #30): the calls that store the token on success. */
    val authRepository: AuthRepository by lazy { ApiAuthRepository(api, tokens) }

    override fun onCreate() {
        super.onCreate()
        // The first read decrypts through the Keystore, which costs a few ms
        // to tens of ms on a cold start. Do it now, off the main thread, so the
        // first screen that asks "is there a session?" (#31) finds it in memory.
        thread(name = "token-warmup") { tokens.get() }
    }
}
