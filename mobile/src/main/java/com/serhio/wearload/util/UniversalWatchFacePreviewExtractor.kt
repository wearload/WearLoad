package com.serhio.wearload.util

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import android.annotation.SuppressLint
import android.provider.OpenableColumns

object UniversalWatchFacePreviewExtractor {

    private const val TAG = "WatchFacePreviewExtractor"

    private val META_KEYS = listOf(
        "com.google.android.wearable.watchface.preview_circular",
        "com.google.android.wearable.watchface.preview",
        "com.samsung.android.wear.watchface.preview",
        "preview_circular",
        "preview_square"
    )

    private val POSSIBLE_PREVIEW_PATHS = listOf(
        "preview.png",
        "preview.webp",
        "images/preview.png",
        "images/preview_circular.png",
        "assets/preview.png",
        "res/drawable/preview.png",
        "res/drawable-nodpi/preview.png"
    )

    private enum class WatchFacePackageType { APK, APKS, ZIP, UNKNOWN }

    // --------- PUBLIC API ---------

    suspend fun extractPreview(context: Context, uri: Uri): Bitmap? {
        Log.d(TAG, "extractPreview: Попытка извлечь превью для URI: $uri")
        var tempFile: File? = null
        val bitmap: Bitmap?
        try {
            tempFile = copyToCache(context, uri)
            Log.d(TAG, "extractPreview: Файл скопирован в кэш: ${tempFile.absolutePath}, тип: ${detectType(tempFile)}")
            bitmap = when (detectType(tempFile)) {
                WatchFacePackageType.APK -> extractFromApk(context, tempFile)
                WatchFacePackageType.APKS -> extractFromApks(context, tempFile)
                WatchFacePackageType.ZIP -> extractFromZip(tempFile)
                else -> null
            }
        } catch (e: Exception) {
            Log.e(TAG, "extractPreview: Общая ошибка при извлечении превью: ${e.message}", e)
            return null // Return early on error, finally will still execute
        } finally {
            tempFile?.let {
                if (it.exists() && it.delete()) {
                    Log.d(TAG, "extractPreview: Временный файл удален: ${it.name}")
                } else {
                    // Don't log an error if it just doesn't exist, but log a warning if deletion fails
                    if(it.exists()) {
                        Log.w(TAG, "extractPreview: Не удалось удалить временный файл: ${it.name}")
                    }
                }
            }
        }
        return bitmap
    }

    // --------- DETECTION ---------

    private fun detectType(file: File): WatchFacePackageType {
        return when {
            file.extension.equals("apk", true) -> WatchFacePackageType.APK
            file.extension.equals("apks", true) -> WatchFacePackageType.APKS
            file.extension.equals("zip", true) -> WatchFacePackageType.ZIP
            else -> WatchFacePackageType.UNKNOWN
        }
    }

    // --------- APK PARSER ---------

    private fun extractFromApk(context: Context, apkFile: File): Bitmap? {
        return try {
            val pm = context.packageManager
            val info = pm.getPackageArchiveInfo(apkFile.path, PackageManager.GET_META_DATA)
            val appInfo = info?.applicationInfo ?: return null
            appInfo.sourceDir = apkFile.path
            appInfo.publicSourceDir = apkFile.path
            val metaData = appInfo.metaData ?: return null

            for (key in META_KEYS) {
                val drawableId = metaData.getInt(key)
                if (drawableId != 0) {
                    return try {
                        val resources = pm.getResourcesForApplication(appInfo)
                        BitmapFactory.decodeResource(resources, drawableId)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to decode drawable for key: $key")
                        null
                    }
                }
            }

            // Fallback: try to find preview.png inside APK archive
            extractFromZip(apkFile)

        } catch (e: Exception) {
            Log.e(TAG, "extractFromApk() failed: ${e.message}")
            null
        }
    }

    // --------- APKS PARSER ---------

    private fun extractFromApks(context: Context, apksFile: File): Bitmap? {
        return try {
            val tempDir = File(context.cacheDir, "apks_temp_${System.currentTimeMillis()}").apply { mkdirs() }

            ZipInputStream(FileInputStream(apksFile)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk", true)) {
                        val tempApk = File(tempDir, entry.name.substringAfterLast("/"))
                        FileOutputStream(tempApk).use { output ->
                            zip.copyTo(output)
                        }
                        val preview = extractFromApk(context, tempApk)
                        if (preview != null) {
                            tempDir.deleteRecursively()
                            return preview
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            tempDir.deleteRecursively()
            null
        } catch (e: Exception) {
            Log.e(TAG, "extractFromApks() failed: ${e.message}")
            null
        }
    }

    // --------- ZIP PARSER ---------

    private fun extractFromZip(zipFile: File): Bitmap? {
        return try {
            ZipInputStream(FileInputStream(zipFile)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && POSSIBLE_PREVIEW_PATHS.any { entry.name.endsWith(it, true) }) {
                        val bmp = BitmapFactory.decodeStream(zip)
                        if (bmp != null) return bmp
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "extractFromZip() failed: ${e.message}")
            null
        }
    }

    // --------- HELPERS ---------

    private fun copyToCache(context: Context, uri: Uri): File {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open input stream from URI: $uri")
        val originalFileName = getFileNameFromUri(context, uri)
        val tempFile = File(context.cacheDir, "wf_temp_${System.currentTimeMillis()}_$originalFileName")
        FileOutputStream(tempFile).use { output ->
            inputStream.copyTo(output)
        }
        inputStream.close()
        return tempFile
    }

    @SuppressLint("Range")
    private fun getFileNameFromUri(context: Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/')
            if (cut != -1) {
                result = result?.substring(cut!! + 1)
            }
        }
        return result ?: "unknown_file"
    }
}
