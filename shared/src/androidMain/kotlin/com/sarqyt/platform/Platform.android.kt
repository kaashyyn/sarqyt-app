package com.sarqyt.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File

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

actual fun openMap(lat: Double, lng: Double, label: String) {
    // geo: — общесистемный формат: система показывает выбор из карт,
    // которые стоят у человека. Если карт нет вовсе (голый эмулятор,
    // прошивка без Google), уходим на веб-карту, чтобы адрес всё равно
    // открылся, а не молча ничего не произошло.
    val geo = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
    val opened = runCatching {
        appContext.startActivity(
            Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
    if (!opened) openUrl("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
}

actual fun dataStoreFilePath(): String =
    appContext.filesDir.resolve("sarqyt.preferences_pb").absolutePath

actual fun nowEpochSeconds(): Long = System.currentTimeMillis() / 1000

private fun avatarFile(): File = appContext.filesDir.resolve("avatar.img")

actual fun saveAvatar(bytes: ByteArray?) {
    if (bytes == null) avatarFile().delete() else avatarFile().writeBytes(bytes)
}

actual fun loadAvatar(): ByteArray? = avatarFile().takeIf { it.exists() }?.readBytes()

private var photoLauncher: ((Unit) -> Unit)? = null
private var photoResult: ((ByteArray, String) -> Unit)? = null
private var photoError: ((String) -> Unit)? = null

fun initPartnerPhotoPicker(activity: ComponentActivity) {
    val launcher = activity.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val mime = activity.contentResolver.getType(uri) ?: "image/jpeg"
            val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Не удалось прочитать фотографию")
            photoResult?.invoke(bytes, mime)
        }.onFailure { photoError?.invoke(it.message ?: "Не удалось открыть фотографию") }
    }
    photoLauncher = { launcher.launch("image/*") }
}

actual fun pickPhoto(onResult: (ByteArray, String) -> Unit, onError: (String) -> Unit) {
    photoResult = onResult
    photoError = onError
    photoLauncher?.invoke(Unit) ?: onError("Выбор фото пока недоступен")
}

actual fun shareFile(bytes: ByteArray, fileName: String, mimeType: String) {
    runCatching {
        val file = File(appContext.cacheDir, fileName).apply { writeBytes(bytes) }
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", file)
        appContext.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

actual fun shareText(text: String) {
    runCatching {
        appContext.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

actual fun loadPartnerLanguage(): String =
    appContext.getSharedPreferences("partner_ui", Context.MODE_PRIVATE).getString("language", "RU") ?: "RU"

actual fun savePartnerLanguage(value: String) {
    appContext.getSharedPreferences("partner_ui", Context.MODE_PRIVATE).edit().putString("language", value).apply()
}
