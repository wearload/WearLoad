package com.serhio.wearload.filemanager

import com.serhio.wearload.AppInfoEntity

enum class WatchStatus {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE
}

data class ManagedFileInfoWithStatus(
    val managedFileInfo: ManagedFileInfo,
    val watchStatus: WatchStatus,
    val watchAppInfo: AppInfoEntity? // Информация о приложении с часов, если оно установлено
)

// Helper function for robust version comparison
fun compareVersions(version1: String, version2: String): Int {
    val parts1 = version1.split('.', '-').mapNotNull { it.toIntOrNull() }
    val parts2 = version2.split('.', '-').mapNotNull { it.toIntOrNull() }

    val maxLen = maxOf(parts1.size, parts2.size)

    for (i in 0 until maxLen) {
        val p1 = parts1.getOrElse(i) { 0 }
        val p2 = parts2.getOrElse(i) { 0 }
        if (p1 < p2) return -1 // version1 is older
        if (p1 > p2) return 1  // version1 is newer
    }
    return 0 // versions are equal
}

fun ManagedFileInfo.toManagedFileInfoWithStatus(
    installedApps: List<AppInfoEntity>
): ManagedFileInfoWithStatus {
    val matchingApp = installedApps.find { it.packageName == this.packageName }

    val status = if (matchingApp == null) {
        WatchStatus.NOT_INSTALLED
    } else {
        if (this.versionName != null && matchingApp.versionName != null) {
            val comparisonResult = compareVersions(this.versionName!!, matchingApp.versionName!!)
            if (comparisonResult > 0) { // this.versionName is newer
                WatchStatus.UPDATE_AVAILABLE
            } else {
                WatchStatus.INSTALLED
            }
        } else {
            // If version names are missing, assume installed for now
            WatchStatus.INSTALLED
        }
    }
    return ManagedFileInfoWithStatus(this, status, matchingApp)
}