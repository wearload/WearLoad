package com.serhio.wearload.util

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.core.content.edit // Add this import

object SettingsManager {

    private const val PREFS_NAME = "app_settings_prefs"
    private const val KEY_LOG_VISIBLE = "log_visible"
    private const val DEFAULT_LOG_VISIBLE = true
    private const val KEY_DISPLAY_FILE_SIZE = "display_file_size"
    private const val DEFAULT_DISPLAY_FILE_SIZE = true
    private const val KEY_IMAGE_PREVIEW_SIZE = "image_preview_size"
    private const val DEFAULT_IMAGE_PREVIEW_SIZE = 70 // dp
    private const val MIN_IMAGE_PREVIEW_SIZE = 40 // dp
    private const val MAX_IMAGE_PREVIEW_SIZE = 120 // dp
    private const val KEY_DISPLAY_VERSION = "display_version"
    private const val DEFAULT_DISPLAY_VERSION = true
    private const val KEY_DISPLAY_PACKAGE_NAME = "display_package_name"
    private const val DEFAULT_DISPLAY_PACKAGE_NAME = true
    private const val KEY_DISPLAY_LABEL = "display_label"
    private const val DEFAULT_DISPLAY_LABEL = true
    private const val KEY_DISPLAY_DATE_TIME = "display_date_time"
    private const val DEFAULT_DISPLAY_DATE_TIME = true


    private lateinit var sharedPreferences: SharedPreferences
    private val applicationScope = CoroutineScope(Dispatchers.IO)

    private val _logVisible = MutableStateFlow(DEFAULT_LOG_VISIBLE)
    val logVisible = _logVisible.asStateFlow()

    private val _displayFileSize = MutableStateFlow(DEFAULT_DISPLAY_FILE_SIZE)
    val displayFileSize = _displayFileSize.asStateFlow()

    private val _imagePreviewSize = MutableStateFlow(DEFAULT_IMAGE_PREVIEW_SIZE)
    val imagePreviewSize = _imagePreviewSize.asStateFlow()

    private val _displayVersion = MutableStateFlow(DEFAULT_DISPLAY_VERSION)
    val displayVersion = _displayVersion.asStateFlow()

    private val _displayPackageName = MutableStateFlow(DEFAULT_DISPLAY_PACKAGE_NAME)
    val displayPackageName = _displayPackageName.asStateFlow()

    private val _displayLabel = MutableStateFlow(DEFAULT_DISPLAY_LABEL)
    val displayLabel = _displayLabel.asStateFlow()

    private val _displayDateTime = MutableStateFlow(DEFAULT_DISPLAY_DATE_TIME)
    val displayDateTime = _displayDateTime.asStateFlow()


    fun init(context: Context) {
        sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        applicationScope.launch {
            _logVisible.value = sharedPreferences.getBoolean(KEY_LOG_VISIBLE, DEFAULT_LOG_VISIBLE)
            _displayFileSize.value = sharedPreferences.getBoolean(KEY_DISPLAY_FILE_SIZE, DEFAULT_DISPLAY_FILE_SIZE)
            _imagePreviewSize.value = sharedPreferences.getInt(KEY_IMAGE_PREVIEW_SIZE, DEFAULT_IMAGE_PREVIEW_SIZE)
            _displayVersion.value = sharedPreferences.getBoolean(KEY_DISPLAY_VERSION, DEFAULT_DISPLAY_VERSION)
            _displayPackageName.value = sharedPreferences.getBoolean(KEY_DISPLAY_PACKAGE_NAME, DEFAULT_DISPLAY_PACKAGE_NAME)
            _displayLabel.value = sharedPreferences.getBoolean(KEY_DISPLAY_LABEL, DEFAULT_DISPLAY_LABEL)
            _displayDateTime.value = sharedPreferences.getBoolean(KEY_DISPLAY_DATE_TIME, DEFAULT_DISPLAY_DATE_TIME)
        }
    }

    fun setLogVisible(isVisible: Boolean) {
        _logVisible.value = isVisible
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_LOG_VISIBLE, isVisible) }
        }
    }

    fun setDisplayFileSize(display: Boolean) {
        _displayFileSize.value = display
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_DISPLAY_FILE_SIZE, display) }
        }
    }

    fun setImagePreviewSize(size: Int) {
        val newSize = size.coerceIn(MIN_IMAGE_PREVIEW_SIZE, MAX_IMAGE_PREVIEW_SIZE)
        _imagePreviewSize.value = newSize
        applicationScope.launch {
            sharedPreferences.edit { putInt(KEY_IMAGE_PREVIEW_SIZE, newSize) }
        }
    }

    fun increaseImagePreviewSize() {
        setImagePreviewSize(imagePreviewSize.value + 10) // Increase by 10dp
    }

    fun decreaseImagePreviewSize() {
        setImagePreviewSize(imagePreviewSize.value - 10) // Decrease by 10dp
    }

    fun setDisplayVersion(display: Boolean) {
        _displayVersion.value = display
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_DISPLAY_VERSION, display) }
        }
    }

    fun setDisplayPackageName(display: Boolean) {
        _displayPackageName.value = display
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_DISPLAY_PACKAGE_NAME, display) }
        }
    }

    fun setDisplayLabel(display: Boolean) {
        _displayLabel.value = display
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_DISPLAY_LABEL, display) }
        }
    }

    fun setDisplayDateTime(display: Boolean) {
        _displayDateTime.value = display
        applicationScope.launch {
            sharedPreferences.edit { putBoolean(KEY_DISPLAY_DATE_TIME, display) }
        }
    }
}
