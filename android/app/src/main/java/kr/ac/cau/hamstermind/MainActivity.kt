package kr.ac.cau.hamstermind

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.auth.SessionState
import kr.ac.cau.hamstermind.auth.SessionViewModel
import kr.ac.cau.hamstermind.nav.HamstermindNavHost
import kr.ac.cau.hamstermind.net.ApiConfig
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/**
 * The single activity the app runs in. Every screen is a composable inside it
 * rather than an activity of its own, which is what the navigation in EPIC-6
 * and EPIC-7 assumes.
 */
class MainActivity : ComponentActivity() {

    /**
     * Registered unconditionally, as a field: `registerForActivityResult` has
     * to run before the activity is STARTED, so it cannot sit inside an `if`
     * in [onCreate]. The result is ignored on purpose — a refusal is not fatal
     * here, the first call simply fails and the error banner already says the
     * server could not be reached and names the address.
     */
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before setContent: it changes how the window is measured, so calling
        // it afterwards makes the first frame lay out with the old insets.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestLocalNetworkAccessIfNeeded()
        setContent {
            HamstermindTheme {
                val session: SessionViewModel = viewModel(factory = SessionViewModel.Factory)
                val state by session.state.collectAsStateWithLifecycle()
                val snackbar = remember { SnackbarHostState() }

                // Told, not silently dropped on Login: a session that ends on
                // its own looks like a bug otherwise.
                val expiredMessage = stringResource(R.string.session_expired)
                val scope = rememberCoroutineScope()
                LaunchedEffect(state) {
                    if (state == SessionState.Unauthenticated(expired = true)) {
                        session.onExpiryShown()
                        // In its own scope: onExpiryShown() changes `state`,
                        // which restarts this effect and would cancel a
                        // snackbar shown from inside it before it appears.
                        scope.launch { snackbar.showSnackbar(expiredMessage) }
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(snackbar) },
                ) { innerPadding ->
                    // `innerPadding` carries the status and navigation bar
                    // insets. Dropping it is the usual reason content sits
                    // under the system bars in edge-to-edge mode.
                    HamstermindNavHost(
                        session = state,
                        onSignedIn = session::onSignedIn,
                        onLogout = session::logout,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }

    /**
     * Ask for `ACCESS_LOCAL_NETWORK` when the API lives on a private address.
     *
     * Android 16 (API 36) put connections to private ranges — 10.x, 192.168.x,
     * and so the emulator's `10.0.2.2` — behind this runtime permission. An app
     * that never asks gets its connections dropped with no exception of its
     * own: OkHttp reports a plain connect failure, and the screen says
     * "Server unreachable at 10.0.2.2:3000" while `curl` from the same device
     * works. That is a full afternoon if you do not know the rule exists.
     *
     * Loopback is exempt, so a build pointing at `localhost` over
     * `adb reverse tcp:3000 tcp:3000` never needs it — and is not asked, which
     * keeps a permission dialog out of the demo that does not need one.
     */
    private fun requestLocalNetworkAccessIfNeeded() {
        if (Build.VERSION.SDK_INT < 36) return
        val host = Uri.parse(ApiConfig.BASE_URL).host ?: return
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") return

        val permission = "android.permission.ACCESS_LOCAL_NETWORK"
        val granted =
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        if (!granted) localNetworkPermission.launch(permission)
    }
}
