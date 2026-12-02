package kr.ac.cau.hamstermind

import android.app.Application
import kr.ac.cau.hamstermind.net.HamstermindApi
import kr.ac.cau.hamstermind.net.InMemoryTokenProvider
import kr.ac.cau.hamstermind.net.Network

/**
 * Holds the objects that must exist once per process. No DI framework: at
 * this size a field on the Application is the whole of it.
 *
 * From a composable or a ViewModel factory:
 * `(context.applicationContext as HamstermindApp).api`
 */
class HamstermindApp : Application() {

    /** Replaced by the persistent TokenStore in #28. */
    val tokens = InMemoryTokenProvider()

    /** One OkHttpClient for the app: each one owns its own connection pool and threads. */
    val api: HamstermindApi by lazy { Network.createApi(tokens) }
}
