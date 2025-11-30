package com.serhio.wearload

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.core.graphics.drawable.toDrawable
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object WatchPreviewExtractor {

    private const val TAG = "WatchPreviewExtractor"

    // Мета-теги, которые разработчики используют в Manifest для указания превью
    private val META_KEYS = listOf(
        "com.google.android.wearable.watchface.preview_circular",
        "com.google.android.wearable.watchface.preview",
        "com.samsung.android.wear.watchface.preview",
        "preview_circular",
        "preview_square"
    )

    // Возможные пути внутри APK, где может лежать картинка
    private val POSSIBLE_PATHS = listOf(
        "res/drawable-nodpi-v4/preview.png",
        "res/drawable-nodpi/preview.png",
        "res/drawable/preview.png",
        "assets/preview.png",
        "preview.png"
    )

    fun getWatchFacePreview(context: Context, packageName: String): Drawable? {
        try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            
            // 1. Пробуем через метаданные (самый быстрый и правильный способ)
            val metaData = appInfo.metaData
            if (metaData != null) {
                for (key in META_KEYS) {
                    val resId = metaData.getInt(key)
                    if (resId != 0) {
                        try {
                            val resources = pm.getResourcesForApplication(appInfo)
                            // Получаем картинку, но пока не декодируем полностью, чтобы не забить память
                            // Хотя getDrawable сразу вернет Drawable.
                            return resources.getDrawable(resId, null)
                        } catch (e: Exception) {
                            continue
                        }
                    }
                }
            }

            // 2. Если метаданных нет или ресурс не найден, ищем файл внутри base.apk
            val sourceDir = appInfo.sourceDir
            if (sourceDir != null && File(sourceDir).exists()) {
                return extractPreviewFromApk(context, sourceDir)
            }

        } catch (e: Exception) {
            Log.w(TAG, "Ошибка при поиске превью для $packageName: ${e.message}")
        }
        return null
    }

    private fun extractPreviewFromApk(context: Context, apkPath: String): Drawable? {
        try {
            ZipFile(File(apkPath)).use { zip ->
                for (path in POSSIBLE_PATHS) {
                    val entry = zip.getEntry(path)
                    if (entry != null) {
                        zip.getInputStream(entry).use { task ->
                            val bitmap = BitmapFactory.decodeStream(task)
                            if (bitmap != null) {
                                return bitmap.toDrawable(context.resources)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Ошибка чтения Zip - бывает
        }
        return null
    }
}
