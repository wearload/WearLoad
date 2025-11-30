package com.serhio.wearload

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import com.serhio.wearload.util.UniversalWatchFacePreviewExtractor

data class PackageInfoData(
    val packageName: String?,
    val targetSdk: Int?,
    val minSdk: Int?,
    val isFallback: Boolean
)

class FileProcessor(
    private val context: Context,
    private val logViewModel: LogViewModel
) {
    init {
        FirebaseCrashlytics.getInstance().log("FileProcessor: Initialized") // Логирование инициализации
    }
    private val contentResolver = context.contentResolver
    private val packageManager: PackageManager = context.packageManager
    private val cacheDir = context.cacheDir

    private val TAG = "FileProcessor"

    fun getPackageInfoWithFallback(path: String): PackageInfoData {
        FirebaseCrashlytics.getInstance().log("FileProcessor: getPackageInfoWithFallback for path: $path") // Логирование начала
        try {
            val packageInfo = packageManager.getPackageArchiveInfo(path, 0)
            Log.d(TAG, "Стандартный метод: Pkg='${packageInfo?.packageName}', SDK='${packageInfo?.applicationInfo?.targetSdkVersion}'")

            packageInfo?.packageName?.let { packageName ->
                FirebaseCrashlytics.getInstance().log("FileProcessor: Standard parser successful for $packageName") // Логирование успеха
                FirebaseCrashlytics.getInstance().setCustomKey("file_processor_package_name", packageName)
                FirebaseCrashlytics.getInstance().setCustomKey("file_processor_target_sdk", packageInfo.applicationInfo?.targetSdkVersion ?: 0)
                return PackageInfoData(
                    packageName = packageName,
                    targetSdk = packageInfo.applicationInfo?.targetSdkVersion ?: 0,
                    minSdk = packageInfo.applicationInfo?.minSdkVersion,
                    isFallback = false
                )
            }

            Log.d(TAG, "Стандартный метод не сработал. Запуск резервного парсера...")
            FirebaseCrashlytics.getInstance().log("FileProcessor: Standard parser failed, using fallback parser") // Логирование резервного парсера
            val apkInfo = com.serhio.wearload.parser.ApkParser.parse(path)
            Log.d(TAG, "Резервный метод: Pkg='${apkInfo?.packageName}', SDK='${apkInfo?.targetSdk}'")

            FirebaseCrashlytics.getInstance().log("FileProcessor: Fallback parser result: ${apkInfo?.packageName}") // Логирование результата резервного парсера
            FirebaseCrashlytics.getInstance().setCustomKey("file_processor_fallback_package_name", apkInfo?.packageName ?: "null")
            FirebaseCrashlytics.getInstance().setCustomKey("file_processor_fallback_target_sdk", apkInfo?.targetSdk ?: 0)

            return PackageInfoData(
                packageName = apkInfo?.packageName,
                targetSdk = apkInfo?.targetSdk,
                minSdk = null, // The fallback parser doesn't provide this yet
                isFallback = true
            )
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.file_processor_error_parsing_apk, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileProcessor: Error in getPackageInfoWithFallback: ${e.message}") // Логирование ошибки
            return PackageInfoData(null, null, null, true) // Возвращаем резервный вариант с ошибкой
        }
    }

    private data class ParsedApkData(
        val packageInfoData: PackageInfoData,
        val preview: ImageBitmap?
    )

    suspend fun handleFileSelection(
        uris: List<Uri>,
        onSingleFile: (ApkDetails) -> Unit,
        onApkArchive: (List<ExtractedApkInfo>) -> Unit,
        onMultipleFiles: (ApkDetails) -> Unit
    ) {
        FirebaseCrashlytics.getInstance().log("FileProcessor: handleFileSelection called with ${uris.size} URIs") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("file_selection_uri_count", uris.size)
        try {
            Log.d(TAG, "handleFileSelection: ${uris.size} URI(s) выбрано.")
            if (uris.size == 1) {
                val uri = uris.first()
                val fileName = getFileName(uri)
                Log.d(TAG, "handleFileSelection: Выбран один файл: $fileName")
                FirebaseCrashlytics.getInstance().setCustomKey("file_selection_single_file_name", fileName)
                if (fileName.endsWith(".apks", ignoreCase = true) || fileName.endsWith(".zip", ignoreCase = true)) {
                    FirebaseCrashlytics.getInstance().log("FileProcessor: Single file is an archive, extracting APKs") // Логирование архива
                    extractApks(uri, onApkArchive)
                } else {
                    FirebaseCrashlytics.getInstance().log("FileProcessor: Single file is an APK, processing directly") // Логирование одиночного APK
                    val tempFilePath = getFilePathFromUri(uri)
                    Log.d(TAG, "handleFileSelection: tempFilePath для одиночного APK: $tempFilePath")
                    if (tempFilePath != null) {
                        val parsedData = parseApk(tempFilePath, uri)

                        if (parsedData.packageInfoData.packageName == null) {
                            logViewModel.addLog(context.getString(R.string.file_processor_cant_get_package_name))
                            FirebaseCrashlytics.getInstance().log("FileProcessor: Could not get package name for single APK") // Логирование ошибки
                            return
                        }

                        onSingleFile(
                            ApkDetails(
                                uris = uris,
                                name = fileName,
                                format = FormatDetector.detectFormat(tempFilePath),
                                targetSdk = parsedData.packageInfoData.targetSdk ?: 0,
                                packageName = parsedData.packageInfoData.packageName, // Добавлено
                                preview = parsedData.preview,
                                minSdk = parsedData.packageInfoData.minSdk,
                                targetSdkFromManifest = parsedData.packageInfoData.targetSdk,
                                isFallback = parsedData.packageInfoData.isFallback
                            )
                        )
                        FirebaseCrashlytics.getInstance().log("FileProcessor: Single APK processed successfully") // Логирование успеха
                    } else {
                        logViewModel.addLog(context.getString(R.string.file_processor_cant_check_file))
                        Log.e(TAG, "handleFileSelection: tempFilePath равен null для одиночного APK.")
                        FirebaseCrashlytics.getInstance().log("FileProcessor: Failed to get temp file path for single APK") // Логирование ошибки
                    }
                }
            } else {
                Log.d(TAG, "handleFileSelection: Выбрано несколько файлов.")
                FirebaseCrashlytics.getInstance().log("FileProcessor: Multiple files selected") // Логирование нескольких файлов
                onMultipleFiles(ApkDetails(uris, "${uris.size} files", WatchFaceFormat.UNKNOWN, 0, packageName = null))
            }
        } catch (e: Exception) {
            Log.e(TAG, "handleFileSelection: Общая ошибка: ${e.message}", e)
            logViewModel.addLog(context.getString(R.string.file_processor_error_processing_file, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileProcessor: Error in handleFileSelection: ${e.message}") // Логирование ошибки
        }
        FirebaseCrashlytics.getInstance().log("FileProcessor: handleFileSelection finished") // Логирование завершения
    }

    private suspend fun extractApks(uri: Uri, onApkArchive: (List<ExtractedApkInfo>) -> Unit) {
        FirebaseCrashlytics.getInstance().log("FileProcessor: extractApks started for URI: $uri") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("extract_apks_uri", uri.toString())
        logViewModel.addLog(context.getString(R.string.file_processor_unpacking_archive))
        try {
            withContext(Dispatchers.IO) {
                val tempApks = mutableListOf<ExtractedApkInfo>()
                val extractedApksDir = File(cacheDir, "extracted_apks")
                if (extractedApksDir.exists()) extractedApksDir.deleteRecursively()
                extractedApksDir.mkdirs()
                FirebaseCrashlytics.getInstance().log("FileProcessor: Created extracted APKs directory: ${extractedApksDir.absolutePath}") // Логирование директории

                contentResolver.openInputStream(uri)?.use { inputStream ->
                    ZipInputStream(inputStream).use { zipInput ->
                        var entry = zipInput.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory && entry.name.endsWith(".apk")) {
                                FirebaseCrashlytics.getInstance().log("FileProcessor: Found APK in archive: ${entry.name}") // Логирование найденного APK
                                val apkFile = File(extractedApksDir, entry.name.substringAfterLast("/"))
                                FileOutputStream(apkFile).use { fos -> zipInput.copyTo(fos) }

                                val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apkFile)
                                val icon = getApkIcon(apkFile.absolutePath)
                                val format = FormatDetector.detectFormat(apkFile.absolutePath)

                                tempApks.add(ExtractedApkInfo(apkFile.name, apkUri, icon, format))
                            }
                            zipInput.closeEntry()
                            entry = zipInput.nextEntry
                        }
                    }
                }

                if (tempApks.isNotEmpty()) {
                    logViewModel.addLog(context.getString(R.string.file_processor_found_apks, tempApks.size))
                    FirebaseCrashlytics.getInstance().log("FileProcessor: Extracted ${tempApks.size} APKs from archive") // Логирование количества
                    onApkArchive(tempApks)
                } else {
                    logViewModel.addLog(context.getString(R.string.file_processor_no_apks_in_archive))
                    FirebaseCrashlytics.getInstance().log("FileProcessor: No APKs found in archive") // Логирование отсутствия APK
                }
            }
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.file_processor_error_unpacking, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileProcessor: Error extracting APKs: ${e.message}") // Логирование ошибки
        }
        FirebaseCrashlytics.getInstance().log("FileProcessor: extractApks finished") // Логирование завершения
    }

    private fun getApkIcon(path: String): ImageBitmap? {
        return try {
            val pi = packageManager.getPackageArchiveInfo(path, 0)
            pi?.applicationInfo?.sourceDir = path
            pi?.applicationInfo?.publicSourceDir = path
            pi?.applicationInfo?.loadIcon(packageManager)?.let { drawableToBitmap(it).asImageBitmap() }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun parseApk(path: String, uri: Uri): ParsedApkData {
        FirebaseCrashlytics.getInstance().log("FileProcessor: parseApk started for path: $path") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("parse_apk_path", path)
        val packageInfoData = getPackageInfoWithFallback(path)
        var preview: ImageBitmap? = null

        try {
            Log.d(TAG, "parseApk: Вызов UniversalWatchFacePreviewExtractor.extractPreview для URI: $uri")
            FirebaseCrashlytics.getInstance().log("FileProcessor: Extracting preview for URI: $uri") // Логирование извлечения превью
            // Используем UniversalWatchFacePreviewExtractor для получения превью
            val extractedPreviewBitmap = UniversalWatchFacePreviewExtractor.extractPreview(context, uri)
            preview = extractedPreviewBitmap?.asImageBitmap()
            FirebaseCrashlytics.getInstance().log("FileProcessor: Preview extraction finished") // Логирование завершения извлечения превью
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.file_processor_error_parsing_apk, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileProcessor: Error extracting preview: ${e.message}") // Логирование ошибки
        }
        FirebaseCrashlytics.getInstance().log("FileProcessor: parseApk finished") // Логирование завершения
        return ParsedApkData(packageInfoData, preview)
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        return drawable.toBitmap()
    }

    @SuppressLint("Range")
    fun getFileName(uri: Uri): String {
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) return cursor.getString(nameIndex)
                }
            }
        }
        return uri.lastPathSegment ?: "unknown.apk"
    }

    @SuppressLint("Recycle")
    fun getFilePathFromUri(uri: Uri): String? {
        FirebaseCrashlytics.getInstance().log("FileProcessor: getFilePathFromUri started for URI: $uri") // Логирование начала
        FirebaseCrashlytics.getInstance().setCustomKey("get_file_path_uri", uri.toString())
        return try {
            val tempFile = File(cacheDir, "${System.currentTimeMillis()}_${getFileName(uri)}")
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            FirebaseCrashlytics.getInstance().log("FileProcessor: File copied to temp path: ${tempFile.absolutePath}") // Логирование успеха
            tempFile.absolutePath
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.file_processor_error_getting_file_path, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("FileProcessor: Error getting file path from URI: ${e.message}") // Логирование ошибки
            null
        }
    }
}