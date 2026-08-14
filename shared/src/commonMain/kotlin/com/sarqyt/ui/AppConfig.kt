package com.sarqyt.ui

/**
 * Конфигурация, которую задаёт хост-приложение до первого кадра.
 * На Android значения приходят из BuildConfig, на iOS — из Info.plist.
 */
object AppConfig {
    /**
     * Базовый адрес API.
     *
     * На эмуляторе Android хост-машина видна как 10.0.2.2, на симуляторе iOS —
     * как localhost. Для реального устройства и прода задаётся через
     * API_BASE_URL в local.properties или переменной окружения CI.
     */
    var apiBaseUrl: String = ""

    /**
     * Ссылка оплаты Kaspi для устаревшего клиентского флоу.
     * Теперь платёж инициирует сервер, поэтому поле нужно только
     * сборкам, собранным без бэкенда.
     */
    var kaspiPayUrl: String = ""

    /** Есть ли у приложения сервер. Без него показываем понятную ошибку. */
    val hasBackend: Boolean get() = apiBaseUrl.isNotBlank()
}
