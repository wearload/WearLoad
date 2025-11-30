package com.serhio.wearload.composables

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serhio.wearload.AppInfoEntity
import com.serhio.wearload.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.serhio.wearload.filemanager.FileManagerViewModel
import kotlinx.coroutines.flow.firstOrNull
import android.util.Log

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.serhio.wearload.util.SettingsManager // Import SettingsManager
import androidx.compose.runtime.collectAsState // Import collectAsState

private const val TAG = "AppListItem" // Define TAG

@Composable
fun AppListItem(
    app: AppInfoEntity,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    fileManagerViewModel: FileManagerViewModel
) {
    val displayFileSize by SettingsManager.displayFileSize.collectAsState()
    val imagePreviewSize by SettingsManager.imagePreviewSize.collectAsState()
    val displayLabel by SettingsManager.displayLabel.collectAsState()
    val displayVersion by SettingsManager.displayVersion.collectAsState()
    val displayPackageName by SettingsManager.displayPackageName.collectAsState()
    val displayDateTime by SettingsManager.displayDateTime.collectAsState()

    // Асинхронно загружаем иконку/превью в фоновом потоке, не блокируя UI
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = app.packageName) { // Key changed to packageName for better caching
        value = withContext(Dispatchers.IO) {
            // 1. Try to get preview from FileManagerViewModel first
            Log.d(TAG, "Attempting to find preview from FileManagerViewModel for ${app.packageName}.")
            val managedFiles = fileManagerViewModel.files.firstOrNull()
            val managedFilePreview = managedFiles?.find { it.packageName == app.packageName }?.preview

            if (managedFilePreview != null) {
                Log.d(TAG, "Found managed file preview for ${app.packageName}.")
                managedFilePreview
            } else {
                Log.d(TAG, "No managed file preview found for ${app.packageName}. Falling back to app.iconPath.")
                // 2. If no managed file preview, try to load icon from app.iconPath
                app.iconPath?.let { path ->
                    Log.d(TAG, "Attempting to load icon from path $path for ${app.packageName}")
                    try {
                        BitmapFactory.decodeFile(path)?.asImageBitmap()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error loading icon from path $path: ${e.message}")
                        null
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (imageBitmap != null) {
            Log.d(TAG, "Displaying imageBitmap for ${app.packageName}")
            Image(
                bitmap = imageBitmap!!,
                contentDescription = "${app.label} icon",
                modifier = Modifier.size(imagePreviewSize.dp), // Use imagePreviewSize
                contentScale = ContentScale.Fit
            )
        } else {
            Log.d(TAG, "Displaying default icon for ${app.packageName}")
            // Отображаем плейсхолдер, если иконки нет или произошла ошибка
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "Default app icon",
                modifier = Modifier.size(imagePreviewSize.dp) // Use imagePreviewSize
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            if (displayLabel) {
                Text(text = app.label, style = MaterialTheme.typography.bodyLarge)
            }
            if (displayVersion) {
                app.versionName?.let {
                    Text(text = stringResource(R.string.label_version) + ": $it", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (displayDateTime) {
                app.installTime?.let {
                    Text(text = stringResource(R.string.label_installed) + ": ${formatInstallTime(it)}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (displayFileSize) { // Conditionally display file size
                app.size?.let { size ->
                    if (size > 0) {
                        Text(
                            text = stringResource(id = R.string.label_size_with_colon) + "%.2f MB".format(size / (1024f * 1024f)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (displayPackageName) {
                Text(text = app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onDownload) {
                Icon(Icons.Default.Download, contentDescription = stringResource(R.string.app_list_item_download_button))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.app_list_item_delete_button))
            }
        }
    }
}

private fun formatInstallTime(timestamp: Long): String {
    if (timestamp == 0L) return "N/A"
    val date = Date(timestamp)
    val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    return format.format(date)
}
