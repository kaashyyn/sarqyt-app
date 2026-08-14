package com.sarqyt.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Context приложения, нужный для файлов и Intent'ов. Заполняется один раз из
 * Application — держать здесь applicationContext безопасно, он живёт столько же,
 * сколько процесс.
 */
@SuppressLint("StaticFieldLeak")
private lateinit var appContext: Context

/** Вызывается из `SarqytApp.onCreate()` до первого обращения к хранилищу. */
fun initSarqytPlatform(context: Context) {
    appContext = context.applicationContext
}

/** Контекст приложения для платформенных реализаций в этом же модуле. */
internal fun sarqytAppContext(): Context = appContext

actual fun openUrl(url: String) {
    // Ссылка приходит из конфига, а не от пользователя, но кривой URL или
    // отсутствие браузера не должны ронять оформление заказа.
    runCatching {
        appContext.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

actual fun dataStoreFilePath(): String =
    appContext.filesDir.resolve("sarqyt.preferences_pb").absolutePath
