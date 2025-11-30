package com.serhio.wearload

import android.util.Log

// Функции-обертки для логирования

fun logE(tag: String, message: String, throwable: Throwable? = null) {
    Log.e(tag, message, throwable)
}
