package com.serhio.wearload.filemanager

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class ApkParser(private val context: Context) {

    fun getInfo(file: File): FileInfo? {
        return when (file.extension.lowercase()) {
            "apk" -> parseSingleApk(file)
            "apks", "zip" -> parseArchive(file)
            else -> null
        }
    }

    private fun parseSingleApk(file: File): FileInfo? {
        return try {
            val packageManager = context.packageManager
            val packageInfo = packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return null

            packageInfo.applicationInfo?.let {
                it.sourceDir = file.absolutePath
                it.publicSourceDir = file.absolutePath
                val appName = packageManager.getApplicationLabel(it).toString()
                val icon = packageManager.getApplicationIcon(it)
                FileInfo(
                    filePath = file.absolutePath,
                    icon = icon,
                    appName = appName,
                    packageName = it.packageName,
                    versionName = packageInfo.versionName,
                    fileSize = file.length()
                )
            }
        } catch (e: Exception) {
            Log.e("ApkParser", "Failed to parse single APK: ${file.path}", e)
            null
        }
    }

    private fun parseArchive(archiveFile: File): FileInfo? {
        var tempApk: File? = null
        try {
            ZipInputStream(archiveFile.inputStream()).use { zipInputStream ->
                var entry = zipInputStream.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk")) {
                        // Extract the APK to a temporary file
                        tempApk = File.createTempFile("extracted-", ".apk", context.cacheDir)
                        FileOutputStream(tempApk).use { fileOutputStream ->
                            zipInputStream.copyTo(fileOutputStream)
                        }
                        // Use the first APK found in the archive.
                        break
                    }
                    entry = zipInputStream.nextEntry
                }
            }

            if (tempApk != null) {
                // Parse the extracted APK
                val apkInfo = parseSingleApk(tempApk!!)
                // Return info, but ensure the file path and size are for the original archive
                return apkInfo?.copy(
                    filePath = archiveFile.absolutePath,
                    fileSize = archiveFile.length()
                )
            } else {
                Log.w("ApkParser", "No .apk file found inside archive: ${archiveFile.path}")
                return null
            }

        } catch (e: Exception) {
            Log.e("ApkParser", "Failed to parse archive: ${archiveFile.path}", e)
            return null
        } finally {
            // Clean up the temp file
            tempApk?.delete()
        }
    }
}
