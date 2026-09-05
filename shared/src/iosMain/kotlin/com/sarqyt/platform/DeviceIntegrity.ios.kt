package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice

actual fun deviceName(): String {
    // UIDevice.name с iOS 16 возвращает не имя, заданное человеком,
    // а обобщённое «iPhone» — без entitlement его больше не отдают.
    // Для списка сессий этого достаточно: устройство человек различает
    // по модели и времени входа.
    val device = UIDevice.currentDevice
    val name = device.name
    val model = device.model
    return when {
        name.isNotBlank() && name != model -> name
        model.isNotBlank() -> model
        else -> "iPhone"
    }
}

actual fun devicePlatform(): String = "ios"

/**
 * Признаки джейлбрейка. См. [DeviceIdentity] — это отметка, не запрет.
 *
 * На симуляторе проверки шумят (там доступна вся файловая система),
 * но симулятор в сторе не встречается, а лишняя метка в журнале
 * дешевле пропущенной.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun isDeviceSuspect(): Boolean =
    hasJailbreakFiles() || canOpenCydia() || canWriteOutsideSandbox()

/** Файлы, которых на неизменённой системе быть не может. */
private fun hasJailbreakFiles(): Boolean {
    val fm = NSFileManager.defaultManager
    return JAILBREAK_PATHS.any { fm.fileExistsAtPath(it) }
}

/**
 * Схема установщика пакетов. Работает без записи в Info.plist:
 * `canOpenURL` для незаявленной схемы вернёт false, поэтому проверка
 * скорее пропустит джейлбрейк, чем ошибётся в другую сторону — что
 * для отметки правильный перекос.
 */
private fun canOpenCydia(): Boolean {
    val url = NSURL.URLWithString("cydia://package/com.example.package") ?: return false
    return UIApplication.sharedApplication.canOpenURL(url)
}

/**
 * Запись за пределы песочницы — самый надёжный признак: на целой системе
 * она невозможна в принципе. Файл сразу удаляем за собой.
 */
@OptIn(ExperimentalForeignApi::class)
private fun canWriteOutsideSandbox(): Boolean {
    val path = "/private/sarqyt_sandbox_probe"
    val fm = NSFileManager.defaultManager
    val created = fm.createFileAtPath(path, contents = null, attributes = null)
    if (created) fm.removeItemAtPath(path, error = null)
    return created
}

private val JAILBREAK_PATHS = listOf(
    "/Applications/Cydia.app",
    "/Applications/Sileo.app",
    "/Library/MobileSubstrate/MobileSubstrate.dylib",
    "/usr/sbin/sshd",
    "/etc/apt",
    "/private/var/lib/apt/",
    "/var/jb",
)
