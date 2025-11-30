package com.serhio.wearload

import android.content.Context
import android.util.Log
import io.github.muntashirakon.adb.AdbConnection
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.Reader

class AdbManager(private val context: Context) {

    private var adbConnection: AdbConnection? = null
    private val TAG = "AdbManager"

    internal fun isConnected(): Boolean {
        val connected = adbConnection != null
        Log.d(TAG, "isConnected() check: $connected")
        return connected
    }

    fun pair(ip: String, port: Int, code: String): Boolean {
        Log.d(TAG, "Начало сопряжения с $ip:$port, код: $code")
        return try {
            val (privateKey, certificate) = KeyStoreManager.getKey(context)!!
            Log.d(TAG, "Ключи для сопряжения получены.")
            val pairingContext = io.github.muntashirakon.adb.PairingConnectionCtx(
                ip,
                port,
                code.toByteArray(),
                privateKey,
                certificate,
                "WearLoad"
            )
            pairingContext.start()
            Log.d(TAG, "Сопряжение успешно завершено.")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка сопряжения", e)
            e.printStackTrace()
            false
        }
    }

    fun connect(ip: String, port: Int): Boolean {
        Log.d(TAG, "Начало подключения к $ip:$port")
        return try {
            val (privateKey, certificate) = KeyStoreManager.getKey(context)!!
            Log.d(TAG, "Ключи для подключения получены.")
            adbConnection = AdbConnection.Builder(ip, port)
                .setPrivateKey(privateKey)
                .setCertificate(certificate)
                .build()
            Log.d(TAG, "AdbConnection создан. Выполняется connect()...")
            adbConnection?.connect()
            Log.d(TAG, "Подключение успешно.")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка подключения", e)
            e.printStackTrace()
            false
        }
    }

    suspend fun verifyConnection(): Boolean {
        Log.d(TAG, "Проверка соединения...")
        return try {
            val result = executeShellCommand("echo success")
            val success = result?.contains("success") == true
            if (success) {
                Log.d(TAG, "Соединение стабильно.")
            } else {
                Log.w(TAG, "Соединение еще не готово или ответ неверный. Ответ: $result")
            }
            success
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка проверки соединения", e)
            false
        }
    }

    suspend fun installApkFromAssets(
        assetName: String,
        packageName: String,
        onProgress: (Float) -> Unit
    ): String {
        Log.d(TAG, "Запуск installApkFromAssets для $assetName")
        if (!isConnected()) {
            Log.w(TAG, "Установка прервана: устройство не подключено.")
            return "Устройство не подключено."
        }

        try {
            Log.d(TAG, "Попытка удаления предыдущей версии пакета $packageName (если установлен)...")
            val uninstallResult = executeShellCommand("pm uninstall $packageName")
            if (uninstallResult == null) {
                Log.w(TAG, "Таймаут при удалении предыдущей версии пакета $packageName. Продолжаем установку.")
            } else if (uninstallResult.contains("Success") || uninstallResult.contains("Unknown package") || uninstallResult.isBlank()) {
                Log.d(TAG, "Удаление предыдущей версии пакета $packageName завершено или пакет не был установлен. Ответ: $uninstallResult")
            } else {
                Log.w(TAG, "Ошибка при удалении предыдущей версии пакета $packageName. Ответ: $uninstallResult. Продолжаем установку.")
                // We will proceed with installation even if uninstall failed, as pm install might overwrite anyway.
            }

            Log.d(TAG, "Открытие APK из assets: $assetName")
            context.assets.open(assetName).use { apkInputStream ->
                val apkSize = apkInputStream.available().toLong()
                if (apkSize <= 0) {
                    Log.e(TAG, "Не удалось прочитать APK или размер файла 0.")
                    return "Не удалось прочитать APK из assets."
                }

                Log.d(TAG, "Установка $assetName ($apkSize байт)...")
                onProgress(0f)

                val command = "shell:pm install -S $apkSize"
                Log.d(TAG, "Открытие ADB stream для команды: '$command'")
                val installResult = adbConnection!!.open(command).use { adbStream ->
                    Log.d(TAG, "ADB stream открыт. Начало передачи данных...")
                    adbStream.openOutputStream().use { outputStream ->
                        val buffer = ByteArray(8192)
                        var bytesRead: Int
                        var totalBytesCopied = 0L
                        while (apkInputStream.read(buffer).also { bytesRead = it } != -1) {
                            outputStream.write(buffer, 0, bytesRead)
                            totalBytesCopied += bytesRead
                            val progress = totalBytesCopied.toFloat() / apkSize.toFloat()
                            onProgress(progress)
                        }
                        Log.d(TAG, "Передано $totalBytesCopied байт.")
                    }
                    Log.d(TAG, "OutputStream закрыт. Ожидание ответа от Package Manager...")

                    // Теперь читаем ответ от команды pm install
                    adbStream.openInputStream().reader().use { reader ->
                        val response = StringBuilder()
                        val buffer = CharArray(8192)
                        var charsRead: Int
                        while (reader.read(buffer).also { charsRead = it } != -1) {
                            response.append(buffer, 0, charsRead)
                        }
                        val responseString = response.toString()
                        Log.d(TAG, "Ответ от Package Manager: $responseString")
                        responseString
                    }
                }

                onProgress(1f)

                return if (installResult.contains("Success")) {
                    Log.d(TAG, "Установка $assetName подтверждена (Success).")
                    "Установка $assetName прошла успешно!"
                } else {
                    Log.e(TAG, "Ошибка установки $assetName: $installResult")
                    "Ошибка установки: $installResult"
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Критическая ошибка установки", e)
            e.printStackTrace()
            return "Критическая ошибка установки: ${e.message}"
        }
    }

    suspend fun grantInstallPermission(packageName: String): String {
        Log.d(TAG, "Запуск grantInstallPermission для $packageName")
        if (!isConnected()) {
            Log.w(TAG, "Выдача разрешений прервана: устройство не подключено.")
            return "Устройство не подключено."
        }

        val command = "appops set $packageName REQUEST_INSTALL_PACKAGES allow"
        Log.d(TAG, "Выдача разрешения на установку: $command")
        val result = executeShellCommand(command)
        Log.d(TAG, "Результат выполнения команды выдачи разрешений: $result")

        val command1 = "pm grant $packageName android.permission.DUMP"
        Log.d(TAG, "Выдача разрешения на DUMP: $command1")
        val result1 = executeShellCommand(command1)
        Log.d(TAG, "Результат выполнения команды выдачи разрешений: $result1")

        // Для appops пустой ответ (из-за Stream Closed) - это норма и успех.
        // Любой другой непустой ответ, не содержащий "Ошибка", также считаем успехом.
        return if (result != null && !result.contains("Ошибка")) {
            "Разрешение успешно предоставлено!"
        } else {
            "Критическая ошибка выдачи разрешений: ${result ?: "неизвестная ошибка"}"
        }
    }

    suspend fun checkInstallPermission(packageName: String): Boolean {
        Log.d(TAG, "Запуск checkInstallPermission для $packageName")
        if (!isConnected()) {
            Log.w(TAG, "Проверка разрешений прервана: устройство не подключено.")
            return false
        }

        val command = "appops get $packageName REQUEST_INSTALL_PACKAGES"
        Log.d(TAG, "Проверка разрешения на установку: $command")
        val result = executeShellCommand(command)
        Log.d(TAG, "Результат проверки разрешения: $result")

        return result?.contains("REQUEST_INSTALL_PACKAGES: allow") == true
    }

    suspend fun executeShellCommand(command: String): String? {
        Log.d(TAG, "Выполнение shell-команды: '$command'")
        if (!isConnected()) {
            Log.w(TAG, "Выполнение команды прервано: устройство не подключено.")
            return "Устройство не подключено."
        }

        return withTimeoutOrNull(20000L) {
            var adbStream: AdbStream? = null
            var reader: Reader? = null
            try {
                Log.d(TAG, "Открытие stream для: 'shell:$command'")
                adbStream = adbConnection!!.open("shell:$command")
                Log.d(TAG, "Stream открыт. Чтение ответа...")
                val response = StringBuilder()
                reader = adbStream.openInputStream().reader()

                val buffer = CharArray(8192)
                var charsRead: Int
                while (reader.read(buffer).also { charsRead = it } != -1) {
                    response.append(buffer, 0, charsRead)
                }
                val responseString = response.toString()
                Log.d(TAG, "Команда '$command' выполнена. Ответ: ${if(responseString.isNotBlank()) responseString else "(пусто)"}")
                responseString
            } catch (e: IOException) {
                if (e.message == "Stream closed.") {
                    Log.w(TAG, "Поток был закрыт (Stream closed.) во время выполнения команды '$command'. Это ожидаемое поведение для команд без вывода.")
                    "" // Успех для команд без вывода
                } else {
                    Log.e(TAG, "Ошибка IOException во время выполнения команды '$command'", e)
                    e.printStackTrace()
                    "Ошибка: ${e.message}"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка Exception во время выполнения команды '$command'", e)
                e.printStackTrace()
                "Ошибка: ${e.message}"
            } finally {
                try {
                    reader?.close()
                    adbStream?.close()
                    Log.d(TAG, "Reader и AdbStream для команды '$command' закрыты.")
                } catch (e: IOException) {
                    Log.e(TAG, "Ошибка при закрытии ресурсов для команды '$command'", e)
                }
            }
        } ?: run {
            Log.e(TAG, "Команда '$command' превысила таймаут в 20 секунд.")
            "Ошибка: Таймаут выполнения команды."
        }
    }

    suspend fun disconnect() {
        Log.d(TAG, "Вызов disconnect().")
        if (isConnected()) {
            Log.d(TAG, "Устройство подключено, закрытие соединения...")
            try {
                adbConnection?.close()
                Log.d(TAG, "Соединение закрыто.")
            } catch (e: IOException) {
                Log.e(TAG, "Ошибка при закрытии ADB соединения", e)
            }
        } else {
            Log.d(TAG, "Устройство уже было отключено.")
        }
        adbConnection = null
        Log.d(TAG, "Отключено. adbConnection обнулен.")
    }
}