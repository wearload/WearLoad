package com.serhio.wearload

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class InstallResultReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @android.annotation.SuppressLint("WearRecents")
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""

        val originalIntent: Intent? = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmIntent = originalIntent ?: intent
            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            
            // Пытаемся запустить активность напрямую (может не сработать из фона на Android 10+)
            context.startActivity(confirmIntent)

            // Сохраняем Intent для отображения кнопки в UI
            InstallStatusRepository.setConfirmationIntent(confirmIntent)
            
            scope.launch {
                try {
                    sendMessageToMobile(context, context.getString(R.string.install_receiver_confirmation_required))

                    // Вибрация
                    val vibrator = context.getSystemService(Vibrator::class.java)
                    if (vibrator != null) {
                        // SDK_INT >= O всегда истинно, так как minSdk = 33
                        val effect = VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE)
                        vibrator.vibrate(effect)
                    }

                    // Показываем уведомление как гарантированный способ подтверждения
                    showConfirmationNotification(context, confirmIntent)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        scope.launch {
            try {
                var action = originalIntent?.action
                if (action == null) {
                    action = intent.action
                }
                //sendMessageToMobile(context, "InstallResultReceiver action: $action") // Debug log

                val isUninstall = action == "com.serhio.wearload.UNINSTALL_RESULT"
                val operation = if (isUninstall) context.getString(R.string.install_receiver_operation_uninstall) else context.getString(R.string.install_receiver_operation_install)

                val statusText = when (status) {
                    PackageInstaller.STATUS_SUCCESS -> context.getString(R.string.install_receiver_status_success, operation)
                    PackageInstaller.STATUS_FAILURE -> context.getString(R.string.install_receiver_status_failure, operation)
                    PackageInstaller.STATUS_FAILURE_ABORTED -> context.getString(R.string.install_receiver_status_failure_aborted, operation)
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> context.getString(R.string.install_receiver_status_failure_blocked, operation)
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> context.getString(R.string.install_receiver_status_failure_conflict)
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> context.getString(R.string.install_receiver_status_failure_incompatible)
                    PackageInstaller.STATUS_FAILURE_INVALID -> context.getString(R.string.install_receiver_status_failure_invalid)
                    PackageInstaller.STATUS_FAILURE_STORAGE -> context.getString(R.string.install_receiver_status_failure_storage)

                    else -> context.getString(R.string.install_receiver_status_unknown_error, status)
                }
                val fullMessage = "$statusText ($message)"
                logD(TAG_INSTALLER, fullMessage)
                sendMessageToMobile(context, fullMessage)
                
                // Убираем уведомление подтверждения, если оно висит
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                notificationManager.cancel(1001)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showConfirmationNotification(context: Context, confirmIntent: Intent) {
        val channelId = "install_confirmation_channel"
        val notificationId = 1001

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        // SDK_INT >= O всегда истинно, так как minSdk = 33
        val channel = android.app.NotificationChannel(
            channelId,
            "Install Confirmation",
            android.app.NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Requests for installation confirmation"
            enableVibration(true)
            enableLights(true)
        }
        notificationManager.createNotificationChannel(channel)


        val pendingIntent = android.app.PendingIntent.getActivity(
            context,
            0,
            confirmIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_warning) // Стандартная иконка, лучше заменить на иконку приложения
            .setContentTitle(context.getString(R.string.install_receiver_confirmation_required))
            .setContentText(context.getString(R.string.install_receiver_tap_to_confirm))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOngoing(true)

        notificationManager.notify(notificationId, builder.build())
    }

    private suspend fun sendMessageToMobile(context: Context, message: String) {
        try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isNotEmpty()) {
                Wearable.getMessageClient(context).sendMessage(nodes.first().id, WearPaths.LOG_MESSAGE, message.toByteArray(Charsets.UTF_8)).await()
            }
        } catch (e: Exception) {
            logE(TAG_INSTALLER, "Не удалось отправить результат на телефон", e)
        }
    }

    private suspend fun sendMessageToMobile(context: Context, path: String, data: ByteArray = ByteArray(0)) {
        try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isNotEmpty()) {
                logD(TAG_INSTALLER, "Отправка сообщения на телефон: $path")
                Wearable.getMessageClient(context).sendMessage(nodes.first().id, path, data).await()
            }
        } catch (e: Exception) {
            logE(TAG_INSTALLER, "Не удалось отправить сообщение на телефон по пути $path", e)
        }
    }
}
