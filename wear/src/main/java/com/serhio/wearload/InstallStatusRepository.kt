package com.serhio.wearload

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Репозиторий для отслеживания статуса установки в реальном времени.
 * Используется для связи между Service и Activity.
 */
object InstallStatusRepository {
    private val _status = MutableStateFlow("Ожидание команд")
    val status = _status.asStateFlow()

    private val _confirmationIntent = MutableStateFlow<Intent?>(null)
    val confirmationIntent = _confirmationIntent.asStateFlow()

    fun updateStatus(newStatus: String) {
        logD(TAG_INSTALLER, "Новый статус: $newStatus")
        _status.value = newStatus
    }

    fun setConfirmationIntent(intent: Intent?) {
        _confirmationIntent.value = intent
    }
}
