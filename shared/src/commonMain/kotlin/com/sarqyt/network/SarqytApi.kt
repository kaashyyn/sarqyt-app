package com.sarqyt.network

import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.AttachReferralRequest
import com.sarqyt.api.PickupByQrRequest
import com.sarqyt.api.PushTokenRequest
import com.sarqyt.api.PickupByQrResponse
import com.sarqyt.api.AttachReferralResponse
import com.sarqyt.api.AuthResponse
import com.sarqyt.api.CreateOrderRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ListingsResponse
import com.sarqyt.api.ComingSoonResponse
import com.sarqyt.api.MeResponse
import com.sarqyt.api.OnboardingRequest
import com.sarqyt.api.OrdersResponse
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.PartnerAuthResponse
import com.sarqyt.api.PartnerCodeRequest
import com.sarqyt.api.PartnerCodeResponse
import com.sarqyt.api.PartnerVerifyRequest
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.UpdateListingRequest
import com.sarqyt.api.PickupRequest
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.api.UpdateMerchantProfileRequest
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantPickupQrResponse
import com.sarqyt.api.ContractDto
import com.sarqyt.api.MobileSignStartResponse
import com.sarqyt.api.MobileSignStatusResponse
import com.sarqyt.api.PhotoUploadResponse
import com.sarqyt.api.CreateReviewRequest
import com.sarqyt.api.ReviewsResponse
import com.sarqyt.api.ReviewReplyRequest
import com.sarqyt.api.ReferralApi
import com.sarqyt.api.ReferralSource
import com.sarqyt.api.RequestCodeRequest
import com.sarqyt.api.RequestCodeResponse
import com.sarqyt.api.SendSupportMessageRequest
import com.sarqyt.api.ServerInfo
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.api.VerifyRequest
import com.sarqyt.api.SocialLoginRequest
import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.Order
import com.sarqyt.model.Review
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import com.sarqyt.api.SessionDto
import com.sarqyt.api.SessionsResponse
import com.sarqyt.platform.deviceIdentity
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.put
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Ошибка API в виде, пригодном для показа пользователю.
 * [code] нужен там, где реакция зависит от причины: истёкший код входа,
 * распроданный бокс, закрывшееся окно выдачи.
 */
class SarqytApiException(
    val code: String,
    override val message: String,
) : Exception(message)

/**
 * Чем закончилась попытка оформить заказ.
 *
 * Отдельный тип, а не «ответ сервера как есть»: у сервера три разных
 * ответа на одно нажатие «Оплатить», и раньше клиент знал только про
 * один из них.
 */
sealed interface CheckoutResult {

    /** Оплата уже закрыта — заказ есть, можно показывать код выдачи. */
    data class Done(val order: Order) : CheckoutResult

    /**
     * Счёт выставит человек через Kaspi Pay: ссылки, по которой можно
     * заплатить самому, не существует. Клиенту остаётся показать номер,
     * на который придёт счёт, и ждать подтверждения.
     */
    data class AwaitingInvoice(val intent: PaymentIntent) : CheckoutResult

    /**
     * Платёж создан, статус пока не финальный — нужно опрашивать.
     *
     * @param payUrl ссылка на оплату, если провайдер её выдал. У QR-оплаты
     *   это `pay.kaspi.kz/pay/…`: человек платит по ней сам, и не открыть
     *   её значит показать «ждём оплату» экрану, с которого заплатить
     *   негде. Пусто — платить по ссылке нельзя, остаётся только ждать.
     */
    data class Pending(
        val paymentId: String,
        val expiresInMinutes: Int = 0,
        val payUrl: String = "",
    ) : CheckoutResult
}

/**
 * Клиент HTTP API Sarqyt App.
 *
 * Заменяет MockListingRepository: каталог, заказы и профиль приходят
 * с сервера. Движок Ktor подхватывается платформенный — ktor-client-android
 * на Android и ktor-client-darwin на iOS, оба уже в зависимостях :shared.
 *
 * @param tokenProvider отдаёт сохранённый JWT; после выхода возвращает null
 */
class SarqytApi(
    private val baseUrl: String,
    private val tokenProvider: () -> String?,
    private val client: HttpClient = HttpClient {
        expectSuccess = false
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    },
) {

    /** Режим сервера: симулируются ли оплата и SMS. */
    suspend fun info(): ServerInfo {
        val r = client.get(url(Api.INFO))
        return checked(r).body()
    }

    /** Публичный каталог Apple: без токена сессии и идентификатора устройства. */
    suspend fun publishedIosRelease(
        app: com.sarqyt.model.StoreApp = com.sarqyt.model.StoreApp.CUSTOMER,
    ): com.sarqyt.model.PublishedIosRelease? {
        // Кэш Apple может ещё отдавать предыдущую версию после публикации.
        // Меняем ключ раз в час, сохраняя общий кэш между устройствами.
        val lookupHour = com.sarqyt.platform.nowEpochSeconds() / 3600
        val response = client.get("https://itunes.apple.com/lookup?id=${app.trackId}&country=kz&entity=software&refresh=$lookupHour")
        if (!response.status.isSuccess()) error("App Store lookup failed")
        // Apple может вернуть text/javascript вместо application/json.
        val lookup = Json { ignoreUnknownKeys = true }.decodeFromString<com.sarqyt.model.IosLookupResponse>(
            response.body<String>()
        )
        return lookup.results.firstOrNull { it.bundleId == app.bundleId && it.trackId == app.trackId }
    }

    fun close() = client.close()

    /** «Скоро в Sarqyt» для города: сервер уже убрал тех, кто подключился. */
    suspend fun comingSoon(city: String): ComingSoonResponse =
        checked(client.get(url(Api.ComingSoon.ROOT)) { parameter("city", city) }).body()

    /** «Новости Sarqyt» для главной, свежие первыми. */
    suspend fun news(): com.sarqyt.api.NewsResponse =
        checked(client.get(url(Api.News.ROOT))).body()

    // ── Auth ─────────────────────────────────────────────────

    /** @return код из ответа — только если сервер поднят с SMS_CODE_IN_RESPONSE=true. */
    suspend fun requestCode(email: String): String? {
        val r = client.post(url(Api.Auth.REQUEST_CODE)) { jsonBody(RequestCodeRequest(email)) }
        return checked(r).body<RequestCodeResponse>().devCode
    }

    suspend fun verify(email: String, code: String): AuthResponse {
        val r = client.post(url(Api.Auth.VERIFY)) {
            jsonBody(VerifyRequest(email, code))
            device()
        }
        return checked(r).body()
    }

    /** Вход по ID-токену Google или Apple. */
    suspend fun socialSignIn(provider: String, idToken: String): AuthResponse {
        val r = client.post(url(Api.Auth.SOCIAL)) {
            jsonBody(SocialLoginRequest(provider, idToken))
            device()
        }
        return checked(r).body()
    }

    /** Устройства, на которых выполнен вход. */
    suspend fun sessions(): List<SessionDto> =
        checked(client.get(url(Api.Auth.SESSIONS)) { auth() }).body<SessionsResponse>().sessions

    /**
     * Погасить одну сессию. Своя текущая — тоже допустимая цель: это
     * ровно «выйти на этом устройстве».
     */
    suspend fun revokeSession(id: String) {
        checked(client.delete(url(Api.Auth.session(id))) { auth() })
    }

    /**
     * Сообщить серверу код блогера, по чьей ссылке пришёл человек.
     *
     * Вызывается после входа: код привязывается к аккаунту, а до входа
     * аккаунта нет. Ответ с `attached = false` — не ошибка: код мог быть
     * выключен или уже привязан при прошлой установке.
     */
    suspend fun attachReferral(code: String, source: ReferralSource): AttachReferralResponse {
        val r = client.post(url(ReferralApi.ATTACH)) { jsonBody(AttachReferralRequest(code, source)) }
        return checked(r).body()
    }

    // ── Partner auth and dashboard ───────────────────────────

    suspend fun loginPartnerByVenueCode(code: String): com.sarqyt.api.MerchantAuthResponse {
        val r = client.post(url(Api.Merchant.LOGIN)) {
            jsonBody(com.sarqyt.api.MerchantLoginRequest(code))
            device()
        }
        return checked(r).body()
    }

    suspend fun requestPartnerCode(email: String): String? {
        val r = client.post(url(Api.Partner.REQUEST_CODE)) { jsonBody(PartnerCodeRequest(email)) }
        return checked(r).body<PartnerCodeResponse>().devCode
    }

    suspend fun verifyPartner(email: String, code: String, merchantCode: String? = null): PartnerAuthResponse {
        val r = client.post(url(Api.Partner.VERIFY)) {
            jsonBody(PartnerVerifyRequest(email, code, merchantCode))
            device()
        }
        return checked(r).body()
    }

    suspend fun partnerState(): MerchantStateResponse {
        val r = client.get(url(Api.Merchant.ME)) { auth() }
        return checked(r).body()
    }

    /** Отзывает все активные сессии заведения, а не только стирает локальный JWT. */
    suspend fun partnerLogout() {
        checked(client.post(url(Api.Merchant.LOGOUT)) { auth() })
    }

    /** Удаление кабинета: вход и витрина закрываются, договор и выплаты сервер хранит. */
    suspend fun deletePartnerAccount() {
        checked(client.delete(url(Api.Merchant.ME)) { auth() })
    }

    suspend fun savePartnerPosition(position: com.sarqyt.api.SavedPosition): com.sarqyt.api.SavedPosition =
        checked(client.put(url(Api.Merchant.POSITIONS + "/${position.id}")) { jsonBody(position) }).body()

    suspend fun deletePartnerPosition(id: String) {
        checked(client.delete(url(Api.Merchant.POSITIONS + "/$id")) { auth() })
    }

    suspend fun publishPartnerPosition(id: String, request: com.sarqyt.api.PublishPositionRequest): Listing =
        checked(client.post(url(Api.Merchant.POSITIONS + "/$id/publish")) { jsonBody(request) }).body()

    suspend fun partnerPublicationHistory(before: Int? = null): com.sarqyt.api.PublicationHistoryResponse =
        checked(client.get(url(Api.Merchant.PUBLICATION_HISTORY)) {
            auth()
            if (before != null) parameter("before", before)
        }).body()

    suspend fun createPartnerListing(request: CreateListingRequest): Listing {
        val r = client.post(url(Api.Merchant.LISTINGS)) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun updatePartnerListing(id: Int, request: UpdateListingRequest): Listing {
        val r = client.patch(url(Api.Merchant.listing(id))) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun withdrawPartnerListing(id: Int) {
        checked(client.delete(url(Api.Merchant.listing(id))) { auth() })
    }

    suspend fun confirmPartnerPickup(code: String): MerchantOrderDto {
        val r = client.post(url(Api.Merchant.PICKUP)) { jsonBody(PickupRequest(code)) }
        return checked(r).body()
    }

    suspend fun markPartnerNoShow(orderId: String): MerchantOrderDto {
        val r = client.patch(url(Api.Merchant.noShow(orderId))) { auth() }
        return checked(r).body()
    }

    /**
     * Отзывы о самом заведении: кабинету не нужно знать свой id —
     * сервер берёт его из токена.
     */
    suspend fun partnerReviews(): MerchantReviews =
        checked(client.get(url(Api.Merchant.REVIEWS)) { auth() }).body()

    suspend fun replyToReview(reviewId: String, text: String): Review =
        checked(client.post(url(Api.Merchant.reviewReply(reviewId))) {
            jsonBody(ReviewReplyRequest(text))
        }).body()

    suspend fun partnerPayouts(): PayoutsResponse =
        checked(client.get(url(Api.Merchant.PAYOUTS)) { auth() }).body()

    suspend fun updatePartnerProfile(request: UpdateMerchantProfileRequest): MerchantDto {
        val r = client.patch(url(Api.Merchant.PROFILE)) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun partnerPickupQr(): MerchantPickupQrResponse =
        checked(client.get(url(Api.Merchant.PICKUP_QR)) { auth() }).body()

    suspend fun partnerContract(): ContractDto? {
        val r = client.get(url(Api.Merchant.CONTRACT)) { auth() }
        if (r.status == HttpStatusCode.NotFound) return null
        return checked(r).body()
    }

    suspend fun uploadPartnerPhoto(bytes: ByteArray, mimeType: String): String {
        val extension = if (mimeType == "image/png") "png" else "jpg"
        val r = client.post(url(Api.Merchant.PHOTO)) {
            auth()
            setBody(MultiPartFormDataContent(formData {
                append("file", bytes, Headers.build {
                    append(HttpHeaders.ContentType, mimeType)
                    append(HttpHeaders.ContentDisposition, "filename=\"photo.$extension\"")
                })
            }))
        }
        return checked(r).body<PhotoUploadResponse>().url
    }

    suspend fun partnerContractDocument(): ByteArray =
        checked(client.get(url(Api.Merchant.CONTRACT_DOCUMENT)) { auth() }).body()

    suspend fun partnerContractSignature(): ByteArray =
        checked(client.get(url(Api.Merchant.CONTRACT_SIGNATURE)) { auth() }).body()

    suspend fun startPartnerMobileSign(): MobileSignStartResponse =
        checked(client.post(url(Api.Merchant.CONTRACT_MOBILE_SIGN)) { auth() }).body()

    suspend fun partnerMobileSignStatus(token: String): MobileSignStatusResponse =
        checked(client.get(url(Api.Merchant.contractMobileSign(token))) { auth() }).body()

    suspend fun completeOnboarding(
        firstName: String,
        lastName: String,
        gender: Gender?,
        age: Int?,
        city: String?,
        phone: String?,
    ): MeResponse {
        val r = client.post(url(Api.Auth.ONBOARDING)) {
            jsonBody(OnboardingRequest(firstName, lastName, gender, age, city, phone))
        }
        return checked(r).body()
    }

    suspend fun me(): MeResponse {
        val r = client.get(url(Api.Auth.ME)) { auth() }
        return checked(r).body()
    }

    /**
     * Выход. Сервер отзывает все токены аккаунта: стереть токен только
     * у себя мало, если устройство потеряно или токен успели скопировать.
     */
    suspend fun logout(sessionToken: String? = tokenProvider()) {
        val r = client.post(url(Api.Auth.LOGOUT)) { auth(sessionToken) }
        checked(r)
    }

    /** Only 2xx or an already invalid session acknowledge a durable logout request. */
    suspend fun logoutSession(sessionToken: String, partner: Boolean = false, pushToken: String? = null): Boolean {
        val path = if (partner) Api.Merchant.LOGOUT_SESSION else Api.Auth.LOGOUT_SESSION
        val response = client.post(url(path)) {
            auth(sessionToken)
            contentType(ContentType.Application.Json)
            setBody(kotlinx.serialization.json.Json.encodeToString(com.sarqyt.api.LogoutSessionRequest.serializer(), com.sarqyt.api.LogoutSessionRequest(pushToken)))
        }
        return response.status.isSuccess() || response.status == HttpStatusCode.Unauthorized
    }

    /** Записать push-токен устройства за вошедшим пользователем. */
    suspend fun registerPartnerPushToken(token: String, platform: String) {
        checked(client.post(url(Api.Merchant.PUSH_TOKEN)) { jsonBody(PushTokenRequest(token, platform)) })
    }
    suspend fun unregisterPartnerPushToken(token: String) {
        checked(client.delete(url(Api.Merchant.PUSH_TOKEN)) { jsonBody(PushTokenRequest(token)) })
    }

    suspend fun registerPushToken(
        token: String,
        platform: String,
        sessionToken: String? = tokenProvider(),
        marketing: Boolean = false,
    ) {
        checked(client.post(url(Api.Push.TOKEN)) { contentType(ContentType.Application.Json); auth(sessionToken); setBody(PushTokenRequest(token, platform, marketing)) })
    }

    /** Забыть push-токен этого устройства: выход здесь, пуши больше не нужны. */
    suspend fun unregisterPushToken(token: String, sessionToken: String? = tokenProvider()) {
        checked(client.delete(url(Api.Push.TOKEN)) {
            contentType(ContentType.Application.Json)
            auth(sessionToken)
            setBody(PushTokenRequest(token))
        })
    }

    /** Удаление аккаунта: ПДн стираются, заказы обезличиваются. */
    suspend fun deleteAccount() {
        val r = client.delete(url(Api.Auth.ME)) { auth() }
        checked(r)
    }

    // ── Каталог ──────────────────────────────────────────────

    suspend fun venues(city: String, lat: Double? = null, lng: Double? = null): List<com.sarqyt.model.Venue> {
        val r = client.get(url(Api.Catalog.VENUES)) {
            parameter("city", city)
            if (lat != null && lng != null) {
                parameter("lat", lat)
                parameter("lng", lng)
            }
        }
        return checked(r).body()
    }

    suspend fun listings(
        city: String,
        category: Category,
        lat: Double? = null,
        lng: Double? = null,
    ): List<Listing> {
        val query = buildString {
            append("?city=").append(city)
            if (category != Category.ALL) append("&category=").append(category.name)
            if (lat != null && lng != null) {
                append("&lat=").append(lat).append("&lng=").append(lng)
            }
        }
        val r = client.get(url(Api.Catalog.LISTINGS + query))
        return checked(r).body<ListingsResponse>().listings
    }

    // ── Заказы ───────────────────────────────────────────────

    suspend fun orders(): List<Order> {
        val r = client.get(url(Api.Orders.ROOT)) { auth() }
        return checked(r).body<OrdersResponse>().orders
    }

    /**
     * Оформление заказа. Сервер резервирует бокс и заводит платёж; заказ
     * появляется только после подтверждения оплаты, поэтому в ответе
     * он может быть ещё null — тогда клиент опрашивает [paymentStatus].
     *
     * Ответ разбирается по коду, а не по одной схеме: при боевой оплате
     * сервер отдаёт 202 и [com.sarqyt.api.PaymentIntent], а при
     * симулированной — 200 и [PaymentStatusResponse] с готовым заказом.
     * Раньше здесь всегда ждали второе, и в ручном режиме оформление
     * падало на разборе: обязательного поля `status` в 202 нет вовсе.
     */
    suspend fun createOrder(listingId: Int, requestId: String): CheckoutResult {
        val r = checked(client.post(url(Api.Orders.ROOT)) {
            headers.append("Idempotency-Key", requestId)
            jsonBody(CreateOrderRequest(listingId))
        })
        if (r.status == HttpStatusCode.Accepted) {
            val intent = r.body<PaymentIntent>()
            return if (intent.manual) {
                CheckoutResult.AwaitingInvoice(intent)
            } else {
                CheckoutResult.Pending(intent.paymentId, intent.expiresInMinutes, intent.kaspiUrl)
            }
        }
        val status = r.body<PaymentStatusResponse>()
        val order = status.order
        return if (order != null) CheckoutResult.Done(order) else CheckoutResult.Pending(status.paymentId)
    }

    suspend fun paymentStatus(paymentId: String): PaymentStatusResponse {
        val r = client.get(url(Api.Payments.status(paymentId))) { auth() }
        return checked(r).body()
    }

    /**
     * Отказ от оплаты: бокс сразу возвращается на витрину.
     *
     * Ответ — статус платежа, а не «ок»: оплата могла пройти раньше отмены,
     * и тогда в ответе уже лежит заказ.
     */
    suspend fun cancelPayment(paymentId: String): PaymentStatusResponse {
        val r = client.post(url(Api.Payments.cancel(paymentId))) { auth() }
        return checked(r).body()
    }

    // ── Отзывы ───────────────────────────────────────────────

    /** Отзывы заведения со средней оценкой. Открыто и без входа. */
    suspend fun merchantReviews(merchantId: String): MerchantReviews {
        val r = client.get(url(Api.Reviews.forMerchant(merchantId)))
        return checked(r).body()
    }

    /**
     * Свои отзывы. По ним экран заказов знает, что уже оценено:
     * иначе «Оценить» предлагается на заказ, оценённый с другого устройства.
     */
    suspend fun myReviews(): List<Review> {
        val r = client.get(url(Api.Reviews.MINE)) { auth() }
        return checked(r).body<ReviewsResponse>().reviews
    }

    /**
     * Гость отсканировал QR заведения — сервер закрывает заказ сам.
     *
     * Второй путь выдачи: заведение вводит код с экрана гостя, гость
     * сканирует код заведения. Второй нужен, когда за прилавком очередь
     * и телефон сотрудника занят.
     */
    suspend fun pickupByQr(token: String): PickupByQrResponse {
        val r = client.post(url(Api.Orders.PICKUP_QR)) { jsonBody(PickupByQrRequest(token)) }
        return checked(r).body()
    }

    suspend fun createReview(orderId: String, rating: Int, text: String, imageUrl: String = ""): Review {
        val r = client.post(url(Api.Reviews.ROOT)) { jsonBody(CreateReviewRequest(orderId, rating, text, imageUrl)) }
        return checked(r).body()
    }

    suspend fun uploadReviewPhoto(bytes: ByteArray, mimeType: String): String {
        val extension = if (mimeType == "image/png") "png" else "jpg"
        val r = client.post(url(Api.Reviews.PHOTO)) {
            auth()
            setBody(MultiPartFormDataContent(formData {
                append("file", bytes, Headers.build {
                    append(HttpHeaders.ContentType, mimeType)
                    append(HttpHeaders.ContentDisposition, "filename=\"review.$extension\"")
                })
            }))
        }
        return checked(r).body<PhotoUploadResponse>().url
    }

    suspend fun reportReview(reviewId: String) {
        checked(client.post(url(Api.Reviews.report(reviewId))) { auth() })
    }

    // ── Поддержка ────────────────────────────────────────────

    /**
     * Переписка с поддержкой. Пустой `ticketId` — человек ещё не писал:
     * это не ошибка, а первое открытие экрана.
     */
    suspend fun supportThread(): SupportThreadResponse =
        checked(client.get(url(Api.Support.ROOT)) { auth() }).body()

    /** Ответ — вся переписка целиком: так экран не собирает её по кусочкам. */
    suspend fun sendSupportMessage(text: String): SupportThreadResponse =
        checked(client.post(url(Api.Support.ROOT)) { jsonBody(SendSupportMessageRequest(text)) }).body()

    /** Чат открыт — гасим счётчик непрочитанных в профиле. */
    suspend fun markSupportRead() {
        checked(client.post(url(Api.Support.READ)) { auth() })
    }

    // ── Транспорт ────────────────────────────────────────────

    private fun url(path: String): String {
        check(baseUrl.isNotBlank() && !baseUrl.contains("$(")) {
            "Не настроен адрес сервера. Задайте API_BASE_URL в настройках сборки."
        }
        return baseUrl.trimEnd('/') + path
    }

    private fun HttpRequestBuilder.auth(sessionToken: String? = tokenProvider()) {
        sessionToken?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    /**
     * Подпись устройства — только на выдаче токена.
     *
     * Не на каждом запросе: название нужно один раз, при заведении строки
     * сессии, а слать его постоянно значило бы гонять неизменную строку
     * в каждом запросе каталога. Отметка о root/jailbreak считается тут же,
     * и это её единственный момент — [deviceIdentity] трогает файловую
     * систему, и на горячем пути ей делать нечего.
     */
    private fun HttpRequestBuilder.device() {
        val identity = deviceIdentity()
        header(Api.HEADER_DEVICE_NAME, identity.name)
        header(Api.HEADER_DEVICE_PLATFORM, identity.platform)
        if (identity.suspect) header(Api.HEADER_DEVICE_INTEGRITY, Api.DEVICE_SUSPECT)
    }

    private fun HttpRequestBuilder.jsonBody(body: Any) {
        auth()
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    /** Не-2xx превращается в [SarqytApiException] с кодом из тела ответа. */
    private suspend fun checked(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val error = runCatching { response.body<ApiError>() }.getOrNull()
        throw SarqytApiException(
            code = error?.error ?: fallbackCode(response.status),
            message = error?.message ?: fallbackMessage(response.status),
        )
    }

    /**
     * Ответ не от приложения: HTML-страницу nginx в [ApiError] не разобрать.
     * Отказ лимитера приходит именно так, и подставлять на него
     * [ErrorCode.INTERNAL] значит советовать человеку повторить то, что
     * упрётся в тот же лимит.
     */
    private fun fallbackCode(status: HttpStatusCode): String = when (status.value) {
        429 -> ErrorCode.TOO_MANY_REQUESTS
        403 -> ErrorCode.FORBIDDEN
        401 -> ErrorCode.UNAUTHORIZED
        else -> ErrorCode.INTERNAL
    }

    private fun fallbackMessage(status: HttpStatusCode): String = when (status.value) {
        429 -> "Слишком много попыток. Подождите минуту."
        403 -> "Доступ закрыт"
        401 -> "Нужно войти заново"
        else -> "Сервер вернул ошибку ${status.value}"
    }
}
