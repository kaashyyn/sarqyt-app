package com.sarqyt.network

import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.AuthResponse
import com.sarqyt.api.CreateOrderRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ListingsResponse
import com.sarqyt.api.MeResponse
import com.sarqyt.api.OnboardingRequest
import com.sarqyt.api.OrdersResponse
import com.sarqyt.api.PaymentIntent
import com.sarqyt.api.PaymentStatusResponse
import com.sarqyt.api.RequestCodeRequest
import com.sarqyt.api.RequestCodeResponse
import com.sarqyt.api.ServerInfo
import com.sarqyt.api.VerifyRequest
import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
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
) {
    private val client = HttpClient {
        expectSuccess = false
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    /** Режим сервера: симулируются ли оплата и SMS. */
    suspend fun info(): ServerInfo {
        val r = client.get(url(Api.INFO))
        return checked(r).body()
    }

    // ── Auth ─────────────────────────────────────────────────

    /** @return код из ответа — только если сервер поднят с SMS_CODE_IN_RESPONSE=true. */
    suspend fun requestCode(email: String): String? {
        val r = client.post(url(Api.Auth.REQUEST_CODE)) { jsonBody(RequestCodeRequest(email)) }
        return checked(r).body<RequestCodeResponse>().devCode
    }

    suspend fun verify(email: String, code: String): AuthResponse {
        val r = client.post(url(Api.Auth.VERIFY)) { jsonBody(VerifyRequest(email, code)) }
        return checked(r).body()
    }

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
    suspend fun logout() {
        val r = client.post(url(Api.Auth.LOGOUT)) { auth() }
        checked(r)
    }

    /** Удаление аккаунта: ПДн стираются, заказы обезличиваются. */
    suspend fun deleteAccount() {
        val r = client.delete(url(Api.Auth.ME)) { auth() }
        checked(r)
    }

    // ── Каталог ──────────────────────────────────────────────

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
    suspend fun createOrder(listingId: Int): CheckoutResult {
        val r = checked(client.post(url(Api.Orders.ROOT)) { jsonBody(CreateOrderRequest(listingId)) })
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

    suspend fun cancelOrder(orderId: String): Order {
        val r = client.patch(url(Api.Orders.ROOT + "/$orderId/cancel")) { auth() }
        return checked(r).body()
    }

    // ── Транспорт ────────────────────────────────────────────

    private fun url(path: String) = baseUrl.trimEnd('/') + path

    private fun HttpRequestBuilder.auth() {
        tokenProvider()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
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
