package com.serhio.wearload.composables

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serhio.wearload.*
import com.serhio.wearload.R
import com.serhio.wearload.filemanager.FileManagerScreen
import com.serhio.wearload.filemanager.FileManagerViewModel
import com.serhio.wearload.util.SettingsManager

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    logViewModel: LogViewModel,
    fileManagerViewModel: FileManagerViewModel,
    appList: List<AppInfoEntity>,
    transferInProgress: Boolean,
    wearableConnector: WearableConnector,
    onShowSettings: () -> Unit,
    onSendFiles: (List<Uri>) -> Unit,
    onRefreshApps: () -> Unit,
    onDeleteApp: (String) -> Unit,
    onDownloadApp: (String) -> Unit,
    showApkSelectionDialog: Boolean,
    extractedApks: List<ExtractedApkInfo>,
    onDismissDialog: () -> Unit,
    onApksSelected: (List<ExtractedApkInfo>) -> Unit,
    apkDetails: ApkDetails?,
    onDismissInfoDialog: () -> Unit,
    onConfirmInfoSend: () -> Unit
) {
    val pickFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { onSendFiles(listOf(it)) }
    }

    val lazyListState = rememberLazyListState()

    LaunchedEffect(appList) {
        if (appList.isNotEmpty()) {
            lazyListState.animateScrollToItem(0)
        }
    }

    if (showApkSelectionDialog) {
        ApkSelectionDialog(extractedApks, onDismissDialog, onApksSelected)
    }

    apkDetails?.let {
        InstallConfirmationDialog(
            details = it,
            onDismiss = onDismissInfoDialog,
            onConfirm = onConfirmInfoSend
        )
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }

    // Trigger scan when a tab is selected
    LaunchedEffect(selectedTabIndex, wearableConnector, fileManagerViewModel) {
        when (selectedTabIndex) {
            0 -> wearableConnector.requestAppList()
            1 -> fileManagerViewModel.startScan()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { pickFileLauncher.launch("*/*") }, enabled = !transferInProgress) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = stringResource(R.string.select_file_button))
                    }
                    IconButton(onClick = onRefreshApps, enabled = !transferInProgress) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.refresh_list_button))
                    }
                    IconButton(onClick = onShowSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    icon = { Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.installed_tab)) },
                    label = { Text(stringResource(R.string.installed_tab)) }
                )
                NavigationBarItem(
                    selected = selectedTabIndex == 1,
                    onClick = { selectedTabIndex = 1 },
                    icon = { Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.files_tab)) },
                    label = { Text(stringResource(R.string.files_tab)) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val logsVisible by SettingsManager.logVisible.collectAsState()
            if (logsVisible) {
                LogView(logViewModel = logViewModel)
            }

            if (transferInProgress) {
                Spacer(modifier = Modifier.height(16.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when (selectedTabIndex) {
                0 -> {
                    if (appList.isEmpty()) {
                        Text(stringResource(R.string.app_list_empty))
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize(), state = lazyListState) {
                            items(
                                items = appList,
                                key = { app -> app.packageName }
                            ) { app ->
                                Column(modifier = Modifier.animateItem()) {
                                    AppListItem(
                                        app = app,
                                        onDelete = { onDeleteApp(app.packageName) },
                                        onDownload = { onDownloadApp(app.packageName) },
                                        fileManagerViewModel = fileManagerViewModel
                                    )
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
                1 -> {
                    FileManagerScreen(
                        fileManagerViewModel = fileManagerViewModel,
                        onFileSelected = { uri -> onSendFiles(listOf(uri)) },
                        appList = appList
                    )
                }
            }
        }
    }
}