package com.sarqyt.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val CHANNEL_ID = "sarqyt_pickup"
private const val EXTRA_TITLE = "title"
private const val EXTRA_BODY = "body"
private const val EXTRA_ID = "id"

private var notificationLauncher: (() -> Unit)? = null
private var notificationResult: ((Boolean) -> Unit)? = null

/** Регистрируется из `MainActivity` — launcher разрешений нельзя создать позже. */
fun initNotificationPermission(activity: ComponentActivity) {
    val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationResult?.invoke(granted)
        notificationResult = null
    }
    notificationLauncher = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

actual suspend fun ensureNotificationPermission(): Boolean {
    // До Android 13 уведомления разрешены по умолчанию.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    val context = sarqytAppContext()
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        == PackageManager.PERMISSION_GRANTED
    ) {
        return true
    }
    return suspendCancellableCoroutine { cont ->
        val launcher = notificationLauncher
        if (launcher == null) {
            cont.resume(false)
            return@suspendCancellableCoroutine
        }
        notificationResult = { granted -> if (cont.isActive) cont.resume(granted) }
        cont.invokeOnCancellation { notificationResult = null }
        launcher()
    }
}

actual suspend fun notificationPermissionGranted(): Boolean =
    androidx.core.app.NotificationManagerCompat.from(sarqytAppContext()).areNotificationsEnabled()

actual fun openNotificationSettings() {
    val context = sarqytAppContext()
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

actual fun scheduleReminder(id: String, title: String, body: String, atEpochSeconds: Long) {
    val context = sarqytAppContext()
    val atMillis = atEpochSeconds * 1000
    if (atMillis <= System.currentTimeMillis()) return
    val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    // Неточный будильник намеренно: `setExactAndAllowWhileIdle` требует
    // SCHEDULE_EXACT_ALARM и отдельного экрана настроек, а напоминание
    // «загляните за боксом» ничего не теряет от нескольких минут разброса.
    runCatching {
        alarms.set(AlarmManager.RTC_WAKEUP, atMillis, pendingIntent(context, id, title, body))
    }
}

actual fun cancelReminder(id: String) {
    val context = sarqytAppContext()
    val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    runCatching { alarms.cancel(pendingIntent(context, id, "", "")) }
}

private fun pendingIntent(context: Context, id: String, title: String, body: String): PendingIntent {
    val intent = Intent(context, ReminderReceiver::class.java)
        .setAction("com.sarqyt.REMINDER")
        .putExtra(EXTRA_ID, id)
        .putExtra(EXTRA_TITLE, title)
        .putExtra(EXTRA_BODY, body)
    return PendingIntent.getBroadcast(
        context,
        id.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Показывает напоминание в назначенный час. Объявлен в манифесте приложения. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Напоминания о выдаче",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val open = launch?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(intent.getStringExtra(EXTRA_TITLE).orEmpty())
            .setContentText(intent.getStringExtra(EXTRA_BODY).orEmpty())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { open?.let(::setContentIntent) }
            .build()
        runCatching {
            manager.notify(intent.getStringExtra(EXTRA_ID).orEmpty().hashCode(), notification)
        }
    }
}
