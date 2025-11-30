package com.serhio.wearload.filemanager

import android.app.Application
import android.net.Uri
import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.serhio.wearload.FileProcessor
import com.serhio.wearload.LogViewModel
import com.serhio.wearload.FormatDetector
import com.serhio.wearload.filemanager.database.ManagedFileInfoDao
import com.serhio.wearload.filemanager.database.ManagedFileInfoEntity
import com.serhio.wearload.util.UniversalWatchFacePreviewExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.serhio.wearload.R
import java.util.zip.ZipException

enum class FileProcessResult {
    SUCCESS,
    SKIPPED,
    ERROR
}

data class ManagedFileInfo(
    val filePath: String,
    val file: File,
    val appName: String,
    val packageName: String?,
    val versionName: String?,
    val targetSdk: Int?,
    val format: String,
    val fileSize: Long,
    val downloadTimestamp: Long,
    val preview: ImageBitmap?, // Changed from Bitmap?
    val isArchive: Boolean
)

class FileManagerViewModel(
    application: Application,
    private val logViewModel: LogViewModel,
    private val managedFileInfoDao: ManagedFileInfoDao
) : AndroidViewModel(application) {

    private val _files = MutableStateFlow<List<ManagedFileInfo>>(emptyList())
    val files = _files.asStateFlow()

    private val fileScanner = FileScanner(application)
    private val fileProcessor = FileProcessor(application, logViewModel)

    private suspend fun clearCache() = withContext(Dispatchers.IO) {
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: clearCache started") // Логирование начала
        try {
            val cacheDir = getApplication<Application>().cacheDir
            val tempFiles = cacheDir.listFiles { _, name ->
                name.startsWith("extracted-") || name.startsWith("wf_temp_")
            }
            val deletedCount = tempFiles?.count { it.delete() } ?: 0
            Log.d("FileManager", "Cache cleared of $deletedCount temporary files.")
            if (deletedCount > 0) {
                logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_cache_cleared, deletedCount))
                FirebaseCrashlytics.getInstance().setCustomKey("cache_cleared_count", deletedCount) // Пользовательский ключ
            }
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Cache cleared successfully, deleted $deletedCount files") // Логирование успеха
        } catch (e: Exception) {
            Log.e("FileManager", "Failed to clear cache", e)
            logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_error_clearing_cache, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error clearing cache: ${e.message}") // Логирование ошибки
        }
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: clearCache finished") // Логирование завершения
    }

    init {
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Initialized") // Логирование инициализации
        // Start collecting database changes for UI updates immediately
        viewModelScope.launch {
            managedFileInfoDao.getAllFiles().collect { updatedEntities ->
                _files.value = updatedEntities.map { it.toManagedFileInfo() }
            }
        }
    }

    fun startScan() {
        startSmartScan()
    }

    fun forceRefresh() {
        viewModelScope.launch(Dispatchers.IO) {
            clearAllPreviews() // Сначала удаляем все файлы превью
            managedFileInfoDao.deleteAllFiles()
            startSmartScan()
        }
    }

    private suspend fun clearAllPreviews() = withContext(Dispatchers.IO) {
        val filesDir = getApplication<Application>().filesDir
        val previewFiles = filesDir.listFiles { _, name -> name.startsWith("preview_") }
        val deletedCount = previewFiles?.count { it.delete() } ?: 0
        if (deletedCount > 0) {
            //logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_previews_cleared, deletedCount))
            logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_cache_cleared, deletedCount))
            Log.d("FileManager", "Cleared $deletedCount preview files from disk.")
        }
    }

    private fun startSmartScan() {
        Log.d("FileManager", "Smart scan initiated.")
        viewModelScope.launch(Dispatchers.IO) {
            logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_scanning_filesystem))

            val scannedFiles = fileScanner.scanForInstallableFiles()
            Log.d("FileManager", "Physical files found: ${scannedFiles.size}")

            val cachedFilesMap = managedFileInfoDao.getAllFiles().first().associateBy { it.filePath }
            Log.d("FileManager", "Database entries: ${cachedFilesMap.size}")

            // 1. Handle deleted files
            val scannedFilesMap = scannedFiles.associateBy { it.absolutePath }
            val deletedPaths = cachedFilesMap.keys - scannedFilesMap.keys
            if (deletedPaths.isNotEmpty()) {
                managedFileInfoDao.deleteFilesByPath(deletedPaths.toList())
                logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_deleted_apps, deletedPaths.size))
            }

            // 2. Identify files that need processing
            val filesToProcess = scannedFiles.filter {
                val cachedEntity = cachedFilesMap[it.absolutePath]
                val previewFileExists = cachedEntity?.previewPath?.let { path -> File(path).exists() } ?: false
                cachedEntity == null || cachedEntity.fileSize != it.length() || !previewFileExists
            }

            if (filesToProcess.isEmpty()) {
                if (deletedPaths.isEmpty()) { // Only show if nothing else was logged
                    logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_app_list_actual))
                }
                return@launch
            }

            // 3. Process new and updated files
            var addedCount = 0
            var updatedCount = 0
            var errorCount = 0
            var skippedCount = 0
            val totalToProcess = filesToProcess.size
            val progressLogId = logViewModel.addLog("Starting analysis of $totalToProcess files...")

            filesToProcess.forEachIndexed { index, file ->
                val isUpdate = cachedFilesMap.containsKey(file.absolutePath)
                logViewModel.updateAndMoveLogToEnd(
                    progressLogId,
                    "${getApplication<Application>().getString(R.string.file_manager_vm_analysis_progress)} ${index + 1}/$totalToProcess: ${file.name}"
                )

                when (processAndSaveFile(file)) {
                    FileProcessResult.SUCCESS -> if (isUpdate) updatedCount++ else addedCount++
                    FileProcessResult.SKIPPED -> skippedCount++
                    FileProcessResult.ERROR -> errorCount++
                }
            }

            //logViewModel.removeLogById(progressLogId)

            // 4. Log summary
            val summaryParts = mutableListOf<String>()
            if (addedCount > 0) summaryParts.add(getApplication<Application>().getString(R.string.file_manager_vm_analysis_added, addedCount))
            if (updatedCount > 0) summaryParts.add(getApplication<Application>().getString(R.string.file_manager_vm_analysis_updated, updatedCount))
            if (errorCount > 0) summaryParts.add(getApplication<Application>().getString(R.string.file_manager_vm_analysis_errors, errorCount))
            if (skippedCount > 0) summaryParts.add(getApplication<Application>().getString(R.string.file_manager_vm_analysis_skipped, skippedCount))

            val summaryMessage = if (summaryParts.isEmpty()) {
                getApplication<Application>().getString(R.string.file_manager_vm_app_list_actual)
            } else {
                getApplication<Application>().getString(R.string.file_manager_vm_analysis_finished_prefix) + summaryParts.joinToString(", ")
            }
            logViewModel.addLog(summaryMessage)
            Log.d("FileManager", "Smart scan finished. Added: $addedCount, Updated: $updatedCount, Errors: $errorCount, Skipped: $skippedCount")
        }
    }

    private suspend fun processAndSaveFile(file: File): FileProcessResult {
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: processAndSaveFile started for ${file.name}") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("processing_file_name", file.name)
        var tempExtractedApk: File? = null
        try {
            val isArchive = file.extension.lowercase() in listOf("zip", "apks")
            FirebaseCrashlytics.getInstance().setCustomKey("processing_file_is_archive", isArchive)
            val fileToParse = if (isArchive) {
                try {
                    var extractedFile: File? = null
                    ZipInputStream(file.inputStream()).use { zipInputStream ->
                        var entry = zipInputStream.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory && entry.name.endsWith(".apk")) {
                                extractedFile = File.createTempFile("extracted-", ".apk", getApplication<Application>().cacheDir)
                                FileOutputStream(extractedFile).use { fos -> zipInputStream.copyTo(fos) }
                                tempExtractedApk = extractedFile // For the finally block
                                break // Found the first APK, stop searching
                            }
                            entry = zipInputStream.nextEntry
                        }
                    }
                    extractedFile // This will be the file or null
                } catch (e: ZipException) { // Specifically for zip format errors
                    Log.e("FileManager", "Invalid ZIP format for ${file.path}: ${e.message}")
                    logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_error_invalid_zip, file.name))
                    FirebaseCrashlytics.getInstance().recordException(e)
                    return@processAndSaveFile FileProcessResult.ERROR
                } catch (e: java.io.IOException) { // For I/O errors, including EOFException
                    Log.e("FileManager", "I/O error reading archive ${file.path}, possibly corrupt or incomplete: ${e.message}")
                    logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_error_reading_zip, file.name))
                    FirebaseCrashlytics.getInstance().recordException(e)
                    return@processAndSaveFile FileProcessResult.ERROR
                } catch (e: Exception) { // Catch any other unexpected errors
                    Log.e("FileManager", "Failed to extract APK from archive: ${file.path}", e)
                    FirebaseCrashlytics.getInstance().recordException(e)
                    return@processAndSaveFile FileProcessResult.ERROR
                }
            } else {
                file
            }

            if (fileToParse == null) {
                if (isArchive) Log.w("FileManager", "Skipping archive ${file.path}, no APK found.")
                FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Skipping file ${file.name} as no APK could be extracted or parsed") // Логирование пропуска
                return FileProcessResult.SKIPPED
            }

            val pathToParse = fileToParse.absolutePath
            val packageInfo = fileProcessor.getPackageInfoWithFallback(pathToParse)
            val format = FormatDetector.detectFormat(pathToParse)
            val uriForPreview = Uri.fromFile(fileToParse)
            var previewBitmap: Bitmap? = UniversalWatchFacePreviewExtractor.extractPreview(getApplication(), uriForPreview)
            var appLabel: String = file.name
            var versionName: String? = null

            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Package info extracted for ${file.name}") // Логирование информации о пакете
            FirebaseCrashlytics.getInstance().setCustomKey("processed_package_name", packageInfo.packageName ?: "null")
            FirebaseCrashlytics.getInstance().setCustomKey("processed_format", format.name)

            try {
                val pm = getApplication<Application>().packageManager
                val pInfo = pm.getPackageArchiveInfo(pathToParse, 0)
                versionName = pInfo?.versionName
                pInfo?.applicationInfo?.let {
                    it.sourceDir = pathToParse
                    it.publicSourceDir = pathToParse
                    appLabel = it.loadLabel(pm).toString()
                    if (previewBitmap == null) {
                        previewBitmap = it.loadIcon(pm).toBitmap()
                    }
                }
                FirebaseCrashlytics.getInstance().log("FileManagerViewModel: App label and version extracted for ${file.name}") // Логирование деталей приложения
            } catch (e: Exception) {
                Log.e("FileManager", "Error getting package details for $pathToParse", e)
                FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
                FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error getting package details for ${file.name}: ${e.message}") // Логирование ошибки
            }

            var savedPreviewPath: String? = null
            if (previewBitmap != null) {
                // Use file path hash as unique ID to avoid collisions for same package name
                val uniqueId = file.absolutePath.hashCode().toString()
                savedPreviewPath = saveBitmapToFile(previewBitmap, uniqueId)
                if (savedPreviewPath != null) {
                    FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Preview image saved to ${savedPreviewPath}")
                }
            }


            val entity = ManagedFileInfoEntity(
                filePath = file.absolutePath,
                appName = appLabel,
                packageName = packageInfo.packageName,
                versionName = versionName,
                targetSdk = packageInfo.targetSdk,
                format = format.name,
                fileSize = file.length(),
                downloadTimestamp = file.lastModified(),
                previewPath = savedPreviewPath, // Changed to previewPath
                isArchive = isArchive
            )
            managedFileInfoDao.insertFile(entity)
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: File ${file.name} processed and saved to DB") // Логирование сохранения в БД
            return FileProcessResult.SUCCESS

        } catch (e: Exception) {
            Log.e("FileManager", "Error processing file ${file.path}", e)
            logViewModel.addLog(getApplication<Application>().getString(R.string.file_processor_error_processing_file, file.name) + ": ${e.message}")
            FirebaseCrashlytics.getInstance().recordException(e)
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error processing file ${file.name}: ${e.message}")
            return FileProcessResult.ERROR
        } finally {
            tempExtractedApk?.delete()
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Temporary extracted APK deleted for ${file.name}") // Логирование удаления временного файла
        }
    }


    fun deleteFile(fileInfo: ManagedFileInfo) {
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: deleteFile started for ${fileInfo.appName}") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("deleting_file_name", fileInfo.appName)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = File(fileInfo.filePath)
                if (file.exists() && file.delete()) {
                    managedFileInfoDao.deleteFilesByPath(listOf(fileInfo.filePath))
                    logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_file_deleted, file.name))
                    FirebaseCrashlytics.getInstance().log("FileManagerViewModel: File ${file.name} deleted successfully") // Логирование успеха
                } else {
                    // Если файл не существует на диске, но есть в списке,
                    // все равно удаляем его из базы данных.
                    managedFileInfoDao.deleteFilesByPath(listOf(fileInfo.filePath))
                    logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_file_not_deleted_from_disk, file.name))
                    FirebaseCrashlytics.getInstance().log("FileManagerViewModel: File ${file.name} not found on disk, removed from DB") // Логирование не найдено
                }
            } catch (e: Exception) {
                Log.e("FileManager", "Ошибка при удалении файла: ${fileInfo.filePath}", e)
                logViewModel.addLog(getApplication<Application>().getString(R.string.file_manager_vm_error_deleting_file, fileInfo.filePath))
                FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
                FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error deleting file ${fileInfo.appName}: ${e.message}") // Логирование ошибки
            }
        }
        FirebaseCrashlytics.getInstance().log("FileManagerViewModel: deleteFile finished for ${fileInfo.appName}") // Логирование завершения
    }

    private fun saveBitmapToFile(bitmap: Bitmap, uniqueId: String): String? {
        return try {
            val previewFile = File(getApplication<Application>().filesDir, "preview_${uniqueId}.png")
            FileOutputStream(previewFile).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 80, it) // Compress to reduce size and quality
            }
            previewFile.absolutePath
        } catch (e: Exception) {
            Log.e("FileManager", "Error saving bitmap to file for ID $uniqueId", e)
            FirebaseCrashlytics.getInstance().recordException(e)
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error saving preview bitmap for ID $uniqueId: ${e.message}")
            null
        }
    }
}

fun ManagedFileInfo.toEntity(): ManagedFileInfoEntity {
    return ManagedFileInfoEntity(
        filePath = this.filePath,
        appName = this.appName,
        packageName = this.packageName,
        versionName = this.versionName,
        targetSdk = this.targetSdk,
        format = this.format,
        fileSize = this.fileSize,
        downloadTimestamp = this.downloadTimestamp,
        previewPath = null, // ManagedFileInfo does not have previewPath, so pass null
        isArchive = this.isArchive
    )
}

fun ManagedFileInfoEntity.toManagedFileInfo(): ManagedFileInfo {
    val previewImageBitmap: ImageBitmap? = this.previewPath?.let { path ->
        try {
            val bitmap = BitmapFactory.decodeFile(path)
            bitmap?.asImageBitmap()
        } catch (e: Exception) {
            Log.e("FileManager", "Error loading preview bitmap from path: $path", e)
            FirebaseCrashlytics.getInstance().recordException(e)
            FirebaseCrashlytics.getInstance().log("FileManagerViewModel: Error loading preview from path: ${e.message}")
            null
        }
    }
    return ManagedFileInfo(
        filePath = this.filePath,
        file = File(this.filePath),
        appName = this.appName,
        packageName = this.packageName,
        versionName = this.versionName,
        targetSdk = this.targetSdk,
        format = this.format,
        fileSize = this.fileSize,
        downloadTimestamp = this.downloadTimestamp,
        preview = previewImageBitmap, // Load from path
        isArchive = this.isArchive
    )
}
