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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
                    Placeholder(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

/**
 * Stands in for the real first screen, which is #47 (inventory). It exists so
 * the scaffold is verifiably runnable, not as a design.
 */
@Composable
private fun Placeholder(modifier: Modifier = Modifier) {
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
            text = stringResource(R.string.placeholder_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderPreview() {
    HamstermindTheme {
        Placeholder()
    }
}
