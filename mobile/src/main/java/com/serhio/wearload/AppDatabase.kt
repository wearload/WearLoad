package com.serhio.wearload

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import android.database.sqlite.SQLiteException // Импортируем SQLiteException

/**
 * Основной класс базы данных Room для приложения.
 */
@Database(entities = [AppInfoEntity::class], version = 5, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun appInfoDao(): AppInfoDao

    companion object {
        // Ключевое слово volatile гарантирует, что значение INSTANCE всегда будет актуальным
        // и одинаковым для всех потоков выполнения.
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            // Возвращаем существующий экземпляр, если он есть,
            // или создаем новый в потокобезопасном блоке synchronized.
            return INSTANCE ?: synchronized(this) {
                if (INSTANCE == null) {
                    INSTANCE = try {
                        Room.databaseBuilder(
                            context.applicationContext,
                            AppDatabase::class.java,
                            "wear_load_database"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    } catch (e: IllegalStateException) {
                        // Ловим IllegalStateException, которое может возникнуть при неудачной миграции
                        // или других проблемах с базой данных.
                        // Удаляем базу данных и пробуем создать заново.
                        context.deleteDatabase("wear_load_database")
                        Room.databaseBuilder(
                            context.applicationContext,
                            AppDatabase::class.java,
                            "wear_load_database"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    } catch (e: SQLiteException) {
                        // Ловим SQLiteException, которое может возникнуть при проблемах с файлом базы данных.
                        // Удаляем базу данных и пробуем создать заново.
                        context.deleteDatabase("wear_load_database")
                        Room.databaseBuilder(
                            context.applicationContext,
                            AppDatabase::class.java,
                            "wear_load_database"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    }
                }
                INSTANCE!!
            }
        }
    }
}
