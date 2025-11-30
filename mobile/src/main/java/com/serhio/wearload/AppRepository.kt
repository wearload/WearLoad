package com.serhio.wearload

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Репозиторий управляет всеми источниками данных (в данном случае, только базой данных Room)
 * и предоставляет чистый API для остальной части приложения.
 */
class AppRepository(private val appInfoDao: AppInfoDao, private val context: Context) {

    /**
     * Flow, на который подписывается UI для получения актуального списка приложений.
     * Room автоматически обновляет этот Flow при любых изменениях в таблице.
     */
    val allApps: Flow<List<AppInfoEntity>> = appInfoDao.getApps()

    /**
     * Выполняет полную синхронизацию с "реестром", полученным от часов.
     * @param wearPackages Список packageName, которые сейчас установлены на часах.
     */
    suspend fun syncRegistry(wearPackages: List<String>) {
        val localPackages = appInfoDao.getAllPackageNames()

        val toDelete = localPackages.filter { it !in wearPackages }
        if (toDelete.isNotEmpty()) {
            // Удаляем из базы данных
            appInfoDao.deleteAppsByPackageName(toDelete)
            // Удаляем связанные иконки с диска
            toDelete.forEach { File(context.filesDir, "$it.png").delete() }
        }
        // Новые приложения будут добавлены/обновлены через updateAppDetails, когда придут их "карточки"
    }

    /**
     * Вставляет или обновляет информацию о конкретном приложении.
     */
    suspend fun updateAppDetails(packageName: String, label: String, versionName: String?, installTime: Long?, iconPath: String?, size: Long?) {
        val entity = AppInfoEntity(
            packageName = packageName,
            label = label,
            versionName = versionName,
            installTime = installTime,
            iconPath = iconPath,
            size = size
        )
        appInfoDao.insertApp(entity)
    }

    /**
     * Полностью очищает базу данных и удаляет иконки.
     */
    suspend fun clearAll() {
        val localPackages = appInfoDao.getAllPackageNames()
        appInfoDao.deleteAll()
        localPackages.forEach { File(context.filesDir, "$it.png").delete() }
    }
}
