package com.sarqyt.server
import kotlinx.coroutines.Dispatchers

import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SecurityKind
import com.sarqyt.server.db.connectDatabase
import com.sarqyt.server.db.seedIfEmpty
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.monitor.isClientDisconnect
import com.sarqyt.server.monitor.monitoringStatus
import com.sarqyt.server.monitor.recordClientDisconnect
import com.sarqyt.server.monitor.installMonitoring
import com.sarqyt.server.monitor.normalizePath
import com.sarqyt.server.routes.adminRoutes
import com.sarqyt.server.routes.authRoutes
import com.sarqyt.server.routes.catalogRoutes
import com.sarqyt.server.routes.mediaRoutes
import com.sarqyt.server.routes.merchantRoutes
import com.sarqyt.server.routes.mgovSignRoutes
import com.sarqyt.server.routes.orderRoutes
import com.sarqyt.server.routes.partnerRoutes
import com.sarqyt.server.routes.referralRoutes
import com.sarqyt.server.routes.reviewRoutes
import com.sarqyt.server.routes.supportRoutes
import com.sarqyt.server.routes.comingSoonRoutes
import com.sarqyt.server.routes.newsRoutes
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.security.CmsVerifier
import com.sarqyt.server.security.loadTrustAnchors
import com.sarqyt.server.service.FcmSender
import com.sarqyt.server.service.PushService
import com.sarqyt.server.service.TelegramBot
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.ComingSoonService
import com.sarqyt.server.service.TractionService
import com.sarqyt.server.service.ContractDocument
import com.sarqyt.server.service.ContractService
import com.sarqyt.server.service.EmailGateway
import com.sarqyt.server.service.Geocoder
import com.sarqyt.server.service.KaspiShopClient
import com.sarqyt.server.service.KaspiShopReconciler
import com.sarqyt.server.service.MediaService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PaymentAudit
import com.sarqyt.server.service.PartnerService
import com.sarqyt.server.service.ReferralService
import com.sarqyt.server.service.ReviewService
import com.sarqyt.server.service.SupportService
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.callloging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

private val log = LoggerFactory.getLogger("Application")

/**
 * Как часто проверять, не протух ли резерв бокса под неоплаченным платежом.
 *
 * Та же проверка спрашивает Kaspi о живых QR: отменённый в Kaspi бокс
 * возвращается на витрину не позже чем через этот срок. Полминуты —
 * человек, передумавший платить, успевает вернуться к витрине и увидеть
 * бокс на месте, а шлюз получает по запросу на неоплаченный QR дважды
 * в минуту.
 */
private const val RELEASE_INTERVAL_MS = 30_000L

/**
 * Как часто снимать с публикации боксы с закрывшимся окном выдачи.
 *
 * Минуты хватает: выборки и так отсекают просроченное по времени, а этот
 * проход лишь убирает флаг в базе, чтобы вчерашние боксы не перебирались
 * при каждом запросе витрины.
 */
private const val EXPIRE_INTERVAL_MS = 5 * 60_000L

/**
 * Как часто спрашивать Магазин Kaspi про оплаченные заказы.
 *
 * Вебхуков в API Магазина нет, остаётся опрос. Полминуты — компромисс:
 * человек у кассы не должен ждать заметно дольше, чем при ручном
 * подтверждении, а резерв бокса живёт полтора часа, так что чаще незачем.
 */
private const val KASPI_SHOP_INTERVAL_MS = 30_000L

/**
 * Как часто бот проверяет новые возвраты.
 *
 * Минута: покупатель, отменивший оплаченный заказ, ждёт денег и через
 * пять минут уже пишет в поддержку. Запрос дешёвый — индекс по статусу.
 */
private const val REFUND_ALERT_INTERVAL_MS = 60_000L

/** Ошибка, которую можно показать клиенту как есть. */
class ApiException(
    val status: Int,
    val code: String,
    override val message: String,
) : RuntimeException(message)

fun main() {
    val config = Config.fromEnv()
    config.validate()

    connectDatabase(config)
    if (config.seedOnStart) seedIfEmpty(config)

    if (!config.isProduction) {
        log.warn(
            "Сервер в демонстрационном режиме: доставка кода симулируется={}, PAYMENTS_SIMULATED={}. " +
                "Деньги не списываются, код входа пишется в этот лог.",
            config.codeDeliverySimulated, config.paymentsSimulated,
        )
    }
    if (config.smsCodeInResponse) {
        log.warn(
            "SMS_CODE_IN_RESPONSE=true: код входа возвращается прямо в ответе API. " +
                "Под любым номером сможет войти кто угодно — только для локальной разработки.",
        )
    }
    if (config.telegramEnabled) {
        log.info(
            "Коды входа уходят через Telegram Gateway, отправитель: {}",
            config.telegramSender.ifBlank { "по умолчанию" },
        )
    } else {
        log.warn("TELEGRAM_GATEWAY_TOKEN не задан: код входа пишется в лог сервера, а не пользователю.")
    }
    if (config.jwtSecretGenerated) {
        log.warn("JWT_SECRET не задан — используется случайный временный ключ. Сессии сбросятся после перезапуска. Только для разработки.")
    }

    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        module(config)
    }.start(wait = true)
}

fun Application.module(
    config: Config,
    emailGateway: com.sarqyt.server.service.EmailGateway? = com.sarqyt.server.service.EmailGateway.fromConfig(config),
    posIntegration: com.sarqyt.server.pos.PosIntegrationService = com.sarqyt.server.pos.PosIntegrationService(
        com.sarqyt.server.pos.PosConfiguration.fromEnv(),
    ),
    socialVerifier: com.sarqyt.server.service.SocialTokenVerifier =
        com.sarqyt.server.service.JwksSocialTokenVerifier(config),
) {
    // Секретный сегмент прячется в журнале и в метриках: панель показывают
    // с экрана и присылают её скриншоты, а на них не должен быть виден
    // адрес самой панели.
    val monitor = Monitoring(secretSegment = config.adminPath)
    val authService = AuthService(config, emailGateway)
    val catalogService = CatalogService(cacheTtlMillis = 5_000)
    // Журнал платежей идёт в тот же кольцевой буфер, что и события
    // безопасности: спор «деньги ушли, заказа нет» разбирают там же,
    // где смотрят отказы лимитера.
    val orderService = OrderService(config, PaymentAudit(monitor.security))
    val merchantService = MerchantService(config)
    // Пуши о новых боксах. Без ключа Firebase сервер работает как раньше.
    val pushSender = FcmSender.fromFile(System.getenv("FIREBASE_CREDENTIALS_FILE"))
    val pushService = PushService(pushSender)
    val pushCampaigns = com.sarqyt.server.service.PushCampaignService(pushSender)
    pushCampaigns.start()
    environment.monitor.subscribe(io.ktor.server.application.ApplicationStopping) { pushCampaigns.close() }
    merchantService.onListingPublished = pushService::listingPublished
    val mediaService = MediaService(config)
    val partnerService = PartnerService(authService, merchantService, config)
    val reviewService = ReviewService(config, mediaService)
    // Ссылки блогеров: `/go/<код>` и отчёт в панели.
    val referralService = ReferralService(config)
    // Договоры: PDF собирается здесь; SIGEX выполняет QR-обмен и проверку ЭЦП.
    // Корни НУЦ нужны для явно выбранного локального режима.
    val contractService = ContractService(
        config = config,
        documents = ContractDocument(config.contractFont),
        verifier = CmsVerifier(loadTrustAnchors(config.ncaTrustDir)),
        email = EmailGateway.fromConfig(config),
        sigex = if (config.sigexEnabled) com.sarqyt.server.service.SigexClient() else null,
    )
    environment.monitor.subscribe(io.ktor.server.application.ApplicationStopping) { contractService.close() }
    val geocoder = Geocoder()
    val adminService = AdminService(config, monitor, orderService)
    val comingSoonService = ComingSoonService(catalogService)
    val newsService = com.sarqyt.server.service.NewsService().also { it.seedLaunchOnce() }
    // Трекшн: рост продукта и цифры соцсетей. Состояния нет — всё в базе.
    val tractionService = TractionService()
    // Поддержка: переписка покупателя с нами. Состояния у сервиса нет —
    // всё живёт в базе, и второй его экземпляр ничего бы не сломал.
    val supportService = SupportService(config)

    monitor.blocklist.load()
    installMonitoring(monitor)

    // Возврат боксов по неоплаченным резервам. Раньше вернуть бокс на
    // витрину мог только вебхук Kaspi, а он не приходит, если человек
    // закрыл окно оплаты: один покупатель обнулял склад заведения.
    launch {
        while (true) {
            delay(RELEASE_INTERVAL_MS)
            runCatching { orderService.releaseStalePayments() }
                .onSuccess { if (it > 0) log.info("Возвращено на витрину боксов по протухшим платежам: {}", it) }
                .onFailure { log.error("Возврат протухших резервов не прошёл", it) }
        }
    }

    // Срок службы бокса. Окно выдачи закрылось — бокс уходит с витрины
    // и из кабинета: вчерашнее предложение не должно попадаться на глаза
    // ни покупателю, ни заведению.
    launch {
        while (true) {
            runCatching { merchantService.expireStaleOrders() }
                .onSuccess { if (it > 0) log.info("Закрыто невыданных заказов после окна выдачи: {}", it) }
                .onFailure { log.error("Закрытие просроченных заказов не прошло", it) }
            delay(EXPIRE_INTERVAL_MS)
            runCatching { merchantService.expireStaleListings() }
                .onSuccess { if (it > 0) log.info("Снято с публикации боксов с закрытым окном выдачи: {}", it) }
                .onFailure { log.error("Снятие просроченных боксов не прошло", it) }
        }
    }

    // Сверка с Магазином на Kaspi.kz: оплаченный там заказ закрывает наш
    // платёж сам, без кнопки «оплата пришла» в админке. Ручной режим при
    // этом продолжает работать — сверка лишь второй источник подтверждения.
    if (config.kaspiShopEnabled) {
        val reconciler = KaspiShopReconciler(
            client = KaspiShopClient(token = config.kaspiShopToken, baseUrl = config.kaspiShopApiUrl),
            orders = orderService,
            audit = PaymentAudit(monitor.security),
        )
        log.info("Сверка оплат с Магазином Kaspi включена, интервал {} с", KASPI_SHOP_INTERVAL_MS / 1000)
        launch {
            while (true) {
                delay(KASPI_SHOP_INTERVAL_MS)
                runCatching { reconciler.reconcileOnce() }
                    .onSuccess { if (it > 0) log.info("Закрыто платежей по заказам Магазина: {}", it) }
                    .onFailure { log.error("Сверка с Магазином Kaspi не прошла", it) }
            }
        }
    }

    // Telegram-бот: сверка, выплаты и возвраты с телефона. Пульт к тем же
    // сервисам, что и панель, — своих данных у него нет.
    if (config.telegramBotEnabled) {
        val bot = TelegramBot(config.telegramBotToken, config.telegramBotAdmins, adminService, supportService)
        launch { bot.poll() }
        launch(Dispatchers.IO) {
            while (true) {
                runCatching { bot.pushBusinessAlerts() }
                    .onFailure { log.error("Рассылка событий в Telegram не прошла", it) }
                delay(10_000L)
            }
        }
        launch {
            while (true) {
                delay(REFUND_ALERT_INTERVAL_MS)
                runCatching { bot.pushRefundAlerts() }
                    .onSuccess { if (it > 0) log.info("Отправлено в Telegram возвратов: {}", it) }
                    .onFailure { log.error("Рассылка возвратов в Telegram не прошла", it) }
            }
        }
    } else if (config.telegramBotToken.isNotBlank()) {
        log.warn("TELEGRAM_BOT_TOKEN задан, но TELEGRAM_BOT_ADMINS пуст: бот не запущен, иначе он слушался бы кого угодно.")
    }

    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        })
    }

    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("Referrer-Policy", "no-referrer")
        header("X-Frame-Options", "DENY")
        header("Permissions-Policy", "geolocation=(), camera=(), microphone=()")
        // Ответы API персональные: заказы, коды выдачи, профиль. Их не должен
        // класть в кэш ни браузер, ни промежуточный прокси.
        header("Cache-Control", "no-store")
    }

    install(CallLogging) {
        level = Level.INFO
        // По умолчанию в лог уходит путь с query-строкой; в ней ездят
        // координаты и фильтры, а логи хранятся дольше и читаются шире.
        format { call -> "${call.monitoringStatus} ${call.request.httpMethod.value} ${normalizePath(call.request.path(), config.adminPath)}" }
    }

    install(CORS) {
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        if (config.corsHosts.isEmpty()) {
            // Только локальная разработка: сайт поднимается на произвольном порту.
            //
            // Сюда доходим, только если сервер не публичный: непустой
            // CORS_HOSTS требует Config.validate(), как только включена
            // админка. Раньше это требование висело на «боевом режиме»,
            // а сервер с обеими симуляциями боевым не считался — и пустой
            // CORS_HOSTS открывал API любому сайту в браузере молча.
            log.warn("CORS_HOSTS пуст: API отвечает любому origin. Только для локальной разработки.")
            anyHost()
        } else {
            // Боевым доменам — только https: разрешённый http-origin это
            // origin, подставленный при перехвате трафика.
            //
            // Исключение — localhost. Дев-сервер сайта отдаёт страницу по
            // http, и без этого локально нельзя было проверить ни один
            // режим с боевой оплатой: он требует непустой CORS_HOSTS
            // (Config.validate), а любой такой origin получал 403.
            // Подменить localhost по сети нельзя — он и есть эта машина.
            config.corsHosts.forEach { host ->
                val schemes = if (isLoopbackHost(host)) listOf("http", "https") else listOf("https")
                allowHost(host, schemes = schemes)
            }
        }
    }

    install(Authentication) {
        jwt("user") {
            verifier(
                JWT.require(Algorithm.HMAC256(config.jwtSecret))
                    .withIssuer(config.jwtIssuer)
                    .withClaim("typ", "user")
                    .build(),
            )
            validate { credential ->
                val subject = credential.payload.getClaim("sub").asString() ?: return@validate null
                val issuedAt = credential.payload.sessionIssuedAt()
                // Устройство этой сессии. Токены, выданные до появления
                // списка устройств, claim не несут — для них проверка
                // остаётся прежней, оптовой.
                val device = credential.payload.getClaim("did").asString()
                // Отзыв сессий: токен, выданный до logout или удаления аккаунта,
                // больше не принимается, даже если срок ещё не вышел.
                if (!authService.isSessionAlive("user", subject, issuedAt, device)) return@validate null
                // Отметка присутствия: «онлайн» в панели считается по ней,
                // а в списке устройств — «последняя активность».
                authService.touch(subject, device)
                JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiError(ErrorCode.UNAUTHORIZED, "Нужен вход в приложение"),
                )
            }
        }
        jwt("merchant") {
            verifier(
                JWT.require(Algorithm.HMAC256(config.jwtSecret))
                    .withIssuer(config.jwtIssuer)
                    .withClaim("typ", "merchant")
                    .build(),
            )
            validate { credential ->
                val subject = credential.payload.getClaim("sub").asString() ?: return@validate null
                val device = credential.payload.getClaim("did").asString()
                if (!authService.isSessionAlive("merchant", subject, credential.payload.sessionIssuedAt(), device)) {
                    return@validate null
                }
                JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                monitor.security.record(
                    SecurityKind.MERCHANT_LOGIN, call.clientIp(), call.request.path(),
                    "Запрос в кабинет без действительного токена",
                )
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiError(ErrorCode.UNAUTHORIZED, "Нужен вход в кабинет заведения"),
                )
            }
        }
        jwt("admin") {
            verifier(
                JWT.require(Algorithm.HMAC256(config.jwtSecret))
                    .withIssuer(config.jwtIssuer)
                    .withClaim("typ", "admin")
                    .build(),
            )
            validate { credential ->
                val subject = credential.payload.getClaim("sub").asString() ?: return@validate null
                if (!authService.isAdminMfaClaimValid(
                        mfa = credential.payload.getClaim("admin_mfa").asBoolean(),
                        totp = credential.payload.getClaim("admin_totp").asString(),
                        email = credential.payload.getClaim("admin_email").asString(),
                    )) return@validate null
                if (!authService.isSessionAlive("admin", subject, credential.payload.sessionIssuedAt())) {
                    return@validate null
                }
                JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                // Попытка дотянуться до панели без токена — уже событие:
                // адреса этих запросов и есть первые кандидаты в блок-лист.
                monitor.security.record(
                    SecurityKind.ADMIN_LOGIN, call.clientIp(), call.request.path(),
                    "Запрос в админку без действительного токена",
                )
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiError(ErrorCode.UNAUTHORIZED, "Нужен вход в админку"),
                )
            }
        }
    }

    installApiErrorHandling(config, monitor)

    routing {
        get("/health") { call.respond(mapOf("status" to "ok")) }
        get(Api.INFO) {
            call.respond(
                com.sarqyt.api.ServerInfo(
                    paymentsSimulated = config.paymentsSimulated,
                    smsSimulated = config.codeDeliverySimulated,
                    latestAppVersion = config.latestAppVersion,
                    latestIosAppVersion = config.latestIosAppVersion,
                    minIosAppVersion = config.minIosAppVersion,
                    latestAndroidAppVersion = config.latestAndroidAppVersion,
                    minAndroidAppVersion = config.minAndroidAppVersion,
                    minPartnerIosAppVersion = config.minPartnerIosAppVersion,
                    minPartnerAndroidAppVersion = config.minPartnerAndroidAppVersion,
                    latestPartnerAndroidAppVersion = config.latestPartnerAndroidAppVersion,
                    minAppVersion = config.minAppVersion,
                    appStoreUrl = config.appStoreUrl,
                    playStoreUrl = config.playStoreUrl,
                    appUpdateNotesRu = config.appUpdateNotesRu,
                    appUpdateNotesKz = config.appUpdateNotesKz,
                    appUpdateNotesEn = config.appUpdateNotesEn,
                ),
            )
        }

        authRoutes(authService, orderService, reviewService, supportService, monitor, socialVerifier)
        catalogRoutes(catalogService)
        comingSoonRoutes(comingSoonService)
        newsRoutes(newsService)
        reviewRoutes(reviewService, mediaService, monitor)
        supportRoutes(supportService, monitor)
        orderRoutes(orderService, config, monitor)
        merchantRoutes(merchantService, authService, monitor, mediaService, geocoder, contractService, reviewService, posIntegration)
        mediaRoutes(config)
        partnerRoutes(partnerService, monitor)
        referralRoutes(referralService, config, monitor)
        if (!config.sigexEnabled) mgovSignRoutes(contractService, monitor)
        adminRoutes(
            adminService, authService, monitor, config, orderService, geocoder,
            contractService, reviewService, referralService,
            comingSoonService, supportService, tractionService, pushCampaigns, newsService,
        )
    }
}

/**
 * Origin с этой же машины.
 *
 * Порт отбрасывается: дев-сервер сайта живёт на произвольном, а разрешение
 * выдаётся хосту. Имена сравниваются целиком, а не по вхождению: иначе
 * `localhost.чужой-домен.kz` прошёл бы как локальный.
 */
private fun isLoopbackHost(host: String): Boolean =
    host.substringBefore(':').lowercase() in setOf("localhost", "127.0.0.1", "::1", "[::1]")

/** Shared by the API and real-transport regression tests. */
internal fun Application.installApiErrorHandling(config: Config, monitor: Monitoring) {
    install(StatusPages) {
        exception<ApiException> { call, cause ->
            // Одна точка учёта вместо записи в каждом обработчике: перебор
            // кода, отказ лимитера и попытка войти чужим токеном приходят
            // сюда одинаково, откуда бы их ни бросили.
            securityKind(cause.code, call.request.path(), config)?.let { kind ->
                monitor.security.record(kind, call.clientIp(), call.request.path(), cause.message)
            }
            call.respond(HttpStatusCode.fromValue(cause.status), ApiError(cause.code, cause.message))
        }
        /**
         * Тело запроса не разобралось: не хватает поля, сломан JSON, незнакомое
         * значение enum. Это ошибка клиента, а не сервера, но до сих пор она
         * падала в общий `Throwable` и уходила наружу как 500 INTERNAL —
         * и человек на форме заявки читал «что-то пошло не так на сервере»
         * там, где сайт просто разъехался со сборкой API.
         *
         * Текст исключения наружу не отдаём: в нём перечислены поля контракта.
         */
        exception<BadRequestException> { call, cause ->
            // Путь — через normalizePath: в нём бывает токен подписи mGov.
            log.warn("Неразобранное тело запроса {}: {}", normalizePath(call.request.path(), config.adminPath), cause.message)
            call.respond(
                HttpStatusCode.BadRequest,
                ApiError(ErrorCode.VALIDATION, "Проверьте введённые данные"),
            )
        }
        exception<Throwable> { call, cause ->
            // Cancellation is coroutine control flow, not an internal server error.
            if (cause is kotlinx.coroutines.CancellationException) throw cause
            if (cause.isClientDisconnect()) {
                monitor.recordClientDisconnect(call)
                log.info("499 {} {}: соединение закрыто при отправке ответа",
                    call.request.httpMethod.value, normalizePath(call.request.path(), config.adminPath))
                return@exception
            }
            monitor.security.record(
                SecurityKind.SERVER_ERROR, call.clientIp(), call.request.path(),
                cause::class.simpleName.orEmpty(),
            )
            log.error("Необработанная ошибка", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                // Наружу не отдаём текст исключения: в нём бывают детали схемы.
                ApiError(ErrorCode.INTERNAL, "Внутренняя ошибка сервера"),
            )
        }
    }
}

/**
 * Какие ошибки достойны журнала безопасности.
 *
 * Всё остальное — обычные 400 и 404 от опечаток в клиенте; если писать
 * туда и их, журнал перестанет читаться ровно тогда, когда понадобится.
 */
private fun securityKind(code: String, path: String, config: Config): String? = when {
    code == ErrorCode.TOO_MANY_REQUESTS -> SecurityKind.RATE_LIMIT
    code == ErrorCode.INVALID_CODE || code == ErrorCode.CODE_EXPIRED -> SecurityKind.BAD_CODE
    code == ErrorCode.FORBIDDEN -> SecurityKind.BANNED
    code != ErrorCode.UNAUTHORIZED -> null
    config.adminEnabled && path.startsWith(config.adminPaths.root) -> SecurityKind.ADMIN_LOGIN
    path.startsWith("${Api.BASE_PATH}/merchant") -> SecurityKind.MERCHANT_LOGIN
    else -> SecurityKind.UNAUTHORIZED
}

/** JWT iat теряет доли секунды; компенсируем точным временем, а не допуском после выхода. */
internal fun com.auth0.jwt.interfaces.Payload.sessionIssuedAt(): java.time.Instant? {
    val precise = getClaim("iat_precise")
    return if (precise.isMissing || precise.isNull) issuedAtAsInstant
    else runCatching { java.time.Instant.parse(precise.asString()) }.getOrNull()
}
