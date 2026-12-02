package com.sarqyt.web.net

import com.sarqyt.api.AdminApplicationsResponse
import com.sarqyt.api.AdminAuthResponse
import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.api.CreateMerchantResponse
import com.sarqyt.api.AdminPaths
import com.sarqyt.api.PendingPaymentsResponse
import com.sarqyt.api.AdminLoginRequest
import com.sarqyt.api.AdminReviewsResponse
import com.sarqyt.api.ReviewVisibilityRequest
import com.sarqyt.api.AdminMerchantsResponse
import com.sarqyt.api.AdminOrdersResponse
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.SocialNetwork
import com.sarqyt.api.SocialSnapshotRequest
import com.sarqyt.api.SocialTraction
import com.sarqyt.api.TractionResponse
import com.sarqyt.api.AdminPayoutsResponse
import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.AuthResponse
import com.sarqyt.api.CreateOrderRequest
import com.sarqyt.api.MeResponse
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.OnboardingRequest
import com.sarqyt.api.OrdersResponse
import com.sarqyt.api.RequestCodeRequest
import com.sarqyt.api.RequestCodeResponse
import com.sarqyt.api.VerifyRequest
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.Order
import com.sarqyt.model.Review
import com.sarqyt.api.BanRequest
import com.sarqyt.api.ApproveApplicationRequest
import com.sarqyt.api.GeocodeRequest
import com.sarqyt.api.AdminComingSoonResponse
import com.sarqyt.api.AdminNewsItem
import com.sarqyt.api.AdminNewsResponse
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.api.AdminComingSoonItem
import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.api.GeocodeResponse
import com.sarqyt.api.ApproveApplicationResponse
import com.sarqyt.api.CitiesResponse
import com.sarqyt.api.CreateReviewRequest
import com.sarqyt.api.ReviewsResponse
import com.sarqyt.api.CityDto
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.UpdateListingRequest
import com.sarqyt.api.UpdateMerchantProfileRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ListingsResponse
import com.sarqyt.api.MerchantActiveRequest
import com.sarqyt.api.MerchantOwnerPhoneRequest
import com.sarqyt.api.AdminUsersResponse
import com.sarqyt.api.MerchantOwnerEmailRequest
import com.sarqyt.api.MerchantPayoutAccountRequest
import com.sarqyt.api.ContractDto
import com.sarqyt.api.MobileSignStartResponse
import com.sarqyt.api.MobileSignStatusResponse
import com.sarqyt.api.PayoutAccountDto
import com.sarqyt.api.SignContractRequest
import com.sarqyt.api.PayMerchantRequest
import com.sarqyt.api.PayoutBatchRequest
import com.sarqyt.api.PayoutBatchResponse
import com.sarqyt.api.PayoutDto
import com.sarqyt.api.PayoutStatus
import com.sarqyt.api.PayoutStatusRequest
import com.sarqyt.api.MerchantAuthResponse
import com.sarqyt.api.MerchantCodeResponse
import com.sarqyt.api.MerchantLoginRequest
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.MerchantPickupQrResponse
import com.sarqyt.api.MerchantDto
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.PartnerApplicationRequest
import com.sarqyt.api.PartnerApplicationResponse
import com.sarqyt.api.PartnerAuthResponse
import com.sarqyt.api.PartnerCodeRequest
import com.sarqyt.api.PartnerCodeResponse
import com.sarqyt.api.PartnerVerifyRequest
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.api.PhotoUploadResponse
import com.sarqyt.api.PickupByQrRequest
import com.sarqyt.api.PickupByQrResponse
import com.sarqyt.api.PickupRequest
import com.sarqyt.api.CreateReferralRequest
import com.sarqyt.api.ReferralActiveRequest
import com.sarqyt.api.ReferralDto
import com.sarqyt.api.ReferralsResponse
import com.sarqyt.api.RevokeRequest
import com.sarqyt.api.AdminSupportTicketsResponse
import com.sarqyt.api.SecuritySnapshot
import com.sarqyt.api.SupportReplyRequest
import com.sarqyt.api.SupportStatusRequest
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.model.Category
import com.sarqyt.model.Listing
import com.sarqyt.model.OrderStatus
import com.sarqyt.web.WebConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.w3c.files.File
import org.w3c.xhr.FormData
import org.w3c.fetch.RequestInit
import kotlin.js.json
import kotlinx.serialization.json.Json

class WebApiException(val code: String, override val message: String, val status: Int = 0) : Exception(message)

/** Чем закончилась попытка оформить один бокс. */
sealed interface CheckoutResult {
    /** Оплата прошла (или симулируется) — заказ уже существует. */
    data class Done(val order: Order) : CheckoutResult

    /** Нужно уйти в Kaspi и вернуться: платёж ждёт подтверждения. */
    data class NeedsPayment(val intent: PaymentIntent) : CheckoutResult

    /** Ответ без заказа: платёж ещё в обработке, статус надо опросить. */
    data class NeedsPolling(val paymentId: String) : CheckoutResult
}

/**
 * Базовый адрес API для сайта.
 *
 * В докере и на проде nginx проксирует /api на бэкенд, поэтому ходим
 * на тот же origin — CORS не нужен вовсе. Когда сайт открыт с дев-сервера
 * на своём порту, такого прокси нет: тогда идём напрямую на localhost:8080
 * либо на адрес из параметра `?api=`.
 */
private fun defaultBaseUrl(): String {
    // Параметр ?api= работает только на локальной машине.
    //
    // Раньше он принимался на любом домене, и ссылка вида
    // https://sarqytapp.com/?api=https://чужой-сервер уводила туда
    // заголовок Authorization с токеном кабинета заведения — то есть
    // отдавала чужой кабинет одним кликом по ссылке.
    if (isLocalhost()) {
        Regex("[?&]api=([^&]+)").find(window.location.search)?.groupValues?.get(1)
            ?.let { return decodeURIComponent(it) }
    }

    // Задан на сборке (-PapiBaseUrl) — сайт и API на разных доменах.
    if (WebConfig.API_BASE_URL.isNotBlank()) return WebConfig.API_BASE_URL

    val port = window.location.port
    val servedByProxy = port.isEmpty() || port == "80" || port == "443"
    // Пустая строка — относительные пути к тому же origin.
    return if (servedByProxy) "" else "http://localhost:8080"
}

private fun isLocalhost(): Boolean =
    window.location.hostname in setOf("localhost", "127.0.0.1", "::1", "")

private fun decodeURIComponent(value: String): String =
    js("decodeURIComponent(value)") as String

/** Поисковый запрос админки уезжает в query-строку и может содержать что угодно. */
private fun encodeURIComponent(value: String): String =
    js("encodeURIComponent(value)") as String

/**
 * HTTP-клиент сайта. Витрина и кабинет заведения работают с тем же API,
 * что мобильное приложение, — раньше сайт показывал захардкоженный список,
 * а кабинет хранил боксы в localStorage.
 */
class WebApi(
    private val baseUrl: String = defaultBaseUrl(),
    private var token: String? = null,
    /**
     * Секретный сегмент адреса админки. Берётся из адресной строки, а не
     * из сборки: в бандле его быть не может, бандл читают все.
     */
    adminSlug: String = "",
) {
    private val admin = AdminPaths(adminSlug)

    private val client = HttpClient {
        expectSuccess = false
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
        }
    }

    fun setToken(value: String?) {
        token = value
    }

    // ── Витрина ──────────────────────────────────────────────

    suspend fun cities(): List<CityDto> {
        val r = client.get(url(Api.Catalog.CITIES))
        return checked(r).body<CitiesResponse>().cities
    }

    suspend fun listings(city: String, category: Category = Category.ALL): List<Listing> {
        val q = buildString {
            append("?city=").append(city)
            if (category != Category.ALL) append("&category=").append(category.name)
        }
        val r = client.get(url(Api.Catalog.LISTINGS + q))
        return checked(r).body<ListingsResponse>().listings
    }

    suspend fun listing(id: Int): Listing {
        val r = client.get(url("${Api.Catalog.LISTINGS}/$id"))
        return checked(r).body()
    }

    // ── Отзывы ───────────────────────────────────────────────

    /** Отзывы заведения со средней оценкой. Открыто и без входа. */
    suspend fun merchantReviews(merchantId: String): MerchantReviews {
        val r = client.get(url(Api.Reviews.forMerchant(merchantId)))
        return checked(r).body()
    }

    /** Свои отзывы: по ним страница заказов прячет «Оценить» у оценённых. */
    suspend fun myReviews(): List<Review> {
        val r = client.get(url(Api.Reviews.MINE)) { auth() }
        return checked(r).body<ReviewsResponse>().reviews
    }

    suspend fun createReview(orderId: String, rating: Int, text: String): Review {
        val r = client.post(url(Api.Reviews.ROOT)) { jsonBody(CreateReviewRequest(orderId, rating, text)) }
        return checked(r).body()
    }

    // ── Покупатель ───────────────────────────────────────────

    /**
     * Оформление заказа.
     *
     * Сервер отвечает по-разному в зависимости от того, настоящая ли
     * оплата: при симуляции заказ создаётся сразу (200 и готовый заказ),
     * а с боевым Kaspi возвращается 202 и ссылка на оплату. Разбираем
     * оба ответа здесь, чтобы страница корзины про это не знала.
     */
    suspend fun createOrder(listingId: Int): CheckoutResult {
        val r = client.post(url(Api.Orders.ROOT)) { jsonBody(CreateOrderRequest(listingId)) }
        val ok = checked(r)
        return if (ok.status == HttpStatusCode.Accepted) {
            CheckoutResult.NeedsPayment(ok.body())
        } else {
            val status = ok.body<PaymentStatusResponse>()
            val order = status.order
            if (order != null) CheckoutResult.Done(order) else CheckoutResult.NeedsPolling(status.paymentId)
        }
    }

    suspend fun paymentStatus(paymentId: String): PaymentStatusResponse {
        val r = client.get(url(Api.Payments.status(paymentId))) { auth() }
        return checked(r).body()
    }

    /**
     * Отказ от оплаты: бокс возвращается на витрину сразу.
     *
     * Ответ — состояние платежа после отмены, а не «ок»: пока человек
     * тянулся к кнопке, оплата могла пройти, и тогда в ответе лежит
     * оформленный заказ.
     */
    suspend fun cancelPayment(paymentId: String): PaymentStatusResponse {
        val r = client.post(url(Api.Payments.cancel(paymentId))) { auth() }
        return checked(r).body()
    }

    /**
     * То же самое, но для закрывающейся вкладки.
     *
     * Обычный запрос браузер отменяет вместе со страницей, и резерв
     * оставался висеть до таймера. `keepalive` доводит запрос до конца
     * уже после того, как вкладки не стало.
     */
    fun cancelPaymentOnUnload(paymentId: String) {
        window.fetch(
            url(Api.Payments.cancel(paymentId)),
            RequestInit(
                method = "POST",
                headers = json(HttpHeaders.Authorization to "Bearer ${token.orEmpty()}"),
            ).apply { asDynamic().keepalive = true },
        )
    }

    suspend fun requestCode(phone: String): RequestCodeResponse {
        val r = client.post(url(Api.Auth.REQUEST_CODE)) { jsonBody(RequestCodeRequest(phone)) }
        return checked(r).body()
    }

    suspend fun verify(phone: String, code: String): AuthResponse {
        val r = client.post(url(Api.Auth.VERIFY)) { jsonBody(VerifyRequest(phone, code)) }
        return checked(r).body()
    }

    suspend fun onboarding(firstName: String, city: String): MeResponse {
        val r = client.post(url(Api.Auth.ONBOARDING)) {
            jsonBody(OnboardingRequest(firstName = firstName, city = city))
        }
        return checked(r).body()
    }

    suspend fun me(): MeResponse {
        val r = client.get(url(Api.Auth.ME)) { auth() }
        return checked(r).body()
    }

    /** Выход со всех устройств: сервер отзывает все токены пользователя. */
    suspend fun userLogout() {
        checked(client.post(url(Api.Auth.LOGOUT)) { auth() })
    }

    /** Удаление аккаунта — требование Google Play, доступно и с сайта. */
    suspend fun deleteAccount() {
        checked(client.delete(url(Api.Auth.ME)) { auth() })
    }

    suspend fun myOrders(): List<Order> {
        val r = client.get(url(Api.Orders.ROOT)) { auth() }
        return checked(r).body<OrdersResponse>().orders
    }

    suspend fun cancelOrder(id: String) {
        checked(client.patch(url(Api.Orders.cancel(id))) { auth() })
    }

    /** Подтверждение получения: гость отсканировал QR на кассе. */
    suspend fun pickupByQr(token: String): PickupByQrResponse {
        val r = client.post(url(Api.Orders.PICKUP_QR)) { jsonBody(PickupByQrRequest(token)) }
        return checked(r).body()
    }

    // ── Кабинет заведения ────────────────────────────────────

    suspend fun merchantLogin(code: String): MerchantAuthResponse {
        val r = client.post(url(Api.Merchant.LOGIN)) { jsonBody(MerchantLoginRequest(code)) }
        return checked(r).body()
    }

    /** Выход: сервер отзывает все токены кабинета, а не только этот. */
    suspend fun logout() {
        val r = client.post(url(Api.Merchant.LOGOUT)) { auth() }
        checked(r)
    }

    /** Capture the departing token before clearing the browser session. */
    suspend fun logoutSession(sessionToken: String) {
        checked(client.post(url(Api.Merchant.LOGOUT_SESSION)) {
            header(HttpHeaders.Authorization, "Bearer $sessionToken")
            contentType(ContentType.Application.Json)
            setBody(com.sarqyt.api.LogoutSessionRequest())
        })
    }

    suspend fun merchantState(): MerchantStateResponse {
        val r = client.get(url(Api.Merchant.ME)) { auth() }
        return checked(r).body()
    }

    /** Правка карточки заведения самим заведением. */
    /** Договор заведения. 404 — реквизитов ещё нет, договора тоже. */
    suspend fun merchantContract(): ContractDto? {
        val r = client.get(url(Api.Merchant.CONTRACT)) { auth() }
        if (r.status.value == 404) return null
        return checked(r).body()
    }

    /**
     * Байты договора.
     *
     * Скачивается через клиент, а не ссылкой: файл лежит за токеном
     * кабинета, а обычная ссылка токен не несёт. Эти же байты уходят
     * в NCALayer на подпись — второй раз с сервера их не запрашиваем,
     * иначе подписан окажется другой запрос того же файла.
     */
    suspend fun merchantContractDocument(forSigning: Boolean = false): ByteArray =
        checked(client.get(url(Api.Merchant.CONTRACT_DOCUMENT)) {
            auth()
            if (forSigning) url.parameters.append("forSigning", "true")
        }).body()

    suspend fun merchantContractSignature(): ByteArray =
        checked(client.get(url(Api.Merchant.CONTRACT_SIGNATURE)) { auth() }).body()

    suspend fun signMerchantContract(cms: String): ContractDto {
        val r = client.post(url(Api.Merchant.CONTRACT_SIGN)) { jsonBody(SignContractRequest(cms)) }
        return checked(r).body()
    }

    /** Завести процедуру подписания с телефона: в ответе QR и диплинк. */
    suspend fun startMobileSign(): MobileSignStartResponse =
        checked(client.post(url(Api.Merchant.CONTRACT_MOBILE_SIGN)) { auth() }).body()

    /** Чем кончилось подписание с телефона: кабинет спрашивает это, пока человек подписывает. */
    suspend fun mobileSignStatus(token: String): MobileSignStatusResponse =
        checked(client.get(url(Api.Merchant.contractMobileSign(token))) { auth() }).body()

    suspend fun updateMerchantProfile(request: UpdateMerchantProfileRequest): MerchantDto {
        val r = client.patch(url(Api.Merchant.PROFILE)) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun createListing(request: CreateListingRequest): Listing {
        val r = client.post(url(Api.Merchant.LISTINGS)) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun updateListing(id: Int, request: UpdateListingRequest): Listing {
        val r = client.patch(url(Api.Merchant.listing(id))) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun withdrawListing(id: Int) {
        val r = client.delete(url(Api.Merchant.listing(id))) { auth() }
        checked(r)
    }

    suspend fun confirmPickup(code: String): MerchantOrderDto {
        val r = client.post(url(Api.Merchant.PICKUP)) { jsonBody(PickupRequest(code)) }
        return checked(r).body()
    }

    suspend fun markNoShow(orderId: String): MerchantOrderDto {
        val r = client.patch(url(Api.Merchant.noShow(orderId))) { auth() }
        return checked(r).body()
    }

    /** Отзывы о самом заведении: id сервер берёт из токена кабинета. */
    suspend fun merchantOwnReviews(): MerchantReviews =
        checked(client.get(url(Api.Merchant.REVIEWS)) { auth() }).body()

    suspend fun payouts(): PayoutsResponse {
        val r = client.get(url(Api.Merchant.PAYOUTS)) { auth() }
        return checked(r).body()
    }

    suspend fun pickupQr(): MerchantPickupQrResponse {
        val r = client.get(url(Api.Merchant.PICKUP_QR)) { auth() }
        return checked(r).body()
    }

    /** Перевыпуск QR: старая наклейка на кассе сразу перестаёт работать. */
    suspend fun rotatePickupQr(): MerchantPickupQrResponse {
        val r = client.post(url(Api.Merchant.PICKUP_QR_ROTATE)) { auth() }
        return checked(r).body()
    }

    /**
     * Загрузка фотографии позиции.
     *
     * Идёт через `fetch` с `FormData`, а не через ktor-клиент: браузер сам
     *соберёт multipart и сам проставит boundary, а файл при этом не
     * приходится сначала целиком читать в память Kotlin — на телефоне это
     * лишние мегабайты и лишняя секунда.
     */
    suspend fun uploadPhoto(file: File): String {
        val form = FormData().apply { append("file", file) }
        val response = window.fetch(
            url(Api.Merchant.PHOTO),
            RequestInit(
                method = "POST",
                body = form,
                headers = json(HttpHeaders.Authorization to "Bearer ${token.orEmpty()}"),
            ),
        ).await()

        val text = response.text().await()
        if (!response.ok) {
            val error = runCatching { lenientJson.decodeFromString<ApiError>(text) }.getOrNull()
            throw WebApiException(
                code = error?.error ?: fallbackCode(HttpStatusCode.fromValue(response.status.toInt())),
                message = error?.message ?: "HTTP ${response.status}",
            )
        }
        return lenientJson.decodeFromString<PhotoUploadResponse>(text).url
    }

    // ── Партнёрский сайт ─────────────────────────────────────

    suspend fun partnerApply(request: PartnerApplicationRequest): PartnerApplicationResponse {
        val r = client.post(url(Api.Partner.APPLY)) { jsonBody(request) }
        return checked(r).body()
    }

    suspend fun partnerRequestCode(phone: String): PartnerCodeResponse {
        val r = client.post(url(Api.Partner.REQUEST_CODE)) { jsonBody(PartnerCodeRequest(phone)) }
        return checked(r).body()
    }

    suspend fun partnerVerify(email: String, code: String, merchantCode: String? = null): PartnerAuthResponse {
        val r = client.post(url(Api.Partner.VERIFY)) { jsonBody(PartnerVerifyRequest(email, code, merchantCode)) }
        return checked(r).body()
    }

    // ── Админ-панель ─────────────────────────────────────────

    /**
     * Панель ли по этому адресу. `false` — обычный несуществующий путь,
     * сайт покажет витрину и не выдаст, что панель вообще есть.
     */
    suspend fun adminExists(): Boolean =
        runCatching { client.get(url(admin.ping)).status.isSuccess() }.getOrDefault(false)

    suspend fun adminLogin(password: String, code: String = ""): AdminAuthResponse {
        val r = client.post(url(admin.login)) { jsonBody(AdminLoginRequest(password, code)) }
        return checked(r).body()
    }

    suspend fun adminLogout() {
        checked(client.post(url(admin.logout)) { auth() })
    }

    suspend fun adminOverview(): AdminOverview =
        checked(client.get(url(admin.overview)) { auth() }).body()

    suspend fun adminPushes(): com.sarqyt.api.PushCampaignsResponse = checked(client.get(url(admin.pushes)) { auth() }).body()
    suspend fun adminPreviewPush(request: com.sarqyt.api.PushCampaignRequest): com.sarqyt.api.PushCampaignDto =
        checked(client.post(url(admin.pushes)) { jsonBody(request) }).body()
    suspend fun adminSendPush(id: String): com.sarqyt.api.PushCampaignDto =
        checked(client.post(url("${admin.pushes}/$id/send")) { auth() }).body()

    suspend fun adminTraction(): TractionResponse =
        checked(client.get(url(admin.traction)) { auth() }).body()

    suspend fun adminSaveSocial(request: SocialSnapshotRequest): SocialTraction =
        checked(client.post(url(admin.social)) { jsonBody(request) }).body()

    suspend fun adminDeleteSocial(network: SocialNetwork, date: String) {
        checked(client.delete(url(admin.socialSnapshot(network.name, date))) { auth() })
    }


    suspend fun adminComingSoon(): AdminComingSoonResponse =
        checked(client.get(url(admin.comingSoon)) { auth() }).body()

    suspend fun adminSaveComingSoon(request: ComingSoonUpsertRequest): AdminComingSoonItem =
        checked(client.post(url(admin.comingSoon)) { jsonBody(request) }).body()

    suspend fun adminDeleteComingSoon(id: String) {
        checked(client.delete(url(admin.comingSoonItem(id))) { auth() })
    }

    suspend fun adminNews(): AdminNewsResponse =
        checked(client.get(url(admin.news)) { auth() }).body()

    suspend fun adminSaveNews(request: NewsUpsertRequest): AdminNewsItem =
        checked(client.post(url(admin.news)) { jsonBody(request) }).body()

    suspend fun adminDeleteNews(id: String) {
        checked(client.delete(url(admin.newsItem(id))) { auth() })
    }

    suspend fun adminReviews(): AdminReviewsResponse =
        checked(client.get(url(admin.reviews)) { auth() }).body()

    suspend fun adminSetReviewHidden(id: String, hidden: Boolean): Review =
        checked(client.patch(url(admin.reviewVisibility(id))) { jsonBody(ReviewVisibilityRequest(hidden)) }).body()

    // ── Поддержка ────────────────────────────────────────────

    suspend fun adminSupportQueue(): AdminSupportTicketsResponse =
        checked(client.get(url(admin.support)) { auth() }).body()

    /** Открытая переписка сразу помечается прочитанной — это делает сервер. */
    suspend fun adminSupportTicket(id: String): SupportThreadResponse =
        checked(client.get(url(admin.supportTicket(id))) { auth() }).body()

    suspend fun adminSupportReply(id: String, text: String): SupportThreadResponse =
        checked(client.post(url(admin.supportReply(id))) { jsonBody(SupportReplyRequest(text)) }).body()

    suspend fun adminSupportStatus(id: String, status: SupportTicketStatus): SupportThreadResponse =
        checked(client.patch(url(admin.supportStatus(id))) { jsonBody(SupportStatusRequest(status)) }).body()

    suspend fun adminSecurity(): SecuritySnapshot =
        checked(client.get(url(admin.security)) { auth() }).body()

    suspend fun adminOrders(status: OrderStatus?, query: String, limit: Int = 100): AdminOrdersResponse {
        val q = buildString {
            append("?limit=").append(limit)
            if (status != null) append("&status=").append(status.name)
            if (query.isNotBlank()) append("&q=").append(encodeURIComponent(query))
        }
        return checked(client.get(url(admin.orders + q)) { auth() }).body()
    }

    suspend fun adminCancelOrder(orderId: String) {
        checked(client.patch(url(admin.cancelOrder(orderId))) { auth() })
    }

    /**
     * Оплаты, ждущие подтверждения.
     *
     * Нужны в ручном режиме: счёт выставляют из Kaspi Pay руками, и о том,
     * что деньги пришли, серверу сообщает человек. Эндпоинты были с самого
     * появления режима, а экрана в панели не было — подтверждать
     * приходилось запросом из терминала.
     */
    suspend fun adminPendingPayments(): PendingPaymentsResponse =
        checked(client.get(url(admin.payments)) { auth() }).body()

    /** «Деньги пришли»: платёж закрывается, у покупателя появляется заказ. */
    suspend fun adminConfirmPayment(paymentId: String) {
        checked(client.post(url(admin.confirmPayment(paymentId))) { auth() })
    }

    /** «Не дождались»: бокс возвращается на витрину. */
    suspend fun adminCancelPayment(paymentId: String) {
        checked(client.post(url(admin.cancelPayment(paymentId))) { auth() })
    }

    /**
     * Кому и сколько мы должны прямо сейчас.
     *
     * Деньги покупателя приходят целиком нам, поэтому долю заведения
     * отправляем мы — вечером, переводом из Kaspi. Этот запрос отвечает
     * на вопрос «кому сегодня».
     */
    suspend fun adminPayouts(): AdminPayoutsResponse =
        checked(client.get(url(admin.payouts)) { auth() }).body()

    /**
     * «Перечислил». Отметка о переводе, который уже сделан руками в Kaspi:
     * сервер деньги не двигает, он закрывает ими заказы. Сумму считает он
     * сам и возвращает — она может отличаться от той, что была на экране,
     * если бокс закрылся минуту назад.
     */
    suspend fun adminPayMerchant(merchantId: String, note: String): PayoutDto =
        checked(client.post(url(admin.payMerchant(merchantId))) { jsonBody(PayMerchantRequest(note)) }).body()

    /** «Перевёл» по одному заказу: заказ уходит из долга без реестра. */
    suspend fun adminPayOrder(orderId: String): PayoutDto =
        checked(client.post(url(admin.payOrder(orderId))) { auth() }).body()

    /**
     * Собрать переводы всем, кому должны, одним реестром. Денег ещё
     * никто не отправлял: сервер считает суммы и закрепляет за ними
     * заказы, а в банк уезжает файл из [adminPayoutRegistry].
     */
    suspend fun adminPayBatch(note: String): PayoutBatchResponse =
        checked(client.post(url(admin.payoutBatch)) { jsonBody(PayoutBatchRequest(note)) }).body()

    /**
     * Файл реестра. Скачивается запросом с токеном, а не ссылкой:
     * реквизиты всех заведений за одним GET — не то, что стоит отдавать
     * по адресу, который остаётся в истории браузера.
     */
    suspend fun adminPayoutRegistry(batchId: String): ByteArray =
        checked(client.get(url(admin.payoutRegistry(batchId))) { auth() }).body()

    /** Перевод переехал: отдан банку, сошёлся с выпиской или вернулся. */
    suspend fun adminSetPayoutStatus(payoutId: String, status: PayoutStatus, note: String): PayoutDto =
        checked(client.patch(url(admin.payoutStatus(payoutId))) { jsonBody(PayoutStatusRequest(status, note)) }).body()

    /** Номер Kaspi, на который уходит доля заведения. */
    /** Собрать договор заведению: обычно он появляется сам, это ручной случай. */
    suspend fun adminPrepareContract(id: String) {
        checked(client.post(url(admin.merchantContract(id))))
    }

    suspend fun adminContractFile(id: String, signature: Boolean): Pair<String, ByteArray> {
        val suffix = if (signature) "/signature" else "/document"
        val response = checked(client.get(url(admin.merchantContract(id) + suffix)) { auth() })
        val filename = response.headers[HttpHeaders.ContentDisposition]?.let {
            io.ktor.http.ContentDisposition.parse(it).parameter(io.ktor.http.ContentDisposition.Parameters.FileName)
        } ?: throw WebApiException(ErrorCode.INTERNAL, "File name missing")
        return filename to response.body()
    }

    suspend fun adminSetPayoutAccount(id: String, account: PayoutAccountDto) {
        checked(client.patch(url(admin.merchantPayoutAccount(id))) { jsonBody(MerchantPayoutAccountRequest(account)) })
    }

    suspend fun adminUsers(query: String, limit: Int = 100): AdminUsersResponse {
        val q = buildString {
            append("?limit=").append(limit)
            if (query.isNotBlank()) append("&q=").append(encodeURIComponent(query))
        }
        return checked(client.get(url(admin.users + q)) { auth() }).body()
    }

    /**
     * Ссылки блогеров вместе со статистикой: клики, установки, заказы,
     * начисленное вознаграждение.
     */
    suspend fun adminReferrals(): ReferralsResponse =
        checked(client.get(url(admin.referrals)) { auth() }).body()

    suspend fun adminCreateReferral(request: CreateReferralRequest): ReferralDto =
        checked(client.post(url(admin.referrals)) { jsonBody(request) }).body()

    /** Выключенная ссылка ведёт на обычную страницу «скачать приложение». */
    suspend fun adminSetReferralActive(code: String, active: Boolean): ReferralDto =
        checked(client.patch(url(admin.referralActive(code))) { jsonBody(ReferralActiveRequest(active)) }).body()

    suspend fun adminMerchants(): AdminMerchantsResponse =
        checked(client.get(url(admin.merchants)) { auth() }).body()

    suspend fun adminSetMerchantActive(id: String, active: Boolean) {
        checked(client.patch(url(admin.merchantActive(id))) { jsonBody(MerchantActiveRequest(active)) })
    }

    suspend fun adminDeleteMerchant(id: String) {
        checked(client.delete(url(admin.merchant(id))) { auth() })
    }

    suspend fun adminSetOwnerEmail(id: String, email: String) {
        checked(client.patch(url(admin.merchantOwnerEmail(id))) { jsonBody(MerchantOwnerEmailRequest(email)) })
    }

    suspend fun adminSetOwnerPhone(id: String, phone: String) {
        checked(client.patch(url(admin.merchantOwnerPhone(id))) { jsonBody(MerchantOwnerPhoneRequest(phone)) })
    }

    suspend fun adminApplications(): AdminApplicationsResponse =
        checked(client.get(url(admin.applications)) { auth() }).body()

    suspend fun adminApproveApplication(
        id: String,
        request: ApproveApplicationRequest,
    ): ApproveApplicationResponse =
        checked(client.post(url(admin.approveApplication(id))) { jsonBody(request) }).body()

    /** Заведение, заведённое руками: договорились раньше формы на сайте. */
    suspend fun adminCreateMerchant(request: CreateMerchantRequest): CreateMerchantResponse =
        checked(client.post(url(admin.merchants)) { jsonBody(request) }).body()

    /** Адрес заявки → точка на карте. Координаты руками больше не ищут. */
    suspend fun adminGeocode(city: String, address: String): GeocodeResponse =
        checked(client.post(url(admin.geocode)) { jsonBody(GeocodeRequest(city, address)) }).body()

    suspend fun adminRejectApplication(id: String) {
        checked(client.post(url(admin.rejectApplication(id))) { auth() })
    }

    suspend fun adminReissueCode(id: String): MerchantCodeResponse =
        checked(client.post(url(admin.merchantCode(id))) { auth() }).body()

    suspend fun adminBan(ip: String, reason: String, hours: Int) {
        checked(client.post(url(admin.bans)) { jsonBody(BanRequest(ip, reason, hours)) })
    }

    suspend fun adminUnban(ip: String) {
        checked(client.delete(url(admin.unban(encodeURIComponent(ip)))) { auth() })
    }

    suspend fun adminResetLimits(ip: String) {
        checked(client.post(url(admin.limitsReset)) { jsonBody(BanRequest(ip)) })
    }

    suspend fun adminRevoke(type: String, id: String) {
        checked(client.post(url(admin.revoke)) { jsonBody(RevokeRequest(type, id)) })
    }

    // ── Транспорт ────────────────────────────────────────────

    /** Для ответов, которые разбираются руками, мимо ContentNegotiation. */
    private val lenientJson = Json { ignoreUnknownKeys = true }

    private fun url(path: String) = baseUrl.trimEnd('/') + path

    private fun HttpRequestBuilder.auth() {
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    /**
     * Тело запроса вместе с токеном: заголовок ставится здесь, и звать
     * [auth] рядом не нужно — `header` не заменяет значение, а добавляет
     * второе, и сервер видит «Bearer …, Bearer …», то есть сломанный
     * заголовок и 400 на ровном месте.
     */
    private fun HttpRequestBuilder.jsonBody(body: Any) {
        auth()
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun checked(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val error = runCatching { response.body<ApiError>() }.getOrNull()
        throw WebApiException(
            code = error?.error ?: fallbackCode(response.status),
            message = error?.message ?: "HTTP ${response.status.value}",
            status = response.status.value,
        )
    }

    /**
     * Ответ пришёл не от приложения — его отдал nginx своей HTML-страницей,
     * и разобрать его в [ApiError] нельзя. Раньше здесь стоял [ErrorCode.INTERNAL]
     * на все случаи, и отказ лимитера человек читал как «что-то пошло не так
     * на сервере» — то есть жал кнопку снова, упираясь в тот же лимит.
     * Код ответа знает достаточно, чтобы сказать правду.
     */
    private fun fallbackCode(status: HttpStatusCode): String = when (status.value) {
        429 -> ErrorCode.TOO_MANY_REQUESTS
        403 -> ErrorCode.FORBIDDEN
        401 -> ErrorCode.UNAUTHORIZED
        else -> ErrorCode.INTERNAL
    }
}
