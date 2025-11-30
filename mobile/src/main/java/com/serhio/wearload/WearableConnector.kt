package com.serhio.wearload

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.android.gms.wearable.*
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString

/**
 * Этот класс отвечает за все коммуникации с часами.
 * Он принимает данные и передает их в AppRepository для сохранения.
 */
class WearableConnector(
    private val context: Context,
    private val logViewModel: LogViewModel,
    private val appRepository: AppRepository, // ЗАВИСИМОСТЬ: Репозиторий для работы с БД
    private val coroutineScope: CoroutineScope
) : DataClient.OnDataChangedListener, MessageClient.OnMessageReceivedListener {
    init {
        FirebaseCrashlytics.getInstance().log("WearableConnector: Initialized") // Логирование инициализации
    }

    private val messageClient: MessageClient = Wearable.getMessageClient(context)
    private val nodeClient: NodeClient = Wearable.getNodeClient(context)
    private val dataClient: DataClient = Wearable.getDataClient(context)

    private val _transferInProgress = MutableStateFlow(false)
    val transferInProgress = _transferInProgress.asStateFlow()

    // Статус проверки компаньона
    private val _companionStatus = MutableStateFlow<CompanionInfo?>(null)
    val companionStatus = _companionStatus.asStateFlow()

    // Буфер для накопления списка приложений, полученного частями
    private val receivedAppListBuffer = mutableListOf<AppInfo>()

    fun registerListeners() {
        dataClient.addListener(this)
        messageClient.addListener(this)
        FirebaseCrashlytics.getInstance().log("WearableConnector: Listeners registered") // Логирование регистрации
    }

    fun unregisterListeners() {
        dataClient.removeListener(this)
        messageClient.removeListener(this)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        FirebaseCrashlytics.getInstance().log("WearableConnector: onDataChanged received ${dataEvents.count()} events") // Логирование начала
        Log.d("TAG_WEAR_SYNC", "Получено ${dataEvents.count()} событий данных.")
        val events = dataEvents.filter { it.type == DataEvent.TYPE_CHANGED }

        for (event in events) {
            val path = event.dataItem.uri.path ?: continue
            FirebaseCrashlytics.getInstance().log("WearableConnector: Processing data event for path: $path") // Логирование каждого события
            when {
                // 1. Пришел "Реестр" - запускаем полную сверку базы
                path == WearPaths.REGISTRY_PATH -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val packages = dataMap.getStringArrayList("packages") ?: emptyList()
                    logViewModel.addLog(context.getString(R.string.wear_connector_registry_received, packages.size))
                    FirebaseCrashlytics.getInstance().setCustomKey("registry_packages_count", packages.size) // Пользовательский ключ
                    coroutineScope.launch {
                        appRepository.syncRegistry(packages)
                        FirebaseCrashlytics.getInstance().log("WearableConnector: Registry synced") // Логирование завершения синхронизации
                    }
                }
                // 2. Пришла "Карточка" приложения - обновляем конкретную запись
                path.startsWith(WearPaths.APP_DATA_PATH_PREFIX) -> {
                    val packageName = path.removePrefix(WearPaths.APP_DATA_PATH_PREFIX)
                    FirebaseCrashlytics.getInstance().setCustomKey("app_data_package_name", packageName) // Пользовательский ключ
                    coroutineScope.launch {
                        updateApp(event.dataItem, packageName)
                    }
                }
            }
        }
        dataEvents.release() // Важно освобождать буфер
        FirebaseCrashlytics.getInstance().log("WearableConnector: onDataChanged finished") // Логирование завершения
    }

    private suspend fun updateApp(dataItem: DataItem, packageName: String) {
        FirebaseCrashlytics.getInstance().log("WearableConnector: updateApp for $packageName started") // Логирование начала
        Log.d("TAG_WEAR_SYNC", "Получена карточка для: $packageName")
        try {
            val dataMap = DataMapItem.fromDataItem(dataItem).dataMap
            val label = dataMap.getString("label") ?: "Unknown"
            val versionName = dataMap.getString("versionName")
            val installTime = dataMap.getLong("installTime")
            val size = dataMap.getLong("size", 0L) // Получаем размер

            FirebaseCrashlytics.getInstance().setCustomKey("update_app_package_name", packageName)
            FirebaseCrashlytics.getInstance().setCustomKey("update_app_label", label)

            val iconAsset = dataMap.getAsset("icon")
            var iconPath: String? = null
            if (iconAsset != null) {
                FirebaseCrashlytics.getInstance().log("WearableConnector: Icon asset found for $packageName") // Логирование ресурса иконки
                try {
                    val iconStream = dataClient.getFdForAsset(iconAsset).await().inputStream
                    val bitmap = BitmapFactory.decodeStream(iconStream)
                    iconStream.close()

                    // Сохраняем иконку во внутреннее хранилище
                    val file = File(context.filesDir, "$packageName.png")
                    file.outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                    iconPath = file.absolutePath
                    FirebaseCrashlytics.getInstance().log("WearableConnector: Icon saved for $packageName") // Логирование сохранения иконки
                } catch (e: Exception) {
                    logViewModel.addLog(context.getString(R.string.wear_connector_error_saving_icon, packageName, e.message))
                    FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
                    FirebaseCrashlytics.getInstance().log("WearableConnector: Error saving icon for $packageName: ${e.message}") // Логирование ошибки
                }
            }

            // Передаем в репозиторий для сохранения в БД
            appRepository.updateAppDetails(packageName, label, versionName, installTime, iconPath, size)
            FirebaseCrashlytics.getInstance().log("WearableConnector: App details updated for $packageName") // Логирование завершения обновления

        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_processing_card, packageName, e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("WearableConnector: Error processing app card for $packageName: ${e.message}") // Логирование ошибки
        }
        FirebaseCrashlytics.getInstance().log("WearableConnector: updateApp for $packageName finished") // Логирование завершения
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (val path = messageEvent.path) {
            WearPaths.LOG_MESSAGE -> {
                val message = String(messageEvent.data)
                logViewModel.addLog("Watch: $message")
                // Если пришло сообщение об успешной установке/удалении, запускаем синхронизацию
                if (message.contains("INSTALL_", ignoreCase = true) || message.contains("DELETE_", ignoreCase = true)) {
                    coroutineScope.launch {
                        delay(1500) // Задержка, чтобы дать файловой системе часов "успокоиться"
                        requestAppList()
                    }
                }
            }
            WearPaths.APP_LIST_START -> {
                Log.d("TAG_WEAR_SYNC", "Начат прием списка приложений (новый протокол)")
                receivedAppListBuffer.clear()
            }
            WearPaths.APP_LIST_CHUNK -> {
                try {
                    val jsonChunk = String(messageEvent.data, Charsets.UTF_8)
                    val chunk = Json.decodeFromString<List<AppInfo>>(jsonChunk)
                    receivedAppListBuffer.addAll(chunk)
                    Log.d("TAG_WEAR_SYNC", "Принят чанк: ${chunk.size} приложений")
                } catch (e: Exception) {
                    Log.e("TAG_WEAR_SYNC", "Ошибка десериализации чанка", e)
                }
            }
            WearPaths.APP_LIST_END -> {
                Log.d("TAG_WEAR_SYNC", "Прием списка завершен. Всего: ${receivedAppListBuffer.size}. Сохранение...")
                logViewModel.addLog(context.getString(R.string.wear_connector_registry_received, receivedAppListBuffer.size))
                
                // Сохраняем полученный список
                // Важно: создаем копию списка для корутины, чтобы избежать ConcurrentModification
                val fullList = ArrayList(receivedAppListBuffer)
                coroutineScope.launch {
                    processReceivedAppList(fullList)
                }
                receivedAppListBuffer.clear()
            }
            WearPaths.CHECK_COMPANION_RESPONSE_PATH -> {
                try {
                    val jsonInfo = String(messageEvent.data, Charsets.UTF_8)
                    val info = Json.decodeFromString<CompanionInfo>(jsonInfo)
                    Log.d("TAG_WEAR_SYNC", "Получен ответ от компаньона: $info")
                    _companionStatus.value = info
                } catch (e: Exception) {
                    Log.e("TAG_WEAR_SYNC", "Ошибка обработки ответа компаньона", e)
                }
            }
            else -> {
                logViewModel.addLog(context.getString(R.string.wear_connector_unknown_message, path))
            }
        }
    }

    private suspend fun processReceivedAppList(appList: List<AppInfo>) {
        try {
            // 1. Сначала обновляем реестр (удаляем тех, кого нет, добавляем новых)
            val packageNames = appList.map { it.packageName }
            appRepository.syncRegistry(packageNames)

            // 2. Теперь обновляем детали каждого приложения
            appList.forEach { appInfo ->
                var iconPath: String? = null
                if (appInfo.icon != null) {
                    try {
                        // Сохраняем иконку (или превью) из байтов
                        val file = File(context.filesDir, "${appInfo.packageName}.png") // Можно использовать .webp, но .png тоже ок
                        file.writeBytes(appInfo.icon)
                        iconPath = file.absolutePath
                    } catch (e: Exception) {
                        Log.e("TAG_WEAR_SYNC", "Ошибка сохранения иконки для ${appInfo.packageName}", e)
                    }
                }

                appRepository.updateAppDetails(
                    packageName = appInfo.packageName,
                    label = appInfo.label,
                    versionName = appInfo.versionName,
                    installTime = appInfo.installTime, // Используем реальное время установки с часов
                    iconPath = iconPath,
                    size = appInfo.size
                )
            }
            Log.d("TAG_WEAR_SYNC", "Список приложений успешно сохранен в БД.")
            FirebaseCrashlytics.getInstance().log("WearableConnector: App list processing finished")

        } catch (e: Exception) {
            Log.e("TAG_WEAR_SYNC", "Ошибка обработки списка приложений", e)
            FirebaseCrashlytics.getInstance().recordException(e)
        }
    }

    private var lastSyncRequestTime = 0L
    private val SYNC_DEBOUNCE_INTERVAL_MS = 2000L // 2 секунды debounce

    suspend fun requestAppList() {
        FirebaseCrashlytics.getInstance().log("WearableConnector: requestAppList called") // Логирование начала
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastSyncRequestTime < SYNC_DEBOUNCE_INTERVAL_MS) {
            Log.d("TAG_WEAR_SYNC", "Запрос на полную синхронизацию проигнорирован (debounce).")
            FirebaseCrashlytics.getInstance().log("WearableConnector: requestAppList debounced") // Логирование отложенного вызова
            return
        }
        lastSyncRequestTime = currentTime

        val caller = Thread.currentThread().stackTrace[3].methodName // Получаем имя метода, который вызвал requestAppList()
        Log.d("TAG_WEAR_SYNC", "Запрос на полную синхронизацию... Вызван из: $caller")
        FirebaseCrashlytics.getInstance().setCustomKey("request_app_list_caller", caller) // Пользовательский ключ для вызывающего метода
        try {
            FirebaseCrashlytics.getInstance().log("WearableConnector: Fetching connected nodes") // Логирование шага
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) {
                logViewModel.addLog(context.getString(R.string.wear_connector_no_connected_devices))
                FirebaseCrashlytics.getInstance().log("WearableConnector: No connected devices found") // Логирование отсутствия устройств
                return
            }
            nodes.forEach { node ->
                Log.d("TAG_WEAR_SYNC", "Узел ${node.displayName} (ID: ${node.id}) подключен. isNearby: ${node.isNearby()}")
                FirebaseCrashlytics.getInstance().log("WearableConnector: Sending sync request to node ${node.displayName}") // Логирование отправки сообщения
                messageClient.sendMessage(node.id, WearPaths.SYNC_REQUEST_PATH, null).await()
            }
            Log.d("TAG_WEAR_SYNC", "Запрос на синхронизацию отправлен.")
            FirebaseCrashlytics.getInstance().log("WearableConnector: Sync request sent successfully") // Логирование успеха
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_sync_request,e.message))
            FirebaseCrashlytics.getInstance().recordException(e) // Запись исключения
            FirebaseCrashlytics.getInstance().log("WearableConnector: Error during requestAppList: ${e.message}") // Логирование ошибки
        }
    }

    suspend fun deleteAppOnWear(packageName: String) {
        logViewModel.addLog(context.getString(R.string.wear_connector_request_delete, packageName))
        try {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) {
                logViewModel.addLog(context.getString(R.string.wear_connector_no_connected_devices))
                return
            }
            nodes.forEach { node ->
                Log.d("TAG_WEAR_CONTROL", "Узел ${node.displayName} (ID: ${node.id}) подключен. isNearby: ${node.isNearby()}")
                messageClient.sendMessage(node.id, WearPaths.DELETE_APP, packageName.toByteArray(Charsets.UTF_8)).await()
            }
            Log.d("TAG_WEAR_CONTROL", "Запрос на удаление отправлен.")
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_deleting, e.message))
        }
    }

    suspend fun requestApk(packageName: String) {
        logViewModel.addLog(context.getString(R.string.wear_connector_requesting_apk, packageName))
        try {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) {
                logViewModel.addLog(context.getString(R.string.wear_connector_no_connected_devices))
                return
            }
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, WearPaths.REQUEST_APK_PATH, packageName.toByteArray(Charsets.UTF_8)).await()
            }
            logViewModel.addLog(context.getString(R.string.wear_connector_apk_request_sent, packageName))
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_requesting_apk, e.message))
        }
    }

    suspend fun checkCompanionVersion() {
        Log.d("TAG_WEAR_SYNC", "Запрос проверки версии компаньона...")
        try {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) {
                return
            }
            // Сбрасываем статус перед проверкой
            _companionStatus.value = null
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, WearPaths.CHECK_COMPANION_PATH, ByteArray(0)).await()
            }
            Log.d("TAG_WEAR_SYNC", "Запрос проверки версии отправлен.")
        } catch (e: Exception) {
            Log.e("TAG_WEAR_SYNC", "Ошибка при запросе версии компаньона", e)
        }
    }

    suspend fun clearLocalRegistry() {
        appRepository.clearAll()
    }

    suspend fun sendFileToWear(file: File, packageName: String) {
        if (!file.exists()) {
            logViewModel.addLog(context.getString(R.string.wear_connector_file_not_found))
            return
        }

        _transferInProgress.value = true
        logViewModel.addLog(context.getString(R.string.wear_connector_preparing_to_send_file, file.name, packageName))
        try {
                        val nodes = nodeClient.connectedNodes.await()
                        if (nodes.isEmpty()) {
                            //logViewModel.addLog("Ошибка: Нет подключенных устройств")
                            logViewModel.addLog(context.getString(R.string.wear_connector_error_no_connected_devices))
                            _transferInProgress.value = false
                            return
                        }
                        nodes.forEach { node ->
                            Log.d("TAG_WEAR_FILE", "Узел ${node.displayName} (ID: ${node.id}) подключен. isNearby: ${node.isNearby()}")
                        }
            val putDataMapRequest = PutDataMapRequest.create("/apk/${System.currentTimeMillis()}")
            putDataMapRequest.dataMap.putString("package_name", packageName)

            val fileSize = file.length()
            logViewModel.addLog(context.getString(R.string.wear_connector_adding_file, file.name, fileSize))
            val asset = Asset.createFromFd(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
            putDataMapRequest.dataMap.putAsset("apk_0", asset)
            putDataMapRequest.dataMap.putString("file_name_0", file.name)
            putDataMapRequest.dataMap.putLong("apk_size_0", fileSize)
            putDataMapRequest.dataMap.putInt("apk_count", 1)

            val request = putDataMapRequest.asPutDataRequest()
            logViewModel.addLog(context.getString(R.string.wear_connector_sending_data_item_single_file))
            dataClient.putDataItem(request).await()
            logViewModel.addLog(context.getString(R.string.wear_connector_file_sent_successfully))

        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_sending, e.message))
        } finally {
            _transferInProgress.value = false
        }
    }

    suspend fun sendMultipleFilesToWear(uris: List<Uri>, fileProcessor: FileProcessor, packageName: String) {
        if (uris.isEmpty()) {
            logViewModel.addLog(context.getString(R.string.wear_connector_no_files_selected))
            return
        }

        _transferInProgress.value = true
        logViewModel.addLog(context.getString(R.string.wear_connector_preparing_to_send_multiple_files, uris.size, packageName))
        try {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) {
                logViewModel.addLog(context.getString(R.string.wear_connector_error_no_connected_devices))
                _transferInProgress.value = false
                return
            }
            nodes.forEach { node ->
                Log.d("TAG_WEAR_FILE", "Узел ${node.displayName} (ID: ${node.id}) подключен. isNearby: ${node.isNearby()}")
            }

            val putDataMapRequest = PutDataMapRequest.create("/apk/${System.currentTimeMillis()}")
            putDataMapRequest.dataMap.putString("package_name", packageName)

            uris.forEachIndexed { index, uri ->
                val fileName = fileProcessor.getFileName(uri)
                val fileSize = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                if (fileSize == -1L) {
                    logViewModel.addLog(context.getString(R.string.wear_connector_error_getting_file_size, fileName))
                    _transferInProgress.value = false
                    return@sendMultipleFilesToWear
                }

                logViewModel.addLog(context.getString(R.string.wear_connector_adding_file, fileName, fileSize))
                val asset = Asset.createFromUri(uri)
                putDataMapRequest.dataMap.putAsset("apk_$index", asset)
                putDataMapRequest.dataMap.putString("file_name_$index", fileName)
                putDataMapRequest.dataMap.putLong("apk_size_$index", fileSize)
            }
            putDataMapRequest.dataMap.putInt("apk_count", uris.size)

            val request = putDataMapRequest.asPutDataRequest()
            logViewModel.addLog(context.getString(R.string.wear_connector_sending_data_item_multiple_files, uris.size))
            dataClient.putDataItem(request).await()
        } catch (e: Exception) {
            logViewModel.addLog(context.getString(R.string.wear_connector_error_sending, e.message))
        } finally {
            _transferInProgress.value = false
        }
    }
}
