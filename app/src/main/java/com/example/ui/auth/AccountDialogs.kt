package com.example.ui.auth

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Shown when a guest with local plans signs in with Google:
 * asks whether to add guest plans to the signed-in Google account or keep them on device only.
 */
@Composable
fun GuestPlansMigrationDialog(
    guestPlanCount: Int,
    accountEmail: String,
    onAddToAccount: () -> Unit,
    onKeepOnDeviceOnly: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onKeepOnDeviceOnly,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        icon = {
            Icon(
                imageVector = Icons.Outlined.CloudUpload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.guest_migration_title),
                modifier = Modifier.testTag("guest_migration_dialog_title")
            )
        },
        text = {
            Text(
                text = stringResource(
                    R.string.guest_migration_body,
                    guestPlanCount,
                    accountEmail.ifBlank { "your Google account" }
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onAddToAccount,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("guest_migration_add_button")
            ) {
                Text(stringResource(R.string.guest_migration_add))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onKeepOnDeviceOnly,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("guest_migration_keep_local_button")
            ) {
                Text(stringResource(R.string.guest_migration_keep_local))
            }
        }
    )
}

/**
 * Sign-out confirmation dialog that explicitly warns when local changes have not finished syncing yet.
 */
@Composable
fun SignOutConfirmDialog(
    unsyncedCount: Int,
    onConfirmSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val hasUnsynced = unsyncedCount > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        icon = if (hasUnsynced) {
            {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            }
        } else {
            null
        },
        title = {
            Text(
                text = if (hasUnsynced) {
                    stringResource(R.string.sign_out_unsynced_title)
                } else {
                    stringResource(R.string.sign_out_confirm_title)
                },
                modifier = Modifier.testTag("sign_out_dialog_title")
            )
        },
        text = {
            Text(
                text = if (hasUnsynced) {
                    stringResource(R.string.sign_out_unsynced_body, unsyncedCount)
                } else {
                    stringResource(R.string.sign_out_confirm_body)
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmSignOut,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_sign_out_button")
            ) {
                Text(
                    text = if (hasUnsynced) {
                        stringResource(R.string.sign_out_anyway)
                    } else {
                        stringResource(R.string.auth_sign_out)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("cancel_sign_out_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Shown when a guest taps Share (or when a signed-in user taps Share on a device-only guest plan).
 */
@Composable
fun ShareRequiresSignInDialog(
    isSignedInButLocalPlan: Boolean,
    onPrimaryAction: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        icon = {
            Icon(
                imageVector = Icons.Outlined.GroupAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = if (isSignedInButLocalPlan) {
                    stringResource(R.string.share_guest_plan_add_title)
                } else {
                    stringResource(R.string.share_requires_signin_title)
                },
                modifier = Modifier.testTag("share_signin_dialog_title")
            )
        },
        text = {
            Text(
                text = if (isSignedInButLocalPlan) {
                    stringResource(R.string.share_guest_plan_add_body)
                } else {
                    stringResource(R.string.share_requires_signin_body)
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onPrimaryAction,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("share_signin_confirm_button")
            ) {
                Text(
                    text = if (isSignedInButLocalPlan) {
                        stringResource(R.string.share_add_and_share)
                    } else {
                        stringResource(R.string.auth_google_button)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("share_signin_cancel_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
