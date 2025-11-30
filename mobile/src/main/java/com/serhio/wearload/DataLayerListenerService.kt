package com.serhio.wearload

import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import com.serhio.wearload.R
import com.google.android.gms.wearable.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.FileOutputStream

class DataLayerListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainThreadHandler = Handler(Looper.getMainLooper())
    private val logViewModel: LogViewModel by lazy {
        (application as WearLoadApplication).logViewModel
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)
        val events = dataEvents.map { it.freeze() }
        dataEvents.release()

        events.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == WearPaths.EXPORTED_APK_PATH) {
                scope.launch {
                    saveApkFromAsset(event.dataItem)
                }
            }
        }
    }

    private suspend fun saveApkFromAsset(dataItem: DataItem) {
        val dataMap = DataMapItem.fromDataItem(dataItem).dataMap
        val asset = dataMap.getAsset("apk_file")
        val packageName = dataMap.getString("package_name")
        val appLabel = dataMap.getString("app_label")

        if (asset == null || packageName == null) {
            val errorMessage = getString(R.string.apk_receive_error_missing_data)
            logViewModel.addLog(getString(R.string.error_prefix) + errorMessage)
            mainThreadHandler.post {
                Toast.makeText(applicationContext, errorMessage, Toast.LENGTH_LONG).show()
            }
            return
        }

        // Use the app label for the filename, falling back to package name.
        // Sanitize the name to make it a valid filename.
        val baseFilename = if (appLabel.isNullOrEmpty()) packageName else appLabel
        val sanitizedFilename = baseFilename.replace(Regex("[^a-zA-Z0-9.-]"), "_")

        try {
            val inputStream = Wearable.getDataClient(this).getFdForAsset(asset).await().inputStream
            val resolver = applicationContext.contentResolver

            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$sanitizedFilename.zip") // Use .zip extension
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + File.separator + "WearLoad")
                }
            }

            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)

            if (uri == null) {
                val errorMessage = getString(R.string.mediastore_create_error)
                logViewModel.addLog(getString(R.string.error_prefix) + errorMessage)
                throw Exception(errorMessage)
            }

            resolver.openOutputStream(uri).use { outputStream ->
                if (outputStream == null) {
                    val errorMessage = getString(R.string.output_stream_error)
                    logViewModel.addLog(getString(R.string.error_prefix) + errorMessage)
                    throw Exception(errorMessage)
                }
                inputStream.use { input ->
                    input.copyTo(outputStream)
                }
            }

            val successMessage = getString(R.string.apk_receive_success, sanitizedFilename)
            logViewModel.addLog(getString(R.string.success_prefix) + successMessage)
            mainThreadHandler.post {
                Toast.makeText(applicationContext, successMessage, Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            val errorMessage = getString(R.string.apk_receive_error_saving, e.message)
            logViewModel.addLog(getString(R.string.error_prefix) + errorMessage + getString(R.string.error_details_prefix) + e.message + getString(R.string.error_details_suffix))
            mainThreadHandler.post {
                Toast.makeText(applicationContext, errorMessage, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
