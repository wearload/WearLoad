package com.serhio.wearload

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import com.serhio.wearload.BuildConfig // Импортируйте сгенерированный класс

private const val DUMP_PERMISSION = "android.permission.DUMP"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Запрос разрешения на уведомления для Android 13+ (API 33)
        try {
            // SDK_INT >= TIRAMISU всегда истинно, так как minSdk = 33
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        } catch (e: Exception) {
            // Игнорируем возможные ошибки при запросе, чтобы не крашить приложение при старте
            e.printStackTrace()
        }

        setContent {
            WearApp(this)
        }
    }
}

@Composable
fun WearApp(activity: ComponentActivity) {
    val context = LocalContext.current
    var connectedPhoneName by remember { mutableStateOf("") }
    var canInstallPackages by remember { mutableStateOf(false) }
    var hasDumpPermission by remember { mutableStateOf(false) }
    val confirmationIntent by InstallStatusRepository.confirmationIntent.collectAsState()

    val phoneNotConnectedString = stringResource(R.string.phone_not_connected)

    // Единый колбэк для обновления всех состояний при возобновлении
    val onResumeCallback = {
        canInstallPackages = context.packageManager.canRequestPackageInstalls()
        
        // Практический тест для разрешения DUMP
        try {
            val pm = context.packageManager
            val playStoreInfo = pm.getApplicationInfo("com.android.vending", 0)
            hasDumpPermission = !playStoreInfo.sourceDir.isNullOrEmpty()
        } catch (e: Exception) {
            hasDumpPermission = false
        }
    }

    // Используем наблюдатель жизненного цикла для обновления данных при возобновлении
    ObserveLifecycle(onResume = onResumeCallback)

    // Используем один LaunchedEffect для первоначальной настройки
    LaunchedEffect(Unit) {
        // Выполняем первоначальную проверку разрешений
        onResumeCallback()

        // Получаем имя подключенного устройства
        try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            connectedPhoneName = if (nodes.isNotEmpty()) {
                nodes.first().displayName
            } else {
                phoneNotConnectedString
            }
        } catch (e: Exception) {
            connectedPhoneName = context.getString(R.string.connection_error, e.message)
        }
    }

    MaterialTheme {
        Scaffold(
            timeText = { TimeText(modifier = Modifier.padding(top = 4.dp)) }
        ) {
            ScalingLazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (confirmationIntent != null) {
                    item {
                        Chip(
                            onClick = {
                                try {
                                    confirmationIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    activity.startActivity(confirmationIntent)
                                    InstallStatusRepository.setConfirmationIntent(null)
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            },
                            label = { Text(stringResource(R.string.confirm_install)) },
                            colors = androidx.wear.compose.material.ChipDefaults.primaryChipColors(backgroundColor = Color.Red)
                        )
                    }
                }
                item {
                    // Градиентный текст для имени телефона
                    val gradientBrush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFF00C3FF), Color(0xFFFFFF1C))
                    )
                    Text(text = connectedPhoneName,
                        style = TextStyle(
                            brush = gradientBrush,
                            fontSize = 18.sp
                        )
                    )
                }
                item { // Отображение статуса разрешения на установку
                    val textColor = if (canInstallPackages) Color(0xFF00FF00) else Color(0xFFFF4444)
                    val statusText = if (canInstallPackages) stringResource(R.string.permission_granted) else stringResource(R.string.permission_not_granted)
                    Text(
                        text = stringResource(R.string.permission_status, statusText),
                        fontSize = 14.sp,
                        color = textColor
                    )
                }
                item { // Отображение статуса разрешения DUMP
                    val textColor = if (hasDumpPermission) Color(0xFF00FF00) else Color(0xFFFF4444)
                    val statusText = if (hasDumpPermission) stringResource(R.string.permission_granted) else stringResource(R.string.permission_not_granted)
                    Text(
                        text = stringResource(R.string.permission_dump_status, statusText),
                        fontSize = 14.sp,
                        color = textColor
                    )
                }
                item {
                    Text(
                        text = stringResource(R.string.version_info,BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
                item {
                    Chip(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            activity.startActivity(intent)
                        },
                        label = { Text(stringResource(R.string.about_app)) }
                    )
                }
            }
        }
    }
}
/**
 * Composable-функция для отслеживания событий жизненного цикла.
 * Вызывает onResume при наступлении события ON_RESUME.
 */
@Composable
fun ObserveLifecycle(onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnResume by rememberUpdatedState(onResume)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}