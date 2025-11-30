package com.serhio.wearload

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Сущность, представляющая приложение, установленное на часах.
 * Хранится в базе данных Room на телефоне.
 */
@Entity(tableName = "wear_app_info")
data class AppInfoEntity(
    @PrimaryKey
    val packageName: String,
    val label: String,
    val versionName: String?,
    val installTime: Long?,
    val iconPath: String? = null, // Локальный путь к сохраненной иконке
    val size: Long? = 0L // Размер APK в байтах, полученный с часов
)
