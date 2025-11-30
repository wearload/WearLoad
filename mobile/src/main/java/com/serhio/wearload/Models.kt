package com.serhio.wearload

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap

data class ExtractedApkInfo(val name: String, val uri: Uri, val icon: ImageBitmap?, val format: WatchFaceFormat)
data class ApkDetails(
    val uris: List<Uri>,
    val name: String,
    val format: WatchFaceFormat,
    val targetSdk: Int,
    val packageName: String?,
    val preview: ImageBitmap? = null,
    val minSdk: Int? = null,
    val targetSdkFromManifest: Int? = null,
    val isFallback: Boolean = false
)
