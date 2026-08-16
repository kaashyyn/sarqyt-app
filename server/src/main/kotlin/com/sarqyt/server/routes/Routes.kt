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
import com.sarqyt.api.PartnerApplicationRequest
import com.sarqyt.api.PartnerAuthResponse
import com.sarqyt.api.PartnerCodeRequest
import com.sarqyt.api.PartnerCodeResponse
import com.sarqyt.api.PartnerVerifyRequest
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.PickupByQrRequest
import com.sarqyt.api.PickupByQrResponse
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
import com.sarqyt.server.service.PartnerService
import com.sarqyt.server.service.normalizeEmail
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
import java.time.Instant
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
    val byEmail = monitor.register(RateLimiter(5, Duration.ofMinutes(10), "Слишком много запросов на этот адрес"))
    val verifyByIp = monitor.register(RateLimiter(30, Duration.ofMinutes(10), "Слишком много попыток, попробуйте позже"))

    post(Api.Auth.REQUEST_CODE) {
        val body = call.receive<RequestCodeRequest>()
        byIp.check(call.clientIp())
        // Ключ лимита — нормализованный адрес, иначе `Ivan@` и `ivan@`
        // считаются разными и лимит обходится сменой регистра.
        byEmail.check(normalizeEmail(body.email))
        val devCode = auth.requestCode(body.email)
        call.respond(RequestCodeResponse(ok = true, devCode = devCode))
    }

    post(Api.Auth.VERIFY) {
        val body = call.receive<VerifyRequest>()
        verifyByIp.check(call.clientIp())
        val (profile, isNew) = auth.verify(body.email, body.code)
        val userId = auth.userIdByEmail(profile.email)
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
                phone = body.phone,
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

fun Route.orderRoutes(orders: OrderService, config: Config, monitor: Monitoring) {

    // Лимит по субъекту токена, а не по IP: за одним мобильным NAT сидит
    // полгорода. За токеном тоже не «доверенный»: токен выдаётся любому,
    // кто прошёл вход, а каждый заказ резервирует чужой бокс.
    val orderByUser = monitor.register(
        RateLimiter(10, Duration.ofMinutes(10), "Слишком много попыток оформить заказ, попробуйте позже"),
    )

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
            val userId = subject()
            orderByUser.check(userId)
            val intent = orders.initPayment(userId, body.listingId.toLong())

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

        /**
         * Выдача по QR заведения. Лимит тот же, что на заказы: подбор
         * чужого токена ничего не даёт (закрывается только свой заказ),
         * но перебирать его по сети всё равно незачем.
         */
        post(Api.Orders.PICKUP_QR) {
            val body = call.receive<PickupByQrRequest>()
            val userId = subject()
            orderByUser.check(userId)
            val (order, merchantName) = orders.pickupByQr(userId, body.token)
            call.respond(PickupByQrResponse(order, merchantName))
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

        // Метка времени в подписи. Без неё пара «тело + подпись» валидна
        // вечно: перехваченный однажды вебхук повторяется в любой момент,
        // и повтор FAILED гасит чужой платёж, заново начатый пользователем.
        val timestamp = call.request.headers[WEBHOOK_TIMESTAMP_HEADER]?.trim()?.toLongOrNull()
            ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Нет метки времени вебхука")
        val age = Duration.between(Instant.ofEpochSecond(timestamp), Instant.now()).abs()
        if (age > WEBHOOK_MAX_SKEW) {
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Метка времени вебхука вне допустимого окна")
        }

        // Метка времени входит в подписываемое значение: иначе её меняют,
        // не трогая подписи, и повтор снова проходит проверку.
        val expected = hmacSha256(config.kaspiWebhookSecret, "$timestamp.$raw")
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

/** Заголовок с меткой времени. Точное имя согласуется с Kaspi при подключении. */
private const val WEBHOOK_TIMESTAMP_HEADER = "X-Kaspi-Timestamp"

/** Больше пяти минут расхождения — это не сеть тормозит, это повтор. */
private val WEBHOOK_MAX_SKEW: Duration = Duration.ofMinutes(5)

/** Общий ключ лимитера входа по коду заведения: один счётчик на все адреса. */
private const val MERCHANT_LOGIN_KEY = "merchant-login"

@kotlinx.serialization.Serializable
data class KaspiWebhook(
    val paymentId: String,
    val status: String,
    val kaspiPaymentId: String? = null,
    /** Сумма от провайдера. Сверяется с суммой заказа. */
    val amount: Int? = null,
)

// ── Вход партнёра по телефону ────────────────────────────────

/**
 * Владелец входит в кабинет по своему номеру: код приходит в Telegram.
 *
 * Лимиты те же, что у покупателей, и по той же причине: перебор кода
 * даёт заказы, телефоны покупателей и суммы выплат.
 */
fun Route.partnerRoutes(partners: PartnerService, monitor: Monitoring) {
    val byIp = monitor.register(RateLimiter(20, Duration.ofMinutes(10), "Слишком много запросов, попробуйте позже"))
    val byEmail = monitor.register(RateLimiter(5, Duration.ofMinutes(10), "Слишком много запросов на этот адрес"))
    val verifyByIp = monitor.register(RateLimiter(30, Duration.ofMinutes(10), "Слишком много попыток, попробуйте позже"))

    /**
     * Заявка на подключение с публичной формы.
     *
     * Маршрута не существовало вовсе: сайт слал сюда POST, получал 404,
     * и заполненные анкеты заведений просто терялись. Лимит жёсткий —
     * форма открыта всем, а заявок от одного человека бывает одна.
     */
    val applyByIp = monitor.register(
        RateLimiter(5, Duration.ofHours(1), "Заявка уже отправлена, мы свяжемся с вами"),
    )

    post(Api.Partner.APPLY) {
        val body = call.receive<PartnerApplicationRequest>()
        applyByIp.check(call.clientIp())
        call.respond(partners.apply(body, call.clientIp()))
    }

    post(Api.Partner.REQUEST_CODE) {
        val body = call.receive<PartnerCodeRequest>()
        byIp.check(call.clientIp())
        byEmail.check(normalizeEmail(body.email))
        call.respond(PartnerCodeResponse(ok = true, devCode = partners.requestCode(body.email)))
    }

    post(Api.Partner.VERIFY) {
        val body = call.receive<PartnerVerifyRequest>()
        verifyByIp.check(call.clientIp())
        val response = partners.verify(body.email, body.code)
        verifyByIp.reset(call.clientIp())
        call.respond(response)
    }
}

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

    /**
     * Общий лимит на все попытки входа по коду, с любых адресов.
     *
     * Лимит по IP масштабируется числом адресов, а не стойкостью кода:
     * с ботнета перебор идёт ровно так же. Честного трафика здесь единицы
     * в сутки — планшет в зале входит раз в смену.
     */
    val loginGlobal = monitor.register(
        RateLimiter(60, Duration.ofHours(1), "Слишком много попыток входа, попробуйте позже"),
    )

    post(Api.Merchant.LOGIN) {
        val body = call.receive<MerchantLoginRequest>()
        loginByIp.check(call.clientIp())
        loginGlobal.check(MERCHANT_LOGIN_KEY)
        val merchant = merchants.loginByCode(body.code)
        loginByIp.reset(call.clientIp())
        loginGlobal.reset(MERCHANT_LOGIN_KEY)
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
                    kind = body.kind,
                    title = body.title,
                    photoUrl = body.photoUrl,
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

        get(Api.Merchant.PICKUP_QR) {
            call.respond(merchants.pickupQr(subject()))
        }

        post(Api.Merchant.PICKUP_QR_ROTATE) {
            call.respond(merchants.pickupQr(subject(), rotate = true))
        }
    }
}
