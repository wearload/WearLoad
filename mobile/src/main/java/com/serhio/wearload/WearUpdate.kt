package com.serhio.wearload

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay // Added import
import java.io.File
// ...
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.Save // Добавлен импорт Icons.Filled.Save
import java.io.IOException // Добавлен импорт IOException

private const val WEAR_APK_ASSET_NAME = "wear-release.apk"
private const val WEAR_PACKAGE_NAME = "com.serhio.wearload"

enum class CompanionCheckStatus {
    CHECKING,
    INSTALLED,
    NOT_INSTALLED
}

class WearUpdateState(
    private val context: Context,
    private val scope: CoroutineScope,
    private val wearableConnector: WearableConnector,
    private val appRepository: AppRepository
) {
    var status by mutableStateOf(CompanionCheckStatus.CHECKING)
        private set

    fun checkForCompanion() {
        scope.launch {
            status = CompanionCheckStatus.CHECKING
            wearableConnector.checkCompanionVersion()

            // Ждем ответа или таймаута (5 секунд)
            val startTime = System.currentTimeMillis()
            var found = false
            while (System.currentTimeMillis() - startTime < 5000) {
                if (wearableConnector.companionStatus.value != null) {
                    found = true
                    break
                }
                delay(500)
            }

            status = if (found) {
                CompanionCheckStatus.INSTALLED
            } else {
                CompanionCheckStatus.NOT_INSTALLED
            }
        }
    }

    fun sendApkToWatch() {
        scope.launch {
            try {
                val cacheFile = File(context.cacheDir, WEAR_APK_ASSET_NAME)
                context.assets.open(WEAR_APK_ASSET_NAME).use { inputStream ->
                    cacheFile.outputStream().use { outputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                wearableConnector.sendFileToWear(cacheFile, WEAR_PACKAGE_NAME)
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }
}

@Composable
fun rememberWearUpdateState(wearableConnector: WearableConnector, appRepository: AppRepository): WearUpdateState {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state = remember(context, scope, wearableConnector, appRepository) {
        WearUpdateState(context, scope, wearableConnector, appRepository)
    }
    LaunchedEffect(state) {
        state.checkForCompanion()
    }
    return state
}

@Composable
fun SaveApkButton() {
    val context = LocalContext.current
    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri: Uri? ->
        uri?.let {
            copyAssetToUri(context, WEAR_APK_ASSET_NAME, it)
        }
    }

    Button(onClick = {
        val fileName = "Watch_Client_WearLoad_v${BuildConfig.VERSION_NAME}.apk"
        saveFileLauncher.launch(fileName)
    },
        modifier = Modifier.fillMaxWidth()) {
        Icon(
            Icons.Filled.Save,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize)
        )
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.save_apk_button))
    }
}

private fun copyAssetToUri(context: Context, assetName: String, destinationUri: Uri) {
    try {
        context.contentResolver.openOutputStream(destinationUri)?.use { outputStream ->
            context.assets.open(assetName).use { inputStream ->
                inputStream.copyTo(outputStream)
            }
        }
    } catch (e: IOException) {
        e.printStackTrace()
    }
}
