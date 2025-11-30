package com.serhio.wearload

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale // Перемещено сюда
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File

class AppListProvider(private val context: Context) {

    private val messageClient: MessageClient by lazy { Wearable.getMessageClient(context) }
    private val pm: PackageManager by lazy { context.packageManager }

    private fun drawableToByteArray(drawable: Drawable?): ByteArray? {
        if (drawable == null) return null
        return try {
            val originalBitmap = drawable.toBitmap()
            
            // CRITICAL OPTIMIZATION: Resize large images (previews) to prevent
            // exceeding the MessageClient payload limit (approx 100KB).
            // 192x192 is sufficient for phone display and safe for transfer.
            val maxDimension = 192
            val scaledBitmap = if (originalBitmap.width > maxDimension || originalBitmap.width > maxDimension) {
                originalBitmap.scale(maxDimension, maxDimension, true)
            } else {
                originalBitmap
            }

            ByteArrayOutputStream().use { stream ->
                scaledBitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 75, stream)
                stream.toByteArray()
            }
        } catch (e: Exception) {
            logE(TAG_APPLIST, "Ошибка конвертации иконки в массив байт", e)
            null
        }
    }

    @SuppressLint("QueryPermissionsNeeded")
    private fun getInstalledApplicationInfoList(): List<ApplicationInfo> {
        logD(TAG_APPLIST, "Получение сырого списка пользовательских приложений.")
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
    }

    fun sendAppList(nodeId: String) = runBlocking {
        logD(TAG_APPLIST, "Подготовка к отправке списка с иконками на узел: $nodeId")
        try {
            val rawAppInfos = getInstalledApplicationInfoList()
            val chunkSize = 5
            val chunks = rawAppInfos.chunked(chunkSize)

            messageClient.sendMessage(nodeId, WearPaths.APP_LIST_START, chunks.size.toString().toByteArray(Charsets.UTF_8)).await()
            logD(TAG_APPLIST, "Отправлен START, количество частей: ${chunks.size}")

            chunks.forEachIndexed { index, chunkOfRawApps ->
                val appInfoChunkWithIcons = chunkOfRawApps.map { appInfo ->
                    val appSize = try {
                        File(appInfo.sourceDir).length()
                    } catch (e: Exception) {
                        logE(TAG_APPLIST, "Не удалось получить размер для ${appInfo.packageName}", e)
                        0L
                    }

                    // Try to get the watch face preview first
                    val iconDrawable = WatchPreviewExtractor.getWatchFacePreview(context, appInfo.packageName)
                        ?: pm.getApplicationIcon(appInfo)

                    val packageInfo = try {
                        pm.getPackageInfo(appInfo.packageName, 0)
                    } catch (e: PackageManager.NameNotFoundException) {
                        null
                    }

                    AppInfo(
                        packageName = appInfo.packageName,
                        label = pm.getApplicationLabel(appInfo).toString(),
                        versionName = packageInfo?.versionName ?: "N/A",
                        icon = drawableToByteArray(iconDrawable),
                        size = appSize,
                        installTime = packageInfo?.firstInstallTime ?: 0L
                    )
                }

                val jsonChunk = Json.encodeToString(appInfoChunkWithIcons)
                messageClient.sendMessage(nodeId, WearPaths.APP_LIST_CHUNK, jsonChunk.toByteArray(Charsets.UTF_8)).await()
                logD(TAG_APPLIST, "Отправлена часть ${index + 1}/${chunks.size}")
            }

            messageClient.sendMessage(nodeId, WearPaths.APP_LIST_END, ByteArray(0)).await()
            logD(TAG_APPLIST, "Отправлен END. Передача списка завершена.")

        } catch (e: Exception) {
            logE(TAG_APPLIST, "Ошибка при отправке списка приложений с иконками", e)
            // Сообщаем на телефон, что произошла ошибка
            try {
                val errorMessage = "Error sending app list: ${e.localizedMessage}".toByteArray(Charsets.UTF_8)
                messageClient.sendMessage(nodeId, WearPaths.LOG_MESSAGE, errorMessage).await()
            } catch (e2: Exception) {
                logE(TAG_APPLIST, "Не удалось отправить сообщение об ошибке на телефон", e2)
            }
            throw e // Повторно выбрасываем исключение, чтобы Worker знал о сбое
        }
    }
}
