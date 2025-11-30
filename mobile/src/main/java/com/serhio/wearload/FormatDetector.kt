package com.serhio.wearload

import java.io.File
import java.util.zip.ZipFile

/**
 * Utility to detect the format of a watch face APK.
 */
object FormatDetector {

    /**
     * Detects the format of a given watch face APK file.
     *
     * @param apkPath The absolute path to the APK file.
     * @return The detected [WatchFaceFormat].
     */
    fun detectFormat(apkPath: String): WatchFaceFormat {
        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            return WatchFaceFormat.UNKNOWN
        }

        try {
            ZipFile(apkFile).use { zipFile ->
                // 1. Check for WFF (Watch Face Format) markers
                // These are typically XML files in specific asset directories.
                val wffEntry = zipFile.getEntry("assets/watch_face.xml")
                if (wffEntry != null) {
                    return WatchFaceFormat.WFF
                }
                // Some watch faces might place it in res/xml
                val wffResEntry = zipFile.getEntry("res/xml/watch_face.xml")
                if (wffResEntry != null) {
                    return WatchFaceFormat.WFF
                }

                // 2. Check for WSL (Watch Face Library) markers
                // Look for the BIND_WATCH_FACE permission in the binary AndroidManifest.xml
                val manifestEntry = zipFile.getEntry("AndroidManifest.xml")
                if (manifestEntry != null) {
                    zipFile.getInputStream(manifestEntry).use { inputStream ->
                        val manifestBytes = inputStream.readBytes()
                        // We convert to a lenient charset to search for the ASCII string.
                        // This is a pragmatic approach to avoid parsing the complex binary XML format.
                        val manifestAsString = String(manifestBytes, Charsets.ISO_8859_1)
                        if (manifestAsString.contains("com.google.android.wearable.permission.BIND_WATCH_FACE")) {
                            return WatchFaceFormat.WSL
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Log the exception or handle it as needed
            logE("FormatDetector", "Error detecting watch face format for $apkPath", e)
            return WatchFaceFormat.UNKNOWN
        }

        // 3. If neither marker is found, classify as UNKNOWN
        return WatchFaceFormat.UNKNOWN
    }
}
