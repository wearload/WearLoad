package com.serhio.wearload

import android.util.Log

// Централизованные теги для логирования
const val TAG_APPLIST = "AppList"
const val TAG_INSTALLER = "Installer"
const val TAG_WEAR_SYNC = "WearSync"
const val TAG_WEAR_CONTROL = "WearControl"

// Функции-обертки для логирования

fun logD(tag: String, message: String) {
    Log.d(tag, message)
}

fun logE(tag: String, message: String, throwable: Throwable? = null) {
    Log.e(tag, message, throwable)
}
