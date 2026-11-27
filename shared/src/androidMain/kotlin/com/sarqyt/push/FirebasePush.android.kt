package com.sarqyt.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.sarqyt.shared.R

private const val CHANNEL = "sarqyt_messages"

fun initFirebasePush(context: Context) {
    createChannel(context)
    if (FirebaseApp.initializeApp(context) == null) return
    FirebaseMessaging.getInstance().token.addOnSuccessListener { PushRegistration.update(it, "android") }
}
private fun createChannel(context: Context) {
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, "Сообщения Sarqyt", NotificationManager.IMPORTANCE_HIGH),
    )
}
fun handlePushIntent(intent: Intent?) {
    val listing = intent?.getStringExtra("listingId") ?: return
    val merchant = intent.getStringExtra("merchantId") ?: return
    PushRegistration.opened(listing, merchant)
}
class SarqytMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) { PushRegistration.update(token, "android") }
    override fun onMessageReceived(message: RemoteMessage) {
        // FCM displays notification payloads itself in the background; this handles foreground delivery.
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val content = message.notification ?: return
        createChannel(this)
        val id = (message.messageId ?: java.util.UUID.randomUUID().toString()).hashCode()
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        message.data.forEach { (key, value) -> intent.putExtra(key, value) }
        val open = PendingIntent.getActivity(this, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_push_notification).setContentTitle(content.title).setContentText(content.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.body)).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(open).build()
        try { NotificationManagerCompat.from(this).notify(id, notification) } catch (_: SecurityException) { }
    }
}
