package kr.ac.cau.hamstermind.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.auth.EmailField
import kr.ac.cau.hamstermind.auth.FieldError
import kr.ac.cau.hamstermind.auth.FormErrorBlock
import kr.ac.cau.hamstermind.auth.PasswordField
import kr.ac.cau.hamstermind.auth.SubmitButton
import kr.ac.cau.hamstermind.auth.message
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

object SettingsTags {
    const val BACK = "settings_back"
    const val PSEUDO = "settings_pseudo"
    const val EMAIL = "settings_email"
    const val TITLE = "settings_title"
    const val SAVE = "settings_save"
    const val SAVED = "settings_saved"
    const val CURRENT_PASSWORD = "settings_current_password"
    const val NEW_PASSWORD = "settings_new_password"
    const val CONFIRM_PASSWORD = "settings_confirm_password"
    const val CHANGE_PASSWORD = "settings_change_password"
    const val PASSWORD_CHANGED = "settings_password_changed"
    const val DELETE = "settings_delete"
    const val DELETE_PASSWORD = "settings_delete_password"
    const val DELETE_CONFIRM = "settings_delete_confirm"
    const val DELETE_CANCEL = "settings_delete_cancel"
}

/**
 * Settings wired to its ViewModel. [onAccountDeleted] runs once the account is
 * gone and its token wiped; the session takes the app to Login from there.
 */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAccountDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.delete.deleted) {
        if (state.delete.deleted) onAccountDeleted()
    }

    SettingsScreen(
        state = state,
        actions = SettingsActions(
            onBack = onBack,
            onRetryLoad = viewModel::load,
            onPseudoChange = viewModel::onPseudoChange,
            onEmailChange = viewModel::onEmailChange,
            onTitleChange = viewModel::onTitleChange,
            onSaveProfile = viewModel::saveProfile,
            onCurrentPasswordChange = viewModel::onCurrentPasswordChange,
            onNewPasswordChange = viewModel::onNewPasswordChange,
            onConfirmPasswordChange = viewModel::onConfirmPasswordChange,
            onChangePassword = viewModel::changePassword,
            onOpenDelete = viewModel::openDeleteDialog,
            onCloseDelete = viewModel::closeDeleteDialog,
            onDeletePasswordChange = viewModel::onDeletePasswordChange,
            onConfirmDelete = viewModel::confirmDelete,
        ),
        modifier = modifier,
    )
}

/** The screen's callbacks, grouped: fourteen lambda parameters is unreadable at the call site. */
data class SettingsActions(
    val onBack: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onPseudoChange: (String) -> Unit = {},
    val onEmailChange: (String) -> Unit = {},
    val onTitleChange: (String) -> Unit = {},
    val onSaveProfile: () -> Unit = {},
    val onCurrentPasswordChange: (String) -> Unit = {},
    val onNewPasswordChange: (String) -> Unit = {},
    val onConfirmPasswordChange: (String) -> Unit = {},
    val onChangePassword: () -> Unit = {},
    val onOpenDelete: () -> Unit = {},
    val onCloseDelete: () -> Unit = {},
    val onDeletePasswordChange: (String) -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
)

@Composable
fun SettingsScreen(state: SettingsUiState, actions: SettingsActions, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = actions.onBack, modifier = Modifier.testTag(SettingsTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
        }

        when {
            state.loadError != null ->
                FormErrorBlock(state.loadError, onRetry = actions.onRetryLoad, retryEnabled = true)
            state.loading ->
                Box(Modifier.fillMaxWidth().padding(48.dp)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
            else -> {
                ProfileBlock(state, actions)
                HorizontalDivider()
                PasswordBlock(state.password, actions)
                // Set apart from the rest, and the only thing in the error
                // colour: the one action in the app that cannot be undone.
                Spacer(Modifier.height(24.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.error)
                DangerZone(actions)
            }
        }
    }

    if (state.delete.dialogOpen) DeleteDialog(state.delete, actions)
}

@Composable
private fun ColumnScope.ProfileBlock(state: SettingsUiState, actions: SettingsActions) {
    val form = state.profile
    val enabled = !form.isSubmitting

    SectionTitle(R.string.settings_profile)
    form.error?.let { FormErrorBlock(it, onRetry = actions.onSaveProfile, retryEnabled = enabled) }

    OutlinedTextField(
        value = form.pseudo,
        onValueChange = actions.onPseudoChange,
        label = { Text(stringResource(R.string.register_pseudo)) },
        isError = form.pseudoError != null,
        // The error under the field, never a toast (#67): it stays while the
        // user fixes it.
        supportingText = { Text(stringResource(form.pseudoError?.message() ?: R.string.register_pseudo_hint)) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().testTag(SettingsTags.PSEUDO).semantics { contentType = ContentType.Username },
    )

    EmailField(
        value = form.email,
        onValueChange = actions.onEmailChange,
        error = form.emailError,
        enabled = enabled,
        testTag = SettingsTags.EMAIL,
    )

    OutlinedTextField(
        value = form.title,
        onValueChange = actions.onTitleChange,
        label = { Text(stringResource(R.string.settings_showcase_title)) },
        isError = form.titleError != null,
        supportingText = {
            Text(
                form.titleError?.let { stringResource(it.message()) }
                    ?: stringResource(R.string.settings_showcase_title_hint),
            )
        },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().testTag(SettingsTags.TITLE),
    )

    // Disabled until something differs from the server's values: a Save that
    // sends nothing would be a 422 on the server ("at least one field").
    val hasChanges = state.profileChanges != null
    SubmitButton(
        text = R.string.settings_save,
        isSubmitting = form.isSubmitting,
        onClick = actions.onSaveProfile,
        testTag = SettingsTags.SAVE,
        enabled = hasChanges,
    )
    if (form.done) Confirmation(R.string.settings_saved, SettingsTags.SAVED)
}

@Composable
private fun ColumnScope.PasswordBlock(form: PasswordForm, actions: SettingsActions) {
    val enabled = !form.isSubmitting

    SectionTitle(R.string.settings_password)
    form.error?.let { FormErrorBlock(it, onRetry = actions.onChangePassword, retryEnabled = enabled) }

    PasswordField(
        value = form.current,
        onValueChange = actions.onCurrentPasswordChange,
        error = form.currentError,
        enabled = enabled,
        onDone = {},
        contentType = ContentType.Password,
        testTag = SettingsTags.CURRENT_PASSWORD,
        label = R.string.settings_current_password,
        imeAction = ImeAction.Next,
    )
    PasswordField(
        value = form.new,
        onValueChange = actions.onNewPasswordChange,
        error = form.newError,
        enabled = enabled,
        onDone = {},
        contentType = ContentType.NewPassword,
        testTag = SettingsTags.NEW_PASSWORD,
        supportingText = R.string.register_password_hint,
        label = R.string.settings_new_password,
        imeAction = ImeAction.Next,
    )
    PasswordField(
        value = form.confirm,
        onValueChange = actions.onConfirmPasswordChange,
        error = form.confirmError,
        enabled = enabled,
        onDone = actions.onChangePassword,
        contentType = ContentType.NewPassword,
        testTag = SettingsTags.CONFIRM_PASSWORD,
        label = R.string.settings_confirm_password,
    )
    SubmitButton(
        text = R.string.settings_change_password,
        isSubmitting = form.isSubmitting,
        onClick = actions.onChangePassword,
        testTag = SettingsTags.CHANGE_PASSWORD,
    )
    if (form.done) Confirmation(R.string.settings_password_changed, SettingsTags.PASSWORD_CHANGED)
}

@Composable
private fun ColumnScope.DangerZone(actions: SettingsActions) {
    Text(
        stringResource(R.string.settings_delete_explanation),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Outlined, not filled: it must not look like the screen's main action.
    OutlinedButton(
        onClick = actions.onOpenDelete,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.fillMaxWidth().testTag(SettingsTags.DELETE),
    ) {
        Text(stringResource(R.string.settings_delete))
    }
}

/**
 * The only way to delete: the password, typed again. A tap on the button only
 * opens this; the request needs the dialog's own button AND a password.
 */
@Composable
private fun DeleteDialog(form: DeleteForm, actions: SettingsActions) {
    val enabled = !form.isSubmitting
    AlertDialog(
        onDismissRequest = actions.onCloseDelete,
        // No dismissing by back or outside tap while the DELETE is in flight.
        properties = DialogProperties(dismissOnBackPress = enabled, dismissOnClickOutside = enabled),
        title = { Text(stringResource(R.string.settings_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_delete_warning))
                form.error?.let { FormErrorBlock(it, onRetry = actions.onConfirmDelete, retryEnabled = enabled) }
                PasswordField(
                    value = form.password,
                    onValueChange = actions.onDeletePasswordChange,
                    error = form.passwordError,
                    enabled = enabled,
                    onDone = actions.onConfirmDelete,
                    contentType = ContentType.Password,
                    testTag = SettingsTags.DELETE_PASSWORD,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = actions.onConfirmDelete,
                // Not even clickable while the password is empty.
                enabled = enabled && form.password.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag(SettingsTags.DELETE_CONFIRM),
            ) {
                if (form.isSubmitting) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.settings_delete_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onCloseDelete,
                enabled = enabled,
                modifier = Modifier.testTag(SettingsTags.DELETE_CANCEL),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun SectionTitle(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Confirmation(@StringRes text: Int, tag: String) {
    Text(
        stringResource(text),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(tag),
    )
}

@Preview(showBackground = true, heightDp = 1200, name = "Pseudo taken")
@Composable
private fun SettingsPreview() = HamstermindTheme {
    SettingsScreen(
        state = SettingsUiState(
            loading = false,
            profile = ProfileForm(pseudo = "taken", email = "a@b.com", title = "My legendaries", pseudoError = FieldError.PSEUDO_TAKEN),
        ),
        actions = SettingsActions(),
    )
}

@Preview(showBackground = true, name = "Delete dialog")
@Composable
private fun DeleteDialogPreview() = HamstermindTheme {
    SettingsScreen(
        state = SettingsUiState(
            loading = false,
            delete = DeleteForm(dialogOpen = true, password = "nope", passwordError = FieldError.WRONG_PASSWORD),
        ),
        actions = SettingsActions(),
    )
}
