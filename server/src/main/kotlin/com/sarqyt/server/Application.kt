package com.sarqyt.server

import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SecurityKind
import com.sarqyt.server.db.connectDatabase
import com.sarqyt.server.db.seedIfEmpty
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.monitor.installMonitoring
import com.sarqyt.server.routes.adminRoutes
import com.sarqyt.server.routes.authRoutes
import com.sarqyt.server.routes.catalogRoutes
import com.sarqyt.server.routes.merchantRoutes
import com.sarqyt.server.routes.orderRoutes
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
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
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

private val log = LoggerFactory.getLogger("Application")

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
            "Сервер в демонстрационном режиме: SMS_SIMULATED={}, PAYMENTS_SIMULATED={}. " +
                "Деньги не списываются, код входа пишется в этот лог.",
            config.smsSimulated, config.paymentsSimulated,
        )
    }
    if (config.smsCodeInResponse) {
        log.warn(
            "SMS_CODE_IN_RESPONSE=true: код входа возвращается прямо в ответе API. " +
                "Под любым номером сможет войти кто угодно — только для локальной разработки.",
        )
    }
    if (config.jwtSecret == Config.DEV_SECRET) {
        log.warn("JWT_SECRET не задан — подписываем отладочным ключом из репозитория. Только для разработки.")
    }

    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        module(config)
    }.start(wait = true)
}

fun Application.module(config: Config) {
    // Секретный сегмент прячется в журнале и в метриках: панель показывают
    // с экрана и присылают её скриншоты, а на них не должен быть виден
    // адрес самой панели.
    val monitor = Monitoring(secretSegment = config.adminPath)
    val authService = AuthService(config)
    val catalogService = CatalogService()
    val orderService = OrderService(config)
    val merchantService = MerchantService(config)
    val adminService = AdminService(config, monitor, orderService)

    monitor.blocklist.load()
    installMonitoring(monitor)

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
        format { call -> "${call.response.status()?.value} ${call.request.httpMethod.value} ${call.request.path()}" }
    }

    install(CORS) {
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        if (config.corsHosts.isEmpty()) {
            // Только локальная разработка: сайт поднимается на произвольном порту.
            // В боевом режиме пустой CORS_HOSTS не пропускает Config.validate().
            anyHost()
        } else {
            config.corsHosts.forEach { allowHost(it, schemes = listOf("http", "https")) }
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
                val issuedAt = credential.payload.issuedAtAsInstant
                // Отзыв сессий: токен, выданный до logout или удаления аккаунта,
                // больше не принимается, даже если срок ещё не вышел.
                if (!authService.isSessionAlive("user", subject, issuedAt)) return@validate null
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
                if (!authService.isSessionAlive("merchant", subject, credential.payload.issuedAtAsInstant)) {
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
                if (!authService.isSessionAlive("admin", subject, credential.payload.issuedAtAsInstant)) {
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
        exception<Throwable> { call, cause ->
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

    routing {
        get("/health") { call.respond(mapOf("status" to "ok")) }
        get(Api.INFO) {
            call.respond(
                com.sarqyt.api.ServerInfo(
                    paymentsSimulated = config.paymentsSimulated,
                    smsSimulated = config.smsSimulated,
                ),
            )
        }

        authRoutes(authService, orderService, monitor)
        catalogRoutes(catalogService)
        orderRoutes(orderService, config)
        merchantRoutes(merchantService, authService, monitor)
        adminRoutes(adminService, authService, monitor, config)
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
