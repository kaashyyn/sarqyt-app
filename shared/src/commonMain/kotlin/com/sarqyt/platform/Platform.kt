package com.sarqyt.platform

/** Открывает ссылку во внешнем браузере/приложении (Intent на Android, UIApplication на iOS). */
expect fun openUrl(url: String)

/**
 * Абсолютный путь к файлу настроек DataStore.
 * Android — каталог данных приложения, iOS — Application Support.
 */
expect fun dataStoreFilePath(): String
