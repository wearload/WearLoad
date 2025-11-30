package com.serhio.wearload.composables

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serhio.wearload.ExtractedApkInfo
import androidx.compose.ui.res.stringResource
import com.serhio.wearload.R
import com.serhio.wearload.WatchFaceFormat

@Composable
fun ApkSelectionDialog(
    apks: List<ExtractedApkInfo>,
    onDismiss: () -> Unit,
    onApkSelected: (List<ExtractedApkInfo>) -> Unit
) {
    val selectedApks = remember { mutableStateListOf<ExtractedApkInfo>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apk_selection_title)) },
        text = {
            LazyColumn {
                items(apks) { apkInfo ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (selectedApks.contains(apkInfo)) selectedApks.remove(apkInfo) else selectedApks.add(apkInfo)
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = selectedApks.contains(apkInfo), onCheckedChange = null)
                        Spacer(modifier = Modifier.width(16.dp))
                        apkInfo.icon?.let {
                            Image(bitmap = it, contentDescription = null, modifier = Modifier.size(40.dp))
                        } ?: Spacer(modifier = Modifier.size(40.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(apkInfo.name)
                            Text(
                                text = apkInfo.format.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (apkInfo.format == WatchFaceFormat.WSL) Color.Red else Color.Gray
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.apk_selection_cancel_button)) }
                TextButton(onClick = { onApkSelected(selectedApks.toList()) }, enabled = selectedApks.isNotEmpty()) { Text(stringResource(R.string.apk_selection_install_button)) }
            }
        }
    )
}
