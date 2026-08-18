package com.sarqyt.server.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant

private val log = LoggerFactory.getLogger("KaspiShop")

/** Заказ Магазина в том виде, в каком он нужен для сверки с нашим платежом. */
data class KaspiShopOrder(
    /** Внутренний идентификатор заказа Kaspi — им меняют статус. */
    val id: String,
    /** Номер заказа, который видит покупатель. */
    val code: String,
    /** Сумма заказа целиком, ₸. */
    val totalPrice: Int,
    /** Телефон покупателя из заказа, как его отдал Kaspi. */
    val customerPhone: String,
    val status: String,
    val createdAt: Instant,
)

/**
 * Клиент API Магазина на Kaspi.kz.
 *
 * ВАЖНО про область применения. Это **не** эквайринг: API Магазина
 * (`guide.kaspi.kz/partner/ru/shop/api`) работает с заказами маркетплейса.
 * Деньги через него не списываются — покупатель платит внутри Kaspi, а нам
 * остаётся узнать, что оплаченный заказ появился. Именно поэтому здесь
 * только чтение заказов и подтверждение их принятия: выставить счёт этим
 * API нельзя, и делать вид, что можно, — врать.
 *
 * Открытая часть спецификации, на которую опирается класс:
 *  - `GET /shop/api/v2/orders` с фильтрами `state`, `status`, `creationDate`
 *    и постраничкой `page[number]` / `page[size]` (до 100);
 *  - `POST /shop/api/v2/orders` со сменой статуса на `ACCEPTED_BY_MERCHANT`;
 *  - авторизация заголовком `X-Auth-Token`, тип `application/vnd.api+json`.
 *
 * Токен выдаётся в кабинете продавца (Настройки → Токен API) и действует
 * от имени магазина — то есть это полноценный доступ к заказам, поэтому
 * в логи он не попадает даже частями.
 *
 * Клиент — тот же JDK HttpClient, что у [EmailGateway]: одному запросу
 * в полминуты не нужна ни новая зависимость, ни отдельный пул.
 */
open class KaspiShopClient(
    private val token: String,
    /** База API. Отдельным параметром ради тестов и смены версии. */
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build(),
) {

    companion object {
        const val DEFAULT_BASE_URL = "https://kaspi.kz/shop/api/v2"

        /** Оплата прошла в банке — заказ можно считать оплаченным. */
        const val STATUS_APPROVED_BY_BANK = "APPROVED_BY_BANK"

        /** Заказ принят магазином: дальше его собирают и выдают. */
        const val STATUS_ACCEPTED_BY_MERCHANT = "ACCEPTED_BY_MERCHANT"

        private const val CONTENT_TYPE = "application/vnd.api+json"

        /** Максимум, который принимает `page[size]` по документации. */
        private const val MAX_PAGE_SIZE = 100
    }

    /**
     * Заказы, оплаченные не раньше [since].
     *
     * Окно, а не «все»: сверять имеет смысл только те заказы, под которые
     * у нас ещё жив резерв бокса, а история магазина может быть длиной
     * в годы.
     */
    open fun paidOrdersSince(since: Instant, limit: Int = MAX_PAGE_SIZE): List<KaspiShopOrder> {
        val query = buildString {
            append("$baseUrl/orders")
            append("?page[number]=0")
            append("&page[size]=${limit.coerceIn(1, MAX_PAGE_SIZE)}")
            append("&filter[orders][status]=$STATUS_APPROVED_BY_BANK")
            append("&filter[orders][creationDate][\$ge]=${since.toEpochMilli()}")
        }
        val request = HttpRequest.newBuilder()
            .uri(URI.create(query))
            .timeout(Duration.ofSeconds(10))
            .header("X-Auth-Token", token)
            .header("Content-Type", CONTENT_TYPE)
            .GET()
            .build()

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse { e ->
                // Сеть до Kaspi — не наша ошибка и не повод падать: сверка
                // повторится на следующем круге, а платёж жив до истечения
                // резерва и всегда может быть закрыт руками из админки.
                log.warn("Магазин Kaspi недоступен: {}", e.message)
                return emptyList()
            }

        if (response.statusCode() != 200) {
            log.warn("Магазин Kaspi ответил {} на список заказов", response.statusCode())
            return emptyList()
        }

        return parseOrders(response.body())
    }

    /**
     * Отметить заказ принятым.
     *
     * Вызывается после того, как мы закрыли свой платёж: для покупателя
     * это признак, что заказ увидели. Неудача здесь не откатывает оплату —
     * деньги уже прошли, и терять из-за этого заказ нельзя, поэтому
     * возвращается признак, а не исключение.
     */
    open fun acceptOrder(orderId: String, code: String): Boolean {
        val body = buildJsonObject {
            put(
                "data",
                buildJsonObject {
                    put("type", JsonPrimitive("orders"))
                    put("id", JsonPrimitive(orderId))
                    put(
                        "attributes",
                        buildJsonObject {
                            put("code", JsonPrimitive(code))
                            put("status", JsonPrimitive(STATUS_ACCEPTED_BY_MERCHANT))
                        },
                    )
                },
            )
        }
        val request = HttpRequest.newBuilder()
            .uri(URI.create("$baseUrl/orders"))
            .timeout(Duration.ofSeconds(10))
            .header("X-Auth-Token", token)
            .header("Content-Type", CONTENT_TYPE)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse { e ->
                log.warn("Не удалось принять заказ {} в Магазине: {}", code, e.message)
                return false
            }
        if (response.statusCode() != 200) {
            log.warn("Магазин Kaspi ответил {} на принятие заказа {}", response.statusCode(), code)
            return false
        }
        return true
    }

    /**
     * Разбор ответа в формате JSON:API.
     *
     * Пропускаем записи без обязательных полей молча, но с записью в лог:
     * один заказ с неожидаемой формой не должен ронять сверку остальных,
     * а тихо потерянный оплаченный заказ — это незакрытый платёж.
     */
    private fun parseOrders(raw: String): List<KaspiShopOrder> {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }
            .getOrElse {
                log.warn("Магазин Kaspi вернул не JSON")
                return emptyList()
            }
        val data = root["data"]?.jsonArray ?: return emptyList()

        return data.mapNotNull { element ->
            val obj = element.jsonObject
            val attrs = obj["attributes"]?.jsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull
            val code = attrs["code"]?.jsonPrimitive?.contentOrNull
            val total = attrs["totalPrice"]?.jsonPrimitive?.intOrNull
            val created = attrs["creationDate"]?.jsonPrimitive?.longOrNull
            if (id == null || code == null || total == null || created == null) {
                log.warn("Заказ Магазина без обязательных полей — пропущен")
                return@mapNotNull null
            }
            KaspiShopOrder(
                id = id,
                code = code,
                totalPrice = total,
                customerPhone = attrs["customer"]?.jsonObject
                    ?.get("cellPhone")?.jsonPrimitive?.contentOrNull
                    .orEmpty(),
                status = attrs["status"]?.jsonPrimitive?.contentOrNull ?: STATUS_APPROVED_BY_BANK,
                createdAt = Instant.ofEpochMilli(created),
            )
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
}
