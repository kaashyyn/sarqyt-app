package com.sarqyt.web.net

import com.sarqyt.api.AdminAuthResponse
import com.sarqyt.api.AdminPaths
import com.sarqyt.api.AdminLoginRequest
import com.sarqyt.api.AdminMerchantsResponse
import com.sarqyt.api.AdminOrdersResponse
import com.sarqyt.api.AdminOverview
import com.sarqyt.api.Api
import com.sarqyt.api.ApiError
import com.sarqyt.api.BanRequest
import com.sarqyt.api.CitiesResponse
import com.sarqyt.api.CityDto
import com.sarqyt.api.CreateListingRequest
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.ListingsResponse
import com.sarqyt.api.MerchantActiveRequest
import com.sarqyt.api.MerchantAuthResponse
import com.sarqyt.api.MerchantCodeResponse
import com.sarqyt.api.MerchantLoginRequest
import com.sarqyt.api.MerchantOrderDto
import com.sarqyt.api.MerchantStateResponse
import com.sarqyt.api.PayoutsResponse
import com.sarqyt.api.PickupRequest
import com.sarqyt.api.RevokeRequest
import com.sarqyt.api.SecuritySnapshot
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
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.browser.window
import kotlinx.serialization.json.Json

class WebApiException(val code: String, override val message: String) : Exception(message)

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

    suspend fun merchantState(): MerchantStateResponse {
        val r = client.get(url(Api.Merchant.ME)) { auth() }
        return checked(r).body()
    }

    suspend fun createListing(request: CreateListingRequest): Listing {
        val r = client.post(url(Api.Merchant.LISTINGS)) { jsonBody(request) }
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

    suspend fun payouts(): PayoutsResponse {
        val r = client.get(url(Api.Merchant.PAYOUTS)) { auth() }
        return checked(r).body()
    }

    // ── Админ-панель ─────────────────────────────────────────

    /**
     * Панель ли по этому адресу. `false` — обычный несуществующий путь,
     * сайт покажет витрину и не выдаст, что панель вообще есть.
     */
    suspend fun adminExists(): Boolean =
        runCatching { client.get(url(admin.ping)).status.isSuccess() }.getOrDefault(false)

    suspend fun adminLogin(password: String): AdminAuthResponse {
        val r = client.post(url(admin.login)) { jsonBody(AdminLoginRequest(password)) }
        return checked(r).body()
    }

    suspend fun adminLogout() {
        checked(client.post(url(admin.logout)) { auth() })
    }

    suspend fun adminOverview(): AdminOverview =
        checked(client.get(url(admin.overview)) { auth() }).body()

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

    suspend fun adminMerchants(): AdminMerchantsResponse =
        checked(client.get(url(admin.merchants)) { auth() }).body()

    suspend fun adminSetMerchantActive(id: String, active: Boolean) {
        checked(client.patch(url(admin.merchantActive(id))) { jsonBody(MerchantActiveRequest(active)) })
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

    private fun url(path: String) = baseUrl.trimEnd('/') + path

    private fun HttpRequestBuilder.auth() {
        token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
    }

    private fun HttpRequestBuilder.jsonBody(body: Any) {
        auth()
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun checked(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val error = runCatching { response.body<ApiError>() }.getOrNull()
        throw WebApiException(
            code = error?.error ?: ErrorCode.INTERNAL,
            message = error?.message ?: "Сервер вернул ошибку ${response.status.value}",
        )
    }
}
