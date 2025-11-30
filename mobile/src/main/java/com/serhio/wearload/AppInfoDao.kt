package com.serhio.wearload

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object для работы с сущностями AppInfoEntity в базе данных Room.
 */
@Dao
interface AppInfoDao {

    /**
     * Возвращает Flow со списком всех приложений, отсортированных по дате установки (сначала новые).
     * UI будет подписываться на этот поток для автоматического обновления.
     */
    @Query("SELECT * FROM wear_app_info ORDER BY installTime DESC")
    fun getApps(): Flow<List<AppInfoEntity>>

    /**
     * Вставляет или обновляет одно приложение.
     * Если приложение с таким packageName уже существует, оно будет заменено.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApp(app: AppInfoEntity)

    /**
     * Возвращает список всех packageName, которые есть в базе.
     * Используется для быстрой сверки с "реестром", полученным от часов.
     */
    @Query("SELECT packageName FROM wear_app_info")
    suspend fun getAllPackageNames(): List<String>

    /**
     * Удаляет приложения по списку их packageName.
     * Используется для удаления приложений, которых больше нет на часах.
     */
    @Query("DELETE FROM wear_app_info WHERE packageName IN (:packages)")
    suspend fun deleteAppsByPackageName(packages: List<String>)

    /**
     * Полностью очищает таблицу приложений.
     * Используется для принудительного обновления.
     */
    @Query("DELETE FROM wear_app_info")
    suspend fun deleteAll()
}
