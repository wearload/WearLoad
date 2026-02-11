package com.serhio.wearload

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.serhio.wearload.composables.AdbScreen
import com.serhio.wearload.composables.MainScreen
import com.serhio.wearload.composables.SettingsScreen
import com.serhio.wearload.composables.WearLoadTheme
import com.serhio.wearload.filemanager.FileManagerViewModel
import com.serhio.wearload.filemanager.database.FileManagerDatabase
import com.serhio.wearload.filemanager.database.ManagedFileInfoDao
import com.serhio.wearload.util.FontSizeManager
import com.serhio.wearload.util.SettingsManager
import com.serhio.wearload.util.UniversalWatchFacePreviewExtractor
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(repository: AppRepository) : ViewModel() {
    val appList: StateFlow<List<AppInfoEntity>> = repository.allApps
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
}

class MainViewModelFactory(private val repository: AppRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

class FileManagerViewModelFactory(
    private val application: Application,
    private val logViewModel: LogViewModel,
    private val managedFileInfoDao: ManagedFileInfoDao
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FileManagerViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return FileManagerViewModel(application, logViewModel, managedFileInfoDao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

@SuppressLint("VisibleForTests")
class MainActivity : ComponentActivity() {

    private val logViewModel: LogViewModel by lazy {
        (application as WearLoadApplication).logViewModel
    }
    private val fileManagerViewModel: FileManagerViewModel by viewModels {
        val fileManagerDb = FileManagerDatabase.getDatabase(application)
        FileManagerViewModelFactory(application, logViewModel, fileManagerDb.managedFileInfoDao())
    }
    private val adbViewModel: AdbViewModel by viewModels {
        AdbViewModelFactory(application)
    }
    private lateinit var mainViewModel: MainViewModel
    private lateinit var wearableConnector: WearableConnector
    private lateinit var fileProcessor: FileProcessor
    private lateinit var repository: AppRepository

    private val showApkSelectionDialog = mutableStateOf(false)
    private val extractedApks = mutableStateOf<List<ExtractedApkInfo>>(emptyList())
    private var apkDetailsToShow by mutableStateOf<ApkDetails?>(null)

    private val TAG = "MainActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseCrashlytics.getInstance().log("MainActivity: onCreate started") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("saved_instance_state_present", savedInstanceState != null) // Пользовательский ключ

        Log.d(TAG, "onCreate: savedInstanceState is $savedInstanceState")

        FontSizeManager.init(applicationContext)
        SettingsManager.init(applicationContext)
        FirebaseCrashlytics.getInstance().log("MainActivity: FontSizeManager initialized") // Логирование события

        val db = AppDatabase.getDatabase(this)
        repository = AppRepository(db.appInfoDao(), applicationContext)
        mainViewModel = ViewModelProvider(this, MainViewModelFactory(repository))[MainViewModel::class.java]
        wearableConnector = WearableConnector(this, logViewModel, repository, lifecycleScope)
        fileProcessor = FileProcessor(this, logViewModel)
        FirebaseCrashlytics.getInstance().log("MainActivity: ViewModels and connectors initialized") // Логирование события

        /* //Запускало сканер при старте
        if (savedInstanceState == null) {
            Log.d(TAG, "requestAppList() called from onCreate. Activity instance: $this")
            lifecycleScope.launch { wearableConnector.requestAppList() }
            FirebaseCrashlytics.getInstance().log("MainActivity: requestAppList launched") // Логирование события
        }
         */

        // Request MANAGE_EXTERNAL_STORAGE if not granted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val isExternalStorageManaged = Environment.isExternalStorageManager()
            FirebaseCrashlytics.getInstance().setCustomKey("is_external_storage_managed", isExternalStorageManaged) // Пользовательский ключ
            if (!isExternalStorageManaged) {
                logViewModel.addLog(getString(R.string.main_activity_requesting_manage_external_storage))
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                val uri = Uri.fromParts("package", packageName, null)
                intent.data = uri
                try {
                    startActivity(intent)
                    FirebaseCrashlytics.getInstance().log("MainActivity: MANAGE_EXTERNAL_STORAGE permission requested") // Логирование события
                } catch (e: android.content.ActivityNotFoundException) {
                    FirebaseCrashlytics.getInstance().recordException(e)
                    logViewModel.addLog("Ошибка: Не удалось открыть экран управления файлами.")
                    Toast.makeText(this, "Не удалось открыть экран управления файлами. Пожалуйста, предоставьте разрешение вручную.", Toast.LENGTH_LONG).show()
                    // Fallback to the general app settings screen
                    val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    fallbackIntent.data = uri
                    try {
                        startActivity(fallbackIntent)
                    } catch (e2: android.content.ActivityNotFoundException) {
                        FirebaseCrashlytics.getInstance().recordException(e2)
                        logViewModel.addLog("Ошибка: Не удалось открыть даже экран настроек приложения.")
                        Toast.makeText(this, "Не удалось открыть настройки приложения.", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                FirebaseCrashlytics.getInstance().log("MainActivity: MANAGE_EXTERNAL_STORAGE permission already granted") // Логирование события
            }
        }
        
        FirebaseCrashlytics.getInstance().log("MainActivity: onCreate finished") // Логирование окончания

        handleIncomingIntent(intent)

        setContent {
            val appList by mainViewModel.appList.collectAsStateWithLifecycle()
            val transferInProgress by wearableConnector.transferInProgress.collectAsStateWithLifecycle()
            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            var currentScreen by remember { mutableStateOf("main") }

            WearLoadTheme {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(modifier = Modifier.fillMaxWidth(0.8f)) {
                            SettingsScreen(
                                onBack = {
                                    scope.launch {
                                        drawerState.close()
                                    }
                                },
                                onNavigateToAdb = {
                                    currentScreen = "adb"
                                    scope.launch {
                                        drawerState.close()
                                    }
                                },
                                wearableConnector = wearableConnector,
                                appRepository = repository
                            )
                        }
                    }
                ) {
                    when (currentScreen) {
                        "main" -> MainScreen(
                            logViewModel = logViewModel,
                            fileManagerViewModel = fileManagerViewModel,
                            appList = appList,
                            transferInProgress = transferInProgress,
                            wearableConnector = wearableConnector,
                            onShowSettings = {
                                scope.launch {
                                    drawerState.open()
                                }
                            },
                            onSendFiles = { uris ->
                                Log.d(TAG, "onSendFiles вызван с ${uris.size} URI(s).")
                                lifecycleScope.launch {
                                    Log.d(TAG, "Запуск fileProcessor.handleFileSelection...")
                                    fileProcessor.handleFileSelection(
                                        uris = uris,
                                        onSingleFile = { apkDetails -> apkDetailsToShow = apkDetails },
                                        onApkArchive = { apks ->
                                            extractedApks.value = apks
                                            showApkSelectionDialog.value = true
                                        },
                                        onMultipleFiles = { apkDetails -> apkDetailsToShow = apkDetails }
                                    )
                                }
                            },
                            onRefreshApps = {
                                Log.d(TAG, "Full synchronization requested via onRefreshApps")
                                lifecycleScope.launch {
                                    // 1. Очищаем локальную базу приложений с часов
                                    wearableConnector.clearLocalRegistry()
                                    // 2. Очищаем локальную базу файлового менеджера и запускаем полное сканирование
                                    fileManagerViewModel.forceRefresh()
                                    // 3. Запрашиваем новый список приложений с часов
                                    wearableConnector.requestAppList()
                                }
                            },
                            onDeleteApp = { pkg -> lifecycleScope.launch { wearableConnector.deleteAppOnWear(pkg) } },
                            onDownloadApp = { pkg -> lifecycleScope.launch { wearableConnector.requestApk(pkg) } },
                            showApkSelectionDialog = showApkSelectionDialog.value,
                            extractedApks = extractedApks.value,
                            onDismissDialog = { showApkSelectionDialog.value = false },
                            onApksSelected = { apkInfos ->
                                Log.d(TAG, "onApksSelected вызван с ${apkInfos.size} APK.")
                                showApkSelectionDialog.value = false
                                val sortedApks = apkInfos.sortedBy { if (it.name == "base.apk") 0 else 1 }
                                val primaryApk = sortedApks.firstOrNull()
                                if (primaryApk == null) {
                                    logViewModel.addLog(getString(R.string.main_activity_no_apk_selected_in_archive))
                                    Log.d(TAG, "primaryApk равен null.")
                                    return@MainScreen
                                }

                                val tempFilePath = fileProcessor.getFilePathFromUri(primaryApk.uri)
                                Log.d(TAG, "tempFilePath: $tempFilePath")
                                if (tempFilePath != null) {
                                    val packageInfoData = fileProcessor.getPackageInfoWithFallback(tempFilePath)

                                    if (packageInfoData.packageName == null) {
                                        logViewModel.addLog(getString(R.string.main_activity_cant_get_package_name))
                                        Toast.makeText(applicationContext, getString(R.string.main_activity_cant_get_package_name), Toast.LENGTH_LONG).show()
                                        return@MainScreen
                                    }

                                    val containsWsl = sortedApks.any { it.format == WatchFaceFormat.WSL }
                                    val overallFormat = if (containsWsl) WatchFaceFormat.WSL else primaryApk.format

                                    lifecycleScope.launch { // Launch a coroutine for suspend function call
                                        val previewBitmap = UniversalWatchFacePreviewExtractor.extractPreview(applicationContext, primaryApk.uri)

                                        apkDetailsToShow = ApkDetails(
                                            uris = sortedApks.map { it.uri },
                                            name = if (sortedApks.size > 1) "Split APK (${sortedApks.size})" else primaryApk.name,
                                            format = overallFormat,
                                            targetSdk = packageInfoData.targetSdk ?: 0,
                                            packageName = packageInfoData.packageName, // Добавлено
                                            preview = previewBitmap?.asImageBitmap(),
                                            minSdk = packageInfoData.minSdk,
                                            isFallback = packageInfoData.isFallback
                                        )
                                    }
                                } else {
                                    logViewModel.addLog(getString(R.string.main_activity_cant_check_files_from_archive))
                                    Toast.makeText(applicationContext, getString(R.string.main_activity_cant_check_files_from_archive), Toast.LENGTH_LONG).show()
                                }
                            },
                            apkDetails = apkDetailsToShow,
                            onDismissInfoDialog = { apkDetailsToShow = null },
                            onConfirmInfoSend = {
                                apkDetailsToShow?.let { details ->
                                    details.uris.firstOrNull()?.let { uri ->
                                        val tempFilePath = fileProcessor.getFilePathFromUri(uri)
                                        if (tempFilePath != null) {
                                            details.packageName?.let { pkgName ->
                                                lifecycleScope.launch {
                                                    wearableConnector.sendMultipleFilesToWear(details.uris, fileProcessor, pkgName)
                                                }
                                            } ?: run { // This is the 'else' for the let block
                                                logViewModel.addLog(getString(R.string.main_activity_error_cant_get_package_name_for_sending))
                                                Toast.makeText(applicationContext, getString(R.string.main_activity_error_cant_get_package_name_for_sending), Toast.LENGTH_LONG).show()
                                            }
                                        } else {
                                            logViewModel.addLog(getString(R.string.main_activity_error_cant_get_path_to_file_for_sending))
                                            Toast.makeText(applicationContext, getString(R.string.main_activity_error_cant_get_path_to_file_for_sending), Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                                apkDetailsToShow = null
                            }
                        )
                        "adb" -> AdbScreen(adbViewModel) { currentScreen = "main" }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent) {
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }?.let { listOf(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        } ?: return

        Log.d(TAG, "handleIncomingIntent: received ${uris.size} URI(s) via ${intent.action}")
        lifecycleScope.launch {
            fileProcessor.handleFileSelection(
                uris = uris,
                onSingleFile = { apkDetails -> apkDetailsToShow = apkDetails },
                onApkArchive = { apks ->
                    extractedApks.value = apks
                    showApkSelectionDialog.value = true
                },
                onMultipleFiles = { apkDetails -> apkDetailsToShow = apkDetails }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume called")
        wearableConnector.registerListeners()
        // Проверяем разрешение и запускаем сканирование
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                // Если разрешение есть, запускаем сканирование
                // fileManagerViewModel.startScan() // Удалено: сканирование теперь инициируется пользователем
                }
            } else {
            // Для старых версий Android, где это разрешение не требуется,
            // просто запускаем сканирование.
            // fileManagerViewModel.startScan() // Удалено: сканирование теперь инициируется пользователем
            }
    }

    override fun onPause() {
        super.onPause()
        wearableConnector.unregisterListeners()
    }
}