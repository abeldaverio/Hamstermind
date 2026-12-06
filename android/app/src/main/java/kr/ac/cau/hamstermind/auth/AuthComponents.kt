package kr.ac.cau.hamstermind.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.ui.components.networkErrorMessage

// The pieces Register and Login share. Kept here so the two screens cannot
// drift apart in how they show an error, a password or a pending call.

/** The scrollable page both auth screens sit in, title included. */
@Composable
internal fun AuthPage(
    @StringRes subtitle: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // imePadding before verticalScroll: the scrollable area shrinks
            // above the keyboard, so the focused field and the button can
            // still be scrolled into view on a small screen.
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(subtitle),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        content()
    }
}

/**
 * A password field, masked by default. [supportingText] is shown when there is
 * no [error]; the error replaces it.
 */
@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    error: FieldError?,
    enabled: Boolean,
    onDone: () -> Unit,
    contentType: ContentType,
    testTag: String,
    @StringRes supportingText: Int? = null,
    @StringRes label: Int = R.string.field_password,
    /** Next on a field that has another one after it (Settings' password block). */
    imeAction: ImeAction = ImeAction.Done,
) {
    // UI-only, so rememberSaveable rather than the ViewModel: it survives a
    // rotation and nothing else needs to know.
    var visible by rememberSaveable { mutableStateOf(false) }
    val support = error?.message() ?: supportingText

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        supportingText = support?.let { { Text(stringResource(it)) } },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            // A text toggle rather than an eye icon: the eye lives in
            // material-icons-extended, a multi-megabyte dependency for one glyph.
            TextButton(onClick = { visible = !visible }) {
                Text(stringResource(if (visible) R.string.password_hide else R.string.password_show))
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .semantics { this.contentType = contentType },
    )
}

/** The main button: disabled with a spinner while [isSubmitting]. */
@Composable
internal fun SubmitButton(
    @StringRes text: Int,
    isSubmitting: Boolean,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isSubmitting,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        if (isSubmitting) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(text))
        }
    }
}

/** The link to the other auth screen, under the button. */
@Composable
internal fun ColumnScope.SwitchScreenLink(@StringRes text: Int, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    ) {
        Text(stringResource(text))
    }
}

/** A problem that belongs to no field, above the form. Retry only where retrying as is makes sense. */
@Composable
internal fun FormErrorBlock(error: FormError, onRetry: () -> Unit, retryEnabled: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = when (error) {
                FormError.InvalidCredentials -> stringResource(R.string.error_invalid_credentials)
                FormError.ServerUnreachable -> networkErrorMessage()
                FormError.ServerRejected -> stringResource(R.string.error_server_rejected)
                is FormError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (error == FormError.ServerUnreachable) {
            TextButton(onClick = onRetry, enabled = retryEnabled) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@StringRes
internal fun FieldError.message(): Int = when (this) {
    FieldError.REQUIRED -> R.string.error_required
    FieldError.EMAIL_INVALID -> R.string.error_email_invalid
    FieldError.EMAIL_TOO_LONG -> R.string.error_email_too_long
    FieldError.EMAIL_TAKEN -> R.string.error_email_taken
    FieldError.PSEUDO_LENGTH -> R.string.error_pseudo_length
    FieldError.PSEUDO_CHARACTERS -> R.string.error_pseudo_characters
    FieldError.PSEUDO_TAKEN -> R.string.error_pseudo_taken
    FieldError.PASSWORD_TOO_SHORT -> R.string.error_password_too_short
    FieldError.PASSWORD_TOO_LONG -> R.string.error_password_too_long
    FieldError.WRONG_PASSWORD -> R.string.error_wrong_password
    FieldError.PASSWORD_MISMATCH -> R.string.error_password_mismatch
    FieldError.TITLE_TOO_LONG -> R.string.error_title_too_long
}

/** The email field of both screens. */
@Composable
internal fun EmailField(
    value: String,
    onValueChange: (String) -> Unit,
    error: FieldError?,
    enabled: Boolean,
    testTag: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.field_email)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it.message())) } },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .semantics { contentType = ContentType.EmailAddress },
    )
}
