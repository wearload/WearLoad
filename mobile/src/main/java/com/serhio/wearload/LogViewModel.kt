package com.serhio.wearload

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class LogEntry(
    val id: String,
    val timestamp: String,
    val message: String,
    val isWatchMessage: Boolean = false
)

class LogViewModel : ViewModel() {
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs

    fun addLog(message: String): String {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val isWatch = message.startsWith("Watch:")
        val id = UUID.randomUUID().toString()
        _logs.value = _logs.value + LogEntry(id, timestamp, message, isWatch)
        return id
    }

    fun updateAndMoveLogToEnd(id: String, newMessage: String) {
        val currentLogs = _logs.value.toMutableList()
        val logIndex = currentLogs.indexOfFirst { it.id == id }
        if (logIndex != -1) {
            currentLogs.removeAt(logIndex)
        }
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val isWatch = newMessage.startsWith("Watch:")
        currentLogs.add(LogEntry(id, timestamp, newMessage, isWatch))
        _logs.value = currentLogs
    }

    fun removeLogById(id: String) {
        _logs.value = _logs.value.filterNot { it.id == id }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}