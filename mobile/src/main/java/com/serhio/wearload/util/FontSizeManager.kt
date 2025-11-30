package com.serhio.wearload.util

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.core.content.edit

object FontSizeManager {

    private const val PREFS_NAME = "font_size_prefs"
    private const val KEY_FONT_SIZE = "font_size"
    private const val DEFAULT_FONT_SIZE = 16f

    private lateinit var sharedPreferences: SharedPreferences

    private val _fontSize = MutableStateFlow(DEFAULT_FONT_SIZE)
    val fontSize = _fontSize.asStateFlow()

    fun init(context: Context) {
        sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _fontSize.value = sharedPreferences.getFloat(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)
    }

    fun increaseFontSize() {
        val newSize = _fontSize.value + 2f
        _fontSize.value = newSize
        saveFontSize(newSize)
    }

    fun decreaseFontSize() {
        if (_fontSize.value > 10f) {
            val newSize = _fontSize.value - 2f
            _fontSize.value = newSize
            saveFontSize(newSize)
        }
    }

    private fun saveFontSize(size: Float) {
        sharedPreferences.edit { putFloat(KEY_FONT_SIZE, size) }
    }
}
