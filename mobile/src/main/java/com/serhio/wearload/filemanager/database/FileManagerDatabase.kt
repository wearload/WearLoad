package com.serhio.wearload.filemanager.database

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ManagedFileInfoEntity::class], version = 5, exportSchema = false)
abstract class FileManagerDatabase : RoomDatabase() {

    abstract fun managedFileInfoDao(): ManagedFileInfoDao

    companion object {
        @Volatile
        private var INSTANCE: FileManagerDatabase? = null

        fun getDatabase(context: Context): FileManagerDatabase {
            return INSTANCE ?: synchronized(this) {
                if (INSTANCE == null) {
                    INSTANCE = try {
                        Room.databaseBuilder(
                            context.applicationContext,
                            FileManagerDatabase::class.java,
                            "wear_load_file_manager_database"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    } catch (e: Exception) {
                        // Ловим любое исключение при создании (IllegalStateException, SQLiteException, и т.д.)
                        // Удаляем базу данных и пробуем создать заново.
                        context.deleteDatabase("wear_load_file_manager_database")
                        Room.databaseBuilder(
                            context.applicationContext,
                            FileManagerDatabase::class.java,
                            "wear_load_file_manager_database"
                        ).fallbackToDestructiveMigration(true)
                            .build()
                    }
                }
                INSTANCE!!
            }
        }
    }
}