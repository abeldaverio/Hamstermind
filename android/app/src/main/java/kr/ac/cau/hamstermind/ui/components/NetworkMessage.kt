package kr.ac.cau.hamstermind.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.ApiConfig

/**
 * The text for an `ApiResult.NetworkError`, on every screen (#64).
 *
 * Two different failures share that one result, and they must NOT share a
 * message:
 *
 * - **no network** (airplane mode, Wi-Fi off): the fix is on the phone;
 * - **server unreachable** (the API is stopped, the laptop changed network,
 *   a timeout): the phone is fine, and the fix is on the server. This is the
 *   one that happens during a demo, and "check your connection" sends people
 *   looking in the wrong place — so it names the address it tried.
 *
 * The two are told apart by asking the system whether the device has a
 * network at all, at the moment the error is first shown (`remember`): a
 * NetworkError while the device has none is "no network", anything else is
 * the server. Asked here rather than in `net/` so `ApiResult` and the
 * ViewModels stay plain JVM code, testable without Android.
 */
@Composable
fun networkErrorMessage(): String {
    val context = LocalContext.current
    val offline = remember { !context.hasNetwork() }
    return if (offline) {
        stringResource(R.string.error_no_network)
    } else {
        stringResource(R.string.error_server_unreachable, apiHost())
    }
}

/** `http://10.0.2.2:3000/` -> `10.0.2.2:3000`: what a person types to check it. */
internal fun apiHost(baseUrl: String = ApiConfig.BASE_URL): String =
    baseUrl.substringAfter("://").trimEnd('/')

/**
 * Whether any network is up, validated or not. NOT `NET_CAPABILITY_VALIDATED`:
 * a classroom Wi-Fi with no internet still reaches a laptop on the same LAN,
 * and calling that "no network" would be wrong in exactly the demo setting.
 */
private fun Context.hasNetwork(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
