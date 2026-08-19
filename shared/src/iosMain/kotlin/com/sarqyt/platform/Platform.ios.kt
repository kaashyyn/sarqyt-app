package com.sarqyt.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIApplication

actual fun openUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    UIApplication.sharedApplication.openURL(nsUrl)
}

actual fun openMap(lat: Double, lng: Double, label: String) {
    // Сначала 2ГИС: в Казахстане ходят по нему, а не по Apple Maps —
    // у него подробнее подъезды, входы и вывески. Выбора карт iOS не
    // даёт, поэтому решаем за человека, но только если 2ГИС у него
    // действительно стоит.
    //
    // Долгота в ссылке идёт первой — так устроены адреса 2ГИС
    // (см. MapLink в :core, где ссылки оттуда же и разбираются).
    val dgis = NSURL.URLWithString("dgis://2gis.ru/geo/$lng,$lat")
    val app = UIApplication.sharedApplication
    if (dgis != null && app.canOpenURL(dgis)) {
        app.openURL(dgis)
        return
    }
    // Apple Maps есть на каждом iPhone, и ссылка maps.apple.com
    // открывается прямо в ней, минуя браузер.
    openUrl("https://maps.apple.com/?ll=$lat,$lng&q=${label.urlEncoded()}")
}

@OptIn(ExperimentalForeignApi::class)
actual fun dataStoreFilePath(): String {
    // Documents-каталог песочницы приложения: переживает перезапуск,
    // но не попадает в бэкап iCloud как кэш.
    val documents = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null
    )
    return requireNotNull(documents?.path) { "Не удалось определить Documents-каталог" } +
        "/sarqyt.preferences_pb"
}
