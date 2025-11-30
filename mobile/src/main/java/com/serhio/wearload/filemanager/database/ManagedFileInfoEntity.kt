package com.serhio.wearload.filemanager.database

import android.graphics.Bitmap
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "managed_files")
data class ManagedFileInfoEntity(
    @PrimaryKey val filePath: String,
    val appName: String,
    val packageName: String?,
    val versionName: String?,
    val targetSdk: Int?,
    val format: String,
    val fileSize: Long,
    val downloadTimestamp: Long,
    val previewPath: String?, // Changed from preview: Bitmap?
    val isArchive: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ManagedFileInfoEntity

        if (filePath != other.filePath) return false
        if (appName != other.appName) return false
        if (packageName != other.packageName) return false
        if (versionName != other.versionName) return false
        if (targetSdk != other.targetSdk) return false
        if (format != other.format) return false
        if (fileSize != other.fileSize) return false
        if (downloadTimestamp != other.downloadTimestamp) return false
        if (previewPath != other.previewPath) return false // Updated
        if (isArchive != other.isArchive) return false
        // Bitmap comparison is tricky and often not needed for entity equality.

        return true
    }

    override fun hashCode(): Int {
        var result = filePath.hashCode()
        result = 31 * result + appName.hashCode()
        result = 31 * result + (packageName?.hashCode() ?: 0)
        result = 31 * result + (versionName?.hashCode() ?: 0)
        result = 31 * result + (targetSdk ?: 0)
        result = 31 * result + format.hashCode()
        result = 31 * result + fileSize.hashCode()
        result = 31 * result + downloadTimestamp.hashCode()
        result = 31 * result + (previewPath?.hashCode() ?: 0) // Updated
        result = 31 * result + isArchive.hashCode()
        return result
    }
}