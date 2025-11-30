package com.serhio.wearload

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class AppListWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val nodeId = inputData.getString("NODE_ID")
            ?: return Result.failure()

        return try {
            val appListProvider = AppListProvider(applicationContext)
            appListProvider.sendAppList(nodeId)
            Result.success()
        } catch (e: Exception) {
            logE(TAG_APPLIST, "AppListWorker failed", e)
            Result.failure()
        }
    }
}
