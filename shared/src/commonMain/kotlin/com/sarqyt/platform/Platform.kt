package com.sarqyt.platform

/** Открывает ссылку во внешнем браузере/приложении (Intent на Android, UIApplication на iOS). */
expect fun openUrl(url: String)

/**
 * Абсолютный путь к файлу настроек DataStore.
 * Android — каталог данных приложения, iOS — Application Support.
 */
expect fun dataStoreFilePath(): String

/**
 * Открывает точку на карте в приложении, которым человек пользуется.
 *
 * Адрес в карточке — единственное, что говорит, куда идти за боксом, и
 * переписывать его руками в 2ГИС никто не станет. На Android уходит
 * `geo:`, и система сама предлагает 2ГИС, Яндекс или Google — тот, что
 * стоит у человека; на iOS открывается Apple Maps, которая есть всегда.
 *
 * @param label подпись точки: название заведения, а не «сюда»
 */
expect fun openMap(lat: Double, lng: Double, label: String)

/**
 * Процент-кодирование для адресной строки.
 *
 * Своё, а не платформенное: название заведения уезжает в ссылку карты
 * на обеих платформах, а «Кафе «Неделька»» без кодирования ломает URL
 * на первом же пробеле.
 */
internal fun String.urlEncoded(): String = buildString {
    for (byte in this@urlEncoded.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        if (char.isLetterOrDigit() && code < 0x80 || char in "-_.~") {
            append(char)
        } else {
            append('%').append(code.toString(16).uppercase().padStart(2, '0'))
        }
    }
}

/**
 * Текущее время в секундах эпохи UTC.
 *
 * Нужно сроку службы карточки: список боксов живёт в памяти приложения
 * между запросами каталога, и просроченное из него убирается по часам,
 * а не по факту следующего ответа сервера. Общего источника времени в
 * Kotlin здесь нет, поэтому каждая платформа берёт свои часы.
 */
expect fun nowEpochSeconds(): Long

/**
 * Фото профиля живёт только на устройстве: на сервере поля для него нет,
 * а байты с камеры слишком велики для файла настроек. `null` — удалить.
 */
expect fun saveAvatar(bytes: ByteArray?)
expect fun loadAvatar(): ByteArray?

/** Системный выбор фотографии; возвращает сжатые/исходные байты и MIME. */
expect fun pickPhoto(onResult: (ByteArray, String) -> Unit, onError: (String) -> Unit = {})

/** Сохраняет файл во временный каталог и открывает системный Share Sheet. */
expect fun shareFile(bytes: ByteArray, fileName: String, mimeType: String)

/** Системное «Поделиться» с готовым текстом: ссылка на приложение, состав корзины. */
expect fun shareText(text: String)

expect fun loadPartnerLanguage(): String
expect fun savePartnerLanguage(value: String)
