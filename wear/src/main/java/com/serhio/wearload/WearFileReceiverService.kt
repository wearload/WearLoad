package com.serhio.wearload

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.google.android.gms.wearable.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import com.serhio.wearload.BuildConfig

class WearFileReceiverService : WearableListenerService() {

    // ИСПРАВЛЕНО: Создаем CoroutineScope в companion object.
    // Этот scope не будет отменяться при уничтожении сервиса, что позволит завершить фоновые задачи.
    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private lateinit var messageClient: MessageClient
    private val dataClient by lazy { Wearable.getDataClient(this) }
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        messageClient = Wearable.getMessageClient(this)
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WearInstaller:FileReceiverService")
        logD(TAG_WEAR_SYNC, "WearFileReceiverService создан.")
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        // ИСПРАВЛЕНО: Используем scope из companion object
        scope.launch {
            acquireWakeLock()
            try {
                //sendMessageToMobile("Получено сообщение: ${messageEvent.path}")
                sendMessageToMobile(getString(R.string.wear_service_message_received, messageEvent.path))

                if (messageEvent.path == WearPaths.SYNC_REQUEST_PATH) {
                    // ПЕРЕКЛЮЧЕНИЕ НА НОВУЮ ЛОГИКУ: Используем AppListProvider с поддержкой превью
                    // syncAllApps() // Старый медленный метод
                    try {
                        val appListProvider = AppListProvider(applicationContext)
                        appListProvider.sendAppList(messageEvent.sourceNodeId)
                    } catch (e: Exception) {
                        logE(TAG_WEAR_SYNC, "Ошибка запуска AppListProvider", e)
                        // Fallback (на всякий случай) или сообщение об ошибке
                        sendMessageToMobile(getString(R.string.wear_service_error_getting_app_list, e.message))
                    }
                } else if (messageEvent.path == WearPaths.DELETE_APP) {
                    val packageName = String(messageEvent.data, Charsets.UTF_8)
                    uninstallApp(packageName)
                } else if (messageEvent.path == WearPaths.REQUEST_APK_PATH) {
                    val packageName = String(messageEvent.data, Charsets.UTF_8)
                    exportApk(packageName)
                } else if (messageEvent.path == WearPaths.CHECK_COMPANION_PATH) {
                    // Отправляем информацию о версии
                    try {
                        val info = CompanionInfo(
                            versionName = BuildConfig.VERSION_NAME,
                            versionCode = BuildConfig.VERSION_CODE
                        )
                        val jsonInfo = Json.encodeToString(info)
                        messageClient.sendMessage(
                            messageEvent.sourceNodeId,
                            WearPaths.CHECK_COMPANION_RESPONSE_PATH,
                            jsonInfo.toByteArray(Charsets.UTF_8)
                        ).await()
                        logD(TAG_WEAR_SYNC, "Отправлен ответ на проверку компаньона: $jsonInfo")
                    } catch (e: Exception) {
                        logE(TAG_WEAR_SYNC, "Ошибка отправки ответа компаньона", e)
                    }
                }
            } finally {
                releaseWakeLock()
            }
        }
    }

    private fun acquireWakeLock() {
        wakeLock?.takeIf { !it.isHeld }?.acquire(10 * 60 * 1000L /* 10 minutes */)
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (e: Exception) {
            // Игнорируем, если уже освобожден
        }
    }

    private suspend fun exportApk(packageName: String) {
        scope.launch {
            sendMessageToMobile(getString(R.string.wear_service_apk_export_started, packageName))

            val apksArchive = createApksArchive(this@WearFileReceiverService, packageName)

            if (apksArchive == null) {
                sendMessageToMobile(getString(R.string.wear_service_apk_export_error_copy, packageName))
                logE(TAG_WEAR_SYNC, "Не удалось создать архив APKS для $packageName")
                return@launch
            }

            val appLabel = try {
                val pm = applicationContext.packageManager
                pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
            } catch (e: Exception) {
                packageName
            }

            sendApkToPhone(this@WearFileReceiverService, apksArchive, packageName, appLabel)
        }
    }

    private fun createApksArchive(context: android.content.Context, packageName: String): java.io.File? {
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)

            val apkPaths = mutableListOf<String>()
            apkPaths.add(appInfo.sourceDir)
            appInfo.splitSourceDirs?.let { splits ->
                apkPaths.addAll(splits)
            }

            if (apkPaths.isEmpty() || apkPaths.any { it.isNullOrEmpty() }) {
                logE(TAG_WEAR_SYNC, "Найдены неверные или пустые пути к APK для $packageName")
                return null
            }

            val destDir = context.cacheDir
            val destFile = java.io.File(destDir, "$packageName.zip") // Use .zip extension
            if (destFile.exists()) {
                destFile.delete()
            }

            java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(destFile))).use { zos ->
                for (apkPath in apkPaths) {
                    val apkFile = java.io.File(apkPath)
                    if (!apkFile.exists()) continue

                    logD(TAG_WEAR_SYNC, "Добавление в архив: ${apkFile.name}")
                    val entry = java.util.zip.ZipEntry(apkFile.name)
                    zos.putNextEntry(entry)
                    java.io.FileInputStream(apkFile).use { fis ->
                        fis.copyTo(zos)
                    }
                    zos.closeEntry()
                }
            }
            destFile
        } catch (e: Exception) {
            logE(TAG_WEAR_SYNC, "Ошибка создания архива APKS для $packageName", e)
            null
        }
    }


    private suspend fun sendApkToPhone(context: android.content.Context, apkFile: java.io.File, packageName: String, appLabel: String) {
        try {
            val asset = com.google.android.gms.wearable.Asset.createFromUri(android.net.Uri.fromFile(apkFile))
            val request = com.google.android.gms.wearable.PutDataMapRequest.create(WearPaths.EXPORTED_APK_PATH)
            request.dataMap.putAsset("apk_file", asset)
            request.dataMap.putString("package_name", packageName)
            request.dataMap.putString("app_label", appLabel) // Add app label
            request.dataMap.putLong("timestamp", System.currentTimeMillis())

            val putTask = Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent())
            putTask.await()
            sendMessageToMobile(getString(R.string.wear_service_apk_export_success, appLabel))
            logD(TAG_WEAR_SYNC, "APK $packageName успешно отправлен на телефон.")
        } catch (e: Exception) {
            sendMessageToMobile(getString(R.string.wear_service_apk_export_error_send, appLabel))
            logE(TAG_WEAR_SYNC, "Ошибка отправки APK $packageName на телефон", e)
        } finally {
            // Очищаем кэш после отправки
            apkFile.delete()
        }
    }


    private suspend fun syncAllApps() {
        //sendMessageToMobile("Начало полной синхронизации приложений.")
        sendMessageToMobile(getString(R.string.wear_service_sync_started))
        val apps = try {
            packageManager.getInstalledApplications(0)
                .filter { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
        } catch (e: Exception) {
            //sendMessageToMobile("Ошибка получения списка приложений: ${e.message}")
            sendMessageToMobile(getString(R.string.wear_service_error_getting_app_list, e.message))
            logE(TAG_WEAR_SYNC, "Ошибка получения списка приложений", e)
            return
        }

        // 1. Создаем и отправляем "Реестр"
        val packageNames = apps.map { it.packageName }
        val registryReq = PutDataMapRequest.create(WearPaths.REGISTRY_PATH).apply {
            dataMap.putStringArrayList("packages", ArrayList(packageNames))
            dataMap.putLong("timestamp", System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        try {
            dataClient.putDataItem(registryReq).await()
            //sendMessageToMobile("Реестр из ${packageNames.size} приложений отправлен.")
            sendMessageToMobile(getString(R.string.wear_service_registry_sent, packageNames.size))
        } catch (e: Exception) {
            //sendMessageToMobile("Ошибка отправки реестра: ${e.message}")
            sendMessageToMobile(getString(R.string.wear_service_error_sending_registry, e.message))
            logE(TAG_WEAR_SYNC, "Ошибка отправки реестра", e)
            return // Прерываем, если не удалось отправить главное - реестр
        }

        // 2. Создаем и отправляем "Карточки" для каждого приложения
        for (appInfo in apps) {
            try {
                val packageInfo = packageManager.getPackageInfo(appInfo.packageName, 0)
                val iconAsset = appInfo.loadIcon(packageManager).toAsset()
                val appSize = try {
                    java.io.File(appInfo.sourceDir).length()
                } catch (e: Exception) {
                    logE(TAG_WEAR_SYNC, "Не удалось получить размер для ${appInfo.packageName}", e)
                    0L
                }

                val appDataReq = PutDataMapRequest.create(WearPaths.APP_DATA_PATH_PREFIX + appInfo.packageName).apply {
                    dataMap.putString("label", appInfo.loadLabel(packageManager).toString())
                    dataMap.putString("versionName", packageInfo.versionName ?: "N/A")
                    dataMap.putLong("installTime", packageInfo.firstInstallTime)
                    dataMap.putLong("size", appSize) // Размер приложения
                    if (iconAsset != null) {
                        dataMap.putAsset("icon", iconAsset)
                    }
                    // Добавляем временную метку, чтобы DataItem всегда был "новым"
                    dataMap.putLong("timestamp", System.currentTimeMillis())
                }.asPutDataRequest().setUrgent()
                dataClient.putDataItem(appDataReq) // Не ждем await, система сама доставит в фоне
            } catch (e: Exception) {
                logE(TAG_WEAR_SYNC, "Ошибка обработки приложения ${appInfo.packageName}", e)
            }
        }
        //sendMessageToMobile("Все карточки приложений (${apps.size}) поставлены в очередь на отправку.")
    }

    private fun Drawable.toAsset(): Asset? {
        if (intrinsicWidth <= 0 || intrinsicHeight <= 0) return null
        return try {
            val bitmap = toBitmap()

            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 85, stream)
            Asset.createFromBytes(stream.toByteArray())
        } catch (e: Exception) {
            logE(TAG_WEAR_SYNC, "Ошибка конвертации иконки в Asset", e)
            null
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val events = dataEvents.map { it.freeze() }
        dataEvents.release()

        // ИСПРАВЛЕНО: Используем scope из companion object
        scope.launch {
            acquireWakeLock()
            try {
                events.forEach { event ->
                    if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path?.startsWith("/apk/") == true) {
                        processDataItem(event.dataItem)
                    }
                }
            } finally {
                releaseWakeLock()
            }
        }
    }

    private suspend fun processDataItem(dataItem: DataItem) {
        val dataMapItem = DataMapItem.fromDataItem(dataItem)
        val apkCount = dataMapItem.dataMap.getInt("apk_count", 0)
        if (apkCount == 0) {
            //sendMessageToMobile("Ошибка: APK не найдены в DataItem.")
            sendMessageToMobile(getString(R.string.wear_service_error_apk_not_found))
            return
        }

        val packageName = dataMapItem.dataMap.getString("package_name")
        if (packageName.isNullOrEmpty()) {
            //sendMessageToMobile("Ошибка: Имя пакета не найдено в DataItem.")
            sendMessageToMobile(getString(R.string.wear_service_error_package_name_not_found))
            return
        }

        //sendMessageToMobile("Получено $apkCount файлов для $packageName. Начинаем установку...")
        sendMessageToMobile(getString(R.string.wear_service_files_received, apkCount, packageName))

        val assetsWithNamesAndSizes = (0 until apkCount).mapNotNull { i ->
            val asset = dataMapItem.dataMap.getAsset("apk_$i")
            val fileName = dataMapItem.dataMap.getString("file_name_$i")
            val fileSize = dataMapItem.dataMap.getLong("apk_size_$i", -1)

            if (asset != null && fileName != null && fileSize != -1L) {
                Triple(asset, fileName, fileSize)
            } else {
                //sendMessageToMobile("Ошибка: Файл apk_$i, его имя или размер не найдены.")
                sendMessageToMobile(getString(R.string.wear_service_error_file_not_found, i))
                null
            }
        }

        if (assetsWithNamesAndSizes.size != apkCount) {
            //sendMessageToMobile("Ошибка: Количество полученных файлов не совпадает с ожидаемым.")
            sendMessageToMobile(getString(R.string.wear_service_error_file_count_mismatch))
            return
        }

        installApks(packageName, assetsWithNamesAndSizes)
    }

    private suspend fun installApks(packageName: String, assets: List<Triple<Asset, String, Long>>) {
        val packageInstaller = packageManager.packageInstaller
        val sessionParams = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        sessionParams.setAppPackageName(packageName)
        sessionParams.setInstallLocation(android.content.pm.PackageInfo.INSTALL_LOCATION_AUTO)
        val sessionId = packageInstaller.createSession(sessionParams)

        try {
            packageInstaller.openSession(sessionId).use { session ->
                assets.forEach { (asset, fileName, fileSize) ->
                    //sendMessageToMobile("Запись файла: $fileName")
                    sendMessageToMobile(getString(R.string.wear_service_writing_file, fileName))

                    val inputStream = Wearable.getDataClient(this).getFdForAsset(asset).await().inputStream
                    session.openWrite(fileName, 0, fileSize).use { outputStream ->
                        inputStream.copyTo(outputStream)
                        session.fsync(outputStream)
                    }
                    //sendMessageToMobile("Файл $fileName успешно записан.")
                    sendMessageToMobile(getString(R.string.wear_service_file_written_successfully, fileName))

                }

                val pendingIntent = Intent(this, InstallResultReceiver::class.java).let {
                    it.action = "com.serhio.wearload.INSTALL_RESULT"
                    PendingIntent.getBroadcast(this, sessionId, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                }

                session.commit(pendingIntent.intentSender)
                //sendMessageToMobile("Все файлы переданы в установщик. Ожидание результата...")
                sendMessageToMobile(getString(R.string.wear_service_all_files_transferred))
            }
        } catch (e: Exception) {
            val errorLog = e.stackTraceToString()
            //sendMessageToMobile("Ошибка установки: $errorLog")
            sendMessageToMobile(getString(R.string.wear_service_install_error, errorLog))
            packageInstaller.abandonSession(sessionId)
            logE(TAG_INSTALLER, "Ошибка при установке APK", e)
        }
    }

    private suspend fun sendMessageToMobile(message: String) {
        try {
            val nodes = Wearable.getNodeClient(this).connectedNodes.await()
            if (nodes.isNotEmpty()) {
                            val nodeId = nodes.first().id
                            Log.d(TAG_WEAR_SYNC, "Узел ${nodes.first().displayName} (ID: ${nodeId}) подключен. isNearby: ${nodes.first().isNearby()}")
                            messageClient.sendMessage(nodeId, WearPaths.LOG_MESSAGE, message.toByteArray(Charsets.UTF_8)).await()            }
        } catch (e: Exception) {
            // Не логируем CancellationException, т.к. это ожидаемое поведение при уничтожении сервиса
            if (e !is CancellationException) {
                logE(TAG_WEAR_SYNC, "Ошибка отправки сообщения на телефон", e)
            }
        }
    }

    private suspend fun uninstallApp(packageName: String) {
        //sendMessageToMobile("Попытка удаления пакета: $packageName")
        sendMessageToMobile(getString(R.string.wear_service_uninstall_attempt, packageName))
        try {
            val intent = Intent(this, InstallResultReceiver::class.java).apply {
                action = "com.serhio.wearload.UNINSTALL_RESULT"
            }
            val pendingIntent = PendingIntent.getBroadcast(
                this,
                packageName.hashCode(), // Use package name hash for unique request code
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            packageManager.packageInstaller.uninstall(packageName, pendingIntent.intentSender)
            sendMessageToMobile("Запрос на удаление $packageName отправлен.")
            sendMessageToMobile(getString(R.string.wear_service_uninstall_request_sent, packageName))

        } catch (e: Exception) {
            //sendMessageToMobile("Ошибка при запросе удаления $packageName: ${e.message}")
            sendMessageToMobile(getString(R.string.wear_service_error_uninstalling, packageName, e.message))
            logE(TAG_WEAR_CONTROL, "Ошибка при запросе удаления $packageName", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        logD(TAG_WEAR_SYNC, "WearFileReceiverService уничтожен.")
        // ИСПРАВЛЕНО: Не отменяем scope здесь, чтобы задачи могли завершиться.
    }
}