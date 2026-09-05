package com.sarqyt.platform

import android.os.Build
import java.io.File

actual fun deviceName(): String {
    // Пользовательское имя устройства недоступно без BLUETOOTH_CONNECT,
    // а просить разрешение ради строки в списке сессий незачем. Модель
    // человек узнаёт не хуже: «Pixel 7» понятнее, чем «SM-A536E».
    val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = Build.MODEL.orEmpty()
    return when {
        model.isBlank() -> manufacturer.ifBlank { "Android" }
        model.startsWith(manufacturer, ignoreCase = true) -> model
        else -> "$manufacturer $model".trim()
    }
}

actual fun devicePlatform(): String = "android"

/**
 * Признаки root — по трём независимым следам.
 *
 * Ни один не является доказательством, и все три обходятся: смысл не
 * в надёжности, а в том, что беспечно рутованное устройство отметится
 * в журнале. См. [DeviceIdentity] о том, почему это не блокировка.
 */
actual fun isDeviceSuspect(): Boolean =
    hasSuBinary() || hasRootPackages() || isTestKeysBuild()

/** `su` в PATH — самый прямой след: без него root бесполезен. */
private fun hasSuBinary(): Boolean = SU_PATHS.any { path ->
    runCatching { File(path).exists() }.getOrDefault(false)
}

/** Файлы менеджеров root. Magisk прячет пакет, но не всегда — следы. */
private fun hasRootPackages(): Boolean = ROOT_ARTIFACTS.any { path ->
    runCatching { File(path).exists() }.getOrDefault(false)
}

/**
 * Сборка подписана тестовыми ключами — то есть это не образ производителя.
 * Сам по себе не root, но такие прошивки почти всегда открыты.
 */
private fun isTestKeysBuild(): Boolean =
    Build.TAGS?.contains("test-keys") == true

private val SU_PATHS = listOf(
    "/system/bin/su",
    "/system/xbin/su",
    "/sbin/su",
    "/su/bin/su",
    "/vendor/bin/su",
    "/data/local/xbin/su",
    "/data/local/bin/su",
)

private val ROOT_ARTIFACTS = listOf(
    "/system/app/Superuser.apk",
    "/sbin/magisk",
    "/data/adb/magisk",
    "/data/adb/modules",
)
