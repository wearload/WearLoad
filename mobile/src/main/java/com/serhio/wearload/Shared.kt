package com.serhio.wearload

import kotlinx.serialization.Serializable

/**
 * Общие константы для Wearable Data Layer API.
 */
object WearPaths {
    /**
     * Путь для отправки сообщения с телефона на часы с запросом на полную синхронизацию.
     * Phone -> Wear
     */
    const val SYNC_REQUEST_PATH = "/request-sync"

    /**
     * Путь для DataItem, содержащего "реестр" - полный список packageName всех приложений на часах.
     * Wear -> Phone
     */
    const val REGISTRY_PATH = "/app-registry"

    /**
     * Префикс пути для DataItem'ов, содержащих "карточку" одного приложения (метаданные + Asset иконки).
     * Например: /app/com.example.myapp
     * Wear -> Phone
     */
    const val APP_DATA_PATH_PREFIX = "/app/"

    /**
     * Путь для отправки логов с часов на телефон.
     * Wear -> Phone
     */
    const val LOG_MESSAGE = "/log-message"

    /**
     * Путь для запроса на удаление приложения на часах.
     * Phone -> Wear
     */
    const val DELETE_APP = "/delete-app"

    /**
     * Путь для запроса APK-файла с часов.
     * Phone -> Wear
     */
    const val REQUEST_APK_PATH = "/request-apk"

    /**
     * Путь для DataItem, содержащего экспортированный APK.
     * Wear -> Phone
     */
    const val EXPORTED_APK_PATH = "/apk-export"

    // --- НОВЫЕ ПУТИ ДЛЯ БЫСТРОЙ СИНХРОНИЗАЦИИ ---
    const val APP_LIST_START = "/app-list-start"
    const val APP_LIST_CHUNK = "/app-list-chunk"
    const val APP_LIST_END = "/app-list-end"

    // --- ПУТИ ДЛЯ ПРОВЕРКИ СВЯЗИ И ВЕРСИИ ---
    const val CHECK_COMPANION_PATH = "/check-companion"
    const val CHECK_COMPANION_RESPONSE_PATH = "/check-companion-response"
}

enum class WatchFaceFormat {
    WFF, // Watch Face Format
    WSL, // Watch Face Studio
    UNKNOWN
}

@Serializable
data class CompanionInfo(
    val versionName: String,
    val versionCode: Int
)

@Serializable
data class AppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val icon: ByteArray?,
    val size: Long, // Размер файла APK в байтах
    val installTime: Long // Время установки (firstInstallTime)
) {
    // Переопределение необходимо для корректной работы с коллекциями, т.к. ByteArray не имеет стабильного equals
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AppInfo

        if (packageName != other.packageName) return false
        if (label != other.label) return false
        if (versionName != other.versionName) return false
        if (size != other.size) return false
        if (installTime != other.installTime) return false
        if (icon != null) {
            if (other.icon == null) return false
            if (!icon.contentEquals(other.icon)) return false
        } else if (other.icon != null) return false

        return true
    }

    override fun hashCode(): Int {
        var result = packageName.hashCode()
        result = 31 * result + label.hashCode()
        result = 31 * result + versionName.hashCode()
        result = 31 * result + size.hashCode()
        result = 31 * result + installTime.hashCode()
        result = 31 * result + (icon?.contentHashCode() ?: 0)
        return result
    }
}
