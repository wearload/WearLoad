package com.serhio.wearload.composables

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.serhio.wearload.ApkDetails
import androidx.compose.ui.res.stringResource
import com.serhio.wearload.R
import com.serhio.wearload.WatchFaceFormat

@Composable
fun InstallConfirmationDialog(details: ApkDetails, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val isWsl = details.format == WatchFaceFormat.WSL
    val title = if (isWsl) stringResource(R.string.install_confirmation_warning) else stringResource(R.string.install_confirmation_title)
    val text = buildString {
        append(stringResource(R.string.install_confirmation_file, details.name))
        append(stringResource(R.string.install_confirmation_format, details.format.name))
        append(stringResource(R.string.install_confirmation_target_sdk, details.targetSdk))

        details.minSdk?.let { append(stringResource(R.string.install_confirmation_min_sdk, it)) }
        details.targetSdkFromManifest?.let { append(stringResource(R.string.install_confirmation_target_sdk_from_manifest, it)) }

        if (details.isFallback) {
            append(stringResource(R.string.install_confirmation_fallback_parser))
        }

        if (isWsl) {
            append(stringResource(R.string.install_confirmation_wsl_warning))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                details.preview?.let {
                    Image(bitmap = it, contentDescription = "Watch face preview")
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Text(text)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (isWsl) stringResource(R.string.install_confirmation_continue_button) else stringResource(R.string.install_confirmation_install_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.install_confirmation_cancel_button))
            }
        }
    )
}
