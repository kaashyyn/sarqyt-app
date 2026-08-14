package com.sarqyt.server.routes

import com.sarqyt.api.Api
import com.sarqyt.api.AuthResponse
import com.sarqyt.api.CitiesResponse
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.CreateOrderRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ListingsResponse
import com.sarqyt.api.MeResponse
import com.sarqyt.api.MerchantAuthResponse
import com.sarqyt.api.MerchantLoginRequest
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.OkResponse
import com.sarqyt.api.OnboardingRequest
import com.sarqyt.api.OrdersResponse
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.PickupRequest
import com.sarqyt.api.RequestCodeRequest
import com.sarqyt.api.RequestCodeResponse
import com.sarqyt.api.VerifyRequest
import com.sarqyt.model.Category
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.security.constantTimeEquals
import com.sarqyt.server.security.hmacSha256
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import kotlinx.serialization.json.Json
import java.time.Duration
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.util.pipeline.PipelineContext
import io.ktor.server.application.ApplicationCall

/** Идентификатор из JWT. Дошли сюда — значит токен уже проверен плагином. */
private fun PipelineContext<Unit, ApplicationCall>.subject(): String =
    call.principal<JWTPrincipal>()?.payload?.getClaim("sub")?.asString()
        ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")

// ── Auth ─────────────────────────────────────────────────────

fun Route.authRoutes(auth: AuthService, orders: OrderService, monitor: Monitoring) {

    // Лимиты на стороне приложения: nginx ограничивает только api.sarqytapp.com,
    // а те же эндпоинты доступны через прокси витрины.
    //
    // register() отдаёт лимитер админке: из панели его можно сбросить по IP,
    // когда в лимит упёрся не перебор, а живой человек.
    val byIp = monitor.register(RateLimiter(20, Duration.ofMinutes(10), "Слишком много запросов, попробуйте позже"))
    val byPhone = monitor.register(RateLimiter(5, Duration.ofMinutes(10), "Слишком много запросов на этот номер"))
    val verifyByIp = monitor.register(RateLimiter(30, Duration.ofMinutes(10), "Слишком много попыток, попробуйте позже"))

    post(Api.Auth.REQUEST_CODE) {
        val body = call.receive<RequestCodeRequest>()
        byIp.check(call.clientIp())
        byPhone.check(body.phone.filter(Char::isDigit))
        val devCode = auth.requestCode(body.phone)
        call.respond(RequestCodeResponse(ok = true, devCode = devCode))
    }

    post(Api.Auth.VERIFY) {
        val body = call.receive<VerifyRequest>()
        verifyByIp.check(call.clientIp())
        val (profile, isNew) = auth.verify(body.phone, body.code)
        val userId = auth.userIdByPhone(profile.phone)
            ?: throw ApiException(500, ErrorCode.INTERNAL, "Не удалось создать пользователя")
        verifyByIp.reset(call.clientIp())
        call.respond(AuthResponse(token = auth.issueToken(userId), user = profile, isNew = isNew))
    }

    authenticate("user") {
        /** Выход со всех устройств: украденный токен перестаёт работать. */
        post(Api.Auth.LOGOUT) {
            auth.revokeSessions("user", subject())
            call.respond(OkResponse())
        }

        /**
         * Удаление аккаунта. Google Play требует такую возможность из
         * приложения, а не только письмом в поддержку.
         */
        delete(Api.Auth.ME) {
            auth.deleteAccount(subject())
            call.respond(OkResponse())
        }

        post(Api.Auth.ONBOARDING) {
            val body = call.receive<OnboardingRequest>()
            val profile = auth.completeOnboarding(
                userId = subject(),
                firstName = body.firstName,
                lastName = body.lastName,
                gender = body.gender,
                age = body.age,
                city = body.city,
            )
            call.respond(MeResponse(profile))
        }

        get(Api.Auth.ME) {
            val userId = subject()
            val profile = auth.user(userId)
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Пользователь не найден")
            val (money, co2) = orders.savings(userId)
            call.respond(MeResponse(profile, money, co2))
        }
    }
}

// ── Каталог ──────────────────────────────────────────────────

fun Route.catalogRoutes(catalog: CatalogService) {

    get(Api.Catalog.LISTINGS) {
        val q = call.request.queryParameters
        call.respond(
            ListingsResponse(
                catalog.listings(
                    city = q["city"]?.takeIf { it.isNotBlank() },
                    category = Category.fromId(q["category"]),
                    lat = q["lat"]?.toDoubleOrNull(),
                    lng = q["lng"]?.toDoubleOrNull(),
                    radiusKm = q["radius_km"]?.toDoubleOrNull(),
                ),
            ),
        )
    }

    get("${Api.Catalog.LISTINGS}/{id}") {
        val id = call.parameters["id"]?.toLongOrNull()
            ?: throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор")
        val listing = catalog.listing(id)
            ?: throw ApiException(404, ErrorCode.LISTING_NOT_FOUND, "Предложение не найдено")
        call.respond(listing)
    }

    get(Api.Catalog.CITIES) { call.respond(CitiesResponse(catalog.cities())) }
}

// ── Заказы и оплата ──────────────────────────────────────────

fun Route.orderRoutes(orders: OrderService, config: Config) {

    authenticate("user") {
        get(Api.Orders.ROOT) {
            call.respond(OrdersResponse(orders.orders(subject())))
        }

        /**
         * Создание заказа = инициация платежа. Заказ появится только после
         * подтверждения оплаты; в симулированном режиме подтверждение
         * происходит сразу, но проходит по тому же пути, что и боевое.
         */
        post(Api.Orders.ROOT) {
            val body = call.receive<CreateOrderRequest>()
            val intent = orders.initPayment(subject(), body.listingId.toLong())

            if (config.paymentsSimulated) {
                val order = orders.confirmPayment(intent.paymentId, kaspiId = "sim-${intent.paymentId}")
                call.respond(PaymentStatusResponse(intent.paymentId, com.sarqyt.api.PaymentStatus.SUCCESS, order))
            } else {
                call.respond(HttpStatusCode.Accepted, intent)
            }
        }

        patch(Api.Orders.ROOT + "/{id}/cancel") {
            val id = call.parameters["id"].orEmpty()
            call.respond(orders.cancel(subject(), id))
        }

        get(Api.Payments.status("{id}")) {
            val id = call.parameters["id"].orEmpty()
            val (status, order) = orders.paymentStatus(subject(), id)
            call.respond(PaymentStatusResponse(id, status, order))
        }
    }

    /**
     * Вебхук Kaspi.
     *
     * Подпись обязательна всегда. Раньше при пустом `KASPI_WEBHOOK_SECRET`
     * и не-боевом режиме эндпоинт принимал что угодно: зная идентификатор
     * своего же платежа, покупатель подтверждал заказ, ничего не заплатив.
     *
     * Проверяем HMAC-SHA256 от тела запроса, а не совпадение статического
     * токена: перехваченный заголовок иначе переиспользуется на любом теле.
     */
    post(Api.Payments.WEBHOOK) {
        if (config.paymentsSimulated) {
            // В симулированном режиме платёж подтверждается внутри /orders,
            // и внешний вход в эту логику не нужен вовсе.
            throw ApiException(404, ErrorCode.PAYMENT_FAILED, "Вебхук выключен: оплата симулируется")
        }
        if (config.kaspiWebhookSecret.isBlank()) {
            throw ApiException(500, ErrorCode.INTERNAL, "Вебхук не сконфигурирован")
        }

        val raw = call.receiveText()
        val expected = hmacSha256(config.kaspiWebhookSecret, raw)
        val provided = call.request.headers["X-Kaspi-Signature"]?.trim()?.lowercase()
        if (!constantTimeEquals(provided, expected)) {
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Некорректная подпись вебхука")
        }

        val body = webhookJson.decodeFromString<KaspiWebhook>(raw)
        when (body.status.uppercase()) {
            "SUCCESS" -> orders.confirmPayment(body.paymentId, body.kaspiPaymentId, body.amount)
            else -> orders.failPayment(body.paymentId)
        }
        call.respond(OkResponse())
    }
}

private val webhookJson = Json { ignoreUnknownKeys = true }

@kotlinx.serialization.Serializable
data class KaspiWebhook(
    val paymentId: String,
    val status: String,
    val kaspiPaymentId: String? = null,
    /** Сумма от провайдера. Сверяется с суммой заказа. */
    val amount: Int? = null,
)

// ── Кабинет заведения ────────────────────────────────────────

fun Route.merchantRoutes(merchants: MerchantService, auth: AuthService, monitor: Monitoring) {

    /**
     * Вход в кабинет — это один короткий код, и до сих пор он не был закрыт
     * ничем: nginx ограничивал только /auth/, а перебор кода даёт заказы,
     * телефоны покупателей и суммы выплат.
     */
    val loginByIp = monitor.register(
        RateLimiter(10, Duration.ofMinutes(10), "Слишком много попыток входа, попробуйте позже"),
    )

    post(Api.Merchant.LOGIN) {
        val body = call.receive<MerchantLoginRequest>()
        loginByIp.check(call.clientIp())
        val merchant = merchants.loginByCode(body.code)
        loginByIp.reset(call.clientIp())
        call.respond(
            MerchantAuthResponse(
                token = auth.issueToken(merchant.id, subjectType = "merchant"),
                merchant = merchant,
            ),
        )
    }

    authenticate("merchant") {
        post(Api.Merchant.LOGOUT) {
            auth.revokeSessions("merchant", subject())
            call.respond(OkResponse())
        }

        get(Api.Merchant.ME) {
            val id = subject()
            val merchant = merchants.merchant(id)
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")
            call.respond(
                MerchantStateResponse(
                    merchant = merchant,
                    listings = merchants.listings(id),
                    orders = merchants.orders(id),
                ),
            )
        }

        post(Api.Merchant.LISTINGS) {
            val body = call.receive<CreateListingRequest>()
            call.respond(
                merchants.createListing(
                    merchantId = subject(),
                    description = body.description,
                    price = body.price,
                    oldPrice = body.oldPrice,
                    bags = body.bags,
                    date = body.date,
                    from = body.from,
                    to = body.to,
                ),
            )
        }

        delete(Api.Merchant.LISTINGS + "/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор")
            merchants.withdrawListing(subject(), id)
            call.respond(OkResponse())
        }

        post(Api.Merchant.PICKUP) {
            val body = call.receive<PickupRequest>()
            call.respond(merchants.confirmPickup(subject(), body.code))
        }

        patch(Api.Merchant.ORDERS + "/{id}/no-show") {
            val id = call.parameters["id"].orEmpty()
            call.respond(merchants.markNoShow(subject(), id))
        }

        get(Api.Merchant.PAYOUTS) {
            call.respond(merchants.payouts(subject()))
        }
    }
}
