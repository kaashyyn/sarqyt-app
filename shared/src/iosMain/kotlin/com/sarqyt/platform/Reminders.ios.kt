package com.sarqyt.platform

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

private val center get() = UNUserNotificationCenter.currentNotificationCenter()

actual suspend fun ensureNotificationPermission(): Boolean = suspendCancellableCoroutine { cont ->
    center.requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
    ) { granted, _ ->
        if (cont.isActive) cont.resume(granted)
    }
}

actual suspend fun notificationPermissionGranted(): Boolean = suspendCancellableCoroutine { cont ->
    center.getNotificationSettingsWithCompletionHandler { settings ->
        val status = settings?.authorizationStatus
        val granted = status == UNAuthorizationStatusAuthorized ||
            status == UNAuthorizationStatusProvisional ||
            status == UNAuthorizationStatusEphemeral
        if (cont.isActive) cont.resume(granted)
    }
}

actual fun openNotificationSettings() {
    val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
    UIApplication.sharedApplication.openURL(url, options = mapOf<Any?, Any>(), completionHandler = null)
}

actual fun scheduleReminder(id: String, title: String, body: String, atEpochSeconds: Long) {
    val seconds = atEpochSeconds - NSDate().timeIntervalSince1970.toLong()
    if (seconds <= 0) return
    val content = UNMutableNotificationContent().apply {
        setTitle(title)
        setBody(body)
        setSound(UNNotificationSound.defaultSound())
    }
    // Интервал, а не календарная дата: срок считается от момента постановки,
    // и подмена часового пояса в поездке не сдвинет напоминание.
    val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(
        timeInterval = seconds.toDouble(),
        repeats = false,
    )
    center.addNotificationRequest(
        UNNotificationRequest.requestWithIdentifier(id, content, trigger),
    ) { }
}

actual fun cancelReminder(id: String) {
    center.removePendingNotificationRequestsWithIdentifiers(listOf(id))
}
