package com.sarqyt.server.service

import com.sarqyt.model.MapLink
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

private val log = LoggerFactory.getLogger("Geocoder")

/**
 * Адрес → точка на карте.
 *
 * Нужен на одном экране: при одобрении заявки заведение надо поставить
 * на карту, а в заявке есть только город и улица. Раньше координаты
 * вбивались руками из 2ГИС — человек искал два числа с шестью знаками
 * после запятой и ошибался в них молча.
 *
 * Nominatim (OpenStreetMap), потому что он единственный работает без
 * ключа и без договора: у Яндекса и 2ГИС геокодер платный и требует
 * регистрации приложения, а сюда ходят несколько раз в день.
 *
 * Точку геокодер всё равно отдаёт приблизительную, поэтому она не
 * применяется молча: человек видит найденный адрес и правит координаты,
 * если промахнулись. Пустой ответ — не ошибка, просто ставим руками.
 */
open class Geocoder(
    // Редиректы не отдаём библиотеке: она пойдёт по ним куда угодно, а нам
    // каждый следующий адрес надо проверять так же, как и первый. Разворачиваем
    // цепочку сами, в [fromLink].
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build(),
) {

    data class Place(val lat: Double, val lng: Double, val displayName: String)

    /**
     * @param city идентификатор города из справочника — «almaty», «astana».
     * @param address улица и дом, как их написало заведение, либо ссылка
     *   с карты: у фудкорта в ТРЦ адреса может не быть вовсе, и тогда
     *   человек приносит место ссылкой, а не словами.
     */
    open fun find(city: String, address: String): Place? {
        val text = address.trim()
        if (text.startsWith("http://") || text.startsWith("https://")) {
            return fromLink(text)
        }

        val query = listOf(cityName(city), text)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        if (query.isBlank()) return null

        val url = BASE_URL +
            "?format=jsonv2&limit=1&countrycodes=kz&accept-language=ru&q=" +
            URLEncoder.encode(query, StandardCharsets.UTF_8)

        val request = HttpRequest.newBuilder(URI.create(url))
            // Nominatim требует внятного User-Agent с контактом и банит
            // за его отсутствие: сервис бесплатный, но не анонимный.
            .header("User-Agent", "SarqytApp/1.0 (support@sarqytapp.com)")
            .timeout(Duration.ofSeconds(8))
            .GET()
            .build()

        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse {
                log.warn("Геокодер недоступен: {}", it.toString())
                return null
            }
        if (response.statusCode() !in 200..299) {
            log.warn("Геокодер отказал: HTTP {}", response.statusCode())
            return null
        }

        return runCatching {
            val first = JSON.parseToJsonElement(response.body()).jsonArray.firstOrNull()?.jsonObject
                ?: return null
            Place(
                lat = first["lat"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null,
                lng = first["lon"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null,
                displayName = first["display_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }.getOrElse {
            log.warn("Ответ геокодера не разобрался: {}", it.toString())
            null
        }
    }

    /**
     * Ссылка с карты → точка.
     *
     * Длинная ссылка несёт координаты прямо в себе, а короткая
     * (`go.2gis.com/GUDG3`, `yandex.ru/maps/-/…`) — только после
     * редиректа. Поэтому ссылку сначала разворачиваем и разбираем
     * конечный адрес, а если и там пусто — ищем координаты в теле
     * страницы: 2ГИС кладёт их в разметку.
     *
     * Ходим только по известным картографическим доменам. Иначе поле в
     * панели становится способом заставить сервер сходить по любому
     * адресу — например, во внутреннюю сеть, куда снаружи хода нет.
     *
     * Проверять достаточно было бы один раз, если бы редиректы никуда не
     * вели. Они ведут: короткая ссылка тем и живёт, что отвечает 3xx.
     * Поэтому цепочку разворачиваем по шагам и на каждом шаге спрашиваем
     * то же самое, что и на первом, — домен из списка и адрес не из
     * внутренней сети. Одного открытого редиректа на любом из
     * разрешённых доменов раньше хватало, чтобы отправить сервер на
     * произвольный хост.
     */
    private fun fromLink(link: String): Place? {
        var uri = runCatching { URI.create(link) }.getOrNull() ?: return null

        // Координаты часто стоят прямо в исходной ссылке — тогда никуда
        // ходить не надо.
        MapLink.parse(link)?.let { return reverseName(it.lat, it.lng) }

        var hops = 0
        while (true) {
            if (!isAllowedTarget(uri)) return null

            val request = HttpRequest.newBuilder(uri)
                .header("User-Agent", "SarqytApp/1.0 (support@sarqytapp.com)")
                .timeout(Duration.ofSeconds(8))
                .GET()
                .build()

            val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
                .getOrElse {
                    log.warn("Ссылка не развернулась: {}", it.toString())
                    return null
                }

            val location = response.headers().firstValue("location").orElse(null)
            if (response.statusCode() in 300..399 && !location.isNullOrBlank()) {
                if (++hops > MAX_REDIRECTS) {
                    log.info("Слишком длинная цепочка редиректов: {}", uri.host)
                    return null
                }
                // Относительный Location разрешаем от текущего адреса —
                // ровно так же, как это сделал бы браузер.
                uri = runCatching { uri.resolve(location) }.getOrNull() ?: return null
                continue
            }

            // Конечный адрес цепочки — там и лежит точка.
            MapLink.parse(uri.toString())?.let { return reverseName(it.lat, it.lng) }

            // Тело смотрим ограниченно: нужен первый попавшийся набор
            // координат, а страница карты весит мегабайты.
            val head = response.body().take(BODY_SCAN_LIMIT)
            MapLink.parse(head)?.let { return reverseName(it.lat, it.lng) }

            log.info("В ссылке координат не нашлось: {}", uri.host)
            return null
        }
    }

    /**
     * Можно ли сходить по этому адресу.
     *
     * Схема, домен и — отдельно — то, куда домен разрешается. Списка
     * доменов мало: запись в DNS указывает куда угодно, в том числе на
     * `127.0.0.1` и на соседний контейнер, и такой ответ пришёл бы уже
     * изнутри сети.
     */
    private fun isAllowedTarget(uri: URI): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            log.info("Ссылка не по http: {}", scheme)
            return false
        }
        if (!isMapHost(uri.host)) {
            log.info("Ссылка не с карты: {}", uri.host)
            return false
        }
        val addresses = runCatching { InetAddress.getAllByName(uri.host) }.getOrElse {
            log.info("Домен не разрешился: {}", uri.host)
            return false
        }
        if (addresses.any { it.isLoopbackAddress || it.isAnyLocalAddress ||
                it.isLinkLocalAddress || it.isSiteLocalAddress || it.isMulticastAddress }
        ) {
            log.warn("Домен {} указывает во внутреннюю сеть — не ходим", uri.host)
            return false
        }
        return true
    }

    private fun isMapHost(host: String?): Boolean {
        val h = host?.lowercase()?.removePrefix("www.") ?: return false
        return MAP_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    /**
     * Точка → адрес словами.
     *
     * Нужен ровно для того же, что и при поиске по адресу: человек
     * должен увидеть, куда попал, до того как заведение появится на
     * витрине. Если обратный геокодер молчит — точку всё равно отдаём,
     * она пришла из ссылки и заведомо не выдумана.
     */
    private fun reverseName(lat: Double, lng: Double): Place {
        val url = "$REVERSE_URL?format=jsonv2&accept-language=ru&lat=$lat&lon=$lng"
        val request = HttpRequest.newBuilder(URI.create(url))
            .header("User-Agent", "SarqytApp/1.0 (support@sarqytapp.com)")
            .timeout(Duration.ofSeconds(8))
            .GET()
            .build()

        val name = runCatching {
            val response = http.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) return@runCatching ""
            JSON.parseToJsonElement(response.body())
                .jsonObject["display_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }.getOrElse { "" }

        return Place(lat = lat, lng = lng, displayName = name)
    }

    /**
     * Идентификатор города в название. Без этого в запрос уходило бы
     * «almaty, Абая 1», и OSM искал бы латиницу вперемешку с кириллицей.
     */
    private fun cityName(id: String): String = when (id.lowercase().trim()) {
        "almaty" -> "Алматы"
        "astana", "nur-sultan" -> "Астана"
        "shymkent" -> "Шымкент"
        "karaganda" -> "Караганда"
        else -> id.trim()
    }

    private companion object {
        const val BASE_URL = "https://nominatim.openstreetmap.org/search"
        const val REVERSE_URL = "https://nominatim.openstreetmap.org/reverse"

        /** Сколько символов страницы просматриваем в поисках координат. */
        const val BODY_SCAN_LIMIT = 200_000

        /** Сколько шагов цепочки редиректов разворачиваем. */
        const val MAX_REDIRECTS = 5

        /** Домены, по которым серверу можно ходить за ссылкой с карты. */
        val MAP_HOSTS = setOf(
            "2gis.kz", "2gis.ru", "2gis.com", "go.2gis.com",
            "yandex.kz", "yandex.ru", "yandex.com", "maps.yandex.kz", "maps.yandex.ru",
            "google.com", "google.kz", "maps.google.com", "goo.gl", "maps.app.goo.gl",
        )

        val JSON = Json { ignoreUnknownKeys = true }

        /** Диапазон координат Казахстана — грубая проверка на промах. */
        val KZ_LAT = 40.0..56.0
        val KZ_LNG = 46.0..88.0
    }

    /** Точка вообще похожа на казахстанскую? Заведомый промах не предлагаем. */
    fun Place.looksPlausible(): Boolean = lat in KZ_LAT && lng in KZ_LNG
}
