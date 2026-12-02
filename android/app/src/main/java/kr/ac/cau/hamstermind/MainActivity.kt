package kr.ac.cau.hamstermind

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.auth.LoginRoute
import kr.ac.cau.hamstermind.auth.RegisterRoute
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
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    // `innerPadding` carries the status and navigation bar
                    // insets. Dropping it is the usual reason content sits
                    // under the system bars in edge-to-edge mode.
                    //
                    // A plain switch until the real navigation and session
                    // handling of #31 replaces it. Login <-> Register swap one
                    // for the other rather than stacking, so back leaves the
                    // app instead of walking through every round trip.
                    var screen by rememberSaveable { mutableStateOf(StartScreen.LOGIN) }
                    val padding = Modifier.padding(innerPadding)
                    when (screen) {
                        StartScreen.LOGIN -> LoginRoute(
                            onLoggedIn = { screen = StartScreen.SIGNED_IN },
                            onGoToRegister = { screen = StartScreen.REGISTER },
                            modifier = padding,
                        )
                        StartScreen.REGISTER -> RegisterRoute(
                            onRegistered = { screen = StartScreen.SIGNED_IN },
                            onGoToLogin = { screen = StartScreen.LOGIN },
                            modifier = padding,
                        )
                        StartScreen.SIGNED_IN -> Placeholder(
                            subtitle = stringResource(R.string.placeholder_logged_in),
                            modifier = padding,
                        )
                    }
                }
            }
        }
    }
}

/** The three places the app can be until #31 brings real navigation. */
private enum class StartScreen { LOGIN, REGISTER, SIGNED_IN }

/**
 * Stands in for the logged-in screen (the booster screen, #38) until it exists.
 */
@Composable
private fun Placeholder(subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderPreview() {
    HamstermindTheme {
        Placeholder(subtitle = stringResource(R.string.placeholder_subtitle))
    }
}
