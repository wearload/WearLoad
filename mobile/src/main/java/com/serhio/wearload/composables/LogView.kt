package com.serhio.wearload.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serhio.wearload.LogViewModel
import com.serhio.wearload.R

@Composable
fun LogView(logViewModel: LogViewModel) {
    val logs by logViewModel.logs.collectAsState()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty() && isExpanded) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp) // Min height for the collapsed view
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.medium
            )
            .animateContentSize() // Animate size changes
    ) {
        // Log Content Area
        Column(modifier = Modifier.padding(end = 48.dp)) { // Padding to avoid drawing under icons
            // Expanded View
            AnimatedVisibility(visible = isExpanded) {
                LazyColumn(state = listState, modifier = Modifier.height(200.dp).padding(8.dp)) {
                    items(logs, key = { it.id }) { logEntry ->
                        val backgroundColor = if (logEntry.isWatchMessage) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f)
                        } else {
                            Color.Transparent
                        }
                        Text(
                            text = "${logEntry.timestamp}: ${logEntry.message}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(backgroundColor)
                                .padding(vertical = 2.dp, horizontal = 4.dp)
                        )
                    }
                }
            }

            // Collapsed View
            AnimatedVisibility(visible = !isExpanded) {
                Text(
                    text = logs.lastOrNull()?.let { "${it.timestamp}: ${it.message}" } ?: stringResource(R.string.log_is_empty),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                )
            }
        }

        // Vertical Icon Controls
        Column(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Collapse/Expand Button
            IconButton(onClick = { isExpanded = !isExpanded }) {
                Icon(
                    if (isExpanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand"
                )
            }

            // Other buttons visible only when expanded
            AnimatedVisibility(visible = isExpanded) {
                Column {
                    // Copy Button
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText(
                            context.getString(R.string.wear_installer_logs),
                            logs.joinToString("\n") { "${it.timestamp}: ${it.message}" }
                        )
                        clipboard.setPrimaryClip(clip)
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.copy_button_content_description))
                    }

                    // Clear Button
                    IconButton(onClick = { logViewModel.clearLogs() }) {
                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.clear_button_content_description))
                    }
                }
            }
        }
    }
}
