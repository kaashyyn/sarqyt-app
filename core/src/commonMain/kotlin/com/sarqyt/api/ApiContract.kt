package com.sarqyt.api

import com.sarqyt.model.Category
import com.sarqyt.model.Gender
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.UserProfile
import kotlinx.serialization.Serializable

/**
 * Контракт HTTP API Sarqyt App (BACKEND_TZ.md §4).
 *
 * Классы общие для сервера и клиентов: сервер сериализует ровно эти типы,
 * клиенты десериализуют их же. Рассинхрон полей становится ошибкой
 * компиляции, а не багом в рантайме.
 */
object Api {
    const val BASE_PATH = "/api/v1"

    object Auth {
        const val REQUEST_CODE = "$BASE_PATH/auth/request-code"
        const val VERIFY = "$BASE_PATH/auth/verify"
        const val ONBOARDING = "$BASE_PATH/auth/onboarding"
        /** POST — отзывает все токены пользователя, не только текущий. */
        const val LOGOUT = "$BASE_PATH/auth/logout"
        /** GET — профиль, DELETE — удаление аккаунта (требование Google Play). */
        const val ME = "$BASE_PATH/me"
    }

    object Catalog {
        const val LISTINGS = "$BASE_PATH/listings"
        const val CITIES = "$BASE_PATH/cities"
    }

    object Orders {
        const val ROOT = "$BASE_PATH/orders"
        fun cancel(id: String) = "$ROOT/$id/cancel"
    }

    object Payments {
        const val INIT = "$BASE_PATH/payments/kaspi/init"
        const val WEBHOOK = "$BASE_PATH/payments/kaspi/webhook"
        fun status(id: String) = "$BASE_PATH/payments/$id/status"
    }

    /** Мерчант-сторона: кабинет заведения (BACKEND_TZ.md §4.7). */
    object Merchant {
        const val LOGIN = "$BASE_PATH/merchant/login"
        const val LOGOUT = "$BASE_PATH/merchant/logout"
        const val ME = "$BASE_PATH/merchant/me"
        const val LISTINGS = "$BASE_PATH/merchant/listings"
        fun listing(id: Int) = "$LISTINGS/$id"
        const val ORDERS = "$BASE_PATH/merchant/orders"
        const val PICKUP = "$BASE_PATH/merchant/orders/pickup"
        fun noShow(id: String) = "$BASE_PATH/merchant/orders/$id/no-show"
        const val PAYOUTS = "$BASE_PATH/merchant/payouts"
    }

    const val HEALTH = "/health"
    const val INFO = "$BASE_PATH/info"
}

/**
 * Режим работы сервера. Клиент спрашивает его на старте, чтобы честно
 * подписать экран оплаты, а не догадываться по своей сборке.
 */
@Serializable
data class ServerInfo(
    val paymentsSimulated: Boolean,
    val smsSimulated: Boolean,
)

// ── Общий формат ошибки ──────────────────────────────────────

@Serializable
data class ApiError(val error: String, val message: String)

/** Коды ошибок, на которые клиент реагирует по-разному. */
object ErrorCode {
    const val INVALID_CODE = "INVALID_CODE"
    const val CODE_EXPIRED = "CODE_EXPIRED"
    const val TOO_MANY_REQUESTS = "TOO_MANY_REQUESTS"
    const val UNAUTHORIZED = "UNAUTHORIZED"
    const val LISTING_NOT_FOUND = "LISTING_NOT_FOUND"
    const val SOLD_OUT = "SOLD_OUT"
    const val PICKUP_WINDOW_PASSED = "PICKUP_WINDOW_PASSED"
    const val ORDER_NOT_FOUND = "ORDER_NOT_FOUND"
    const val ORDER_ALREADY_CLOSED = "ORDER_ALREADY_CLOSED"
    const val PAYMENT_FAILED = "PAYMENT_FAILED"
    const val VALIDATION = "VALIDATION"
    const val INTERNAL = "INTERNAL"
    /** IP в блок-листе админки: отличается от 401 — входить бесполезно. */
    const val FORBIDDEN = "FORBIDDEN"
}

// ── Auth ─────────────────────────────────────────────────────

@Serializable
data class RequestCodeRequest(val phone: String)

/**
 * [devCode] приходит только когда сервер явно запущен с
 * SMS_CODE_IN_RESPONSE=true — это режим локальной разработки.
 *
 * Раньше поле заполнялось при SMS_SIMULATED=true, то есть и на проде без
 * SMS-провайдера: кто угодно получал код входа на чужой номер тем же
 * запросом, которым его заказывал. Теперь без провайдера код уходит
 * в лог сервера, а не вызывающему.
 */
@Serializable
data class RequestCodeResponse(val ok: Boolean = true, val devCode: String? = null)

@Serializable
data class VerifyRequest(val phone: String, val code: String)

@Serializable
data class AuthResponse(
    val token: String,
    val user: UserProfile,
    /** true — пользователь только что создан, надо показать онбординг. */
    val isNew: Boolean = false
)

@Serializable
data class OnboardingRequest(
    val firstName: String,
    val lastName: String = "",
    val gender: Gender? = null,
    val age: Int? = null,
    val city: String? = null
)

@Serializable
data class MeResponse(
    val user: UserProfile,
    val totalSavedMoney: Int = 0,
    val totalSavedCo2: Float = 0f
)

// ── Каталог ──────────────────────────────────────────────────

@Serializable
data class ListingsResponse(val listings: List<Listing>)

@Serializable
data class CityDto(
    val id: String,
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lng: Double,
    /** Сколько заведений сейчас с боксами — сайту нужно для подписи. */
    val activeListings: Int = 0
)

@Serializable
data class CitiesResponse(val cities: List<CityDto>)

// ── Заказы и оплата ──────────────────────────────────────────

@Serializable
data class CreateOrderRequest(val listingId: Int)

/**
 * Заказ ещё не создан: сервер зарезервировал бокс и ждёт оплату.
 * Заказ появляется только после подтверждения платежа — так требует
 * BACKEND_TZ.md §4.3 и так закрывается дыра, при которой заказ
 * создавался в момент открытия Kaspi.
 */
@Serializable
data class PaymentIntent(
    val paymentId: String,
    val amount: Int,
    /** Диплинк в Kaspi. В симулированном режиме пустой. */
    val kaspiUrl: String = "",
    val simulated: Boolean = false
)

@Serializable
data class PaymentStatusResponse(
    val paymentId: String,
    val status: PaymentStatus,
    /** Появляется, когда статус стал SUCCESS. */
    val order: Order? = null
)

@Serializable
enum class PaymentStatus { PENDING, SUCCESS, FAILED, REFUNDED }

@Serializable
data class OrdersResponse(val orders: List<Order>)

@Serializable
data class OkResponse(val ok: Boolean = true)

// ── Мерчант ──────────────────────────────────────────────────

@Serializable
data class MerchantLoginRequest(val code: String)

@Serializable
data class MerchantDto(
    val id: String,
    val name: String,
    val category: Category,
    val city: String,
    val address: String,
    val commissionPct: Int
)

@Serializable
data class MerchantAuthResponse(val token: String, val merchant: MerchantDto)

@Serializable
data class CreateListingRequest(
    val description: String,
    val price: Int,
    val oldPrice: Int,
    val bags: Int,
    /** YYYY-MM-DD. */
    val date: String,
    /** HH:mm. */
    val from: String,
    val to: String
)

@Serializable
data class MerchantOrderDto(
    val id: String,
    val listingId: Int,
    val pickupCode: String,
    val customer: String,
    val pricePaid: Int,
    val status: OrderStatus,
    val window: String,
    val createdAt: String
)

@Serializable
data class MerchantStateResponse(
    val merchant: MerchantDto,
    val listings: List<Listing>,
    val orders: List<MerchantOrderDto>
)

@Serializable
data class PickupRequest(val code: String)

@Serializable
data class PayoutsResponse(
    val gross: Int,
    val commission: Int,
    val net: Int,
    val closedOrders: Int
)
