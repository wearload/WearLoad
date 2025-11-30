package com.serhio.wearload.filemanager

import android.graphics.drawable.Drawable

data class FileInfo(
    val filePath: String,
    val icon: Drawable?,
    val appName: String?,
    val packageName: String?,
    val versionName: String?,
    val fileSize: Long,
    val isInstalled: Boolean = false
)
