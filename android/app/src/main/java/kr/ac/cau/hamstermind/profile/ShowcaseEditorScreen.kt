package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.cardImageRequest
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.HamsterDto

object ShowcaseTags {
    const val TITLE_FIELD = "showcase_title"
    const val TITLE_COUNTER = "showcase_title_counter"
    const val SCORE = "showcase_score"
    const val SAVE = "showcase_save"
    const val SAVED = "showcase_saved"
    const val ERROR = "showcase_error"
    const val LOADING = "showcase_loading"
    const val RETRY = "showcase_retry"
    const val BACK = "showcase_back"
    const val CONFIRM_LEAVE = "showcase_confirm_leave"

    /** The cell at a position, whether it holds a card or a "+". */
    fun slot(position: Int) = "showcase_slot_$position"

    /** The remove action on a filled cell. */
    fun clear(position: Int) = "showcase_clear_$position"
}

@Composable
fun ShowcaseEditorRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ShowcaseEditorViewModel = viewModel(factory = ShowcaseEditorViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmLeave by remember { mutableStateOf(false) }

    ShowcaseEditorScreen(
        state = state,
        onBack = {
            // Nine cards are a few minutes of work; walking out of them by
            // accident is the one thing this screen must not allow.
            if (state.dirty) confirmLeave = true else onBack()
        },
        onTitleChange = viewModel::setTitle,
        onOpenPicker = viewModel::openPicker,
        onClearSlot = viewModel::clear,
        onClosePicker = viewModel::closePicker,
        onPickerQuery = viewModel::setPickerQuery,
        onPickerRarity = viewModel::setPickerRarity,
        onPick = viewModel::pick,
        onSave = viewModel::save,
        onRetryLoad = viewModel::retryLoad,
        onDismissSaveError = viewModel::dismissSaveError,
        modifier = modifier,
    )

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.showcase_leave_title)) },
            text = { Text(stringResource(R.string.showcase_leave_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLeave = false
                        onBack()
                    },
                    modifier = Modifier.testTag(ShowcaseTags.CONFIRM_LEAVE),
                ) { Text(stringResource(R.string.showcase_leave_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text(stringResource(R.string.showcase_leave_cancel))
                }
            },
        )
    }
}

@Composable
fun ShowcaseEditorScreen(
    state: ShowcaseEditorUiState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onOpenPicker: (Int) -> Unit,
    onClearSlot: (Int) -> Unit,
    onClosePicker: () -> Unit,
    onPickerQuery: (String) -> Unit,
    onPickerRarity: (kr.ac.cau.hamstermind.net.dto.Rarity?) -> Unit,
    onPick: (HamsterDto) -> Unit,
    onSave: () -> Unit,
    onRetryLoad: () -> Unit,
    onDismissSaveError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, end = 24.dp, top = 16.dp),
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(ShowcaseTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.showcase_title_screen), style = MaterialTheme.typography.headlineSmall)
        }

        when {
            state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag(ShowcaseTags.LOADING))
            }

            state.loadError != null -> LoadErrorPane(state.loadError, onRetryLoad)

            else -> EditorBody(
                state = state,
                onTitleChange = onTitleChange,
                onOpenPicker = onOpenPicker,
                onClearSlot = onClearSlot,
                onSave = onSave,
                onDismissSaveError = onDismissSaveError,
            )
        }
    }

    if (state.picking != null) {
        CardPickerDialog(
            state = state,
            onDismiss = onClosePicker,
            onQuery = onPickerQuery,
            onRarity = onPickerRarity,
            onPick = onPick,
        )
    }
}

@Composable
private fun EditorBody(
    state: ShowcaseEditorUiState,
    onTitleChange: (String) -> Unit,
    onOpenPicker: (Int) -> Unit,
    onClearSlot: (Int) -> Unit,
    onSave: () -> Unit,
    onDismissSaveError: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = state.title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.showcase_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(ShowcaseTags.TITLE_FIELD),
        )
        Text(
            text = stringResource(R.string.showcase_title_counter, state.title.length, SHOWCASE_TITLE_MAX),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().testTag(ShowcaseTags.TITLE_COUNTER),
        )

        Text(
            text = stringResource(
                R.string.showcase_score,
                state.projectedScore,
                SHOWCASE_SCORE_MAX,
                state.filled,
                SHOWCASE_SLOTS,
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag(ShowcaseTags.SCORE),
        )

        ShowcaseGrid(state = state, onOpenPicker = onOpenPicker, onClearSlot = onClearSlot)

        state.saveError?.let { error ->
            Text(
                text = error.message(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().testTag(ShowcaseTags.ERROR),
            )
        }

        Button(
            onClick = {
                onDismissSaveError()
                onSave()
            },
            // Disabled while in flight: the ViewModel already drops a second
            // call, this is so the player is not left wondering.
            enabled = !state.saving,
            modifier = Modifier.fillMaxWidth().testTag(ShowcaseTags.SAVE),
        ) {
            if (state.saving) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.showcase_save))
            }
        }

        // Only while that score is still true of what is on screen. Leaving it
        // up next to a failed save puts "Saved." and "Could not reach the
        // server." on the page at the same time, and an edit since the save
        // makes it describe a showcase that no longer exists.
        state.savedScore?.takeIf { state.saveError == null && !state.dirty }?.let { score ->
            Text(
                text = stringResource(R.string.showcase_saved, score),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().testTag(ShowcaseTags.SAVED),
            )
        }
    }
}

@Composable
private fun ShowcaseGrid(
    state: ShowcaseEditorUiState,
    onOpenPicker: (Int) -> Unit,
    onClearSlot: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Three fixed rows rather than a LazyVerticalGrid: there are exactly
        // nine cells, they are all on screen, and position 1..9 reading
        // left-to-right is the contract's own numbering.
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (column in 1..3) {
                    val position = row * 3 + column
                    SlotCell(
                        position = position,
                        hamster = state.slots[position],
                        onOpen = { onOpenPicker(position) },
                        onClear = { onClearSlot(position) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotCell(
    position: Int,
    hamster: HamsterDto?,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val border = hamster?.let { rarityStyle(it.rarity) }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .border(
                BorderStroke(
                    border?.borderWidth ?: 1.dp,
                    border?.color ?: MaterialTheme.colorScheme.outlineVariant,
                ),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onOpen)
            .testTag(ShowcaseTags.slot(position))
            .semantics(mergeDescendants = true) {},
    ) {
        if (hamster == null) {
            Text(
                text = stringResource(R.string.showcase_empty_slot),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AsyncImage(
                model = cardImageRequest(LocalContext.current, hamster.imageUrl),
                contentDescription = hamster.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clickable(onClick = onClear)
                    .testTag(ShowcaseTags.clear(position)),
            ) {
                Text(
                    text = stringResource(R.string.showcase_remove),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun LoadErrorPane(error: EditorLoadError, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(ShowcaseTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = when (error) {
                EditorLoadError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
                is EditorLoadError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            textAlign = TextAlign.Center,
        )
        Box(Modifier.height(16.dp))
        Button(onClick = onRetry, modifier = Modifier.testTag(ShowcaseTags.RETRY)) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun SaveError.message(): String = when (this) {
    SaveError.ServerUnreachable -> stringResource(R.string.showcase_error_offline)
    SaveError.CardNotOwned -> stringResource(R.string.showcase_error_not_owned)
    SaveError.DuplicatePosition -> stringResource(R.string.showcase_error_duplicate)
    is SaveError.Unexpected -> stringResource(R.string.error_unexpected, httpStatus)
}
