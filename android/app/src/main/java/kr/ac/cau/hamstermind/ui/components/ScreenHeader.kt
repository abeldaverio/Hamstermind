package kr.ac.cau.hamstermind.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R

/**
 * The top bar of every screen, B's and C's (#63): Back on the left, the title,
 * then the screen's own actions. One composable so that going from the Booster
 * screen to the Inventory does not feel like switching application — before
 * it, each screen had its own Row with its own padding, title size and
 * alignment.
 *
 * Not Material3's `TopAppBar`: it is still `@ExperimentalMaterial3Api`, and the
 * project keeps to stable APIs (see InventoryFilters). The arrow is our own
 * vector (`ic_arrow_back`), not material-icons-extended: a multi-megabyte
 * dependency for one glyph. Its content description is the "Back" string, so
 * screen readers still say "Back".
 *
 * @param onBack null on a root screen (Home, Login): no Back button, and the
 *   title moves to the edge where Back would be.
 * @param backTag the screen's own test tag for its Back button, kept from
 *   before this composable existed so the UI tests did not change.
 */
@Composable
fun ScreenHeader(
    title: String?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backTag: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = backTag?.let { Modifier.testTag(it) } ?: Modifier) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            // Lines the title up with the 16 dp content edge of the screens.
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title.orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
        )
        actions()
    }
}
