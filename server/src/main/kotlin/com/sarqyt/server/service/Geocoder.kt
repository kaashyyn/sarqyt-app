package com.sarqyt.server.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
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
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build(),
) {

    data class Place(val lat: Double, val lng: Double, val displayName: String)

    /**
     * @param city идентификатор города из справочника — «almaty», «astana».
     * @param address улица и дом, как их написало заведение.
     */
    open fun find(city: String, address: String): Place? {
        val query = listOf(cityName(city), address.trim())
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
        val JSON = Json { ignoreUnknownKeys = true }

        /** Диапазон координат Казахстана — грубая проверка на промах. */
        val KZ_LAT = 40.0..56.0
        val KZ_LNG = 46.0..88.0
    }

    /** Точка вообще похожа на казахстанскую? Заведомый промах не предлагаем. */
    fun Place.looksPlausible(): Boolean = lat in KZ_LAT && lng in KZ_LNG
}
