package com.serhio.wearload

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.serhio.wearload.models.AdbSetupStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Log // Import Log
import com.serhio.wearload.R

class AdbViewModel(private val application: Application) : ViewModel() {

    private val TAG = "AdbViewModel" // Define TAG

    private val _currentStep = MutableStateFlow(AdbSetupStep.PREPARATION)
    val currentStep: StateFlow<AdbSetupStep> = _currentStep.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning

    private val adbManager = AdbManager(application)
    private val adbScanner = AdbScanner(application, onDeviceFound = { ip, port ->
        _ipAddress.value = ip
        _port.value = port.toString()
        // stopScan is called inside AdbScanner now, but we still need to update our UI state
        _isScanning.value = false
    }, onScanFinished = {
        _isScanning.value = false
    })

    private val _ipAddress = MutableStateFlow("")
    val ipAddress: StateFlow<String> = _ipAddress

    private val _port = MutableStateFlow("")
    val port: StateFlow<String> = _port

    private val _pairingCode = MutableStateFlow("")
    val pairingCode: StateFlow<String> = _pairingCode

    private val _operationStatus = MutableStateFlow<String?>(null)
    val operationStatus: StateFlow<String?> = _operationStatus

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _installProgress = MutableStateFlow(0f)
    val installProgress: StateFlow<Float> = _installProgress

    fun startNewConnection() {
        _currentStep.value = AdbSetupStep.PAIRING_SCAN
    }

    fun startDirectConnection() {
        _currentStep.value = AdbSetupStep.CONNECTION
    }

    fun nextStep() {
        val nextOrdinal = (_currentStep.value.ordinal + 1).coerceAtMost(AdbSetupStep.values().size - 1)
        _currentStep.value = AdbSetupStep.values()[nextOrdinal]
    }

    fun previousStep() {
        val prevOrdinal = (_currentStep.value.ordinal - 1).coerceAtLeast(0)
        _currentStep.value = AdbSetupStep.values()[prevOrdinal]
    }

    fun returnToPreparation() {
        _currentStep.value = AdbSetupStep.PREPARATION
    }

    fun onIpAddressChanged(newIp: String) {
        _ipAddress.value = newIp
    }

    fun onPortChanged(newPort: String) {
        _port.value = newPort
    }

    fun onPairingCodeChanged(newCode: String) {
        _pairingCode.value = newCode
    }

    fun clearStatus() {
        _operationStatus.value = null
    }

    suspend fun resetState() {
        _currentStep.value = AdbSetupStep.PREPARATION
        _isScanning.value = false
        _ipAddress.value = ""
        _port.value = ""
        _pairingCode.value = ""
        _operationStatus.value = null
        _isLoading.value = false
        _installProgress.value = 0f
        withContext(Dispatchers.IO) { adbManager.disconnect() } // Ensure any active connection is closed
    }

    fun startPairingScan() {
        _isScanning.value = true
        // AdbScanner now only scans for pairing services.
        adbScanner.startScan()
    }

    fun attemptPairing() {
        viewModelScope.launch {
            _isLoading.value = true
            val result = withTimeoutOrNull(10000L) {
                withContext(Dispatchers.IO) {
                    adbManager.pair(ipAddress.value, port.value.toIntOrNull() ?: 0, pairingCode.value)
                }
            }
            if (result == true) {
                _operationStatus.value = application.getString(R.string.pairing_success_message)
                _port.value = "" // Clear pairing port, user needs to enter connection port manually
                nextStep() // Move to the connection step
            } else {
                _operationStatus.value = application.getString(R.string.pairing_error_message)
            }
            _isLoading.value = false
        }
    }

    fun attemptConnection() {
        viewModelScope.launch {
            _isLoading.value = true
            val ip = ipAddress.value
            val portValue = port.value.toIntOrNull()

            if (ip.isBlank() || portValue == null) {
                _operationStatus.value = application.getString(R.string.ip_port_not_specified_error)
                _isLoading.value = false
                return@launch
            }

            _operationStatus.value = application.getString(R.string.connecting_to_device_message, ip, portValue)

            try {
                val connectionResult = withTimeoutOrNull(15000L) { // 15 секунд на все
                    withContext(Dispatchers.IO) {
                        val connected = adbManager.connect(ip, portValue)
                        if (connected) {
                            // После успешного connect, делаем одну проверку для уверенности
                            adbManager.verifyConnection()
                        } else {
                            false
                        }
                    }
                }

                if (connectionResult == true) {
                    _operationStatus.value = application.getString(R.string.connection_stable_message)
                    nextStep()
                } else {
                    _operationStatus.value = application.getString(R.string.connection_error_timeout_message)
                    withContext(Dispatchers.IO) { adbManager.disconnect() } // Разрываем нестабильное соединение
                }
            } catch (e: io.github.muntashirakon.adb.AdbPairingRequiredException) {
                _operationStatus.value = application.getString(R.string.connection_error_pairing_required)
                withContext(Dispatchers.IO) { adbManager.disconnect() } // Разрываем нестабильное соединение
            } catch (e: Exception) {
                _operationStatus.value = application.getString(R.string.connection_error_generic, e.message ?: "Unknown error")
                withContext(Dispatchers.IO) { adbManager.disconnect() } // Разрываем нестабильное соединение
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun attemptInstallAndGrantPermission(assetName: String, packageName: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _installProgress.value = 0f
            _operationStatus.value = application.getString(R.string.installation_start_message)

            try {
                val maxRetries = 2 // Number of retries
                var currentAttempt = 0
                var installSuccess = false
                var lastInstallResult: String? = null

                while (currentAttempt <= maxRetries && !installSuccess) {
                    _operationStatus.value = if (currentAttempt == 0) application.getString(R.string.installation_start_message) else application.getString(R.string.installation_retry_message, currentAttempt, maxRetries)
                    Log.d(TAG, "Attempting installation, attempt ${currentAttempt + 1}/${maxRetries + 1}")

                    // Re-establish connection before each attempt if not connected
                    if (!adbManager.isConnected()) {
                        Log.d(TAG, "Connection lost, attempting to reconnect for installation retry.")
                        _operationStatus.value = application.getString(R.string.reconnecting_for_install_message)
                        val ip = ipAddress.value
                        val portValue = port.value.toIntOrNull()
                        if (ip.isBlank() || portValue == null || !withContext(Dispatchers.IO) { adbManager.connect(ip, portValue) }) {
                            lastInstallResult = application.getString(R.string.reconnect_failed_message)
                            Log.e(TAG, lastInstallResult)
                            break // Cannot reconnect, break retry loop
                        }
                        _operationStatus.value = application.getString(R.string.reconnect_success_continue_install_message)
                    }

                    val installResult = withTimeoutOrNull(60000L) { // 60 секунд таймаут на установку
                        withContext(Dispatchers.IO) {
                            adbManager.installApkFromAssets(assetName, packageName) { progress ->
                                _installProgress.value = progress
                            }
                        }
                    }
                    Log.d(TAG, "Install result for attempt ${currentAttempt + 1}: $installResult")
                    lastInstallResult = installResult

                    if (installResult != null && installResult.contains("успешно")) {
                        installSuccess = true
                    } else {
                        currentAttempt++
                        if (currentAttempt <= maxRetries) {
                            _operationStatus.value = application.getString(R.string.installation_error_retry_message)
                            withContext(Dispatchers.IO) { adbManager.disconnect() } // Disconnect before retry
                            delay(2000L) // Delay before next attempt
                        }
                    }
                }

                if (!installSuccess) {
                    _operationStatus.value = application.getString(R.string.installation_error_generic, lastInstallResult ?: application.getString(R.string.unknown_error_message))
                    _isLoading.value = false
                    Log.d(TAG, "Setting isLoading to false after all install attempts failed.")
                    withContext(Dispatchers.IO) { adbManager.disconnect() } // Disconnect after all failed attempts
                    return@launch
                }

                _operationStatus.value = application.getString(R.string.installation_complete_granting_permissions_message)
                _installProgress.value = 0f // Сбрасываем прогресс для следующего этапа

                // Этап 2: Выдача разрешений
                val grantResult = withTimeoutOrNull(20000L) { // 20 секунд таймаут на выдачу разрешений
                    withContext(Dispatchers.IO) {
                        adbManager.grantInstallPermission(packageName)
                    }
                }

                if (grantResult == null || grantResult.contains("Ошибка")) {
                    _operationStatus.value = application.getString(R.string.grant_permission_error_message, grantResult ?: application.getString(R.string.timeout_operation_message))
                    _isLoading.value = false
                    withContext(Dispatchers.IO) { adbManager.disconnect() }
                    return@launch
                }

                _operationStatus.value = application.getString(R.string.permission_granted_checking_message)
                val isPermissionGranted = withTimeoutOrNull(20000L) { // 20 секунд таймаут на проверку разрешений
                    withContext(Dispatchers.IO) {
                        adbManager.checkInstallPermission(packageName)
                    }
                }

                if (isPermissionGranted == true) {
                    _operationStatus.value = application.getString(R.string.all_permissions_granted_setup_complete_message)
                    nextStep() // Переход к GRANT_PERMISSION
                    nextStep() // Переход к FINISHED
                } else if (isPermissionGranted == null) {
                    _operationStatus.value = application.getString(R.string.permission_check_timeout_message)
                    _isLoading.value = false
                    withContext(Dispatchers.IO) { adbManager.disconnect() }
                    return@launch
                }
                else {
                    _operationStatus.value = application.getString(R.string.permission_not_confirmed_message)
                    _isLoading.value = false
                    withContext(Dispatchers.IO) { adbManager.disconnect() }
                    return@launch
                }

            } catch (e: Exception) {
                _operationStatus.value = application.getString(R.string.critical_error_message, e.message ?: application.getString(R.string.unknown_error_message))
                withContext(Dispatchers.IO) { adbManager.disconnect() } // Сбрасываем соединение при критической ошибке
            } finally {
                _isLoading.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        adbScanner.stopScan()
        viewModelScope.launch(Dispatchers.IO) {
            adbManager.disconnect()
        }
    }
}

class AdbViewModelFactory(
    private val application: Application
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AdbViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AdbViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
