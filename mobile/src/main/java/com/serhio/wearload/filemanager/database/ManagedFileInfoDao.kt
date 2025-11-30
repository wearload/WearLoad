package com.serhio.wearload.filemanager.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Delete
import kotlinx.coroutines.flow.Flow

@Dao
interface ManagedFileInfoDao {
    @Query("SELECT * FROM managed_files ORDER BY downloadTimestamp DESC")
    fun getAllFiles(): Flow<List<ManagedFileInfoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: ManagedFileInfoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(files: List<ManagedFileInfoEntity>)

    @Query("DELETE FROM managed_files WHERE filePath IN (:filePaths)")
    suspend fun deleteFilesByPath(filePaths: List<String>)

    @Query("DELETE FROM managed_files")
    suspend fun deleteAllFiles()
}
