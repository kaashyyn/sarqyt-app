package com.sarqyt.server

import java.security.SecureRandom
import java.util.Base64
import com.sarqyt.api.AdminPaths
import com.sarqyt.api.isValidAdminSlug
import com.sarqyt.server.security.Totp
import com.sarqyt.server.service.KaspiShopClient
import com.sarqyt.server.service.IPayClient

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
    /**
     * Токен кабинета живёт неделю: кассир не должен вводить код с почты
     * посреди смены. Дольше покупательских 30 дней держать не стоит —
     * планшет стоит в зале и уходит из рук вместе с персоналом.
     */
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
    /**
     * Сколько инстансов сервера поднято за балансировщиком.
     *
     * Существует ровно ради одной проверки в [validate]. RateLimiter хранит
     * счётчики в памяти процесса, поэтому при N инстансах каждый лимит
     * фактически умножается на N: подбор кода входа с лимитом «30 попыток
     * за 10 минут» на трёх инстансах получает 90. Это отказ защиты, который
     * ничем себя не проявляет — ни ошибкой, ни записью в логе, — и заметить
     * его можно только по успешному захвату аккаунта.
     *
     * Поэтому масштабирование должно ломать старт, а не тишину.
     */
    val serverInstances: Int,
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
    /**
     * Токен бота (Bot API), через которого ведётся вечерняя работа с
     * телефона: очередь выплат, реестр и возвраты.
     *
     * Это другой токен и другой API, чем [telegramToken]: тот — Gateway
     * для кодов входа. Пусто — бот не поднимается вовсе, и сервер об
     * этом говорит в логе, а не делает вид, что всё работает.
     */
    val telegramBotToken: String,
    /**
     * Чаты, которым бот подчиняется. Все остальные для него не существуют.
     *
     * Список, а не один чат: телефон теряют, а выплаты ждать не умеют.
     * Пустой список при заданном токене — ошибка конфигурации: бот, у
     * которого нет хозяина, отвечает первому написавшему.
     */
    val telegramBotAdmins: Set<Long>,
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
    /**
     * Боевая интеграция с Kaspi включена.
     *
     * Отдельный флаг от [paymentsSimulated] и [paymentsManual]: те
     * описывают, как заказ становится оплаченным, а этот — есть ли у нас
     * вообще доступ к API провайдера. Включённый без реквизитов, он роняет
     * старт: сервер, который принимает заказы и не умеет брать деньги,
     * хуже упавшего — он копит долги перед заведениями.
     */
    val kaspiEnabled: Boolean,
    /** Базовый адрес API Kaspi. Выдаётся вместе с договором. */
    val kaspiApiUrl: String,
    /** Идентификатор точки. */
    val kaspiMerchantId: String,
    val kaspiClientId: String,
    /**
     * Секрет клиента. В логи не попадает никогда — ни целиком,
     * ни частями: см. [toString].
     */
    val kaspiClientSecret: String,
    /**
     * Сверка оплат с заказами Магазина на Kaspi.kz.
     *
     * Отдельно от [kaspiEnabled]: тот про эквайринг, которого у нас нет,
     * а это — про открытый API Магазина, где заказы только читаются.
     * Включённая сверка не отменяет ручной режим, а избавляет от кнопки
     * «оплата пришла», когда продажа прошла через Магазин.
     */
    val kaspiShopEnabled: Boolean,
    /** Токен из кабинета продавца: Настройки → Токен API. */
    val kaspiShopToken: String,
    /** База API Магазина. Меняется только в тестах. */
    val kaspiShopApiUrl: String,
    /**
     * QR-оплата Kaspi через шлюз I-Pay — основной способ приёма денег.
     *
     * Шлюз держит сессию кассира Kaspi Pay и от его имени создаёт QR:
     * покупатель получает ссылку `pay.kaspi.kz/pay/…` и платит сам, без
     * человека у кассы. Деньги при этом идут на счёт ИП напрямую — шлюз
     * их не касается.
     *
     * Отдельно от [kaspiEnabled]: тот про эквайринг по договору, которого
     * у нас нет. Включённый без ключа и секрета вебхука — сервер, который
     * принимает заказы и не умеет брать за них деньги, поэтому
     * [validate] такой старт не пропускает.
     */
    val ipayEnabled: Boolean,
    /** База Integration API. Меняется только в тестах и при смене версии. */
    val ipayApiUrl: String,
    /**
     * Ключ проекта (`kpa_live_…`) из дашборда I-Pay.
     *
     * Это доступ к созданию платежей и ко всей истории операций, поэтому
     * в логи не попадает никогда — ни целиком, ни частями: см. [toString].
     */
    val ipayApiKey: String,
    /**
     * Касса, от имени которой выставляются платежи.
     *
     * Пусто допустимо: пока касса в проекте одна, шлюз выбирает её сам.
     * Как только касс станет больше, без явного значения он ответит
     * `CASHIER_ID_REQUIRED`, и оплата уйдёт в ручной режим.
     */
    val ipayCashierId: String,
    /** Секрет подписи вебхука I-Pay. Без него оплату подделает любой. */
    val ipayWebhookSecret: String,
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
     * Осознанное разрешение работать наружу с симуляцией доставки кода.
     *
     * Симуляция оплаты на публичном сервере запрещена безусловно: этот
     * флаг оставлен только для закрытой витрины до подключения доставки.
     */
    val allowDemoMode: Boolean,
    /**
     * Публичный адрес сайта, без хвостового слэша. В него зашивается QR
     * выдачи, который заведение печатает и клеит на кассу: домен нельзя
     * вывести из запроса, потому что запрос приходит из кабинета, а
     * сканировать код будет чужой телефон.
     */
    val publicSiteUrl: String,
    /**
     * Каталог с загруженными фотографиями. В контейнере это том, иначе
     * первый же передеплой уносил бы все картинки заведений.
     */
    val mediaDir: String,
    /**
     * Корни НУЦ для локального режима SIGEX_ENABLED=false.
     * Без корней локальное подписание недоступно.
     */
    val ncaTrustDir: String,
    /**
     * Шрифт с кириллицей для PDF договора. Пусто — берётся системный:
     * в образе стоит DejaVu, на ноутбуке разработчика найдётся свой.
     */
    val contractFont: String,
    /** Куда присылать второй экземпляр подписанного договора. */
    val legalEmail: String,
    /** Use SIGEX for QR signing and certificate verification, including GOST and OCSP. */
    val sigexEnabled: Boolean = true,
    /** Отдельный аккаунт App Review с постоянным шестизначным кодом. */
    val appReviewEmail: String = "",
    /** Секрет задаётся только в окружении прод-сервера и в App Store Connect. */
    val appReviewCode: String = "",
    /** Separate mailbox challenge after the administrator password. */
    val adminMfaEmail: String = "",
    /**
     * Секрет TOTP администратора (Base32) — код из Google Authenticator
     * вторым фактором после пароля. Если задан, письмо с кодом больше
     * не отправляется: приложение на телефоне не зависит ни от почты,
     * ни от Resend.
     */
    val adminTotpSecret: String = "",
    /**
     * Куда `/go/<код>` отправляет Android.
     *
     * К адресу дописывается `&referrer=<код>` — именно этот параметр Play
     * сохраняет и отдаёт приложению через Install Referrer API после
     * установки. Без него ссылка блогера работает, но кто привёл человека,
     * узнать будет неоткуда.
     */
    val playStoreUrl: String = "",
    /**
     * Куда `/go/<код>` отправляет iOS.
     *
     * Кода в адресе нет и быть не может: Apple не сохраняет источник
     * установки и приложению его не отдаёт. На iOS блогера называет
     * промокод, который человек вводит руками, — см. docs/REFERRALS.md.
     *
     * Пустая строка допустима и означает «стора нет»: тогда айфон видит
     * ту же страницу с QR, что и компьютер. Это лучше ссылки в никуда,
     * если приложение вдруг снимут с публикации.
     */
    val appStoreUrl: String = "",
    /**
     * Последняя версия клиента, выложенная в магазины.
     *
     * Задаётся руками при релизе, а не берётся из сборки сервера: сервер
     * выкатывается чаще приложения, и его собственный номер к версии
     * в App Store отношения не имеет. Пусто — приложение об обновлении молчит.
     */
    val latestAppVersion: String = "",
    /** null — старый общий параметр; пусто — проверка платформы выключена. */
    val latestIosAppVersion: String? = null,
    val minIosAppVersion: String? = null,
    val latestAndroidAppVersion: String? = null,
    val minAndroidAppVersion: String? = null,
    /** Минимумы и последняя Android-версия кабинета Sarqyt Partner. */
    val minPartnerIosAppVersion: String? = null,
    val minPartnerAndroidAppVersion: String? = null,
    val latestPartnerAndroidAppVersion: String? = null,
    /**
     * Версия, ниже которой клиента не пускают дальше экрана обновления.
     *
     * Пусто по умолчанию, и менять это стоит только когда старая сборка
     * действительно перестала работать: обязательное обновление выключает
     * приложение у человека, который, может быть, стоит в этот момент
     * у кассы с боксом.
     */
    val minAppVersion: String = "",
    /** «Что нового» на трёх языках; в переменной окружения пункты разделены `|`. */
    val appUpdateNotesRu: List<String> = emptyList(),
    val appUpdateNotesKz: List<String> = emptyList(),
    val appUpdateNotesEn: List<String> = emptyList(),
    /** Локальный временный ключ; на публичном сервере требуется JWT_SECRET. */
    val jwtSecretGenerated: Boolean = false,
    /** Подтверждённая оценка CO₂ на бокс; 0 означает, что оценка не задана. */
    val orderSavedCo2Kg: Float = 0f,
    /**
     * Client ID из Google Auth Platform, которым разрешено выпускать токены
     * входа: iOS-клиент (SDK на айфоне) и Web-клиент (на него выписывает
     * токен Credential Manager на Android). Задаётся только в окружении
     * (GOOGLE_CLIENT_IDS через запятую), в коде значений нет. Пусто — кнопка
     * Google на сервере выключена. Секрет Web-клиента серверу не нужен.
     */
    val googleClientIds: List<String> = emptyList(),
    /** APPLE_CLIENT_IDS: Bundle ID (и Services ID для веба), на который Apple выписывает токен. */
    val appleClientIds: List<String> = emptyList(),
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

    /**
     * Бот поднимается: есть и токен, и хотя бы один чат, которому он
     * подчиняется. Токен без списка чатов — не полработы, а открытый
     * доступ к выплатам, поэтому бот в этом случае не стартует.
     */
    val telegramBotEnabled: Boolean get() = telegramBotToken.isNotBlank() && telegramBotAdmins.isNotEmpty()

    /** Подключена почта — основной канал доставки кода после Telegram. */
    val emailEnabled: Boolean get() = emailApiKey.isNotBlank() && emailFrom.isNotBlank()

    /**
     * Настоящая доставка кода — это либо SMS-провайдер, либо Telegram.
     * `SMS_SIMULATED` остаётся про SMS, но выключать его руками ради
     * Telegram не нужно: канал считается боевым по факту наличия токена.
     */
    val codeDeliverySimulated: Boolean get() = smsSimulated && !telegramEnabled && !emailEnabled

    companion object {
        // One unpredictable key per process. Never persisted or logged.
        private val localJwtSecret: String by lazy {
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                ByteArray(48).also { SecureRandom().nextBytes(it) },
            )
        }

        fun fromEnv(env: (String) -> String? = System::getenv): Config {
            fun str(key: String, default: String) = env(key)?.takeIf { it.isNotBlank() } ?: default
            fun bool(key: String, default: Boolean) =
                env(key)?.takeIf { it.isNotBlank() }?.lowercase() ?.let { it == "true" || it == "1" } ?: default

            val configuredSecret = env("JWT_SECRET")?.takeIf { it.isNotBlank() }
            val secret = configuredSecret ?: localJwtSecret

            return Config(
                jwtSecretGenerated = configuredSecret == null,
                orderSavedCo2Kg = str("ORDER_SAVED_CO2_KG", "0").toFloat(),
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
                jwtMerchantTtlHours = str("JWT_MERCHANT_TTL_HOURS", "168").toLong(),
                adminPassword = str("ADMIN_PASSWORD", ""),
                adminPath = str("ADMIN_PATH", "").lowercase(),
                jwtAdminTtlHours = str("JWT_ADMIN_TTL_HOURS", "8").toLong(),
                serverInstances = str("SERVER_INSTANCES", "1").toInt(),
                smsSimulated = bool("SMS_SIMULATED", true),
                telegramToken = str("TELEGRAM_GATEWAY_TOKEN", ""),
                telegramSender = str("TELEGRAM_SENDER_USERNAME", ""),
                telegramBotToken = str("TELEGRAM_BOT_TOKEN", ""),
                telegramBotAdmins = str("TELEGRAM_BOT_ADMINS", "")
                    .split(',', ' ', ';')
                    .mapNotNull { it.trim().toLongOrNull() }
                    .toSet(),
                emailApiKey = str("EMAIL_API_KEY", ""),
                emailFrom = str("EMAIL_FROM", ""),
                smsCodeInResponse = bool("SMS_CODE_IN_RESPONSE", false),
                paymentsSimulated = bool("PAYMENTS_SIMULATED", true),
                paymentsManual = bool("PAYMENTS_MANUAL", false),
                kaspiWebhookSecret = str("KASPI_WEBHOOK_SECRET", ""),
                kaspiEnabled = bool("KASPI_ENABLED", false),
                kaspiApiUrl = str("KASPI_API_URL", "").trimEnd('/'),
                kaspiMerchantId = str("KASPI_MERCHANT_ID", ""),
                kaspiClientId = str("KASPI_CLIENT_ID", ""),
                kaspiClientSecret = str("KASPI_CLIENT_SECRET", ""),
                kaspiShopEnabled = bool("KASPI_SHOP_ENABLED", false),
                kaspiShopToken = str("KASPI_SHOP_TOKEN", ""),
                kaspiShopApiUrl = str("KASPI_SHOP_API_URL", KaspiShopClient.DEFAULT_BASE_URL).trimEnd('/'),
                ipayEnabled = bool("IPAY_ENABLED", false),
                ipayApiUrl = str("IPAY_API_URL", IPayClient.DEFAULT_BASE_URL).trimEnd('/'),
                ipayApiKey = str("IPAY_API_KEY", ""),
                ipayCashierId = str("IPAY_CASHIER_ID", ""),
                ipayWebhookSecret = str("IPAY_WEBHOOK_SECRET", ""),
                // По умолчанию false: прод, поднятый без .env, наполнялся демо-заведениями,
                // а вместе с ними — кодами входа в кабинет.
                seedOnStart = bool("SEED_ON_START", false),
                corsHosts = parseCorsHosts(str("CORS_HOSTS", "")),
                codeHmacKey = str("CODE_HMAC_KEY", secret),
                allowDemoMode = bool("ALLOW_DEMO_MODE", false),
                publicSiteUrl = str("PUBLIC_SITE_URL", "https://sarqytapp.com").trimEnd('/'),
                mediaDir = str("MEDIA_DIR", "data/media"),
                ncaTrustDir = str("NCA_TRUST_DIR", "data/nca-roots"),
                contractFont = str("CONTRACT_FONT", ""),
                legalEmail = str("LEGAL_EMAIL", "info@sarqytapp.com"),
                sigexEnabled = bool("SIGEX_ENABLED", true),
                appReviewEmail = str("APP_REVIEW_EMAIL", "").trim().lowercase(),
                appReviewCode = str("APP_REVIEW_CODE", "").trim(),
                adminMfaEmail = str("ADMIN_MFA_EMAIL", "").trim().lowercase(),
                adminTotpSecret = Totp.normalizeSecret(str("ADMIN_TOTP_SECRET", "")),
                playStoreUrl = str("PLAY_STORE_URL", DEFAULT_PLAY_STORE_URL).trim(),
                appStoreUrl = str("APP_STORE_URL", DEFAULT_APP_STORE_URL).trim(),
                latestAppVersion = str("LATEST_APP_VERSION", "").trim(),
                latestIosAppVersion = env("LATEST_IOS_APP_VERSION")?.trim(),
                minIosAppVersion = env("MIN_IOS_APP_VERSION")?.trim(),
                latestAndroidAppVersion = env("LATEST_ANDROID_APP_VERSION")?.trim(),
                minAndroidAppVersion = env("MIN_ANDROID_APP_VERSION")?.trim(),
                minPartnerIosAppVersion = env("MIN_PARTNER_IOS_APP_VERSION")?.trim(),
                minPartnerAndroidAppVersion = env("MIN_PARTNER_ANDROID_APP_VERSION")?.trim(),
                latestPartnerAndroidAppVersion = env("LATEST_PARTNER_ANDROID_APP_VERSION")?.trim(),
                minAppVersion = str("MIN_APP_VERSION", "").trim(),
                appUpdateNotesRu = parseUpdateNotes(str("APP_UPDATE_NOTES_RU", "")),
                appUpdateNotesKz = parseUpdateNotes(str("APP_UPDATE_NOTES_KZ", "")),
                appUpdateNotesEn = parseUpdateNotes(str("APP_UPDATE_NOTES_EN", "")),
                googleClientIds = parseList(str("GOOGLE_CLIENT_IDS", "")),
                appleClientIds = parseList(str("APPLE_CLIENT_IDS", "")),
            )
        }

        /**
         * Ktor ждёт в [io.ktor.server.plugins.cors.CORSConfig.allowHost] голый хост
         * и падает с `scheme should be specified as a separate parameter`, если
         * передать URL со схемой. Записать в переменную окружения список доменов
         * как `https://sarqytapp.com` — слишком естественная ошибка, чтобы ронять
         * ею прод, поэтому схему и хвост пути срезаем сами.
         */
        internal fun parseList(raw: String): List<String> =
            raw.split(",").map(String::trim).filter(String::isNotEmpty)

        internal fun parseCorsHosts(raw: String): List<String> =
            raw.split(",")
                .map { it.trim().substringAfter("://").substringBefore('/').trim() }
                .filter(String::isNotEmpty)

        /**
         * Отладочный секрет. Сервер откажется стартовать с ним, если включён
         * хоть один боевой канал, — иначе на прод легко уехать с подписью,
         * которая лежит в открытом репозитории.
         */
        /** Старое небезопасное значение: сохраняется только для запрета при валидации. */
        const val DEV_SECRET = "dev-only-insecure-secret-change-me" // hardcode-ok: запрещённое значение, не ключ

        /**
         * Пароли БД, которые видны в открытом репозитории или подбираются
         * первыми. Локальный docker-compose.yml подставляет первый из них,
         * поэтому на боевом или публичном сервере они запрещены.
         */
        val KNOWN_DB_PASSWORDS = setOf("sarqyt-local", "sarqyt", "postgres", "password") // hardcode-ok: запрещённые значения, не ключи

        /** Короткий секрет подбирается офлайн по любому выданному токену. */
        const val MIN_SECRET_LENGTH = 32

        /**
         * Пароль админки короче этого не принимаем: за ним весь список
         * заказов с телефонами покупателей и кнопка бана.
         */
        const val MIN_ADMIN_PASSWORD_LENGTH = 12

        /**
         * Страница приложения в Play. Идентификатор совпадает с
         * `applicationId` в androidApp/build.gradle.kts — разъехаться они
         * не могут молча: по неверному адресу Play отдаёт 404, и это
         * видно на первом же переходе.
         */
        const val DEFAULT_PLAY_STORE_URL =
            "https://play.google.com/store/apps/details?id=com.sarqytapp"

        /**
         * Страница приложения в App Store.
         *
         * Тот же адрес зашит в подвал сайта (`webApp/…/web/Header.kt`).
         * Держать его дефолтом здесь, а не только в `.env`, — чтобы
         * ссылки блогеров работали на сервере, поднятом без этой
         * переменной: забытая строка в окружении не должна тихо
         * превращать переход с айфона в страницу-заглушку.
         */
        const val DEFAULT_APP_STORE_URL =
            "https://apps.apple.com/kz/app/sarqyt-app/id6803882511"

        /**
         * «Что нового» из переменной окружения: пункты через `|`.
         *
         * Разделитель именно вертикальная черта, а не запятая: в пункте
         * вроде «Брони, страницы заведений» запятая — часть текста, и по
         * ней список развалился бы на середине фразы.
         */
        internal fun parseUpdateNotes(raw: String): List<String> =
            raw.split('|').map { it.trim() }.filter { it.isNotBlank() }
    }

    /** Панель работает, только если заданы и пароль, и секретный адрес. */
    val adminEnabled: Boolean get() = adminPassword.isNotBlank() && adminPath.isNotBlank()

    /**
     * Печать конфигурации без секретов.
     *
     * data class по умолчанию печатает все поля, и один `log.info("$config")`
     * клал бы в лог ключ подписи JWT и секрет клиента Kaspi разом.
     */
    override fun toString(): String =
        "Config(port=$port, db=${databaseUrl.substringBefore('?')}, isProduction=$isProduction, " +
            "paymentsSimulated=$paymentsSimulated, paymentsManual=$paymentsManual, " +
            "kaspiEnabled=$kaspiEnabled, kaspiShopEnabled=$kaspiShopEnabled, ipayEnabled=$ipayEnabled, " +
            "adminEnabled=$adminEnabled, instances=$serverInstances, " +
            "corsHosts=$corsHosts, секреты скрыты)"

    /** Второй фактор админки — код из приложения-аутентификатора. */
    val adminTotpEnabled: Boolean get() = adminTotpSecret.isNotBlank()

    /** Хоть какой-то второй фактор после пароля включён. */
    val adminMfaEnabled: Boolean get() = adminTotpEnabled || adminMfaEmail.isNotBlank()

    /** Пути панели. Обращаться только когда [adminEnabled]. */
    val adminPaths: AdminPaths get() = AdminPaths(adminPath)

    fun validate() {
        require(orderSavedCo2Kg.isFinite() && orderSavedCo2Kg >= 0f) {
            "ORDER_SAVED_CO2_KG должен быть конечным неотрицательным числом."
        }
        require(appReviewEmail.isBlank() == appReviewCode.isBlank()) {
            "APP_REVIEW_EMAIL и APP_REVIEW_CODE должны быть заданы вместе."
        }
        require(appReviewEmail.isBlank() || (appReviewEmail.contains('@') && appReviewCode.length == 6 && appReviewCode.all(Char::isDigit))) {
            "APP_REVIEW_CODE должен состоять ровно из 6 цифр, а APP_REVIEW_EMAIL должен быть адресом почты."
        }
        // Лимиты частоты живут в памяти процесса (RateLimiter). Второй
        // инстанс делит каждый лимит на число инстансов и делает это молча:
        // защита от перебора кода входа деградирует, а признаков нет.
        // Пусть лучше не поднимется сервер, чем беззвучно ослабнет вход.
        require(serverInstances == 1) {
            "SERVER_INSTANCES=$serverInstances, а лимиты частоты хранятся в памяти процесса: " +
                "при $serverInstances инстансах каждый лимит фактически умножается на $serverInstances " +
                "(подбор кода входа получает в $serverInstances раз больше попыток). " +
                "Перенеси RateLimiter в общее хранилище (Redis) перед горизонтальным масштабированием."
        }
        require(jwtSecret != DEV_SECRET) {
            "JWT_SECRET равен отладочному значению из открытого репозитория — с ним подделывается " +
                "любой токен входа. Оставь JWT_SECRET пустым: локально ключ сгенерируется сам."
        }
        require(!((isProduction || isPublicDeployment) && databasePassword in KNOWN_DB_PASSWORDS)) {
            "DATABASE_PASSWORD — известное значение из открытого репозитория. " +
                "Сгенерируй новый: openssl rand -base64 24, и смени его в Postgres."
        }
        require(!(isProduction && (jwtSecretGenerated || jwtSecret == DEV_SECRET))) {
            "JWT_SECRET не задан, а боевой режим включён. Сгенерируй: openssl rand -base64 36"
        }
        require(!(isProduction && jwtSecret.length < MIN_SECRET_LENGTH)) {
            "JWT_SECRET короче $MIN_SECRET_LENGTH символов — такой подбирается офлайн по любому токену."
        }
        // В ручном режиме вебхука нет вовсе: оплату подтверждает человек
        // в админке, и требовать секрет подписи не от кого. У QR-оплаты
        // вебхук свой, и секрет к нему — IPAY_WEBHOOK_SECRET: указывать
        // тут на KASPI_WEBHOOK_SECRET значило бы посылать чинить не то.
        require(!(!paymentsSimulated && !paymentsManual && !ipayEnabled && kaspiWebhookSecret.isBlank())) {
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
        require(!(adminEnabled && (jwtSecretGenerated || jwtSecret == DEV_SECRET))) {
            "ADMIN_PASSWORD задан без постоянного безопасного JWT_SECRET. Задайте JWT_SECRET явно."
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
        require(!(isPublicDeployment && (jwtSecretGenerated || jwtSecret == DEV_SECRET))) {
            "Сервер выставлен наружу (задан CORS_HOSTS или включена админка), а JWT_SECRET — " +
                "временный или небезопасный ключ. Сгенерируй: openssl rand -base64 36"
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
        // ── Kaspi ────────────────────────────────────────────
        // Включённая интеграция без реквизитов — это сервер, который
        // принимает заказы и не может выставить счёт. Падать на старте
        // честнее, чем выяснять это на первом покупателе.
        require(!(kaspiEnabled && kaspiApiUrl.isBlank())) {
            "KASPI_ENABLED=true, но KASPI_API_URL пуст. Адрес выдаёт Kaspi вместе с договором."
        }
        require(!(kaspiEnabled && kaspiMerchantId.isBlank())) {
            "KASPI_ENABLED=true, но KASPI_MERCHANT_ID пуст: без идентификатора точки платежи не привязать."
        }
        require(!(kaspiEnabled && (kaspiClientId.isBlank() || kaspiClientSecret.isBlank()))) {
            "KASPI_ENABLED=true, но KASPI_CLIENT_ID/KASPI_CLIENT_SECRET пусты — API Kaspi не ответит."
        }
        require(!(kaspiEnabled && kaspiWebhookSecret.isBlank())) {
            "KASPI_ENABLED=true при пустом KASPI_WEBHOOK_SECRET: вебхук без проверки подписи — " +
                "это кнопка «отметить заказ оплаченным» для любого, кто знает адрес."
        }
        // Боевая интеграция и симуляция одновременно — состояние, в котором
        // непонятно, брались ли деньги. Раньше такое сочетание молча
        // выигрывала симуляция, и заказы закрывались бесплатно.
        // ── Сверка с Магазином ───────────────────────────────
        require(!(kaspiShopEnabled && kaspiShopToken.isBlank())) {
            "KASPI_SHOP_ENABLED=true, но KASPI_SHOP_TOKEN пуст. Токен берётся в кабинете продавца: " +
                "Настройки → Токен API."
        }
        // Сверка закрывает платежи настоящими деньгами. В симуляции платежи
        // закрываются сами при создании, и сверять нечего — а включённая
        // вместе с ней она означала бы, что кто-то ждёт от неё оплат.
        require(!(kaspiShopEnabled && paymentsSimulated)) {
            "KASPI_SHOP_ENABLED=true вместе с PAYMENTS_SIMULATED=true: сверять оплаты с Магазином, " +
                "когда оплата симулируется, нечего. Выключи симуляцию."
        }
        require(!(kaspiEnabled && paymentsSimulated)) {
            "KASPI_ENABLED=true вместе с PAYMENTS_SIMULATED=true: оплата одновременно боевая и понарошку. " +
                "Выключи симуляцию."
        }

        // ── QR-оплата через I-Pay ────────────────────────────
        require(!(ipayEnabled && ipayApiKey.isBlank())) {
            "IPAY_ENABLED=true, но IPAY_API_KEY пуст. Ключ создаётся в дашборде I-Pay: " +
                "Проекты → проект → API-ключи, и показывается один раз."
        }
        require(!(ipayEnabled && ipayWebhookSecret.isBlank())) {
            "IPAY_ENABLED=true при пустом IPAY_WEBHOOK_SECRET: вебхук без проверки подписи — " +
                "это кнопка «отметить заказ оплаченным» для любого, кто знает адрес."
        }
        require(!(ipayEnabled && paymentsSimulated)) {
            "IPAY_ENABLED=true вместе с PAYMENTS_SIMULATED=true: оплата одновременно боевая и понарошку. " +
                "Выключи симуляцию."
        }
        // Запасной путь обязателен, и это не перестраховка. Подписка
        // у шлюза кончается по календарю, лимит платежей — в самый
        // занятой вечер, а сессия кассира рвётся от одного входа в Kaspi
        // Pay с того телефона. Без ручного режима любое из этих трёх
        // событий означает, что заказы перестают оформляться вовсе.
        require(!(ipayEnabled && !paymentsManual)) {
            "IPAY_ENABLED=true при PAYMENTS_MANUAL=false: у QR-оплаты не будет запасного пути. " +
                "Кончится подписка или порвётся сессия кассы — заказы перестанут оформляться. " +
                "Поставь PAYMENTS_MANUAL=true: ручной счёт включается сам, только когда QR не создался."
        }

        require(!(adminEnabled && corsHosts.isEmpty())) {
            "Админ-панель включена, а CORS_HOSTS пуст: API отвечал бы любому сайту в браузере. " +
                "Укажи домены явно, например CORS_HOSTS=https://sarqytapp.com"
        }
        // Публичный сервер никогда не создаёт заказы без оплаты. Раньше
        // ALLOW_DEMO_MODE позволял обойти эту границу, поэтому одна ошибка
        // в prod .env превращала настоящие боксы в бесплатные заказы.
        require(!(isPublicDeployment && paymentsSimulated)) {
            "PAYMENTS_SIMULATED=true запрещён на публичном сервере: " +
                "подключи PAYMENTS_MANUAL=true или боевой платёжный провайдер."
        }

        require(adminMfaEmail.isBlank() || (adminMfaEmail.contains('@') && adminMfaEmail.length <= 200)) {
            "ADMIN_MFA_EMAIL должен быть адресом почты администратора."
        }
        // 128 бит — минимум из RFC 4226 (рекомендовано 160): короткий
        // секрет восстанавливается по паре подсмотренных кодов.
        require(adminTotpSecret.isBlank() || (Totp.isValidSecret(adminTotpSecret) && adminTotpSecret.length >= 26)) {
            "ADMIN_TOTP_SECRET должен быть Base32 (A–Z, 2–7) длиной от 26 символов. " +
                "Сгенерируй: deploy/admin-totp.sh"
        }
        require(!(isProduction && adminEnabled && !adminMfaEnabled)) {
            "Для production-админки обязателен второй фактор: укажите ADMIN_TOTP_SECRET или ADMIN_MFA_EMAIL."
        }
        require(adminTotpEnabled || adminMfaEmail.isBlank() || emailEnabled || smsCodeInResponse) {
            "Для ADMIN_MFA_EMAIL требуется настроенная доставка почты."
        }

        // Симуляция доставки кода наружу — только осознанно. Проверка идёт
        // последней: сначала должны сработать более конкретные — про
        // ключ подписи, секрет вебхука и формат адреса панели.
        require(!(isPublicDeployment && codeDeliverySimulated && !allowDemoMode)) {
            buildString {
                append("Сервер выставлен наружу, но код входа пишется в лог контейнера, а не пользователю")
                append(". Подключи EMAIL_API_KEY — либо, если это осознанно ")
                append("(витрина до запуска), поставь ALLOW_DEMO_MODE=true в .env.")
            }
        }
    }
}
