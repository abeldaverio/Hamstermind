package kr.ac.cau.hamstermind

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.auth.SessionState
import kr.ac.cau.hamstermind.auth.SessionViewModel
import kr.ac.cau.hamstermind.nav.HamstermindNavHost
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/**
 * The single activity the app runs in. Every screen is a composable inside it
 * rather than an activity of its own, which is what the navigation in EPIC-6
 * and EPIC-7 assumes.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Before setContent: it changes how the window is measured, so calling
        // it afterwards makes the first frame lay out with the old insets.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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
}
