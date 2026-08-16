package com.sarqyt.server

import com.sarqyt.api.AdminPaths
import com.sarqyt.api.isValidAdminSlug

/**
 * Конфигурация сервера. Всё через переменные окружения — Cloud Run
 * отдаёт секреты именно так, и ничего не приходится держать в репозитории.
 */
data class Config(
    val port: Int,
    val databaseUrl: String,
    val databaseUser: String,
    val databasePassword: String,
    val jwtSecret: String,
    val jwtIssuer: String,
    val jwtTtlDays: Long,
    /** Токен кабинета живёт часами, а не днями: планшет стоит в зале. */
    val jwtMerchantTtlHours: Long,
    /**
     * Пароль админ-панели (/admin). Пустой — панель выключена целиком:
     * лучше её отсутствие, чем вход по пустой строке.
     */
    val adminPassword: String,
    /**
     * Секретный сегмент адреса панели: она живёт на `/<этот сегмент>`,
     * а не на `/admin`. Значение не попадает ни в репозиторий, ни в JS.
     */
    val adminPath: String,
    /** Сессия админки короче кабинетной: панель открывают с телефона. */
    val jwtAdminTtlHours: Long,
    /** Пока нет ни договора с SMS-провайдером, ни Telegram — код печатается в лог сервера. */
    val smsSimulated: Boolean,
    /**
     * Токен Telegram Gateway API (gatewayapi.telegram.org). Задан — код
     * входа уходит человеку в Telegram на его номер, и это уже боевая
     * доставка со всеми требованиями к секретам.
     */
    val telegramToken: String,
    /** Имя отправителя, если у аккаунта Gateway подтверждён свой канал. */
    val telegramSender: String,
    /** Ключ Resend. Пустой — почта не подключена, код останется в логе. */
    val emailApiKey: String,
    /**
     * Отправитель писем: `Sarqyt App <noreply@sarqytapp.com>`. Домен должен
     * быть подтверждён у провайдера, иначе письма уйдут в спам или не уйдут
     * вовсе — код входа в спаме равносилен неработающему входу.
     */
    val emailFrom: String,
    /**
     * Отдавать ли код входа прямо в ответе API.
     *
     * Это ровно тот переключатель, из-за которого захватить можно было любой
     * аккаунт: зная номер, атакующий получал код тем же запросом, которым его
     * заказывал. Включать можно только на локальной машине.
     */
    val smsCodeInResponse: Boolean,
    /** Пока нет договора эквайринга с Kaspi — платёж подтверждается сразу. */
    val paymentsSimulated: Boolean,
    /**
     * Оплата через удалённый счёт Kaspi Pay: счёт выставляет человек
     * из приложения на телефоне, сервер узнаёт об оплате из админки.
     *
     * Отдельный флаг, а не переиспользованный [paymentsSimulated]:
     * тот создаёт заказ, не взяв денег вовсе, и спутать эти два
     * состояния — значит раздавать боксы бесплатно.
     */
    val paymentsManual: Boolean,
    val kaspiWebhookSecret: String,
    val seedOnStart: Boolean,
    val corsHosts: List<String>,
    /**
     * Ключ HMAC для кодов: коды входа, коды кабинетов заведений, пароль админки.
     *
     * Отдельно от [jwtSecret] намеренно. Раньше это был один и тот же ключ,
     * и ротация JWT_SECRET — то, что делают в спешке после утечки токенов —
     * мгновенно ломала вход во все кабинеты: хэши в `login_code_hash`
     * посчитаны старым ключом, а пересчитать их не из чего, открытых кодов
     * в базе нет. По умолчанию равен jwtSecret, чтобы существующие хэши
     * продолжили работать до явной установки CODE_HMAC_KEY.
     */
    val codeHmacKey: String,
    /**
     * Осознанное разрешение работать наружу с симуляциями.
     *
     * Без него публичный сервер с PAYMENTS_SIMULATED=true не поднимется:
     * такой сервер раздаёт заказы с кодами выдачи, не взяв денег, — это
     * состояние должно быть выбрано человеком, а не унаследовано из
     * дефолтов, о которых все забыли.
     */
    val allowDemoMode: Boolean,
    /**
     * Публичный адрес сайта, без хвостового слэша. В него зашивается QR
     * выдачи, который заведение печатает и клеит на кассу: домен нельзя
     * вывести из запроса, потому что запрос приходит из кабинета, а
     * сканировать код будет чужой телефон.
     */
    val publicSiteUrl: String,
) {
    /**
     * Боевой режим — это когда хоть что-то работает по-настоящему.
     *
     * Раньше здесь было `&&`, и режим «SMS настоящие, оплата симулируется»
     * (ровно тот, через который проходит запуск) не считался боевым: сервер
     * стартовал с отладочным ключом подписи из открытого репозитория и без
     * секрета вебхука. Одного включённого боевого канала достаточно, чтобы
     * требовать настоящие секреты.
     */
    val isProduction: Boolean get() = !codeDeliverySimulated || !paymentsSimulated

    /**
     * Сервер выставлен наружу.
     *
     * Признак — заданный список CORS-хостов или включённая админка: ни того,
     * ни другого не настраивают на ноутбуке. Нужен отдельно от [isProduction],
     * потому что тот считается по боевым каналам: сервер с обеими симуляциями
     * не считался боевым, и на нём молча отключалась вся проверка ниже —
     * требование настоящего ключа подписи, непустого CORS и выключенного
     * посева демо-данными.
     */
    val isPublicDeployment: Boolean get() = corsHosts.isNotEmpty() || adminEnabled

    /** Хоть один канал работает понарошку. */
    val isDemoMode: Boolean get() = paymentsSimulated || codeDeliverySimulated

    /** Подключён Telegram Gateway — коды входа уходят через него. */
    val telegramEnabled: Boolean get() = telegramToken.isNotBlank()

    /** Подключена почта — основной канал доставки кода после Telegram. */
    val emailEnabled: Boolean get() = emailApiKey.isNotBlank() && emailFrom.isNotBlank()

    /**
     * Настоящая доставка кода — это либо SMS-провайдер, либо Telegram.
     * `SMS_SIMULATED` остаётся про SMS, но выключать его руками ради
     * Telegram не нужно: канал считается боевым по факту наличия токена.
     */
    val codeDeliverySimulated: Boolean get() = smsSimulated && !telegramEnabled && !emailEnabled

    companion object {
        fun fromEnv(env: (String) -> String? = System::getenv): Config {
            fun str(key: String, default: String) = env(key)?.takeIf { it.isNotBlank() } ?: default
            fun bool(key: String, default: Boolean) =
                env(key)?.takeIf { it.isNotBlank() }?.lowercase() ?.let { it == "true" || it == "1" } ?: default

            val secret = str("JWT_SECRET", DEV_SECRET)

            return Config(
                port = str("PORT", "8080").toInt(),
                // По умолчанию — файловый H2 в режиме совместимости с PostgreSQL:
                // сервер поднимается на голой машине без докера. На проде
                // DATABASE_URL указывает на Cloud SQL.
                databaseUrl = str(
                    "DATABASE_URL",
                    "jdbc:h2:file:./build/sarqyt-db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                ),
                databaseUser = str("DATABASE_USER", "sa"),
                databasePassword = str("DATABASE_PASSWORD", ""),
                jwtSecret = secret,
                jwtIssuer = str("JWT_ISSUER", "sarqyt"),
                jwtTtlDays = str("JWT_TTL_DAYS", "30").toLong(),
                jwtMerchantTtlHours = str("JWT_MERCHANT_TTL_HOURS", "12").toLong(),
                adminPassword = str("ADMIN_PASSWORD", ""),
                adminPath = str("ADMIN_PATH", "").lowercase(),
                jwtAdminTtlHours = str("JWT_ADMIN_TTL_HOURS", "8").toLong(),
                smsSimulated = bool("SMS_SIMULATED", true),
                telegramToken = str("TELEGRAM_GATEWAY_TOKEN", ""),
                telegramSender = str("TELEGRAM_SENDER_USERNAME", ""),
                emailApiKey = str("EMAIL_API_KEY", ""),
                emailFrom = str("EMAIL_FROM", ""),
                smsCodeInResponse = bool("SMS_CODE_IN_RESPONSE", false),
                paymentsSimulated = bool("PAYMENTS_SIMULATED", true),
                paymentsManual = bool("PAYMENTS_MANUAL", false),
                kaspiWebhookSecret = str("KASPI_WEBHOOK_SECRET", ""),
                // По умолчанию false: прод, поднятый без .env, наполнялся демо-заведениями,
                // а вместе с ними — кодами входа в кабинет.
                seedOnStart = bool("SEED_ON_START", false),
                corsHosts = parseCorsHosts(str("CORS_HOSTS", "")),
                codeHmacKey = str("CODE_HMAC_KEY", secret),
                allowDemoMode = bool("ALLOW_DEMO_MODE", false),
                publicSiteUrl = str("PUBLIC_SITE_URL", "https://sarqytapp.com").trimEnd('/'),
            )
        }

        /**
         * Ktor ждёт в [io.ktor.server.plugins.cors.CORSConfig.allowHost] голый хост
         * и падает с `scheme should be specified as a separate parameter`, если
         * передать URL со схемой. Записать в переменную окружения список доменов
         * как `https://sarqytapp.com` — слишком естественная ошибка, чтобы ронять
         * ею прод, поэтому схему и хвост пути срезаем сами.
         */
        internal fun parseCorsHosts(raw: String): List<String> =
            raw.split(",")
                .map { it.trim().substringAfter("://").substringBefore('/').trim() }
                .filter(String::isNotEmpty)

        /**
         * Отладочный секрет. Сервер откажется стартовать с ним, если включён
         * хоть один боевой канал, — иначе на прод легко уехать с подписью,
         * которая лежит в открытом репозитории.
         */
        const val DEV_SECRET = "dev-only-insecure-secret-change-me"

        /** Короткий секрет подбирается офлайн по любому выданному токену. */
        const val MIN_SECRET_LENGTH = 32

        /**
         * Пароль админки короче этого не принимаем: за ним весь список
         * заказов с телефонами покупателей и кнопка бана.
         */
        const val MIN_ADMIN_PASSWORD_LENGTH = 12
    }

    /** Панель работает, только если заданы и пароль, и секретный адрес. */
    val adminEnabled: Boolean get() = adminPassword.isNotBlank() && adminPath.isNotBlank()

    /** Пути панели. Обращаться только когда [adminEnabled]. */
    val adminPaths: AdminPaths get() = AdminPaths(adminPath)

    fun validate() {
        require(!(isProduction && jwtSecret == DEV_SECRET)) {
            "JWT_SECRET не задан, а боевой режим включён. Сгенерируй: openssl rand -base64 36"
        }
        require(!(isProduction && jwtSecret.length < MIN_SECRET_LENGTH)) {
            "JWT_SECRET короче $MIN_SECRET_LENGTH символов — такой подбирается офлайн по любому токену."
        }
        // В ручном режиме вебхука нет вовсе: оплату подтверждает человек
        // в админке, и требовать секрет подписи не от кого.
        require(!(!paymentsSimulated && !paymentsManual && kaspiWebhookSecret.isBlank())) {
            "KASPI_WEBHOOK_SECRET пуст, а оплата боевая: вебхук без проверки подписи — " +
                "открытая дыра для фейковых оплат."
        }
        require(!(smsCodeInResponse && !codeDeliverySimulated)) {
            "SMS_CODE_IN_RESPONSE=true при боевой доставке кода (SMS или Telegram): " +
                "код входа уходил бы всем, кто его запросил."
        }
        require(!(isProduction && smsCodeInResponse)) {
            "SMS_CODE_IN_RESPONSE=true в боевом режиме — это выдача чужого аккаунта по номеру телефона."
        }
        require(!(isProduction && corsHosts.isEmpty())) {
            "CORS_HOSTS пуст в боевом режиме: API отвечал бы любому сайту в браузере. " +
                "Укажи домены явно, например CORS_HOSTS=https://sarqytapp.com"
        }
        // Половина настройки хуже, чем её отсутствие: с паролем, но без
        // секретного адреса панель молча не поднимется, и человек будет
        // считать, что она работает.
        require(!(adminPassword.isNotBlank() && adminPath.isBlank())) {
            "ADMIN_PASSWORD задан, а ADMIN_PATH пуст. Панель живёт по секретному адресу, " +
                "а не на /admin. Сгенерируй: openssl rand -hex 12"
        }
        require(!(adminPath.isNotBlank() && adminPassword.isBlank())) {
            "ADMIN_PATH задан, а ADMIN_PASSWORD пуст — панель без пароля не поднимается."
        }
        require(!(adminPath.isNotBlank() && !isValidAdminSlug(adminPath))) {
            "ADMIN_PATH должен быть от 12 до 64 символов из строчных латинских букв и цифр. " +
                "Сгенерируй: openssl rand -hex 12"
        }
        require(!(adminEnabled && adminPassword.length < MIN_ADMIN_PASSWORD_LENGTH)) {
            "ADMIN_PASSWORD короче $MIN_ADMIN_PASSWORD_LENGTH символов. За админкой заказы " +
                "с телефонами покупателей — такой пароль подберут. Сгенерируй: openssl rand -base64 18"
        }
        require(!(adminEnabled && jwtSecret == DEV_SECRET)) {
            "ADMIN_PASSWORD задан при отладочном JWT_SECRET: токен админки подписывался бы " +
                "ключом из открытого репозитория, и пароль перестал бы что-либо значить."
        }
        require(!(isProduction && seedOnStart)) {
            "SEED_ON_START=true в боевом режиме: витрина наполнится демо-заведениями, " +
                "а их коды входа в кабинет лежат в открытом репозитории."
        }

        // ── Публичный сервер ─────────────────────────────────
        // Эти проверки раньше висели на isProduction и не работали на
        // сервере с обеими симуляциями — то есть ровно там, где боевые
        // требования и нужны: сервер стоял в интернете с полной базой
        // телефонов и без единой из них.
        require(!(isPublicDeployment && jwtSecret == DEV_SECRET)) {
            "Сервер выставлен наружу (задан CORS_HOSTS или включена админка), а JWT_SECRET — " +
                "отладочный ключ из открытого репозитория. Сгенерируй: openssl rand -base64 36"
        }
        require(!(isPublicDeployment && jwtSecret.length < MIN_SECRET_LENGTH)) {
            "JWT_SECRET короче $MIN_SECRET_LENGTH символов на публичном сервере — " +
                "такой подбирается офлайн по любому выданному токену."
        }
        require(!(isPublicDeployment && seedOnStart)) {
            "SEED_ON_START=true на публичном сервере: витрина наполнится демо-заведениями, " +
                "а их коды входа в кабинет лежат в открытом репозитории."
        }
        require(!(isPublicDeployment && smsCodeInResponse)) {
            "SMS_CODE_IN_RESPONSE=true на публичном сервере — это выдача чужого аккаунта " +
                "по одному номеру телефона."
        }
        require(!(adminEnabled && corsHosts.isEmpty())) {
            "Админ-панель включена, а CORS_HOSTS пуст: API отвечал бы любому сайту в браузере. " +
                "Укажи домены явно, например CORS_HOSTS=https://sarqytapp.com"
        }
        // Демо-режим наружу — только осознанно. Такой сервер отдаёт коды
        // выдачи, не взяв денег, и пишет коды входа в лог контейнера;
        // унаследовать это состояние из дефолтов нельзя. Проверка идёт
        // последней: сначала должны сработать более конкретные — про
        // ключ подписи, секрет вебхука и формат адреса панели.
        require(!(isPublicDeployment && isDemoMode && !allowDemoMode)) {
            buildString {
                append("Сервер выставлен наружу, но работает понарошку: ")
                if (paymentsSimulated) append("оплата симулируется (заказ с кодом выдачи создаётся без денег)")
                if (paymentsSimulated && codeDeliverySimulated) append(", ")
                if (codeDeliverySimulated) append("код входа пишется в лог контейнера, а не пользователю")
                append(". Подключи оплату (PAYMENTS_MANUAL=true для счетов Kaspi Pay ")
                append("или эквайринг) и EMAIL_API_KEY — либо, если это осознанно ")
                append("(витрина до запуска), поставь ALLOW_DEMO_MODE=true в .env.")
            }
        }
    }
}
