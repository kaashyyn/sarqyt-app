package com.sarqyt.server.routes

import com.sarqyt.api.Api
import com.sarqyt.api.PushTokenRequest
import com.sarqyt.api.AuthResponse
import com.sarqyt.api.CitiesResponse
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.UpdateListingRequest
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
import com.sarqyt.api.KZT
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentProvider as PaymentProviderId
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.PhotoUploadResponse
import com.sarqyt.api.PickupByQrRequest
import com.sarqyt.api.PickupByQrResponse
import com.sarqyt.api.PickupRequest
import com.sarqyt.api.UpdateMerchantProfileRequest
import com.sarqyt.api.CreateReviewRequest
import com.sarqyt.api.ReviewsResponse
import com.sarqyt.api.SendSupportMessageRequest
import com.sarqyt.api.ReviewReplyRequest
import com.sarqyt.api.RequestCodeRequest
import com.sarqyt.api.SignContractRequest
import com.sarqyt.api.RequestCodeResponse
import com.sarqyt.api.VerifyRequest
import com.sarqyt.model.Category
import com.sarqyt.server.sessionIssuedAt
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.monitor.Monitoring
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerializationException
import com.sarqyt.server.service.PaymentEvent
import com.sarqyt.server.service.PaymentAudit
import com.sarqyt.api.SecurityKind
import com.sarqyt.api.SessionsResponse
import com.sarqyt.server.service.AuthService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.ComingSoonService
import com.sarqyt.server.service.Geocoder
import com.sarqyt.server.service.MediaService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PartnerService
import com.sarqyt.server.service.ReviewService
import com.sarqyt.server.service.SupportService
import com.sarqyt.server.service.normalizeEmail
import com.sarqyt.server.security.RateLimiter
import com.sarqyt.server.security.clientIp
import com.sarqyt.server.service.ContractService
import com.sarqyt.server.security.constantTimeEquals
import com.sarqyt.server.security.hmacSha256
import io.ktor.http.CacheControl
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.auth.authenticate
import com.sarqyt.api.SocialLoginRequest
import com.sarqyt.server.service.SocialProvider
import com.sarqyt.server.service.SocialTokenVerifier
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.http.content.PartData
import io.ktor.http.content.streamProvider
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Duration
import java.time.Instant
import io.ktor.server.http.content.staticFiles
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.put
import io.ktor.server.routing.post
import io.ktor.util.pipeline.PipelineContext
import io.ktor.server.application.ApplicationCall

/** Идентификатор из JWT. Дошли сюда — значит токен уже проверен плагином. */
private fun PipelineContext<Unit, ApplicationCall>.subject(): String =
    call.principal<JWTPrincipal>()?.payload?.getClaim("sub")?.asString()
        ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Сессия недействительна")

/**
 * Устройство текущей сессии. null у токенов, выданных до появления
 * таблицы сессий, — они действительны, но в списке устройств их нет.
 */
private fun PipelineContext<Unit, ApplicationCall>.deviceId(): String? =
    call.principal<JWTPrincipal>()?.payload?.getClaim("did")?.asString()

/** Shared venue codes and legacy sessions never imply owner authority. */
private fun PipelineContext<Unit, ApplicationCall>.ownerSubject(
    merchants: MerchantService,
    recent: Boolean = false,
): String {
    val id = subject()
    val jwt = call.principal<JWTPrincipal>()!!.payload
    val verifiedEmail = jwt.getClaim("owner_email").asString()
    val currentEmail = merchants.merchant(id)?.ownerEmail
    if (verifiedEmail.isNullOrBlank() || verifiedEmail != currentEmail) {
        throw ApiException(403, ErrorCode.FORBIDDEN, "Для этого действия выйдите из кабинета и войдите по почте владельца.")
    }
    val issuedAt = jwt.issuedAt?.toInstant()
    if (recent && (issuedAt == null || issuedAt.isBefore(Instant.now().minusSeconds(15 * 60)))) {
        throw ApiException(403, ErrorCode.FORBIDDEN, "Подтвердите действие: выйдите из кабинета и снова войдите по почте владельца.")
    }
    return id
}

/**
 * Что клиент рассказал о себе при входе.
 *
 * Всё непроверяемо и таковым и остаётся: название показывается владельцу
 * аккаунта, отметка о root/jailbreak попадает в журнал. Ни то, ни другое
 * не влияет на выдачу токена — эвристики на устройстве обходятся, и
 * отказывать по ним значило бы ловить владельцев кастомных прошивок.
 */
private fun ApplicationCall.deviceInfo(): AuthService.DeviceInfo = AuthService.DeviceInfo(
    name = request.header(Api.HEADER_DEVICE_NAME).orEmpty().trim(),
    platform = request.header(Api.HEADER_DEVICE_PLATFORM).orEmpty().trim().lowercase(),
    suspect = request.header(Api.HEADER_DEVICE_INTEGRITY)?.trim()?.lowercase() == Api.DEVICE_SUSPECT,
)

// ── Auth ─────────────────────────────────────────────────────

fun Route.authRoutes(
    auth: AuthService,
    orders: OrderService,
    reviews: ReviewService,
    support: SupportService,
    monitor: Monitoring,
    social: SocialTokenVerifier,
) {

    // Лимиты на стороне приложения: nginx ограничивает только api.sarqytapp.com,
    // а те же эндпоинты доступны через прокси витрины.
    //
    // register() отдаёт лимитер админке: из панели его можно сбросить по IP,
    // когда в лимит упёрся не перебор, а живой человек.
    //
    // Лимиты по IP — с запасом на мобильных операторов: за одним их адресом
    // сотни абонентов, и двадцать входов за десять минут на весь адрес
    // отказывали живым людям в первый же вечер с рекламой. Перебор держат
    // лимиты на адрес почты и на код, а не эти.
    val byIp = monitor.register(RateLimiter(60, Duration.ofMinutes(10), "Слишком много запросов, попробуйте позже"))
    val byEmail = monitor.register(RateLimiter(10, Duration.ofMinutes(10), "Слишком много запросов на этот адрес. Подождите 10 минут"))
    val verifyByIp = monitor.register(RateLimiter(120, Duration.ofMinutes(10), "Слишком много попыток, попробуйте позже"))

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
        val (profile, isNew) = auth.verify(body.email, body.code, source = call.clientIp())
        val userId = auth.userIdByEmail(profile.email)
            ?: throw ApiException(500, ErrorCode.INTERNAL, "Не удалось создать пользователя")
        // После успешного входа это уже не спам по чужому адресу. Сбрасываем
        // лимит доставки, чтобы выход/повторный вход и App Review не упирались
        // в предыдущие корректные запросы пользователя.
        byEmail.reset(normalizeEmail(body.email))
        verifyByIp.reset(call.clientIp())

        val device = call.deviceInfo()
        if (device.suspect) {
            // Вход с устройства, которое само сообщило о root/jailbreak.
            // Ничего не блокируем — заметка человеку в панели: если
            // с этим аккаунтом потом что-то не так, начинать смотреть
            // стоит отсюда.
            monitor.security.record(
                SecurityKind.DEVICE_INTEGRITY, call.clientIp(), call.request.path(),
                "Вход с устройства с признаками root/jailbreak: ${device.name.ifBlank { "без названия" }}",
            )
        }
        call.respond(
            AuthResponse(
                token = auth.issueToken(userId, device = device),
                user = profile,
                isNew = isNew,
            ),
        )
    }

    // Вход через Google и Apple. Токен проверяется по ключам провайдера,
    // перебирать тут нечего, но лимит по IP тот же, что у кода: каждый
    // вызов — сетевой запрос и, возможно, новая строка в users.
    post(Api.Auth.SOCIAL) {
        val body = call.receive<SocialLoginRequest>()
        verifyByIp.check(call.clientIp())
        if (body.idToken.isBlank() || body.idToken.length > 8_192) {
            throw ApiException(400, ErrorCode.VALIDATION, "Пустой токен входа")
        }
        val identity = social.verify(SocialProvider.parse(body.provider), body.idToken)
        val (userId, profile, isNew) = auth.socialSignIn(identity)
        val device = call.deviceInfo()
        if (device.suspect) {
            monitor.security.record(
                SecurityKind.DEVICE_INTEGRITY, call.clientIp(), call.request.path(),
                "Вход с устройства с признаками root/jailbreak: ${device.name.ifBlank { "без названия" }}",
            )
        }
        call.respond(
            AuthResponse(
                token = auth.issueToken(userId, device = device),
                user = profile,
                isNew = isNew,
            ),
        )
    }

    authenticate("user") {
        /** Выход со всех устройств: украденный токен перестаёт работать. */
        post(Api.Auth.LOGOUT_SESSION) {
            auth.logoutSession("user", subject(), deviceId(), call.principal<JWTPrincipal>()!!.payload.sessionIssuedAt(),
                call.receive<com.sarqyt.api.LogoutSessionRequest>().pushToken)
            call.respond(OkResponse())
        }
        post(Api.Auth.LOGOUT) {
            auth.revokeSessions("user", subject())
            auth.clearPushTokens(subject())
            call.respond(OkResponse())
        }

        /** Push-токен устройства: приложение шлёт его после входа и при смене. */
        post(Api.Push.TOKEN) {
            val body = call.receive<PushTokenRequest>()
            auth.registerPushToken(subject(), body.token, body.platform, deviceId(), body.marketing)
            call.respond(OkResponse())
        }

        delete(Api.Push.TOKEN) {
            val body = call.receive<PushTokenRequest>()
            auth.unregisterPushToken(subject(), body.token)
            call.respond(OkResponse())
        }

        /**
         * Где выполнен вход.
         *
         * Нужен, чтобы потеря телефона не стоила выхода отовсюду: раньше
         * единственным способом отозвать чужой токен был LOGOUT, гасящий
         * заодно все свои.
         */
        get(Api.Auth.SESSIONS) {
            call.respond(SessionsResponse(auth.sessions("user", subject(), deviceId())))
        }

        /** Погасить одно устройство. Своё текущее — тоже можно: это выход. */
        delete("${Api.Auth.SESSIONS}/{id}") {
            val id = call.parameters["id"]
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Не указана сессия")
            auth.revokeSession("user", subject(), id)
            call.respond(OkResponse())
        }

        /**
         * Удаление аккаунта. Google Play требует такую возможность из
         * приложения, а не только письмом в поддержку.
         */
        delete(Api.Auth.ME) {
            val userId = subject()
            // Сначала контент, потом профиль: удаление профиля рвёт связь
            // с отзывами не полностью — строки остаются, и найти их после
            // затирания адреса всё ещё можно, а вот сделать это в обратном
            // порядке значит потерять список фотографий человека.
            reviews.eraseUserContent(userId)
            // Переписка с поддержкой — то же самое: личные данные человека,
            // которым после удаления аккаунта негде и незачем оставаться.
            support.eraseUserContent(userId)
            auth.deleteAccount(userId)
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

    get(Api.Catalog.VENUES) {
        val q = call.request.queryParameters
        call.respond(catalog.venues(
            city = q["city"]?.takeIf { it.isNotBlank() },
            lat = q["lat"]?.toDoubleOrNull(), lng = q["lng"]?.toDoubleOrNull(),
        ))
    }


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

/**
 * «Скоро в Sarqyt» для одного города.
 *
 * Без города отвечаем пустым списком, а не всеми обещаниями страны:
 * блок показывается под витриной выбранного города, и чужие вывески
 * в нём — не витринное обещание, а шум.
 */
fun Route.comingSoonRoutes(comingSoon: ComingSoonService) {
    get(Api.ComingSoon.ROOT) {
        call.respond(comingSoon.published(call.request.queryParameters["city"]))
    }
}

/** «Новости Sarqyt»: открыта всем, как и витрина. */
fun Route.newsRoutes(news: com.sarqyt.server.service.NewsService) {
    get(Api.News.ROOT) { call.respond(news.published()) }
}

// ── Отзывы ───────────────────────────────────────────────────

/**
 * Отзывы покупателей.
 *
 * Чтение открыто всем: витрину смотрят и без входа, а оценка, за которой
 * нельзя прочитать текст, ничего не сообщает. Запись — только по токену
 * и только за свой закрытый заказ; всё это проверяет [ReviewService].
 */
fun Route.reviewRoutes(reviews: ReviewService, media: MediaService, monitor: Monitoring) {

    // Лимит по автору, а не по IP: за одним мобильным NAT сидит полгорода.
    // Потолок низкий намеренно — отзыв пишут раз в несколько дней, и
    // десять публикаций за десять минут значат не покупки, а накрутку.
    val writeByUser = monitor.register(
        RateLimiter(10, Duration.ofMinutes(10), "Слишком много отзывов подряд, попробуйте позже"),
    )
    val photoByUser = monitor.register(
        RateLimiter(20, Duration.ofHours(1), "Слишком много загрузок, попробуйте позже"),
    )

    get(Api.Reviews.forMerchant("{id}")) {
        val merchantId = call.parameters["id"]?.takeIf { it.isNotBlank() }
            ?: throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор заведения")
        call.respond(reviews.forMerchant(merchantId))
    }

    authenticate("user") {
        get(Api.Reviews.MINE) {
            call.respond(ReviewsResponse(reviews.mine(subject())))
        }

        post(Api.Reviews.ROOT) {
            val userId = subject()
            writeByUser.check(userId)
            val body = call.receive<CreateReviewRequest>()
            call.respond(
                HttpStatusCode.Created,
                reviews.create(userId, body.orderId.trim(), body.rating, body.text, body.imageUrl),
            )
        }

        post(Api.Reviews.PHOTO) {
            photoByUser.check(subject())
            val part = call.receiveMultipart().readPart()
            val file = part as? PartData.FileItem
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Файл не приложен")
            val bytes = try {
                file.streamProvider().use { it.readNBytes(MediaService.MAX_BYTES + 1) }
            } finally {
                file.dispose()
            }
            call.respond(PhotoUploadResponse(media.save(bytes, reviewOwner = subject())))
        }

        post(Api.Reviews.report("{id}")) {
            reviews.report(subject(), call.parameters["id"].orEmpty())
            call.respond(OkResponse())
        }
    }
}

// ── Поддержка ────────────────────────────────────────────────

/**
 * Чат с поддержкой.
 *
 * Весь раздел под авторизацией: переписка принадлежит аккаунту, и
 * отвечать гостю, которого между запусками не опознать, некому.
 *
 * Лимит — по автору, а не по IP: за одним мобильным NAT сидит полгорода,
 * а поток сообщений от одного человека это как раз то, от чего защищаемся.
 * Потолок высокий: в разговоре нормально написать десять коротких реплик
 * подряд, ненормально — сто.
 */
fun Route.supportRoutes(support: SupportService, monitor: Monitoring) {

    val writeByUser = monitor.register(
        RateLimiter(30, Duration.ofMinutes(10), "Слишком много сообщений подряд, подождите немного"),
    )

    authenticate("user") {

        get(Api.Support.ROOT) {
            call.respond(support.thread(subject()))
        }

        post(Api.Support.ROOT) {
            val userId = subject()
            writeByUser.check(userId)
            val body = call.receive<SendSupportMessageRequest>()
            call.respond(support.send(userId, body.text))
        }

        post(Api.Support.READ) {
            support.markUserRead(subject())
            call.respond(OkResponse())
        }
    }
}

// ── Заказы и оплата ──────────────────────────────────────────

fun Route.orderRoutes(orders: OrderService, config: Config, monitor: Monitoring) {
    val audit = PaymentAudit(monitor.security)

    /**
     * Лимит на вебхук — по IP отправителя.
     *
     * Потолок высокий намеренно: провайдер обязан повторять доставку, пока
     * не получит 200, и в час пик это десятки уведомлений в минуту с одного
     * адреса. Смысл лимита не в них, а в том, чтобы перебор по эндпоинту
     * (чужие идентификаторы платежей, подбор подписи) упирался в стену.
     */
    val webhookByIp = monitor.register(
        RateLimiter(300, Duration.ofMinutes(10), "Слишком много уведомлений, попробуйте позже"),
    )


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
            // Ключ повтора приходит от клиента и живёт в пределах его же
            // платежей: подставить чужой ключ бессмысленно — поиск идёт
            // вместе с userId.
            val idempotencyKey = call.request.headers[IDEMPOTENCY_HEADER]?.trim()?.take(80)
            val intent = orders.initPayment(userId, body.listingId.toLong(), idempotencyKey)

            if (config.paymentsSimulated) {
                val order = orders.confirmPayment(intent.paymentId, kaspiId = "sim-${intent.paymentId}")
                call.respond(
                    PaymentStatusResponse(
                        paymentId = intent.paymentId,
                        status = com.sarqyt.api.PaymentStatus.SUCCESS,
                        order = order,
                        amount = intent.amount,
                        currency = intent.currency,
                        provider = intent.provider,
                    ),
                )
            } else {
                call.respond(HttpStatusCode.Accepted, intent)
            }
        }

        /**
         * Сам покупатель заказ не отменяет — только поддержка (оферта, п. 4).
         *
         * Закрыто здесь, а не только в приложении: старые версии в сторах
         * ещё показывают кнопку. Отмена с возвратом идёт через админку и бот.
         */
        patch(Api.Orders.ROOT + "/{id}/cancel") {
            throw ApiException(
                403,
                ErrorCode.FORBIDDEN,
                "Отменить заказ можно через поддержку — не позднее чем за 1 час до конца выдачи. Раздел «Поддержка» в приложении.",
            )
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
            val view = orders.paymentView(subject(), id)
            call.respond(view)
        }

        /**
         * Покупатель ушёл с оплаты — снимаем резерв, не дожидаясь таймера.
         *
         * Отвечает статусом платежа, а не «ок»: между нажатием отмены и
         * этим запросом мог прийти вебхук об успехе, и тогда у человека
         * уже есть заказ — клиенту важно показать его, а не экран отказа.
         */
        post(Api.Payments.cancel("{id}")) {
            val id = call.parameters["id"].orEmpty()
            val userId = subject()
            orders.cancelPayment(userId, id)
            call.respond(orders.paymentView(userId, id))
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

        // Тело вебхука — несколько сотен байт. Всё, что больше, читать
        // незачем: распакованный мегабайтный JSON тут только съедает память.
        webhookByIp.check(call.clientIp())

        val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (declared != null && declared > MAX_WEBHOOK_BODY) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "тело больше $MAX_WEBHOOK_BODY байт", call.clientIp())
            throw ApiException(413, ErrorCode.VALIDATION, "Слишком большое тело вебхука")
        }

        val raw = call.receiveText()
        if (raw.length > MAX_WEBHOOK_BODY) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "тело больше $MAX_WEBHOOK_BODY байт", call.clientIp())
            throw ApiException(413, ErrorCode.VALIDATION, "Слишком большое тело вебхука")
        }
        audit.record(PaymentEvent.WEBHOOK_RECEIVED, "?", "получено ${raw.length} байт", call.clientIp())

        // Метка времени в подписи. Без неё пара «тело + подпись» валидна
        // вечно: перехваченный однажды вебхук повторяется в любой момент,
        // и повтор FAILED гасит чужой платёж, заново начатый пользователем.
        val timestamp = call.request.headers[WEBHOOK_TIMESTAMP_HEADER]?.trim()?.toLongOrNull()
            ?: run {
                audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "нет метки времени", call.clientIp())
                throw ApiException(401, ErrorCode.UNAUTHORIZED, "Нет метки времени вебхука")
            }
        val age = Duration.between(Instant.ofEpochSecond(timestamp), Instant.now()).abs()
        if (age > WEBHOOK_MAX_SKEW) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "метка времени вне окна", call.clientIp())
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Метка времени вебхука вне допустимого окна")
        }

        // Метка времени входит в подписываемое значение: иначе её меняют,
        // не трогая подписи, и повтор снова проходит проверку.
        val expected = hmacSha256(config.kaspiWebhookSecret, "$timestamp.$raw")
        val provided = call.request.headers["X-Kaspi-Signature"]?.trim()?.lowercase()
        if (!constantTimeEquals(provided, expected)) {
            // В журнал не попадают ни ожидаемая подпись, ни присланная:
            // первая — производная от секрета, вторая помогает подбирать.
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "неверная подпись", call.clientIp())
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Некорректная подпись вебхука")
        }

        // Разбор после проверки подписи: неподписанному телу нечего делать
        // даже в парсере. Кривой JSON от подписавшего — это 400, а не 500.
        val body = try {
            webhookJson.decodeFromString<KaspiWebhook>(raw)
        } catch (e: SerializationException) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "нечитаемое тело", call.clientIp())
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректное тело вебхука")
        }
        audit.record(PaymentEvent.VERIFIED, body.paymentId, "подпись верна, статус ${body.status}", call.clientIp())

        when (body.status.uppercase()) {
            "SUCCESS", "SUCCEEDED", "PAID" -> orders.confirmPayment(
                paymentId = body.paymentId,
                kaspiId = body.kaspiPaymentId,
                paidAmount = body.amount,
                paidCurrency = body.currency,
            )
            else -> orders.failPayment(body.paymentId)
        }
        call.respond(OkResponse())
    }

    /**
     * Вебхук I-Pay: QR-оплата закрылась тем или иным исходом.
     *
     * Отличий от вебхука Kaspi два, и оба принципиальные.
     *
     * Первое: **метки времени в подписи нет** — схему диктует шлюз, и он
     * подписывает голое тело. Значит, пара «тело + подпись» валидна
     * вечно, и защита от повтора здесь одна — идемпотентность: повторный
     * `payment.success` возвращает уже созданный заказ, а повторный
     * `payment.failed` по закрытому платежу не делает ничего. Шлюз при
     * этом повторяет доставку сам (до трёх раз), так что дубли — норма,
     * а не признак атаки.
     *
     * Второе: **шлюз не знает нашего идентификатора платежа**. У QR нет
     * поля, куда его вписать, поэтому он присылает свой номер операции,
     * а мы ищем по нему свой платёж. Номер сохраняется при создании
     * ссылки — до того, как её увидит покупатель.
     */
    post(Api.Payments.IPAY_WEBHOOK) {
        if (!config.ipayEnabled) {
            // Не 500: адрес просто не работает в этой конфигурации, и
            // отвечать на него ошибкой сервера значит звать разбираться.
            throw ApiException(404, ErrorCode.PAYMENT_FAILED, "QR-оплата не включена")
        }
        if (config.ipayWebhookSecret.isBlank()) {
            throw ApiException(500, ErrorCode.INTERNAL, "Вебхук не сконфигурирован")
        }
        webhookByIp.check(call.clientIp())

        val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (declared != null && declared > MAX_WEBHOOK_BODY) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "тело больше $MAX_WEBHOOK_BODY байт", call.clientIp())
            throw ApiException(413, ErrorCode.VALIDATION, "Слишком большое тело вебхука")
        }
        val raw = call.receiveText()
        if (raw.length > MAX_WEBHOOK_BODY) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "тело больше $MAX_WEBHOOK_BODY байт", call.clientIp())
            throw ApiException(413, ErrorCode.VALIDATION, "Слишком большое тело вебхука")
        }
        audit.record(PaymentEvent.WEBHOOK_RECEIVED, "?", "I-Pay, получено ${raw.length} байт", call.clientIp())

        // Подпись — HMAC-SHA256 от сырого тела с префиксом «sha256=».
        // Сравнивается всё значение целиком вместе с префиксом: иначе
        // подпись, присланная без него, проходила бы наравне с честной.
        val expected = "sha256=" + hmacSha256(config.ipayWebhookSecret, raw)
        val provided = call.request.headers[IPAY_SIGNATURE_HEADER]?.trim()?.lowercase()
        if (!constantTimeEquals(provided, expected)) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "неверная подпись I-Pay", call.clientIp())
            throw ApiException(401, ErrorCode.UNAUTHORIZED, "Некорректная подпись вебхука")
        }

        val body = try {
            webhookJson.decodeFromString<IPayWebhook>(raw)
        } catch (e: SerializationException) {
            audit.record(PaymentEvent.WEBHOOK_REJECTED, "?", "нечитаемое тело I-Pay", call.clientIp())
            throw ApiException(400, ErrorCode.VALIDATION, "Некорректное тело вебхука")
        }

        val paymentId = orders.paymentIdByProviderRef(PaymentProviderId.IPAY, body.paymentId)
            ?: run {
                // Подпись верна, а платежа нет. Это не атака, а расхождение:
                // операция могла быть создана не нами (тот же проект шлюза
                // используют и вручную). Отвечаем 200, иначе шлюз будет
                // ретраить её до упора.
                audit.record(
                    PaymentEvent.DUPLICATE_EVENT,
                    "?",
                    "операция ${body.paymentId} не наша — пропущена",
                    call.clientIp(),
                )
                call.respond(OkResponse())
                return@post
            }

        audit.record(PaymentEvent.VERIFIED, paymentId, "I-Pay: ${body.event}", call.clientIp())

        when (body.event) {
            IPAY_EVENT_SUCCESS -> orders.confirmPayment(
                paymentId = paymentId,
                kaspiId = body.paymentId,
                paidAmount = body.amount,
                // Шлюз валюту не присылает, и присылать ему нечего:
                // Integration API работает только в тенге. Подставляем её
                // явно, чтобы сверка валют не выключалась молча.
                paidCurrency = KZT,
            )
            // payment.failed и payment.expired — оба означают, что денег
            // не будет и бокс пора вернуть на витрину.
            in IPAY_EVENTS_FAILED -> orders.failPayment(paymentId)
            // Незнакомое событие (новое у шлюза, промежуточное) резерв не
            // снимает: раньше любое такое уведомление возвращало бокс на
            // витрину, хотя покупатель мог ещё платить. Финал всё равно
            // узнаем — опрос статуса в paymentView спрашивает шлюз сам.
            else -> audit.record(PaymentEvent.DUPLICATE_EVENT, paymentId, "I-Pay: событие ${body.event.take(40)} пропущено", call.clientIp())
        }
        call.respond(OkResponse())
    }
}

private val webhookJson = Json { ignoreUnknownKeys = true }

/**
 * Заголовок ключа идемпотентности при создании заказа. Имя стандартное —
 * такое же, как у Stripe и прочих: клиентам не приходится его выяснять.
 */
private const val IDEMPOTENCY_HEADER = "Idempotency-Key"

/** Потолок тела вебхука: реальные уведомления — сотни байт. */
private const val MAX_WEBHOOK_BODY = 8 * 1024

/** Заголовок с меткой времени. Точное имя согласуется с Kaspi при подключении. */
private const val WEBHOOK_TIMESTAMP_HEADER = "X-Kaspi-Timestamp"

/** Больше пяти минут расхождения — это не сеть тормозит, это повтор. */
private val WEBHOOK_MAX_SKEW: Duration = Duration.ofMinutes(5)

/** Общий ключ лимитера входа по коду заведения: один счётчик на все адреса. */
private const val MERCHANT_LOGIN_KEY = "merchant-login"

/** Заголовок подписи I-Pay: значение вида «sha256=<hex>». */
private const val IPAY_SIGNATURE_HEADER = "X-Webhook-Signature"

/** Событие успешной оплаты в вебхуке I-Pay. */
private const val IPAY_EVENT_SUCCESS = "payment.success"

/** События I-Pay, после которых денег не будет и резерв снимается. */
private val IPAY_EVENTS_FAILED = setOf("payment.failed", "payment.expired")

/**
 * Тело вебхука I-Pay.
 *
 * [paymentId] — номер операции **шлюза**, а не наш: по нему мы находим
 * свой платёж. Остальные поля уведомления (`type`, `status`, `receiptUrl`,
 * `orderNumber`, `timestamp`) здесь не описаны намеренно — решение
 * принимается по событию и сумме, а лишние поля в модели создают
 * впечатление, что на них кто-то опирается.
 */
@kotlinx.serialization.Serializable
data class IPayWebhook(
    val event: String,
    val paymentId: String,
    /** Сумма от шлюза, ₸. Сверяется с суммой заказа. */
    val amount: Int? = null,
)

@kotlinx.serialization.Serializable
data class KaspiWebhook(
    val paymentId: String,
    val status: String,
    val kaspiPaymentId: String? = null,
    /** Сумма от провайдера. Сверяется с суммой заказа. */
    val amount: Int? = null,
    /**
     * Валюта от провайдера. Сверяется с валютой платежа: без этого
     * «1550» в любой валюте закрывает заказ на 1550 ₸.
     */
    val currency: String? = null,
)

// ── Вход партнёра по почте ───────────────────────────────────

/**
 * Владелец входит в кабинет по своей почте: код приходит письмом.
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
        // Планшет в зале — то самое устройство, которое уходит из рук
        // вместе с персоналом: строка сессии на него нужна не меньше,
        // чем на телефон покупателя.
        val response = partners.verify(body.email, body.code, call.deviceInfo(), source = call.clientIp(), merchantCode = body.merchantCode)
        verifyByIp.reset(call.clientIp())
        call.respond(response)
    }
}

/**
 * Раздача загруженных фотографий.
 *
 * Отдаёт сам Ktor, а не nginx: адрес живёт под `/api/`, который уже
 * проксируется на сервер с обоих доменов, — заводить отдельный location
 * и следить, чтобы том был примонтирован в два контейнера, дороже.
 *
 * Кэш длинный и неизменяемый: имя файла случайное и никогда не
 * переиспользуется, поэтому картинка по одному адресу — всегда одна.
 */
fun Route.mediaRoutes(config: Config) {
    staticFiles(Api.MEDIA, File(config.mediaDir)) {
        cacheControl { listOf(CacheControl.MaxAge(maxAgeSeconds = 365 * 24 * 60 * 60)) }
        enableAutoHeadResponse()
    }
}

// ── Кабинет заведения ────────────────────────────────────────

fun Route.merchantRoutes(
    merchants: MerchantService,
    auth: AuthService,
    monitor: Monitoring,
    media: MediaService,
    geocoder: Geocoder,
    contracts: ContractService,
    reviews: ReviewService,
    posIntegration: com.sarqyt.server.pos.PosIntegrationService,
) {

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
        // Знание одного кода не должно сбрасывать лимит подбора остальных.
        call.respond(
            MerchantAuthResponse(
                token = auth.issueToken(merchant.id, subjectType = "merchant"),
                merchant = merchant,
            ),
        )
    }

    /**
     * Лимит на загрузку фотографий — по заведению, а не по IP: планшет
     * в зале и телефон владельца сидят за одним NAT, а пятьсот картинок
     * в час с одного кабинета означают не работу, а забитый диск.
     */
    val photoByMerchant = monitor.register(
        RateLimiter(60, Duration.ofHours(1), "Слишком много загрузок, попробуйте позже"),
    )

    val posPreviewByMerchant = monitor.register(
        RateLimiter(3, Duration.ofMinutes(1), "Меню недавно запрашивали. Попробуйте через минуту"),
    )

    authenticate("merchant") {
        get(com.sarqyt.api.PosApi.CONNECTION) {
            call.respond(posIntegration.status(ownerSubject(merchants)))
        }
        post(com.sarqyt.api.PosApi.CATALOG_PREVIEW) {
            val merchantId = ownerSubject(merchants)
            posPreviewByMerchant.check(merchantId)
            val preview = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                posIntegration.preview(merchantId)
            }
            call.respond(preview)
        }

        /**
         * Фотография позиции. Приходит как multipart с полем `file`.
         *
         * Читаем в память целиком: потолок — пять мегабайт, и городить
         * потоковую запись ради снимка с телефона незачем. Всё, что
         * больше, обрывается на чтении, а не после того, как приехало.
         */
        post(Api.Merchant.PHOTO) {
            photoByMerchant.check(subject())

            val part = call.receiveMultipart().readPart()
            val file = part as? PartData.FileItem
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Файл не приложен")

            val bytes = try {
                file.streamProvider().use { it.readNBytes(MediaService.MAX_BYTES + 1) }
            } finally {
                file.dispose()
            }

            call.respond(PhotoUploadResponse(media.save(bytes)))
        }

        post(Api.Merchant.PUSH_TOKEN) {
            val request = call.receive<PushTokenRequest>()
            auth.registerMerchantPushToken(subject(), request.token, request.platform, deviceId())
            call.respond(OkResponse())
        }
        delete(Api.Merchant.PUSH_TOKEN) {
            auth.unregisterMerchantPushToken(subject(), call.receive<PushTokenRequest>().token)
            call.respond(OkResponse())
        }
        post(Api.Merchant.LOGOUT_SESSION) {
            auth.logoutSession("merchant", subject(), deviceId(), call.principal<JWTPrincipal>()!!.payload.sessionIssuedAt(),
                call.receive<com.sarqyt.api.LogoutSessionRequest>().pushToken)
            call.respond(OkResponse())
        }
        post(Api.Merchant.LOGOUT) {
            auth.clearMerchantPushTokens(subject())
            auth.revokeSessions("merchant", subject())
            call.respond(OkResponse())
        }

        /** Удаление кабинета владельцем — см. [MerchantService.closeAccount]. */
        delete(Api.Merchant.ME) {
            val id = ownerSubject(merchants, recent = true)
            merchants.closeAccount(id)
            monitor.security.record("MERCHANT_ACCOUNT_CLOSED", call.clientIp(), call.request.path(), "merchant=$id")
            auth.clearMerchantPushTokens(subject())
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
                    positions = merchants.positions(id),
                ),
            )
        }

        put(Api.Merchant.POSITIONS + "/{id}") {
            val position = call.receive<com.sarqyt.api.SavedPosition>()
            if (position.id != call.parameters["id"]) throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор")
            call.respond(merchants.savePosition(subject(), position))
        }
        delete(Api.Merchant.POSITIONS + "/{id}") {
            merchants.deletePosition(subject(), call.parameters["id"].orEmpty())
            call.respond(OkResponse())
        }
        post(Api.Merchant.POSITIONS + "/{id}/publish") {
            call.respond(merchants.publishPosition(subject(), call.parameters["id"].orEmpty(), call.receive()))
        }
        get(Api.Merchant.PUBLICATION_HISTORY) {
            call.respond(merchants.publicationHistory(subject(), call.request.queryParameters["before"]?.toIntOrNull()))
        }

        post(Api.Merchant.LISTINGS) {
            val body = call.receive<CreateListingRequest>()
            val created = merchants.createListing(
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
                    requestId = body.requestId,
                    morningFrom = body.morningFrom,
                    morningTo = body.morningTo,
                )
            call.respond(created)
        }

        /**
         * Правка позиции. PATCH, а не PUT: тело описывает новое состояние
         * тех полей, которые заведение вправе менять, а вид и день
         * публикации остаются прежними.
         */
        patch(Api.Merchant.LISTINGS + "/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: throw ApiException(400, ErrorCode.VALIDATION, "Некорректный идентификатор")
            val body = call.receive<UpdateListingRequest>()
            call.respond(
                merchants.updateListing(
                    merchantId = subject(),
                    listingId = id,
                    description = body.description,
                    price = body.price,
                    oldPrice = body.oldPrice,
                    bags = body.bags,
                    from = body.from,
                    to = body.to,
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

        /**
         * Заведение правит свою карточку само.
         *
         * Точку на карте пересчитываем здесь, а не в сервисе: геокодер
         * ходит в сеть, а там транзакция. Считаем только когда адрес
         * действительно изменился — Nominatim просят не дёргать зря,
         * а сохранение профиля ради реквизитов адреса не касается.
         *
         * Промах геокодера не мешает сохранить: заведение с прежней точкой
         * хуже, чем с новой, но заведение, которому не дали поменять
         * название из-за незнакомого адреса, хуже обоих.
         */
        patch(Api.Merchant.PROFILE) {
            // Без «входа не дольше 15 минут назад»: реквизиты после первого
            // заполнения меняет только поддержка (см. updateProfile), а ради
            // названия и фото выгонять владельца из кабинета незачем.
            val id = ownerSubject(merchants)
            val body = call.receive<UpdateMerchantProfileRequest>()
            val current = merchants.merchant(id)
                ?: throw ApiException(401, ErrorCode.UNAUTHORIZED, "Заведение не найдено")

            val moved = body.address.trim() != current.address.trim()
            val place = if (moved) runCatching { geocoder.find(current.city, body.address) }.getOrNull() else null

            val updated = merchants.updateProfile(
                    merchantId = id,
                    name = body.name,
                    address = body.address,
                    imageUrl = body.imageUrl,
                    payoutAccount = body.payoutAccount,
                    lat = place?.lat,
                    lng = place?.lng,
                )
            monitor.security.record("MERCHANT_PROFILE_UPDATED", call.clientIp(), call.request.path(), "merchant=$id")
            call.respond(updated)
        }

        get(Api.Merchant.REVIEWS) {
            call.respond(reviews.forMerchant(subject()))
        }

        post(Api.Merchant.reviewReply("{id}")) {
            val body = call.receive<ReviewReplyRequest>()
            call.respond(reviews.reply(subject(), call.parameters["id"].orEmpty(), body.text))
        }

        get(Api.Merchant.PAYOUTS) {
            call.respond(merchants.payouts(ownerSubject(merchants)))
        }

        get(Api.Merchant.PICKUP_QR) {
            call.respond(merchants.pickupQr(subject()))
        }

        post(Api.Merchant.PICKUP_QR_ROTATE) {
            call.respond(merchants.pickupQr(ownerSubject(merchants, recent = true), rotate = true))
        }

        // ── Договор присоединения ────────────────────────────
        //
        // Договор готовим мы, подписывает его заведение своей ЭЦП.
        // Кабинет здесь только показывает документ и передаёт подпись:
        // всё, что решает, подписан договор или нет, живёт на сервере.

        get(Api.Merchant.CONTRACT) {
            val contract = contracts.ensure(ownerSubject(merchants))
                ?: throw ApiException(
                    404,
                    ErrorCode.VALIDATION,
                    "Договор появится, как только в профиле будут указаны БИН/ИИН и счёт",
                )
            call.respond(contract)
        }

        get(Api.Merchant.CONTRACT_DOCUMENT) {
            val forSigning = call.request.queryParameters["forSigning"] == "true"
            val (number, bytes) = contracts.document(ownerSubject(merchants, recent = forSigning))
            call.respondFile(number, "application/pdf", "pdf", bytes)
        }

        get(Api.Merchant.CONTRACT_SIGNATURE) {
            val (number, bytes) = contracts.signature(ownerSubject(merchants))
            // application/pkcs7-signature — тот тип, по которому файл
            // узнают и проверялка НУЦ, и почтовые клиенты.
            call.respondFile(number, "application/pkcs7-signature", "p7s", bytes)
        }

        post(Api.Merchant.CONTRACT_SIGN) {
            val merchantId = ownerSubject(merchants, recent = true)
            val body = call.receive<SignContractRequest>()
            val ip = call.clientIp()
            call.respond(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                contracts.sign(merchantId, body.cms, ip)
            })
        }

        // Подписание с телефона: кабинет заводит процедуру и потом
        // спрашивает, чем она кончилась. В режиме SIGEX подпись получает
        // серверный фоновый процесс; в локальном — маршрут mgovSign.
        post(Api.Merchant.CONTRACT_MOBILE_SIGN) {
            val merchantId = ownerSubject(merchants, recent = true)
            call.respond(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                contracts.startMobileSign(merchantId)
            })
        }

        get("${Api.Merchant.CONTRACT_MOBILE_SIGN}/{token}") {
            val token = call.parameters["token"].orEmpty()
            call.respond(contracts.mobileSignStatus(ownerSubject(merchants), token))
        }
    }
}

/**
 * Точка для приложения eGov mobile.
 *
 * Открыта без авторизации, и иначе быть не может: приложение приходит
 * со своей стороны, зная только адрес из QR-кода. Секрет — сам адрес:
 * тридцать два случайных знака, один договор, десять минут, одно
 * подписание.
 *
 * GET отдаёт документ, POST приносит подпись. Оба на одном адресе —
 * так это и устроено у eGov mobile.
 */
fun Route.mgovSignRoutes(contracts: ContractService, monitor: Monitoring) {

    // Ссылка одноразовая и живёт минуты, но она публичная: без лимита
    // по ней можно молотить перебором в надежде поймать чужую.
    val byIp = monitor.register(
        RateLimiter(60, Duration.ofMinutes(10), "Слишком много запросов, попробуйте позже"),
    )

    get("${Api.MGOV_SIGN}/{token}") {
        byIp.check(call.clientIp())
        call.respond(contracts.documentForMobile(call.parameters["token"].orEmpty()))
    }

    post("${Api.MGOV_SIGN}/{token}") {
        byIp.check(call.clientIp())
        val token = call.parameters["token"].orEmpty()
        contracts.acceptMobileSignature(token, call.receive(), call.clientIp())
        call.respond(OkResponse())
    }
}

/**
 * Файл на скачивание с человеческим именем.
 *
 * Имя видно партнёру в папке «Загрузки» и уходит вместе с файлом дальше —
 * в банк, юристу, в суд. «document.pdf» там означает, что через полгода
 * никто не поймёт, что это за файл.
 */
private suspend fun ApplicationCall.respondFile(
    number: String,
    contentType: String,
    extension: String,
    bytes: ByteArray,
) {
    response.header(
        HttpHeaders.ContentDisposition,
        ContentDisposition.Attachment
            .withParameter(ContentDisposition.Parameters.FileName, "$number.$extension")
            .toString(),
    )
    respondBytes(bytes, ContentType.parse(contentType))
}
