package com.serhio.wearload.filemanager

import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.compose.ui.res.stringResource
import com.serhio.wearload.R
import java.io.File
import com.serhio.wearload.AppInfoEntity // Import AppInfoEntity
import com.serhio.wearload.filemanager.WatchStatus // Import WatchStatus
import com.serhio.wearload.filemanager.ManagedFileInfoWithStatus // Import ManagedFileInfoWithStatus
import com.serhio.wearload.filemanager.toManagedFileInfoWithStatus // Import extension function
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.WatchOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.ui.graphics.vector.ImageVector
import com.serhio.wearload.util.SettingsManager // Import SettingsManager
import androidx.compose.runtime.collectAsState // Import collectAsState

@Composable
fun FileManagerScreen(
    fileManagerViewModel: FileManagerViewModel,
    onFileSelected: (Uri) -> Unit,
    appList: List<AppInfoEntity>
) {
    val files by fileManagerViewModel.files.collectAsState()
    // Map ManagedFileInfo to ManagedFileInfoWithStatus
    val filesWithStatus = remember(files, appList) {
        files.map { it.toManagedFileInfoWithStatus(appList) }
    }

    val lazyListState = rememberLazyListState()

    // Запоминаем предыдущее количество файлов, чтобы отслеживать изменения
    val previousFileCount = remember { mutableStateOf(filesWithStatus.size) }

    LaunchedEffect(filesWithStatus) {
        // Прокручиваем вверх, только если количество файлов увеличилось
        if (filesWithStatus.size > previousFileCount.value) {
            lazyListState.animateScrollToItem(0)
        }
        // Обновляем счетчик для следующего сравнения
        previousFileCount.value = filesWithStatus.size
    }

    var showDetailsDialogFor by remember { mutableStateOf<ManagedFileInfo?>(null) }
    var showDeleteDialogFor by remember { mutableStateOf<ManagedFileInfo?>(null) }

    // Диалог для отображения деталей файла
    showDetailsDialogFor?.let { fileInfo ->
        FileInfoDialog(
            fileInfo = fileInfo,
            onDismiss = { showDetailsDialogFor = null }
        )
    }

    // Диалог для подтверждения удаления файла
    showDeleteDialogFor?.let { fileInfo ->
        DeleteConfirmationDialog(
            onConfirm = {
                fileManagerViewModel.deleteFile(fileInfo)
                showDeleteDialogFor = null
            },
            onDismiss = { showDeleteDialogFor = null }
        )
    }

    Column {
        if (filesWithStatus.isEmpty()) { // Use filesWithStatus here
            Text(stringResource(R.string.file_manager_empty_list), modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), state = lazyListState) {
                items(filesWithStatus, key = { it.managedFileInfo.filePath }) { fileInfoWithStatus -> // Use filesWithStatus here
                    Column {
                        FileListItem(
                            fileInfoWithStatus = fileInfoWithStatus, // Pass ManagedFileInfoWithStatus
                            onSelect = { onFileSelected(Uri.fromFile(fileInfoWithStatus.managedFileInfo.file)) },
                            onShowDetails = { showDetailsDialogFor = fileInfoWithStatus.managedFileInfo },
                            onDelete = { showDeleteDialogFor = fileInfoWithStatus.managedFileInfo }
                        )
                        HorizontalDivider() // Add a divider after each item
                    }
                }
            }
        }
    }
}

@Composable
fun FileListItem(
    fileInfoWithStatus: ManagedFileInfoWithStatus, // Change parameter type
    onSelect: () -> Unit,
    onShowDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val fileInfo = fileInfoWithStatus.managedFileInfo // Extract ManagedFileInfo
    val displayFileSize by SettingsManager.displayFileSize.collectAsState()
    val imagePreviewSize by SettingsManager.imagePreviewSize.collectAsState()
    val displayLabel by SettingsManager.displayLabel.collectAsState()
    val displayVersion by SettingsManager.displayVersion.collectAsState()
    val displayPackageName by SettingsManager.displayPackageName.collectAsState()
    val displayDateTime by SettingsManager.displayDateTime.collectAsState()
    
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp), // Matched AppListItem's padding
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp) // Matched AppListItem's spacing
    ) {
        // Image (PReview)
        if (fileInfo.preview != null) {
            Image(
                bitmap = fileInfo.preview,
                contentDescription = "Превью приложения ${fileInfo.appName}",
                modifier = Modifier
                    .size(imagePreviewSize.dp) // Use imagePreviewSize
                    .clickable(onClick = onShowDetails), // Kept clickable for details
                contentScale = ContentScale.Fit // Matched AppListItem's contentScale
            )
        } else {
            // Placeholder if no preview
            Box(
                modifier = Modifier
                    .size(imagePreviewSize.dp) // Use imagePreviewSize
                    .background(Color.Gray)
                    .clickable(onClick = onShowDetails)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            if (displayLabel) {
                Text(text = fileInfo.appName, style = MaterialTheme.typography.bodyLarge)
            }
            if (displayVersion) {
                fileInfo.versionName?.let {
                    Text(text = stringResource(R.string.label_version) + ": $it", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (displayDateTime) {
                fileInfo.downloadTimestamp.let { timestamp ->
                    if (timestamp > 0) {
                        Text(
                            text = stringResource(R.string.label_downloaded) + ": ${formatDownloadTime(timestamp)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (displayFileSize) { // Conditionally display file size
                fileInfo.fileSize.let { size ->
                    if (size > 0) {
                        Text(
                            text = stringResource(id = R.string.label_size_with_colon) + "%.2f MB".format(size / (1024f * 1024f)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (displayPackageName) {
                fileInfo.packageName?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Watch Status integrated into the column, similar to AppListItem's info
            val statusIcon: ImageVector = when (fileInfoWithStatus.watchStatus) {
                WatchStatus.NOT_INSTALLED -> Icons.Default.WatchOff
                WatchStatus.INSTALLED -> Icons.Default.Watch
                WatchStatus.UPDATE_AVAILABLE -> Icons.Default.Refresh
            }
            val statusIconColor: Color = when (fileInfoWithStatus.watchStatus) {
                WatchStatus.NOT_INSTALLED -> Color.Red
                WatchStatus.INSTALLED -> Color.Green
                WatchStatus.UPDATE_AVAILABLE -> Color.Yellow
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = fileInfoWithStatus.watchStatus.name,
                    tint = statusIconColor,
                    modifier = Modifier.size(16.dp) // Smaller icon for inline display
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = when (fileInfoWithStatus.watchStatus) {
                        WatchStatus.NOT_INSTALLED -> stringResource(R.string.watch_status_not_installed)
                        WatchStatus.INSTALLED -> stringResource(R.string.watch_status_installed)
                        WatchStatus.UPDATE_AVAILABLE -> stringResource(R.string.watch_status_update_available)
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onSelect) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.file_manager_select_file_description))
            }
            IconButton(onClick = { shareFile(context, fileInfo.file) }) {
                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.file_manager_share_file_description))
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.file_manager_delete_file_description))
            }
        }
    }
}

private fun shareFile(context: Context, file: File) {
    try {
        val authority = "${context.packageName}.provider"
        val uri = FileProvider.getUriForFile(context, authority, file)

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(intent, context.getString(R.string.file_manager_share_file_with)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(chooser)
    } catch (e: Exception) {
        Log.e("FileManagerScreen", "Error sharing file: ${file.absolutePath}", e)
        Toast.makeText(context, context.getString(R.string.file_manager_error_sharing_file), Toast.LENGTH_SHORT).show()
    }
}

// Новый диалог для полной информации о файле
@Composable
fun FileInfoDialog(fileInfo: ManagedFileInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = fileInfo.appName) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Package: ${fileInfo.packageName ?: "N/A"}")
                Text("Version: ${fileInfo.versionName ?: "N/A"}")
                Text("Target SDK: ${fileInfo.targetSdk ?: "N/A"}")
                Text("Format: ${fileInfo.format}")
                Text("Size: ${fileInfo.fileSize / 1024} KB")
                Text("Archive: ${if (fileInfo.isArchive) "Yes" else "No"}")
                // Кликабельный путь
                Text(
                    text = "Path: ${fileInfo.filePath}",
                    modifier = Modifier.clickable {
                        openFileLocation(context, fileInfo.file)
                    },
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.file_manager_button_ok))
            }
        }
    )
}

// Новый диалог для подтверждения удаления
@Composable
fun DeleteConfirmationDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.file_manager_delete_confirmation_title)) },
        text = { Text(stringResource(R.string.file_manager_delete_confirmation_message)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.file_manager_button_yes))
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.file_manager_button_no))
            }
        }
    )
}

// Новая функция для открытия расположения файла
private fun formatDownloadTime(timestamp: Long): String {
    if (timestamp == 0L) return "N/A"
    val date = Date(timestamp)
    val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    return format.format(date)
}

private fun openFileLocation(context: Context, file: File) {
    val parentDir = file.parentFile ?: return
    val authority = "${context.packageName}.provider"
    val uri = FileProvider.getUriForFile(context, authority, parentDir)

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "vnd.android.document/directory")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val chooser = Intent.createChooser(intent, context.getString(R.string.file_manager_open_folder_with)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(chooser)
    } catch (e: ActivityNotFoundException) {
        Log.e("FileManagerScreen", "Activity not found to open folder: $uri", e)
        Toast.makeText(context, context.getString(R.string.file_manager_no_app_to_open_folder), Toast.LENGTH_SHORT).show()
    }
}
