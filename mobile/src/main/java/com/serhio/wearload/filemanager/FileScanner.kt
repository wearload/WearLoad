package com.serhio.wearload.filemanager

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.google.firebase.crashlytics.FirebaseCrashlytics

class FileScanner(private val context: Context) {

    suspend fun scanForInstallableFiles(): List<File> = withContext(Dispatchers.IO) {
        FirebaseCrashlytics.getInstance().log("FileScanner: scanForInstallableFiles started") // Логирование начала
        Log.d("FileScanner", "Scanning Download folder.")
        val files = mutableListOf<File>()
        // Scanning the Download directory.
        val root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        FirebaseCrashlytics.getInstance().setCustomKey("file_scanner_root_directory", root.absolutePath) // Пользовательский ключ для корня
        Log.d("FileScanner", "FileScanner: Starting scan from root: ${root.absolutePath}") // Логирование корневого каталога
        scanDirectory(root, files)
        Log.d("FileScanner", "Scanning finished. Found ${files.size} installable files.")
        FirebaseCrashlytics.getInstance().setCustomKey("file_scanner_found_files_count", files.size) // Пользовательский ключ для счетчика
        FirebaseCrashlytics.getInstance().log("FileScanner: scanForInstallableFiles finished, found ${files.size} files") // Логирование завершения
        return@withContext files
    }

    private fun scanDirectory(directory: File, foundFiles: MutableList<File>) {
        FirebaseCrashlytics.getInstance().log("FileScanner: Scanning directory: ${directory.absolutePath}") // Логирование каждого сканируемого каталога
        // Skip hidden directories and Android system directories for efficiency
        if (directory.isHidden || directory.name.startsWith(".") || directory.name == "Android") {
            Log.d("FileScanner", "FileScanner: Skipping directory: ${directory.absolutePath}") // Логирование пропущенного каталога
            return
        }

        directory.listFiles()?.forEach { file ->
            if (file.isDirectory) {
                scanDirectory(file, foundFiles)
            } else if (file.isFile) {
                val extension = file.extension.lowercase()
                if (extension == "apk" || extension == "apks" || extension == "zip") {
                    Log.d("FileScanner", "Found installable file: ${file.absolutePath}") // Логирование полного пути
                    FirebaseCrashlytics.getInstance().log("FileScanner: Found installable file: ${file.absolutePath}") // Логирование в Crashlytics
                    foundFiles.add(file)
                }
            }
        }
    }
}
